package com.nexora.resource.adapter.output.persistence;

import static com.nexora.resource.adapter.output.persistence.entity.table.DiscoveryChangeEntityTableDef.DISCOVERY_CHANGE_ENTITY;
import static com.nexora.resource.adapter.output.persistence.entity.table.DiscoveryRunCommandEntityTableDef.DISCOVERY_RUN_COMMAND_ENTITY;
import static com.nexora.resource.adapter.output.persistence.entity.table.DiscoveryRunEntityTableDef.DISCOVERY_RUN_ENTITY;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.resource.adapter.output.persistence.entity.DiscoveryChangeEntity;
import com.nexora.resource.adapter.output.persistence.entity.DiscoveryRunCommandEntity;
import com.nexora.resource.adapter.output.persistence.entity.DiscoveryRunEntity;
import com.nexora.resource.adapter.output.persistence.mapper.DiscoveryChangeMapper;
import com.nexora.resource.adapter.output.persistence.mapper.DiscoveryRunCommandMapper;
import com.nexora.resource.adapter.output.persistence.mapper.DiscoveryRunMapper;
import com.nexora.resource.domain.model.DiscoveryCommandKey;
import com.nexora.resource.domain.model.DiscoveryRun;
import com.nexora.resource.domain.model.DiscoveryRunStatus;
import com.nexora.resource.domain.model.DiscoveryTriggerSource;
import com.nexora.resource.domain.model.ResourceType;
import com.nexora.resource.domain.model.RunCommandOutcome;
import com.nexora.resource.domain.repository.DiscoveryRunRepository;
import com.nexora.resource.domain.service.DiscoveryDiffPolicy;
import com.nexora.resource.domain.service.DiscoveryDiffPolicy.Change;
import com.nexora.resource.domain.service.DiscoveryDiffPolicy.FieldChange;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 发现轮次仓储实现（MyBatis-Flex）。
 *
 * <h2>⚠️ 它覆盖 3 张表，因为三者是<u>一个概念单元</u></h2>
 * <p>「一轮发现的完整记录」= 轮次 + 每条命令的结果 + 差异。
 * 分开会让「读一轮的完整结果」变成 3 次查询 + 3 次失败处理，
 * 而调用方<strong>永远需要三者一起</strong>（轮次详情接口一次返回全部）。
 *
 * <h2>⚠️ {@code findRunning} 是并发发现的<u>应用层</u>防线</h2>
 * <p>与数据库层的部分唯一索引（{@code uk_discovery_run_running}）<strong>两层都要</strong>：
 * <ul>
 *   <li>只有应用层 = 两个并发请求都能通过检查 → 偶发重复发现；</li>
 *   <li>只有数据库层 = 用户看到 500 而不是 409。</li>
 * </ul>
 * <p>⚠️ 因此本方法<strong>不返回 {@code Optional.empty()} 就算完</strong> ——
 * 应用层拿到「有」之后要给 <strong>409 + runId</strong>（{@code 04-api-contract} §3.1）。
 */
@Repository
public class DiscoveryRunRepositoryImpl implements DiscoveryRunRepository {

    /** ⚠️ {@code ObjectMapper} 的读写是线程安全的（配置完成后）。 */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final DiscoveryRunMapper runMapper;
    private final DiscoveryRunCommandMapper commandMapper;
    private final DiscoveryChangeMapper changeMapper;

    /**
     * 构造。
     *
     * @param runMapper     轮次 Mapper
     * @param commandMapper 命令结果 Mapper
     * @param changeMapper  差异 Mapper
     */
    public DiscoveryRunRepositoryImpl(
            DiscoveryRunMapper runMapper,
            DiscoveryRunCommandMapper commandMapper,
            DiscoveryChangeMapper changeMapper) {
        this.runMapper = runMapper;
        this.commandMapper = commandMapper;
        this.changeMapper = changeMapper;
    }

    @Override
    public DiscoveryRun insert(DiscoveryRun run) {
        DiscoveryRunEntity entity = toEntity(run);
        // 主键为 null → MyBatis-Flex 走自增并**回填 entity.id**
        runMapper.insert(entity);
        // ⚠️ 回填主键：调用方要拿 runId 去写命令结果、差异与事件（M09 抓到过 3 处）
        return toDomain(entity);
    }

    @Override
    public int update(DiscoveryRun run) {
        if (run.id() == null) {
            throw new IllegalArgumentException("更新轮次必须携带标识（id 不能为空）");
        }
        DiscoveryRunEntity patch = new DiscoveryRunEntity();
        patch.setStatus(run.status().code());
        patch.setFinishedAt(run.finishedAt());
        patch.setContainerCount(count(run, ResourceType.CONTAINER));
        patch.setImageCount(count(run, ResourceType.IMAGE));
        patch.setVolumeCount(count(run, ResourceType.VOLUME));
        patch.setNetworkCount(count(run, ResourceType.NETWORK));
        patch.setComposeCount(count(run, ResourceType.COMPOSE));
        patch.setNginxSiteCount(count(run, ResourceType.NGINX_SITE));

        QueryWrapper wrapper = QueryWrapper.create()
                .where(DISCOVERY_RUN_ENTITY.ID.eq(run.id()))
                .and(DISCOVERY_RUN_ENTITY.TENANT_ID.eq(run.tenantId()));
        // ⚠️ `ignoreNulls = true`：这是**部分 patch**（只设了状态与计数），
        //    传 false 会把 started_at / trigger_source / triggered_by 全写成 NULL。
        //    ⚠️ 与 `ResourceApplicationRepositoryImpl.updateWithVersion`（完整实体 → false）
        //    **取舍相反且都正确**。
        //    判据：问一句「这个实体的 null 字段，是『要写成 NULL』还是『我没设』」。
        return runMapper.updateByQuery(patch, true, wrapper);
    }

    @Override
    public Optional<DiscoveryRun> findById(long tenantId, long runId) {
        DiscoveryRunEntity entity = runMapper.selectOneByQuery(QueryWrapper.create()
                .where(DISCOVERY_RUN_ENTITY.TENANT_ID.eq(tenantId))
                .and(DISCOVERY_RUN_ENTITY.ID.eq(runId)));
        return Optional.ofNullable(entity).map(DiscoveryRunRepositoryImpl::toDomain);
    }

    @Override
    public Optional<DiscoveryRun> findRunning(long tenantId, long serverId) {
        DiscoveryRunEntity entity = runMapper.selectOneByQuery(QueryWrapper.create()
                .where(DISCOVERY_RUN_ENTITY.TENANT_ID.eq(tenantId))
                .and(DISCOVERY_RUN_ENTITY.SERVER_ID.eq(serverId))
                .and(DISCOVERY_RUN_ENTITY.STATUS.eq(DiscoveryRunStatus.RUNNING.code())));
        return Optional.ofNullable(entity).map(DiscoveryRunRepositoryImpl::toDomain);
    }

    @Override
    public List<DiscoveryRun> listByServer(
            long tenantId, long serverId, int pageNumber, int pageSize) {
        int offset = Math.max(0, (Math.max(1, pageNumber) - 1) * Math.max(1, pageSize));
        return runMapper.selectListByQuery(QueryWrapper.create()
                        .where(DISCOVERY_RUN_ENTITY.TENANT_ID.eq(tenantId))
                        .and(DISCOVERY_RUN_ENTITY.SERVER_ID.eq(serverId))
                        .orderBy(DISCOVERY_RUN_ENTITY.STARTED_AT.desc())
                        .limit(Math.max(1, pageSize)).offset(offset))
                .stream()
                .map(DiscoveryRunRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public long countByServer(long tenantId, long serverId) {
        return runMapper.selectCountByQuery(QueryWrapper.create()
                .where(DISCOVERY_RUN_ENTITY.TENANT_ID.eq(tenantId))
                .and(DISCOVERY_RUN_ENTITY.SERVER_ID.eq(serverId)));
    }

    @Override
    public void replaceCommandOutcomes(
            long tenantId, long runId, List<RunCommandOutcome> outcomes) {
        commandMapper.deleteByQuery(QueryWrapper.create()
                .where(DISCOVERY_RUN_COMMAND_ENTITY.TENANT_ID.eq(tenantId))
                .and(DISCOVERY_RUN_COMMAND_ENTITY.RUN_ID.eq(runId)));
        if (outcomes == null) {
            return;
        }
        for (RunCommandOutcome outcome : outcomes) {
            DiscoveryRunCommandEntity entity = new DiscoveryRunCommandEntity();
            entity.setTenantId(tenantId);
            entity.setRunId(runId);
            entity.setCommandKey(outcome.key().code());
            entity.setStatus(outcome.status().code());
            entity.setExitCode(outcome.exitCode());
            entity.setFailureKind(outcome.failureKind() == null ? null : outcome.failureKind().code());
            entity.setItemCount(outcome.itemCount());
            entity.setDurationMs(outcome.durationMs());
            entity.setStderrExcerpt(outcome.stderrExcerpt());
            commandMapper.insert(entity);
        }
    }

    @Override
    public List<RunCommandOutcome> listCommandOutcomes(long tenantId, long runId) {
        return commandMapper.selectListByQuery(QueryWrapper.create()
                        .where(DISCOVERY_RUN_COMMAND_ENTITY.TENANT_ID.eq(tenantId))
                        .and(DISCOVERY_RUN_COMMAND_ENTITY.RUN_ID.eq(runId)))
                .stream()
                // ⚠️⚠️ **跳过「本版本不认识的命令键」**（回滚 / 手工插入的数据）——
                //    初稿写的是 `.orElse(DiscoveryCommandKey.PROCESSES)`，
                //    那会把「一条不认识的命令」**伪装成进程采集的结果**，
                //    而界面上会显示一个**看起来正常但错位**的行。
                //    判据：**不认识的取值宁可丢弃，也不能顶替成另一个取值。**
                .flatMap(entity -> commandToDomain(entity).stream())
                // ⚠️ **按枚举的声明顺序**排，而不是按 id 或 command_key（字母序）——
                //    用户看到的顺序应当与「脚本里执行的顺序」一致
                .sorted(Comparator.comparingInt(outcome -> outcome.key().ordinal()))
                .toList();
    }

    @Override
    public void insertChanges(
            long tenantId, long runId, long serverId, List<Change> changes) {
        if (changes == null || changes.isEmpty()) {
            return;
        }
        for (Change change : changes) {
            DiscoveryChangeEntity entity = new DiscoveryChangeEntity();
            entity.setTenantId(tenantId);
            entity.setRunId(runId);
            entity.setServerId(serverId);
            entity.setResourceType(change.resourceType().code());
            entity.setChangeType(change.changeType().code());
            entity.setNaturalKey(change.naturalKey());
            entity.setDisplayName(change.displayName());
            // ⚠️ 库层的 ck_change_fields_shape 要求：
            //    CHANGED 必须有 changedFields；ADDED / REMOVED 必须没有
            entity.setChangedFields(
                    change.changedFields() == null ? null : toJson(change.changedFields()));
            changeMapper.insert(entity);
        }
    }

    @Override
    public List<Change> listChanges(long tenantId, long runId) {
        return changeMapper.selectListByQuery(QueryWrapper.create()
                        .where(DISCOVERY_CHANGE_ENTITY.TENANT_ID.eq(tenantId))
                        .and(DISCOVERY_CHANGE_ENTITY.RUN_ID.eq(runId))
                        .orderBy(DISCOVERY_CHANGE_ENTITY.ID.asc()))
                .stream()
                .flatMap(entity -> changeToDomain(entity).stream())
                .toList();
    }

    // ────────────────────────────────────────────────────────────
    // 映射
    // ────────────────────────────────────────────────────────────

    private static int count(DiscoveryRun run, ResourceType type) {
        return run.counts().getOrDefault(type, 0);
    }

    private static DiscoveryRunEntity toEntity(DiscoveryRun run) {
        DiscoveryRunEntity entity = new DiscoveryRunEntity();
        entity.setId(run.id());
        entity.setTenantId(run.tenantId());
        entity.setServerId(run.serverId());
        entity.setStatus(run.status().code());
        entity.setStartedAt(run.startedAt());
        entity.setFinishedAt(run.finishedAt());
        entity.setTriggerSource(run.triggerSource().code());
        entity.setContainerCount(count(run, ResourceType.CONTAINER));
        entity.setImageCount(count(run, ResourceType.IMAGE));
        entity.setVolumeCount(count(run, ResourceType.VOLUME));
        entity.setNetworkCount(count(run, ResourceType.NETWORK));
        entity.setComposeCount(count(run, ResourceType.COMPOSE));
        entity.setNginxSiteCount(count(run, ResourceType.NGINX_SITE));
        entity.setTriggeredBy(run.triggeredBy());
        return entity;
    }

    private static DiscoveryRun toDomain(DiscoveryRunEntity entity) {
        Map<ResourceType, Integer> counts = new EnumMap<>(ResourceType.class);
        counts.put(ResourceType.CONTAINER, orZero(entity.getContainerCount()));
        counts.put(ResourceType.IMAGE, orZero(entity.getImageCount()));
        counts.put(ResourceType.VOLUME, orZero(entity.getVolumeCount()));
        counts.put(ResourceType.NETWORK, orZero(entity.getNetworkCount()));
        counts.put(ResourceType.COMPOSE, orZero(entity.getComposeCount()));
        counts.put(ResourceType.NGINX_SITE, orZero(entity.getNginxSiteCount()));
        return DiscoveryRun.restore(
                entity.getId(), entity.getTenantId(), entity.getServerId(),
                entity.getStatus(), entity.getStartedAt(), entity.getFinishedAt(),
                entity.getTriggerSource(), counts,
                // ⚠️ 失败命令数不在 discovery_run 表里（它在 discovery_run_command 里）——
                //    restore 时给 0，需要真实值的调用方从 listCommandOutcomes 算
                0, entity.getTriggeredBy());
    }

    private static int orZero(Integer value) {
        return value == null ? 0 : value;
    }

    /**
     * 实体 → 命令结果（**不认识的取值返回空，而不是兜底**）。
     *
     * <p>⚠️⚠️ 三个枚举都可能遇到「本版本不认识的取值」：
     * 回滚到旧版本、或有人手工插了数据。
     * <p><strong>判据：不认识的取值宁可丢弃，也不能顶替成另一个取值</strong> ——
     * 顶替会让界面显示一个**看起来正常但错位**的行。
     *
     * @param entity 实体
     * @return 命令结果；任一枚举不认识时为空
     */
    private static Optional<RunCommandOutcome> commandToDomain(DiscoveryRunCommandEntity entity) {
        Optional<DiscoveryCommandKey> key = DiscoveryCommandKey.fromCode(entity.getCommandKey());
        Optional<RunCommandOutcome.CommandStatus> status = parseEnum(
                RunCommandOutcome.CommandStatus.class, entity.getStatus());
        if (key.isEmpty() || status.isEmpty()) {
            return Optional.empty();
        }
        RunCommandOutcome.FailureKind failureKind = entity.getFailureKind() == null
                ? null
                : parseEnum(RunCommandOutcome.FailureKind.class, entity.getFailureKind())
                        .orElse(RunCommandOutcome.FailureKind.OTHER);
        return Optional.of(new RunCommandOutcome(
                key.get(), status.get(), entity.getExitCode(), failureKind,
                orZero(entity.getItemCount()), orZero(entity.getDurationMs()),
                entity.getStderrExcerpt()));
    }

    /**
     * 宽容地解析枚举（不认识时返回空）。
     *
     * @param type  枚举类型
     * @param value 取值
     * @param <E>   枚举类型
     * @return 枚举；不认识或为空时返回空
     */
    private static <E extends Enum<E>> Optional<E> parseEnum(Class<E> type, String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(Enum.valueOf(type, value.trim()));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    /**
     * 实体 → 差异（**不认识的取值返回空**）。
     *
     * @param entity 实体
     * @return 差异；类型不认识时为空
     */
    private static Optional<Change> changeToDomain(DiscoveryChangeEntity entity) {
        Optional<ResourceType> resourceType =
                parseEnum(ResourceType.class, entity.getResourceType());
        Optional<com.nexora.resource.domain.model.DiscoveryChangeType> changeType =
                parseEnum(com.nexora.resource.domain.model.DiscoveryChangeType.class,
                        entity.getChangeType());
        if (resourceType.isEmpty() || changeType.isEmpty()) {
            return Optional.empty();
        }
        Map<String, FieldChange> fields = entity.getChangedFields() == null
                ? null
                : fromJsonMap(entity.getChangedFields());
        return Optional.of(new Change(
                resourceType.get(), changeType.get(),
                entity.getNaturalKey(), entity.getDisplayName(), fields));
    }

    /**
     * 领域映射 → JSON 字符串（供 jsonb 列写入）。
     *
     * @param value 值
     * @return JSON；序列化失败时返回 {@code null}（**宁可不写，也不写一个坏值**）
     */
    private static String toJson(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            return null;
        }
    }

    /**
     * JSON 字符串 → 字段变化映射。
     *
     * @param json JSON
     * @return 映射；解析失败时返回 {@code null}
     */
    private static Map<String, FieldChange> fromJsonMap(String json) {
        try {
            return MAPPER.readValue(json, new TypeReference<Map<String, FieldChange>>() {});
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            return null;
        }
    }
}

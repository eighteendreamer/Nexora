package com.nexora.cicd.adapter.output.persistence;

import static com.nexora.cicd.adapter.output.persistence.entity.table.CiRunEntityTableDef.CI_RUN_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.cicd.adapter.output.persistence.entity.CiRunEntity;
import com.nexora.cicd.adapter.output.persistence.mapper.CiRunMapper;
import com.nexora.cicd.domain.CiErrorCode;
import com.nexora.cicd.domain.model.PipelineRun;
import com.nexora.cicd.domain.model.RunStatus;
import com.nexora.cicd.domain.model.TriggerKind;
import com.nexora.cicd.domain.repository.PipelineRunRepository;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 运行仓储实现（{@code devops.ci_run}）。
 *
 * <h2>⚠️ 三条专用方法的实现要点（对应三条设计决定）</h2>
 * <ol>
 *   <li>{@link #insert}：<strong>并发闸门的翻译</strong> —— 条件插入的实现就是普通 insert
 *       撞 {@code uk_ci_run_active} 部分唯一索引；捕获后**反查在跑 run 的 id** 进消息
 *       （「已有运行中的 run #N，等它结束或先取消它」——{@code 01} D107 的文案）；
 *       ⚠️ 反查必须走**独立事务**（见 {@link #activeRunId}）；</li>
 *   <li>{@link #markRunningIfPending}：条件更新 {@code WHERE status='PENDING'} ——
 *       影响 0 行 = 竞态输了（被取消/被抢先），**返回值不是异常**；</li>
 *   <li>{@link #markCancelRequested}：定向 update（只动一个布尔列 + updatedAt）——
 *       与执行线程的整行 {@link #updateState} 不互相覆盖。</li>
 * </ol>
 */
@Repository
public class PipelineRunRepositoryImpl implements PipelineRunRepository {

    private static final Logger log = LoggerFactory.getLogger(PipelineRunRepositoryImpl.class);

    /** 活跃状态（与 {@code uk_ci_run_active} 的谓词一致——同一份语义的字符串形态）。 */
    private static final List<String> ACTIVE_STATUS =
            List.of(RunStatus.PENDING.name(), RunStatus.RUNNING.name());

    private final CiRunMapper mapper;

    /** 「在跑的 run id」诊断查询的独立事务模板（{@code REQUIRES_NEW}——见 {@link #activeRunId}）。 */
    private final TransactionTemplate activeRunLookup;

    /**
     * 构造。
     *
     * @param mapper             运行 Mapper
     * @param transactionManager 平台事务管理器（构造 {@code REQUIRES_NEW} 模板用）
     */
    public PipelineRunRepositoryImpl(CiRunMapper mapper, PlatformTransactionManager transactionManager) {
        this.mapper = mapper;
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.activeRunLookup = template;
    }

    @Override
    public PipelineRun insert(PipelineRun run) {
        CiRunEntity entity = toEntity(run);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException error) {
            throw new NexoraException(
                    CiErrorCode.CI_RUN_ALREADY_RUNNING,
                    "该流水线已有运行中的 run #" + activeRunId(run.pipelineId())
                            + "——等它结束或先取消它");
        }
        return toDomain(entity);
    }

    /**
     * 读「在跑的 run id」（撞唯一索引之后的**诊断**查询 —— 闸门本身是那次条件插入）。
     *
     * <p>⚠️⚠️ 必须走<strong>独立事务</strong>（{@code REQUIRES_NEW}）：撞
     * {@code uk_ci_run_active} 之后，<strong>当前事务已被 PG 标记为中止</strong>——
     * 同一事务里的任何后续语句都直接报 {@code 25P02}
     * （{@code current transaction is aborted}），于是本该是「409 + 在跑 run 的 id」
     * 变成 <strong>500</strong>（2026-10-14 编排集成测试实测：{@code scanSchedules} 因此炸出
     * 非 {@code NexoraException}，把「静默跳过」变成了失败）。
     *
     * <p>⚠️ 诊断失败<strong>不改结论</strong>（闸门已经拒绝了）：回落占位文案 + WARN。
     *
     * @param pipelineId 流水线
     * @return 在跑 run 的 id 文本（读不到时为占位）
     */
    private String activeRunId(long pipelineId) {
        try {
            String activeId = activeRunLookup.execute(
                    status -> findActiveByPipeline(pipelineId)
                            .map(active -> String.valueOf(active.id()))
                            .orElse(null));
            return activeId == null ? "（刚结束）" : activeId;
        } catch (DataAccessException lookupFailure) {
            log.warn("读「在跑的 run」失败（pipeline {}）——错误消息回落占位", pipelineId, lookupFailure);
            return "（刚结束）";
        }
    }

    @Override
    public Optional<PipelineRun> findById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_RUN_ENTITY)
                .where(CI_RUN_ENTITY.ID.eq(id))
                .and(CI_RUN_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public List<PipelineRun> findPage(
            long tenantId, Long pipelineId, RunStatus status, TriggerKind triggerKind,
            int offset, int limit) {
        QueryWrapper query = baseFilter(tenantId, pipelineId, status, triggerKind)
                .orderBy(CI_RUN_ENTITY.CREATED_AT.desc())
                .limit(offset, limit);
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public long count(long tenantId, Long pipelineId, RunStatus status, TriggerKind triggerKind) {
        return mapper.selectCountByQuery(baseFilter(tenantId, pipelineId, status, triggerKind));
    }

    @Override
    public Optional<PipelineRun> findLatestByPipeline(long tenantId, long pipelineId) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_RUN_ENTITY)
                .where(CI_RUN_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_RUN_ENTITY.PIPELINE_ID.eq(pipelineId))
                .orderBy(CI_RUN_ENTITY.CREATED_AT.desc())
                .limit(1);
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public long countActiveByTenant(long tenantId) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_RUN_ENTITY)
                .where(CI_RUN_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_RUN_ENTITY.STATUS.in(RunStatus.PENDING.name(), RunStatus.RUNNING.name()));
        return mapper.selectCountByQuery(query);
    }

    @Override
    public Optional<PipelineRun> findActiveByPipeline(long pipelineId) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_RUN_ENTITY)
                .where(CI_RUN_ENTITY.PIPELINE_ID.eq(pipelineId))
                .and(CI_RUN_ENTITY.STATUS.in(ACTIVE_STATUS))
                .orderBy(CI_RUN_ENTITY.ID.desc())
                .limit(1);
        return Optional.ofNullable(mapper.selectOneByQuery(query)).map(this::toDomain);
    }

    @Override
    public boolean markRunningIfPending(long tenantId, long runId, Instant now) {
        CiRunEntity patch = new CiRunEntity();
        patch.setStatus(RunStatus.RUNNING.name());
        patch.setStartedAt(now);
        patch.setUpdatedAt(now);

        QueryWrapper wrapper = QueryWrapper.create()
                .where(CI_RUN_ENTITY.ID.eq(runId))
                .and(CI_RUN_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_RUN_ENTITY.STATUS.eq(RunStatus.PENDING.name()));
        return mapper.updateByQuery(patch, true, wrapper) > 0;
    }

    @Override
    public boolean markCancelRequested(long tenantId, long runId) {
        CiRunEntity patch = new CiRunEntity();
        patch.setCancelRequested(true);
        patch.setUpdatedAt(Instant.now());

        QueryWrapper wrapper = QueryWrapper.create()
                .where(CI_RUN_ENTITY.ID.eq(runId))
                .and(CI_RUN_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_RUN_ENTITY.STATUS.in(ACTIVE_STATUS));
        return mapper.updateByQuery(patch, true, wrapper) > 0;
    }

    @Override
    public boolean updateState(PipelineRun run) {
        if (run.id() == null) {
            throw new IllegalArgumentException("状态更新必须携带运行标识（id 不能为空）");
        }
        CiRunEntity entity = toEntity(run);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(CI_RUN_ENTITY.ID.eq(run.id()))
                .and(CI_RUN_ENTITY.TENANT_ID.eq(run.tenantId()));
        // ignoreNulls = false：终态要写 finished_at / failed_step_name 的**真实值**
        // （转 SUCCEEDED 时 failed_step_name 本就是 null——写 null 合法且必要）
        return mapper.updateByQuery(entity, false, wrapper) > 0;
    }

    @Override
    public long deleteCreatedBefore(long tenantId, Instant cutoff) {
        QueryWrapper query = QueryWrapper.create()
                .where(CI_RUN_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_RUN_ENTITY.CREATED_AT.lt(cutoff));
        return mapper.deleteByQuery(query);
    }

    @Override
    public List<Long> findDistinctTenantIds() {
        QueryWrapper query = QueryWrapper.create().select("DISTINCT tenant_id").from(CI_RUN_ENTITY);
        return mapper.selectListByQuery(query).stream().map(CiRunEntity::getTenantId).toList();
    }

    @Override
    public int failOrphanedActive(Instant now) {
        CiRunEntity patch = new CiRunEntity();
        patch.setStatus(RunStatus.FAILED.name());
        patch.setFailedStepName("INTERRUPTED_BY_RESTART");
        patch.setFinishedAt(now);
        patch.setUpdatedAt(now);
        QueryWrapper wrapper = QueryWrapper.create()
                .where(CI_RUN_ENTITY.STATUS.in(ACTIVE_STATUS));
        return mapper.updateByQuery(patch, true, wrapper);
    }

    // ────────────────────────── 内部 ──────────────────────────

    private QueryWrapper baseFilter(
            long tenantId, Long pipelineId, RunStatus status, TriggerKind triggerKind) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_RUN_ENTITY)
                .where(CI_RUN_ENTITY.TENANT_ID.eq(tenantId));
        if (pipelineId != null) {
            query = query.and(CI_RUN_ENTITY.PIPELINE_ID.eq(pipelineId));
        }
        if (status != null) {
            query = query.and(CI_RUN_ENTITY.STATUS.eq(status.name()));
        }
        if (triggerKind != null) {
            query = query.and(CI_RUN_ENTITY.TRIGGER_KIND.eq(triggerKind.name()));
        }
        return query;
    }

    private CiRunEntity toEntity(PipelineRun run) {
        CiRunEntity entity = new CiRunEntity();
        entity.setId(run.id());
        entity.setTenantId(run.tenantId());
        entity.setPipelineId(run.pipelineId());
        entity.setPipelineNameSnapshot(run.pipelineNameSnapshot());
        entity.setRepositoryId(run.repositoryId());
        entity.setRevisionNo(run.revisionNo());
        entity.setRunnerServerId(run.runnerServerId());
        entity.setTriggerKind(run.triggerKind().name());
        entity.setTriggeredBy(run.triggeredBy());
        entity.setStatus(run.status().name());
        entity.setFailedStepName(run.failedStepName());
        entity.setCancelRequested(run.cancelRequested());
        entity.setStartedAt(run.startedAt());
        entity.setFinishedAt(run.finishedAt());
        entity.setRetryOfRunId(run.retryOfRunId());
        entity.setGitBranch(run.gitBranch());
        entity.setCommitSha(run.commitSha());
        entity.setCreatedAt(run.createdAt());
        entity.setUpdatedAt(run.updatedAt());
        return entity;
    }

    private PipelineRun toDomain(CiRunEntity entity) {
        return PipelineRun.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getPipelineId(),
                entity.getPipelineNameSnapshot(),
                entity.getRepositoryId(),
                entity.getRevisionNo(),
                entity.getRunnerServerId(),
                TriggerKind.valueOf(entity.getTriggerKind()),
                entity.getTriggeredBy(),
                RunStatus.valueOf(entity.getStatus()),
                entity.getFailedStepName(),
                Boolean.TRUE.equals(entity.getCancelRequested()),
                entity.getStartedAt(),
                entity.getFinishedAt(),
                entity.getRetryOfRunId(),
                entity.getGitBranch(),
                entity.getCommitSha(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}

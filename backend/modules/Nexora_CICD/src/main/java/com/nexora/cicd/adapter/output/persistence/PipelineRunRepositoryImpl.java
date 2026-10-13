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
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/**
 * 运行仓储实现（{@code devops.ci_run}）。
 *
 * <h2>⚠️ 三条专用方法的实现要点（对应三条设计决定）</h2>
 * <ol>
 *   <li>{@link #insert}：<strong>并发闸门的翻译</strong> —— 条件插入的实现就是普通 insert
 *       撞 {@code uk_ci_run_active} 部分唯一索引；捕获后**反查在跑 run 的 id** 进消息
 *       （「已有运行中的 run #N，等它结束或先取消它」——{@code 01} D107 的文案）；</li>
 *   <li>{@link #markRunningIfPending}：条件更新 {@code WHERE status='PENDING'} ——
 *       影响 0 行 = 竞态输了（被取消/被抢先），**返回值不是异常**；</li>
 *   <li>{@link #markCancelRequested}：定向 update（只动一个布尔列 + updatedAt）——
 *       与执行线程的整行 {@link #updateState} 不互相覆盖。</li>
 * </ol>
 */
@Repository
public class PipelineRunRepositoryImpl implements PipelineRunRepository {

    /** 活跃状态（与 {@code uk_ci_run_active} 的谓词一致——同一份语义的字符串形态）。 */
    private static final List<String> ACTIVE_STATUS =
            List.of(RunStatus.PENDING.name(), RunStatus.RUNNING.name());

    private final CiRunMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 运行 Mapper
     */
    public PipelineRunRepositoryImpl(CiRunMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public PipelineRun insert(PipelineRun run) {
        CiRunEntity entity = toEntity(run);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException error) {
            String activeId =
                    findActiveByPipeline(run.pipelineId())
                            .map(active -> String.valueOf(active.id()))
                            .orElse("（刚结束）");
            throw new NexoraException(
                    CiErrorCode.CI_RUN_ALREADY_RUNNING,
                    "该流水线已有运行中的 run #" + activeId + "——等它结束或先取消它");
        }
        return toDomain(entity);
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
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }
}

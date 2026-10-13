package com.nexora.cicd.adapter.output.persistence;

import static com.nexora.cicd.adapter.output.persistence.entity.table.CiRunLogEntityTableDef.CI_RUN_LOG_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.cicd.adapter.output.persistence.entity.CiRunLogEntity;
import com.nexora.cicd.adapter.output.persistence.mapper.CiRunLogMapper;
import com.nexora.cicd.domain.model.RunLogKind;
import com.nexora.cicd.domain.model.RunLogSegment;
import com.nexora.cicd.domain.repository.CiRunLogRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * 运行日志仓储实现（{@code devops.ci_run_log}）。
 *
 * <p>⚠️ append-only（{@code (run_id, seq)} 唯一）；「先脱敏后落库」在写侧（D105）——
 * 本层只存 {@code payload} 的现状（唯一可查的证据：直查库的集成用例）。
 */
@Repository
public class CiRunLogRepositoryImpl implements CiRunLogRepository {

    private final CiRunLogMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 日志 Mapper
     */
    public CiRunLogRepositoryImpl(CiRunLogMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public RunLogSegment insert(RunLogSegment segment) {
        CiRunLogEntity entity = toEntity(segment);
        mapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public List<RunLogSegment> findByRunId(long tenantId, long runId) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_RUN_LOG_ENTITY)
                .where(CI_RUN_LOG_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_RUN_LOG_ENTITY.RUN_ID.eq(runId))
                .orderBy(CI_RUN_LOG_ENTITY.SEQ.asc());
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public List<RunLogSegment> findByRunIdAfterSeq(long tenantId, long runId, int afterSeq) {
        QueryWrapper query = QueryWrapper.create()
                .from(CI_RUN_LOG_ENTITY)
                .where(CI_RUN_LOG_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_RUN_LOG_ENTITY.RUN_ID.eq(runId))
                .and(CI_RUN_LOG_ENTITY.SEQ.gt(afterSeq))
                .orderBy(CI_RUN_LOG_ENTITY.SEQ.asc());
        return mapper.selectListByQuery(query).stream().map(this::toDomain).toList();
    }

    @Override
    public long deleteCreatedBefore(long tenantId, Instant cutoff) {
        QueryWrapper query = QueryWrapper.create()
                .where(CI_RUN_LOG_ENTITY.TENANT_ID.eq(tenantId))
                .and(CI_RUN_LOG_ENTITY.CREATED_AT.lt(cutoff));
        return mapper.deleteByQuery(query);
    }

    private CiRunLogEntity toEntity(RunLogSegment segment) {
        CiRunLogEntity entity = new CiRunLogEntity();
        entity.setId(segment.id());
        entity.setTenantId(segment.tenantId());
        entity.setRunId(segment.runId());
        entity.setSeq(segment.seq());
        entity.setKind(segment.kind().name());
        entity.setStepName(segment.stepName());
        entity.setPayload(segment.payload());
        entity.setTruncated(segment.truncated());
        entity.setCreatedAt(segment.createdAt());
        return entity;
    }

    private RunLogSegment toDomain(CiRunLogEntity entity) {
        return new RunLogSegment(
                entity.getId(),
                entity.getTenantId(),
                entity.getRunId(),
                entity.getSeq(),
                RunLogKind.valueOf(entity.getKind()),
                entity.getStepName(),
                entity.getPayload(),
                Boolean.TRUE.equals(entity.getTruncated()),
                entity.getCreatedAt());
    }
}

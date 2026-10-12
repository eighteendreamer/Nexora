package com.nexora.monitor.adapter.output.persistence;

import static com.nexora.monitor.adapter.output.persistence.entity.table.ProbeResultEntityTableDef.PROBE_RESULT_ENTITY;

import com.mybatisflex.core.query.QueryMethods;
import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.monitor.adapter.output.persistence.entity.ProbeResultEntity;
import com.nexora.monitor.adapter.output.persistence.mapper.ProbeResultMapper;
import com.nexora.monitor.domain.model.ProbeResult;
import com.nexora.monitor.domain.repository.ProbeResultRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Repository;

/**
 * 探测记录仓储实现（{@code observability.probe_result}）。
 *
 * <h2>⚠️ 只追加 —— 本类<u>没有</u> update / delete</h2>
 * <p>它是<strong>事实表</strong>。缺这两个方法不是遗漏，
 * 而是让「改历史」在编译期就不可能。
 */
@Repository
public class ProbeResultRepositoryImpl implements ProbeResultRepository {

    /** 分组查询的列别名（与 {@link LastProbedRow} 的字段名对应）。 */
    private static final String ALIAS_PROBE_ID = "probe_id";

    private static final String ALIAS_PROBED_AT = "probed_at";

    private final ProbeResultMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 探测记录 Mapper
     */
    public ProbeResultRepositoryImpl(ProbeResultMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public ProbeResult insert(ProbeResult result) {
        ProbeResultEntity entity = toEntity(result);
        mapper.insert(entity);
        // ⚠️ 回填主键（MEMORY.md 2.9）。
        return toDomain(entity);
    }

    @Override
    public List<ProbeResult> findPage(long tenantId, long probeId, int offset, int limit) {
        QueryWrapper query = QueryWrapper.create()
                .from(PROBE_RESULT_ENTITY)
                .where(PROBE_RESULT_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROBE_RESULT_ENTITY.PROBE_ID.eq(probeId))
                // ⚠️ 倒序：探测记录页最关心「刚刚发生了什么」。
                .orderBy(PROBE_RESULT_ENTITY.PROBED_AT.desc())
                .limit(offset, limit);
        return mapper.selectListByQuery(query).stream()
                .map(ProbeResultRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public long countByProbe(long tenantId, long probeId) {
        return mapper.selectCountByQuery(QueryWrapper.create()
                .from(PROBE_RESULT_ENTITY)
                .where(PROBE_RESULT_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROBE_RESULT_ENTITY.PROBE_ID.eq(probeId)));
    }

    @Override
    public Map<Long, Instant> lastProbedAt(long tenantId, Collection<Long> probeIds) {
        if (probeIds == null || probeIds.isEmpty()) {
            // ⚠️ 空集合必须在这里拦掉：`IN ()` 是**语法错误**（不是「匹配零行」）。
            return Map.of();
        }
        QueryWrapper query = QueryWrapper.create()
                .select(
                        PROBE_RESULT_ENTITY.PROBE_ID.as(ALIAS_PROBE_ID),
                        QueryMethods.max(PROBE_RESULT_ENTITY.PROBED_AT).as(ALIAS_PROBED_AT))
                .from(PROBE_RESULT_ENTITY)
                .where(PROBE_RESULT_ENTITY.TENANT_ID.eq(tenantId))
                .and(PROBE_RESULT_ENTITY.PROBE_ID.in(probeIds.toArray()))
                .groupBy(PROBE_RESULT_ENTITY.PROBE_ID);
        List<LastProbedRow> rows = mapper.selectListByQueryAs(query, LastProbedRow.class);
        Map<Long, Instant> result = new LinkedHashMap<>(rows.size());
        for (LastProbedRow row : rows) {
            // ⚠️ 从未探过的探测项**不在结果里**（聚合函数对空组不产出行）——
            //    调用方必须把「不在 Map 里」当成「还没探过」，而不是「探于 0 时刻」。
            if (row.getProbeId() != null && row.getProbedAt() != null) {
                result.put(row.getProbeId(), row.getProbedAt());
            }
        }
        return result;
    }

    /**
     * 领域 → 实体。
     *
     * @param result 探测结果
     * @return 实体
     */
    private static ProbeResultEntity toEntity(ProbeResult result) {
        ProbeResultEntity entity = new ProbeResultEntity();
        entity.setId(result.id());
        entity.setTenantId(result.tenantId());
        entity.setProbeId(result.probeId());
        entity.setProbedAt(result.probedAt());
        entity.setSuccess(result.success());
        entity.setLatencyMs(result.latencyMs());
        entity.setStatusCode(result.statusCode());
        entity.setFailureReason(result.failureReason());
        return entity;
    }

    /**
     * 实体 → 领域（走 {@code ProbeResult} 的构造器，<strong>逐条重跑不变式</strong>）。
     *
     * @param entity 实体
     * @return 探测结果
     */
    private static ProbeResult toDomain(ProbeResultEntity entity) {
        return new ProbeResult(
                entity.getId(),
                entity.getTenantId(),
                entity.getProbeId(),
                entity.getProbedAt(),
                Boolean.TRUE.equals(entity.getSuccess()),
                entity.getLatencyMs(),
                entity.getStatusCode(),
                entity.getFailureReason());
    }
}

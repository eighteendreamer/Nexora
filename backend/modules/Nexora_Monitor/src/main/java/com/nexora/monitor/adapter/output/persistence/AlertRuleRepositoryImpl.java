package com.nexora.monitor.adapter.output.persistence;

import static com.nexora.monitor.adapter.output.persistence.entity.table.AlertRuleEntityTableDef.ALERT_RULE_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.monitor.adapter.output.persistence.entity.AlertRuleEntity;
import com.nexora.monitor.adapter.output.persistence.mapper.AlertRuleMapper;
import com.nexora.monitor.domain.model.AlertRule;
import com.nexora.monitor.domain.model.AlertSeverity;
import com.nexora.monitor.domain.model.AlertSource;
import com.nexora.monitor.domain.model.Comparator;
import com.nexora.monitor.domain.model.MetricKind;
import com.nexora.monitor.domain.repository.AlertRuleRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 告警规则仓储实现（{@code observability.alert_rule}）。
 *
 * <h2>⚠️ {@code channels} 是原生数组列</h2>
 * <p>实体上用 {@code @Column(typeHandler = StringArrayTypeHandler.class)} 声明
 * （处理器来自 Core，{@code ROADMAP} §5.5 的 TD-13）。本层只做
 * {@code List<String> ↔ String[]} 的转换。
 */
@Repository
public class AlertRuleRepositoryImpl implements AlertRuleRepository {

    private final AlertRuleMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 规则 Mapper
     */
    public AlertRuleRepositoryImpl(AlertRuleMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Optional<AlertRule> findById(long tenantId, long id) {
        QueryWrapper query = QueryWrapper.create()
                .from(ALERT_RULE_ENTITY)
                .where(ALERT_RULE_ENTITY.ID.eq(id))
                .and(ALERT_RULE_ENTITY.TENANT_ID.eq(tenantId));
        return Optional.ofNullable(mapper.selectOneByQuery(query))
                .map(AlertRuleRepositoryImpl::toDomain);
    }

    @Override
    public List<AlertRule> findPage(long tenantId, int offset, int limit) {
        QueryWrapper query = QueryWrapper.create()
                .from(ALERT_RULE_ENTITY)
                .where(ALERT_RULE_ENTITY.TENANT_ID.eq(tenantId))
                .orderBy(ALERT_RULE_ENTITY.ID.desc())
                .limit(offset, limit);
        return mapper.selectListByQuery(query).stream()
                .map(AlertRuleRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public long countByTenant(long tenantId) {
        return mapper.selectCountByQuery(QueryWrapper.create()
                .from(ALERT_RULE_ENTITY)
                .where(ALERT_RULE_ENTITY.TENANT_ID.eq(tenantId)));
    }

    @Override
    public List<AlertRule> findEnabledBatch(long cursor, int limit) {
        // ⚠️ 跨租户（唯一一处）—— 求值任务用。
        QueryWrapper query = QueryWrapper.create()
                .from(ALERT_RULE_ENTITY)
                .where(ALERT_RULE_ENTITY.ID.gt(cursor))
                .and(ALERT_RULE_ENTITY.ENABLED.eq(true))
                .orderBy(ALERT_RULE_ENTITY.ID.asc())
                .limit(limit);
        return mapper.selectListByQuery(query).stream()
                .map(AlertRuleRepositoryImpl::toDomain)
                .toList();
    }

    @Override
    public boolean existsName(long tenantId, String name, Long excludeId) {
        QueryWrapper query = QueryWrapper.create()
                .from(ALERT_RULE_ENTITY)
                .where(ALERT_RULE_ENTITY.TENANT_ID.eq(tenantId))
                .and(ALERT_RULE_ENTITY.NAME.eq(name));
        if (excludeId != null) {
            // 更新时排除自身，否则「只改别的字段」会被自己挡住。
            query.and(ALERT_RULE_ENTITY.ID.ne(excludeId));
        }
        return mapper.selectCountByQuery(query) > 0;
    }

    @Override
    public java.util.Map<Long, AlertRule> findByIds(long tenantId, java.util.Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            // ⚠️ 空集合必须在这里拦掉：`IN ()` 是**语法错误**（不是「匹配零行」）。
            return java.util.Map.of();
        }
        QueryWrapper query = QueryWrapper.create()
                .from(ALERT_RULE_ENTITY)
                .where(ALERT_RULE_ENTITY.TENANT_ID.eq(tenantId))
                .and(ALERT_RULE_ENTITY.ID.in(ids.toArray()));
        java.util.Map<Long, AlertRule> result = new java.util.LinkedHashMap<>();
        for (AlertRuleEntity row : mapper.selectListByQuery(query)) {
            result.put(row.getId(), toDomain(row));
        }
        return result;
    }

    @Override
    public AlertRule insert(AlertRule rule) {
        AlertRuleEntity entity = toEntity(rule);
        mapper.insert(entity);
        // ⚠️ 回填主键（MEMORY.md 2.9）。
        return toDomain(entity);
    }

    @Override
    public Optional<AlertRule> updateWithVersion(AlertRule rule) {
        if (rule.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带规则标识（id 不能为空）");
        }
        long expectedVersion = rule.version();
        AlertRuleEntity entity = toEntity(rule);
        entity.setVersion(expectedVersion + 1);
        QueryWrapper query = QueryWrapper.create()
                .where(ALERT_RULE_ENTITY.ID.eq(rule.id()))
                .and(ALERT_RULE_ENTITY.TENANT_ID.eq(rule.tenantId()))
                .and(ALERT_RULE_ENTITY.VERSION.eq(expectedVersion));
        // ⚠️ 三参数重载：WHERE 是**第三个参数**（javap 核对过）。
        // ⚠️ ignoreNulls = false：PROBE 规则的 metricKind/comparator/threshold **就是 null**，
        //    用 true 会让「从 METRIC 改成 PROBE」时旧的条件列**留在库里**
        //    → 库层 ck_rule_source_fields 立刻拒掉（而错误离原因很远）。
        int rows = mapper.updateByQuery(entity, false, query);
        return rows == 0 ? Optional.empty() : Optional.of(toDomain(entity));
    }

    /**
     * 领域 → 实体。
     *
     * @param rule 规则
     * @return 实体
     */
    private static AlertRuleEntity toEntity(AlertRule rule) {
        AlertRuleEntity entity = new AlertRuleEntity();
        entity.setId(rule.id());
        entity.setTenantId(rule.tenantId());
        entity.setName(rule.name());
        entity.setSource(rule.source().name());
        entity.setMetricKind(rule.metricKind() == null ? null : rule.metricKind().name());
        entity.setComparator(rule.comparator() == null ? null : rule.comparator().name());
        entity.setThreshold(rule.threshold());
        entity.setProbeId(rule.probeId());
        entity.setServerId(rule.serverId());
        entity.setRunbookUrl(rule.runbookUrl());
        entity.setConsecutiveBreaches(rule.consecutiveBreaches());
        entity.setSeverity(rule.severity().name());
        entity.setSilenceMinutes(rule.silenceMinutes());
        entity.setChannels(rule.channels().toArray(String[]::new));
        entity.setEnabled(rule.enabled());
        entity.setVersion(rule.version());
        entity.setCreatedBy(rule.createdBy());
        entity.setCreatedAt(rule.createdAt());
        entity.setUpdatedBy(rule.updatedBy());
        entity.setUpdatedAt(rule.updatedAt());
        return entity;
    }

    /**
     * 实体 → 领域（走 {@code AlertRule.restore(...)}，<strong>逐条重跑不变式</strong>）。
     *
     * @param entity 实体
     * @return 规则
     */
    private static AlertRule toDomain(AlertRuleEntity entity) {
        return AlertRule.restore(
                entity.getId(),
                entity.getTenantId(),
                entity.getName(),
                AlertSource.valueOf(entity.getSource()),
                entity.getMetricKind() == null ? null : MetricKind.valueOf(entity.getMetricKind()),
                entity.getComparator() == null ? null : Comparator.valueOf(entity.getComparator()),
                entity.getThreshold(),
                entity.getProbeId(),
                entity.getServerId(),
                entity.getRunbookUrl(),
                entity.getConsecutiveBreaches(),
                AlertSeverity.valueOf(entity.getSeverity()),
                entity.getSilenceMinutes(),
                entity.getChannels() == null ? null : List.of(entity.getChannels()),
                Boolean.TRUE.equals(entity.getEnabled()),
                entity.getCreatedBy(),
                entity.getCreatedAt(),
                entity.getUpdatedBy(),
                entity.getUpdatedAt(),
                entity.getVersion() == null ? 0L : entity.getVersion());
    }
}

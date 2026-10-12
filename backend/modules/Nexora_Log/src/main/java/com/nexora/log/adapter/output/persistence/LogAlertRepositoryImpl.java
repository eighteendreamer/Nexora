package com.nexora.log.adapter.output.persistence;

import static com.nexora.log.adapter.output.persistence.entity.table.LogAlertEntityTableDef.LOG_ALERT_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.log.adapter.output.persistence.entity.LogAlertEntity;
import com.nexora.log.adapter.output.persistence.mapper.LogAlertMapper;
import com.nexora.log.domain.model.LogAlert;
import com.nexora.log.domain.model.LogRuleState;
import com.nexora.log.domain.repository.LogAlertRepository;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Repository;

/**
 * 告警仓储实现（{@code observability.log_alert}）。
 *
 * <h2>⚠️ 更新用 {@code ignoreNulls = false}（<u>关键</u>）</h2>
 * <p>重触发要<strong>真的把 {@code resolved_at} 清成 NULL</strong> —— 用
 * {@code ignoreNulls = true} 会让旧值留在库里，被 {@code ck_log_alert_state_shape}
 * 立刻拒掉（而错误离原因很远）。
 */
@Repository
public class LogAlertRepositoryImpl implements LogAlertRepository {

    private final LogAlertMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 告警 Mapper
     */
    public LogAlertRepositoryImpl(LogAlertMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public LogAlert insert(LogAlert alert) {
        LogAlertEntity entity = toEntity(alert);
        mapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public Optional<LogAlert> updateWithVersion(LogAlert alert) {
        if (alert.id() == null) {
            throw new IllegalArgumentException("乐观锁更新必须携带告警标识（id 不能为空）");
        }
        long expectedVersion = alert.version();
        LogAlertEntity entity = toEntity(alert);
        entity.setVersion(expectedVersion + 1);
        QueryWrapper query = QueryWrapper.create()
                .where(LOG_ALERT_ENTITY.ID.eq(alert.id()))
                .and(LOG_ALERT_ENTITY.TENANT_ID.eq(alert.tenantId()))
                .and(LOG_ALERT_ENTITY.VERSION.eq(expectedVersion));
        int rows = mapper.updateByQuery(entity, false, query);
        return rows == 0 ? Optional.empty() : Optional.of(toDomain(entity));
    }

    @Override
    public Optional<LogAlert> findByRuleId(long tenantId, long ruleId) {
        QueryWrapper query = QueryWrapper.create()
                .from(LOG_ALERT_ENTITY)
                .where(LOG_ALERT_ENTITY.TENANT_ID.eq(tenantId))
                .and(LOG_ALERT_ENTITY.RULE_ID.eq(ruleId));
        return Optional.ofNullable(mapper.selectOneByQuery(query))
                .map(LogAlertRepositoryImpl::toDomain);
    }

    @Override
    public Map<Long, LogAlert> findByRuleIds(long tenantId, Collection<Long> ruleIds) {
        if (ruleIds == null || ruleIds.isEmpty()) {
            // ⚠️ 空集合必须在这里拦掉：`IN ()` 是**语法错误**（不是「匹配零行」）。
            return Map.of();
        }
        QueryWrapper query = QueryWrapper.create()
                .from(LOG_ALERT_ENTITY)
                .where(LOG_ALERT_ENTITY.TENANT_ID.eq(tenantId))
                .and(LOG_ALERT_ENTITY.RULE_ID.in(ruleIds.toArray()));
        Map<Long, LogAlert> result = new LinkedHashMap<>();
        for (LogAlertEntity row : mapper.selectListByQuery(query)) {
            result.put(row.getRuleId(), toDomain(row));
        }
        return result;
    }

    /**
     * 实体 → 领域。
     *
     * @param entity 实体
     * @return 状态模型
     */
    private static LogAlert toDomain(LogAlertEntity entity) {
        return LogAlert.restore(
                entity.getId(), entity.getTenantId(), entity.getRuleId(),
                LogRuleState.valueOf(entity.getState()), entity.getFiredAt(),
                entity.getResolvedAt(), entity.getLastNotifiedAt(), entity.getHitCount(),
                entity.getVersion(), entity.getCreatedAt(), entity.getUpdatedAt());
    }

    /**
     * 领域 → 实体。
     *
     * @param alert 状态模型
     * @return 实体
     */
    private static LogAlertEntity toEntity(LogAlert alert) {
        LogAlertEntity entity = new LogAlertEntity();
        entity.setId(alert.id());
        entity.setTenantId(alert.tenantId());
        entity.setRuleId(alert.ruleId());
        entity.setState(alert.state().name());
        entity.setFiredAt(alert.firedAt());
        entity.setResolvedAt(alert.resolvedAt());
        entity.setLastNotifiedAt(alert.lastNotifiedAt());
        entity.setHitCount(alert.hitCount());
        entity.setVersion(alert.version());
        entity.setCreatedAt(alert.createdAt());
        entity.setUpdatedAt(alert.updatedAt());
        return entity;
    }
}

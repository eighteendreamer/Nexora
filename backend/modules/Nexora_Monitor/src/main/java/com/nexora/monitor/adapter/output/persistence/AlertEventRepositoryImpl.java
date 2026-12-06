package com.nexora.monitor.adapter.output.persistence;

import static com.nexora.monitor.adapter.output.persistence.entity.table.AlertEventEntityTableDef.ALERT_EVENT_ENTITY;

import com.mybatisflex.core.query.QueryWrapper;
import com.nexora.monitor.adapter.output.persistence.entity.AlertEventEntity;
import com.nexora.monitor.adapter.output.persistence.mapper.AlertEventMapper;
import com.nexora.monitor.domain.model.AlertEvent;
import com.nexora.monitor.domain.model.AlertEventType;
import com.nexora.monitor.domain.repository.AlertEventRepository;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * 告警历史事件仓储实现（{@code observability.alert_event}）。
 */
@Repository
public class AlertEventRepositoryImpl implements AlertEventRepository {

    private final AlertEventMapper mapper;

    /**
     * 构造。
     *
     * @param mapper 事件 Mapper
     */
    public AlertEventRepositoryImpl(AlertEventMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public AlertEvent insert(AlertEvent event) {
        AlertEventEntity entity = toEntity(event);
        mapper.insert(entity);
        return toDomain(entity);
    }

    @Override
    public List<AlertEvent> findRecentByAlert(long tenantId, long alertId, int limit) {
        int safeLimit = Math.max(1, Math.min(200, limit));
        QueryWrapper query = QueryWrapper.create()
                .from(ALERT_EVENT_ENTITY)
                .where(ALERT_EVENT_ENTITY.TENANT_ID.eq(tenantId))
                .and(ALERT_EVENT_ENTITY.ALERT_ID.eq(alertId))
                .orderBy(ALERT_EVENT_ENTITY.OCCURRED_AT.desc(), ALERT_EVENT_ENTITY.ID.desc())
                .limit(safeLimit);
        return mapper.selectListByQuery(query).stream()
                .map(AlertEventRepositoryImpl::toDomain)
                .toList();
    }

    private static AlertEventEntity toEntity(AlertEvent event) {
        AlertEventEntity entity = new AlertEventEntity();
        entity.setId(event.id());
        entity.setTenantId(event.tenantId());
        entity.setAlertId(event.alertId());
        entity.setRuleId(event.ruleId());
        entity.setSubjectKey(event.subjectKey());
        entity.setEventType(event.eventType().name());
        entity.setFromState(event.fromState());
        entity.setToState(event.toState());
        entity.setOperator(event.operator());
        entity.setDetail(event.detail());
        entity.setOccurredAt(event.occurredAt());
        return entity;
    }

    private static AlertEvent toDomain(AlertEventEntity entity) {
        return new AlertEvent(
                entity.getId(),
                entity.getTenantId(),
                entity.getAlertId(),
                entity.getRuleId(),
                entity.getSubjectKey(),
                AlertEventType.valueOf(entity.getEventType()),
                entity.getFromState(),
                entity.getToState(),
                entity.getOperator(),
                entity.getDetail(),
                entity.getOccurredAt());
    }
}

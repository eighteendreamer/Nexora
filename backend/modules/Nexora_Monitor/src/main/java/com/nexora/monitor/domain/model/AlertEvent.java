package com.nexora.monitor.domain.model;

import java.time.Instant;

/**
 * 告警历史事件（append-only 轨迹行，对应 {@code observability.alert_event}）。
 *
 * @param id         主键（未持久化为 null）
 * @param tenantId   租户标识
 * @param alertId    告警标识
 * @param ruleId     规则标识
 * @param subjectKey 告警对象键
 * @param eventType  事件类型
 * @param fromState  流转前状态（可空）
 * @param toState    流转后状态
 * @param operator   操作人（系统求值为 system:monitor）
 * @param detail     事件详情（可空）
 * @param occurredAt 发生时刻
 */
@SuppressWarnings("ParameterNumber")
public record AlertEvent(
        Long id,
        long tenantId,
        long alertId,
        long ruleId,
        String subjectKey,
        AlertEventType eventType,
        String fromState,
        String toState,
        String operator,
        String detail,
        Instant occurredAt) {
}

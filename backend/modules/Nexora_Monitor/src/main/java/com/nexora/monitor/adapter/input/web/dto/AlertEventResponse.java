package com.nexora.monitor.adapter.input.web.dto;

import com.nexora.monitor.domain.model.AlertEvent;
import java.time.Instant;

/**
 * 告警历史事件响应（{@code GET /api/v1/monitor/alerts/{id}/events}）。
 *
 * @param id         事件标识
 * @param alertId    告警标识
 * @param ruleId     规则标识
 * @param subjectKey 告警对象键
 * @param eventType  事件类型（FIRED / RESOLVED / ACKNOWLEDGED / SILENCED）
 * @param fromState  流转前状态（可空）
 * @param toState    流转后状态
 * @param operator   操作人（系统求值为 system:monitor）
 * @param detail     详情（可空）
 * @param occurredAt 发生时刻
 */
public record AlertEventResponse(
        long id,
        long alertId,
        long ruleId,
        String subjectKey,
        String eventType,
        String fromState,
        String toState,
        String operator,
        String detail,
        Instant occurredAt) {

    /**
     * 由领域事件转换。
     *
     * @param event 领域事件
     * @return 响应 DTO
     */
    public static AlertEventResponse from(AlertEvent event) {
        return new AlertEventResponse(
                event.id() == null ? 0L : event.id(),
                event.alertId(),
                event.ruleId(),
                event.subjectKey(),
                event.eventType().name(),
                event.fromState(),
                event.toState(),
                event.operator(),
                event.detail(),
                event.occurredAt());
    }
}

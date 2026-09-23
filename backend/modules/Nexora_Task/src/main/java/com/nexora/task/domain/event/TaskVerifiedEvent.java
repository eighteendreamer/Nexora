package com.nexora.task.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 缺陷确认修复事件（{@code DONE → VERIFIED}，<strong>仅 Bug</strong>）。
 *
 * <p>预期订阅方：M13（「验证了多少 Bug」的统计口径）、M19。
 * <strong>当前无订阅方</strong>。
 *
 * <p><strong>为什么带 {@code verifiedByEmployeeId}</strong>：它是「谁验证的」，
 * 是四眼原则的产物——订阅方（例如合规报表）需要它来核对「验证人 ≠ 负责人」。
 * 它不是敏感值，也不是长文本，因此不在禁令范围内。
 *
 * <p>与 {@code TaskStatusChangedEvent} <strong>同时发</strong>。
 *
 * @param tenantId             租户标识
 * @param taskId               任务标识
 * @param projectId            所属项目标识
 * @param verifiedByEmployeeId 确认人的员工标识
 * @param occurredAt           事件发生时间
 */
public record TaskVerifiedEvent(
        long tenantId,
        long taskId,
        long projectId,
        Long verifiedByEmployeeId,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 发生时间为空
     */
    public TaskVerifiedEvent {
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}

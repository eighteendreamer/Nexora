package com.nexora.task.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 任务取消事件（{@code → CANCELLED}）。
 *
 * <p><strong>不带 {@code cancelledReason}</strong>（{@code 06-event-contract.md} §3.4 禁令 1）：
 * 理由可能含对个人的评价。需要全文的订阅方<strong>回查详情接口</strong>——
 * 而回查会走可见性校验，比事件直接带理由更安全。
 *
 * <p>与 {@code TaskStatusChangedEvent} <strong>同时发</strong>。
 *
 * @param tenantId   租户标识
 * @param taskId     任务标识
 * @param projectId  所属项目标识
 * @param occurredAt 事件发生时间
 */
public record TaskCancelledEvent(
        long tenantId,
        long taskId,
        long projectId,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 发生时间为空
     */
    public TaskCancelledEvent {
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}

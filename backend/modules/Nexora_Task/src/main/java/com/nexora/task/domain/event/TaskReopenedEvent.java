package com.nexora.task.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 任务重新打开事件（{@code DONE → REOPENED}，<strong>仅 Bug</strong>）。
 *
 * <p><strong>不带 {@code reopenReason}</strong>（{@code 06-event-contract.md} §3.4 禁令 1）：
 * 理由可能含对个人的评价。需要全文的订阅方回查详情接口。
 *
 * <p>与 {@code TaskStatusChangedEvent} <strong>同时发</strong>。
 *
 * @param tenantId   租户标识
 * @param taskId     任务标识
 * @param projectId  所属项目标识
 * @param occurredAt 事件发生时间
 */
public record TaskReopenedEvent(
        long tenantId,
        long taskId,
        long projectId,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 发生时间为空
     */
    public TaskReopenedEvent {
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}

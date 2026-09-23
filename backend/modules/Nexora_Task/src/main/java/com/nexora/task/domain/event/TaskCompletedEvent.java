package com.nexora.task.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 任务完成事件（{@code REVIEW → DONE}）。
 *
 * <p>预期订阅方：M13（统计「完成了多少」）、M19（通知）。
 * <strong>当前无订阅方</strong>。
 *
 * <p>{@code projectId} 是 {@code long}：M08 的任务恒属于一个项目。
 *
 * <p>与 {@code TaskStatusChangedEvent} <strong>同时发</strong>
 * （一次流转两个事件，{@code 06-event-contract.md} §5.1）。
 *
 * @param tenantId    租户标识
 * @param taskId      任务标识
 * @param projectId   所属项目标识
 * @param taskType    任务类型（订阅方据此区分「完成了多少 Bug」）
 * @param completedAt 完成时间
 * @param occurredAt  事件发生时间
 */
public record TaskCompletedEvent(
        long tenantId,
        long taskId,
        long projectId,
        String taskType,
        Instant completedAt,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 类型 / 完成时间 / 发生时间为空
     */
    public TaskCompletedEvent {
        Objects.requireNonNull(taskType, "任务类型不能为空");
        Objects.requireNonNull(completedAt, "完成时间不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}

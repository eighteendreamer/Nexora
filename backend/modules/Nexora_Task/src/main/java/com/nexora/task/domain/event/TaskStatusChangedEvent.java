package com.nexora.task.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 任务状态变更事件（<strong>通用事件，每次流转都发</strong>）。
 *
 * <p><strong>它与 5–8 号语义事件（{@code TaskCompletedEvent} 等）都发</strong>
 * （{@code 06-event-contract.md} §3.2.2）：订阅方要的粒度不同——
 * M19 要「状态变了」，M13 要「完成了」。
 * <strong>代价</strong>：一次流转可能产生<strong>两个</strong>事件
 * （例如 {@code → DONE} 同时发本事件与 {@code TaskCompletedEvent}）。
 *
 * <p><strong>为什么带 {@code taskType}</strong>：订阅方要判断
 * 「这是不是一个 Bug 的验证」——{@code VERIFIED} 对非 Bug 不可达，
 * 但订阅方从 {@code toStatus} 一个字段看不出「这是否合理」。
 *
 * <p><strong>为什么不带 {@code assigneeEmployeeId}</strong>
 * （{@code 06-event-contract.md} §3.4）：订阅方需要它时查
 * {@code TaskAssignedEvent} 或回查。<strong>把「当前负责人」塞进状态事件会让事件
 * 变成「快照」</strong>——而快照会与真实数据漂移。
 *
 * <p>三个字段都用 {@code String} 不用枚举（禁令 3）。
 *
 * @param tenantId   租户标识
 * @param taskId     任务标识
 * @param projectId  所属项目标识
 * @param fromStatus 起始状态（{@code TODO} / …）
 * @param toStatus   目标状态
 * @param taskType   任务类型
 * @param occurredAt 事件发生时间
 */
public record TaskStatusChangedEvent(
        long tenantId,
        long taskId,
        long projectId,
        String fromStatus,
        String toStatus,
        String taskType,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 起止状态 / 类型 / 发生时间为空
     */
    public TaskStatusChangedEvent {
        Objects.requireNonNull(fromStatus, "起始状态不能为空");
        Objects.requireNonNull(toStatus, "目标状态不能为空");
        Objects.requireNonNull(taskType, "任务类型不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}

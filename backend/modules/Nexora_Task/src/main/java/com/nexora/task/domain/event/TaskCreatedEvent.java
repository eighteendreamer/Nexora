package com.nexora.task.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 任务创建成功事件。
 *
 * <p>预期订阅方：M19（通知）、M13（报表）。<strong>当前无订阅方</strong>
 * （{@code 06-event-contract.md} §3.3）。
 *
 * <p>{@code taskType} 用 {@code String} 不用枚举（{@code 06-event-contract.md} §3.4 禁令 3）：
 * 「M19 因为 M08 加了一个 {@code task_type} 取值而编译失败」是不必要的耦合。
 *
 * <p><strong>为什么不带 {@code title}</strong>（{@code 06-event-contract.md} §3.4）：
 * 事件的定位是「通知发生了什么」，不是「传输数据」。订阅方需要标题时应当
 * <strong>回查</strong>——那会经过权限与可见性判定。
 *
 * <p>{@code projectId} 是 {@code long}：M08 的 {@code project_id} 恒非空。
 * {@code reporterEmployeeId} 可空——「谁报的」在创建者没有员工档案时为空。
 *
 * @param tenantId           租户标识（异步线程里 {@code TenantContext} 可能为空，订阅方用它）
 * @param taskId             任务标识
 * @param projectId          所属项目标识
 * @param taskType           任务类型（{@code TASK} / {@code BUG} / …）
 * @param code               任务编码（{@code TASK} + 6 位零填充，租户内唯一）
 * @param reporterEmployeeId 报告人员工标识，可为 {@code null}
 * @param occurredAt         事件发生时间
 */
public record TaskCreatedEvent(
        long tenantId,
        long taskId,
        long projectId,
        String taskType,
        String code,
        Long reporterEmployeeId,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 类型 / 编码 / 发生时间为空
     */
    public TaskCreatedEvent {
        Objects.requireNonNull(taskType, "任务类型不能为空");
        Objects.requireNonNull(code, "任务编码不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}

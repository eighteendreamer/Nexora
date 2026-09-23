package com.nexora.task.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 任务负责人变更事件（<strong>最可能被 M19 订阅</strong>）。
 *
 * <p><strong>为什么带 {@code previousAssigneeEmployeeId}</strong>
 * （{@code 06-event-contract.md} §3.2.1）：M19 通知要「告诉旧负责人他被换下来了」。
 * <strong>若不带</strong>，订阅方就要自己查历史——而它查不到（事件是异步的，
 * 查的时候数据已经是新的了）。
 *
 * <p>两个字段都可空：{@code assigneeEmployeeId} 为 {@code null} 表示
 * <strong>取消分配</strong>；{@code previousAssigneeEmployeeId} 为 {@code null}
 * 表示<strong>之前无人负责</strong>。订阅方必须处理这两个 {@code null}。
 *
 * @param tenantId                   租户标识
 * @param taskId                     任务标识
 * @param projectId                  所属项目标识
 * @param assigneeEmployeeId         新负责人员工标识，{@code null} = 取消分配
 * @param previousAssigneeEmployeeId 旧负责人员工标识，{@code null} = 之前无人负责
 * @param occurredAt                 事件发生时间
 */
public record TaskAssignedEvent(
        long tenantId,
        long taskId,
        long projectId,
        Long assigneeEmployeeId,
        Long previousAssigneeEmployeeId,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 发生时间为空
     */
    public TaskAssignedEvent {
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}

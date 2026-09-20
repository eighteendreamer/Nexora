package com.nexora.project.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 项目负责人变更事件。
 *
 * <p>预期订阅方：M20 通知（告知新的与原来的负责人）。
 *
 * <p>两个字段都可为 {@code null}：{@code oldLeadEmployeeId} 为空表示「此前无负责人」
 * （历史数据 / 前任离职后未转移），{@code newLeadEmployeeId} 为空表示「清空负责人」。
 * 用 {@code null} 表达这两种情况而不是用 {@code 0}——{@code 0} 会被误读成
 * 「负责人是编号 0 的员工」。
 *
 * @param tenantId           租户标识
 * @param projectId          项目标识
 * @param oldLeadEmployeeId  原负责人员工标识，可为 {@code null}
 * @param newLeadEmployeeId  新负责人员工标识，可为 {@code null}
 * @param occurredAt         事件发生时间
 */
public record ProjectLeadChangedEvent(
        long tenantId,
        long projectId,
        Long oldLeadEmployeeId,
        Long newLeadEmployeeId,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 发生时间为空
     */
    public ProjectLeadChangedEvent {
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}

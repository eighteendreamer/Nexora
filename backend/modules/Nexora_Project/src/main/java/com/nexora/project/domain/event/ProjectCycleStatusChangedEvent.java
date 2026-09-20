package com.nexora.project.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 迭代状态变更事件。
 *
 * <p>预期订阅方：M08（迭代看板刷新）。
 *
 * <p><strong>状态用 {@code String} 而不是枚举</strong>（决策 D61 的同一理由）：
 * 事件里出现 {@code domain.model.CycleStatus} 会让「M06 加一个迭代状态」
 * 变成「M08 编译失败」。取值见 {@code CycleStatus}：
 * {@code PLANNED} / {@code ACTIVE} / {@code COMPLETED}。
 *
 * @param tenantId   租户标识
 * @param projectId  项目标识
 * @param cycleId    迭代标识
 * @param status     变更后的状态
 * @param occurredAt 事件发生时间
 */
public record ProjectCycleStatusChangedEvent(
        long tenantId,
        long projectId,
        long cycleId,
        String status,
        Instant occurredAt) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 状态或发生时间为空
     */
    public ProjectCycleStatusChangedEvent {
        Objects.requireNonNull(status, "迭代状态不能为空");
        Objects.requireNonNull(occurredAt, "发生时间不能为空");
    }
}

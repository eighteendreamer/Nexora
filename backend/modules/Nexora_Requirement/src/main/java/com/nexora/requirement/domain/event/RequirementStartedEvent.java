package com.nexora.requirement.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 需求开始实现事件（{@code APPROVED → IN_PROGRESS}）。
 *
 * <p>预期订阅方：M08（把关联任务的状态同步为「进行中」）、M19。
 * <strong>当前无订阅方</strong>。
 *
 * <p>与 {@link RequirementApprovedEvent} 相比载荷刻意很薄：本事件的订阅方
 * 通常已经通过批准事件拿到过编码 / 标题 / 类型，不需要重复携带。
 * 需要时回查详情接口——回查走可见性校验，比在事件里重复搬运更安全。
 *
 * <p>{@code projectId} 是 {@code long}：能走到 {@code IN_PROGRESS} 的需求
 * 必定已批准过，而批准时项目必非空。
 *
 * @param tenantId      租户标识
 * @param requirementId 需求标识
 * @param projectId     所属项目标识
 * @param startedAt     开始实现时间
 * @param operatorId    操作人的账号标识
 */
public record RequirementStartedEvent(
        long tenantId,
        long requirementId,
        long projectId,
        Instant startedAt,
        String operatorId) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 开始时间 / 操作人为空
     */
    public RequirementStartedEvent {
        Objects.requireNonNull(startedAt, "开始时间不能为空");
        Objects.requireNonNull(operatorId, "操作人不能为空");
    }
}

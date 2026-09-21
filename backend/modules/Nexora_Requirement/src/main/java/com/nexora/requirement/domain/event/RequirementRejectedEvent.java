package com.nexora.requirement.domain.event;

import java.time.Instant;
import java.util.Objects;

/**
 * 需求被驳回事件（{@code SUBMITTED / REVIEWING → REJECTED}）。
 *
 * <p>预期订阅方：M19（通知创建者）。<strong>当前无订阅方</strong>。
 *
 * <p><strong>载荷里没有 {@code rejectReason}</strong>——这是刻意的，
 * 也是本模块载荷纪律里最需要解释的一条（{@code 06-event-contract.md} §3.4 禁令 3）：
 *
 * <pre>
 * 驳回理由可能含对个人的评价（01-module-design.md §10）。
 * 若 M19 要发「你的需求被驳回了，理由是……」，它必须回查 M07 的详情接口。
 * 回查会走可见性校验（创建者一定看得到自己的需求），
 * 而事件直接带理由会绕过这道校验。
 * </pre>
 *
 * <p>需要「是否填了理由」这个事实的订阅方，可以假定<strong>一定填了</strong>：
 * 状态机要求驳回理由必填（{@code REQUIREMENT_REJECT_REASON_REQUIRED}），
 * 因此不需要在载荷里再放一个布尔位。
 *
 * <p>{@code rejectedAt} 也是「版本号」：同一条需求可以被驳回多次
 * （{@code REJECTED → SUBMITTED → REJECTED}），订阅方若要去重，
 * 应按 {@code (requirementId, rejectedAt)} 而不是只按 {@code requirementId}。
 *
 * @param tenantId      租户标识
 * @param requirementId 需求标识
 * @param rejectedAt    驳回时间
 * @param operatorId    操作人的账号标识
 */
public record RequirementRejectedEvent(
        long tenantId,
        long requirementId,
        Instant rejectedAt,
        String operatorId) {

    /**
     * 构造事件并校验必要字段。
     *
     * @throws NullPointerException 驳回时间 / 操作人为空
     */
    public RequirementRejectedEvent {
        Objects.requireNonNull(rejectedAt, "驳回时间不能为空");
        Objects.requireNonNull(operatorId, "操作人不能为空");
    }
}

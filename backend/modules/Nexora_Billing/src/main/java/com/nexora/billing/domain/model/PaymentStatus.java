package com.nexora.billing.domain.model;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.EnumSet;
import java.util.Set;

/**
 * 支付状态（{@code 02} §6.1 —— <b>4 态</b>）。
 *
 * <p>⚠️ 三个终态不再变：{@code SUCCEEDED} / {@code FAILED} / {@code CANCELLED}。
 * 「失败后再成功」= **新的一笔支付**（不是改旧的那笔）—— 否则「这笔支付到底成没成」无法回答。
 */
public enum PaymentStatus {

    /** 待确认。 */
    PENDING,

    /** 成功（终态）。 */
    SUCCEEDED,

    /** 失败（终态）。 */
    FAILED,

    /** 已取消（终态）。 */
    CANCELLED;

    /**
     * 允许的目标状态。
     *
     * @return 可转移集合
     */
    public Set<PaymentStatus> allowedTargets() {
        return this == PENDING
                ? EnumSet.of(SUCCEEDED, FAILED, CANCELLED)
                : EnumSet.noneOf(PaymentStatus.class);
    }

    /**
     * 校验转换。
     *
     * @param target 目标状态
     * @throws NexoraException 非法（409）
     */
    public void requireTransitionTo(PaymentStatus target) {
        if (target == null || this == target || !allowedTargets().contains(target)) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_ILLEGAL_TRANSITION,
                    "不允许从 " + this + " 转到 " + target);
        }
    }
}

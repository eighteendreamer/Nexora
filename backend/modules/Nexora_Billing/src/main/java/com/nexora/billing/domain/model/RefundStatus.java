package com.nexora.billing.domain.model;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.EnumSet;
import java.util.Set;

/**
 * 退款状态（{@code 02} §6.2 —— <b>3 态</b>）。
 */
public enum RefundStatus {

    /** 待确认。 */
    PENDING,

    /** 成功（终态）。 */
    SUCCEEDED,

    /** 失败（终态）。 */
    FAILED;

    /**
     * 允许的目标状态。
     *
     * @return 可转移集合
     */
    public Set<RefundStatus> allowedTargets() {
        return this == PENDING
                ? EnumSet.of(SUCCEEDED, FAILED)
                : EnumSet.noneOf(RefundStatus.class);
    }

    /**
     * 校验转换。
     *
     * @param target 目标状态
     * @throws NexoraException 非法（409）
     */
    public void requireTransitionTo(RefundStatus target) {
        if (target == null || this == target || !allowedTargets().contains(target)) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_ILLEGAL_TRANSITION,
                    "不允许从 " + this + " 转到 " + target);
        }
    }
}

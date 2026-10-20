package com.nexora.billing.domain.model;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.EnumSet;
import java.util.Set;

/**
 * 账单状态（{@code 02} §5.1 —— <b>4 态</b>）。
 *
 * <h2>⚠️ {@code PAID} 不可作废</h2>
 * <p>钱已收 —— 要退就走 {@link Refund}，不是改账单。作废一张已付账单会让
 * 「这个周期收了多少」出现两个答案。
 */
public enum InvoiceStatus {

    /** 草稿（已生成，还没开单）。 */
    DRAFT,

    /** 已开单（可以收款）。 */
    OPEN,

    /** 已付（终态）。 */
    PAID,

    /** 已作废（终态）。 */
    VOID;

    /**
     * 允许的目标状态。
     *
     * @return 可转移集合
     */
    public Set<InvoiceStatus> allowedTargets() {
        return switch (this) {
            case DRAFT -> EnumSet.of(OPEN, VOID);
            case OPEN -> EnumSet.of(PAID, VOID);
            case PAID, VOID -> EnumSet.noneOf(InvoiceStatus.class);
        };
    }

    /**
     * 校验转换（⚠️ 自转换拒绝）。
     *
     * @param target 目标状态
     * @throws NexoraException 非法（409）
     */
    public void requireTransitionTo(InvoiceStatus target) {
        if (target == null || this == target || !allowedTargets().contains(target)) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_ILLEGAL_TRANSITION,
                    "不允许从 " + this + " 转到 " + target);
        }
    }

    /**
     * 是否可收款（只有 {@code OPEN}）。
     *
     * @return {@code true} 表示可发起支付
     */
    public boolean isPayable() {
        return this == OPEN;
    }

    /**
     * 是否可改折扣（用券）。
     *
     * @return {@code true} 表示可改（`PAID` / `VOID` 不行 —— 钱已定）
     */
    public boolean isDiscountable() {
        return this == DRAFT || this == OPEN;
    }
}

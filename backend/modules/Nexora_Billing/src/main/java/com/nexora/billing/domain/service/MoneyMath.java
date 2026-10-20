package com.nexora.billing.domain.service;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.billing.domain.model.Money;
import com.nexora.billing.domain.model.PercentBp;
import com.nexora.core.common.exception.NexoraException;

/**
 * 金额运算的<b>唯一实现</b>（{@code 02} §八）。
 *
 * <h2>⚠️⚠️ 折扣一律<b>向下取整</b></h2>
 * <p>向上取整会让「9 折」实收<b>多一分</b>，而用户会算出来（`100 × 90% = 90.00`，
 * 但 `101 × 90% = 90.9` → 向上取整变 91）。向下取整把差额留给商户，是**可解释**的。
 *
 * <h2>⚠️ 三条夹取顺序不能换</h2>
 * <ol>
 *   <li>按百分比算折扣（向下取整）；</li>
 *   <li>夹到券的封顶（{@code maxDiscount}，可空）；</li>
 *   <li>夹到小计（{@code discount ≤ subtotal}）—— ⚠️ 最后一步，否则「封顶」可能反而超过小计。</li>
 * </ol>
 */
public final class MoneyMath {

    /** 万分比分母。 */
    private static final long BP_DENOMINATOR = 10_000L;

    private MoneyMath() {
    }

    /**
     * 按百分比算折扣额。
     *
     * @param subtotal    小计
     * @param percent     百分比
     * @param maxDiscount 封顶（可空 = 不封顶）
     * @return 折扣额（`[0, subtotal]`）
     */
    public static Money percentDiscount(Money subtotal, PercentBp percent, Money maxDiscount) {
        long raw = subtotal.amountMinor() * percent.basisPoints() / BP_DENOMINATOR;
        long capped = maxDiscount == null ? raw : Math.min(raw, requireSame(maxDiscount, subtotal));
        return Money.of(Math.min(capped, subtotal.amountMinor()), subtotal.currency());
    }

    /**
     * 按固定额算折扣（同样夹到小计）。
     *
     * @param subtotal 小计
     * @param fixed    固定折扣额（币种必须一致）
     * @return 折扣额（`[0, subtotal]`）
     */
    public static Money fixedDiscount(Money subtotal, Money fixed) {
        subtotal.requireSameCurrency(fixed);
        return Money.of(
                Math.min(fixed.amountMinor(), subtotal.amountMinor()), subtotal.currency());
    }

    /**
     * 应付 = 小计 - 折扣（⚠️ 结果恒非负）。
     *
     * @param subtotal 小计
     * @param discount 折扣（不得大于小计）
     * @return 应付
     */
    public static Money total(Money subtotal, Money discount) {
        return subtotal.minus(discount);
    }

    /** 取封顶的金额（并校验币种一致）。 */
    private static long requireSame(Money maxDiscount, Money subtotal) {
        subtotal.requireSameCurrency(maxDiscount);
        return maxDiscount.amountMinor();
    }

    /**
     * 校验「已退 + 本次 ≤ 支付额」（⚠️ 累计，不是单次）。
     *
     * @param paidMinor     支付金额
     * @param refundedMinor 已退金额（累计）
     * @param requestedMinor 本次退款额
     * @throws NexoraException 超过已付（400）
     */
    public static void requireRefundWithinPaid(
            long paidMinor, long refundedMinor, long requestedMinor) {
        if (requestedMinor <= 0) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "退款金额必须大于 0");
        }
        long afterRefund = refundedMinor + requestedMinor;
        if (afterRefund > paidMinor) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_REFUND_EXCEEDS_PAID,
                    "退款超额：已退 " + refundedMinor + " + 本次 " + requestedMinor
                            + " > 已付 " + paidMinor);
        }
    }
}

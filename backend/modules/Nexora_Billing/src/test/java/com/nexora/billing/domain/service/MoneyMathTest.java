package com.nexora.billing.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.billing.domain.model.Money;
import com.nexora.billing.domain.model.PercentBp;
import com.nexora.core.common.exception.NexoraException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 金额与折扣（{@code 09} 的 2101–2108 —— <b>本模块最要紧的一组</b>）。
 *
 * <h2>⚠️ 两条断言值得单独说</h2>
 * <ol>
 *   <li><b>取整方向</b>（2102）：向下而不是四舍五入 —— 多收一分会被用户算出来；</li>
 *   <li><b>溢出必须抛</b>（2106）：`Math.addExact` 而不是 `+`，否则静默回绕成负数。</li>
 * </ol>
 */
@DisplayName("MoneyMath：百分比 / 封顶 / 夹取顺序 / 溢出 / 退款累计")
class MoneyMathTest {

    private static Money cny(long minor) {
        return Money.of(minor, "CNY");
    }

    @Test
    @DisplayName("2101 百分比折扣：9900 × 1000bp = 990（10%）")
    void 百分比折扣() {
        assertThat(MoneyMath.percentDiscount(cny(9900), PercentBp.of(1000), null).amountMinor())
                .isEqualTo(990L);
    }

    @Test
    @DisplayName("⚠️ 2102 取整方向：999 × 3333bp（33.33%）= 332（向下，不是 333）")
    void 取整向下() {
        // 999 * 3333 / 10000 = 332.9667 → 向下取整 332
        assertThat(MoneyMath.percentDiscount(cny(999), PercentBp.of(3333), null).amountMinor())
                .as("向上取整会多收一分")
                .isEqualTo(332L);
    }

    @Test
    @DisplayName("2103 封顶生效：算出 990 但封顶 500 → 500")
    void 封顶() {
        assertThat(MoneyMath.percentDiscount(cny(9900), PercentBp.of(1000), cny(500)).amountMinor())
                .isEqualTo(500L);
    }

    @Test
    @DisplayName("⚠️ 2104 封顶比小计还大 → 仍然夹到小计（顺序不能换）")
    void 封顶也不得超过小计() {
        assertThat(MoneyMath.percentDiscount(cny(100), PercentBp.of(10_000), cny(999)).amountMinor())
                .isEqualTo(100L);
    }

    @Test
    @DisplayName("2105 币种不一致 → 400 CURRENCY_MISMATCH")
    void 币种不一致() {
        assertThatThrownBy(() -> MoneyMath.percentDiscount(
                        cny(1000), PercentBp.of(1000), Money.of(100, "USD")))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_CURRENCY_MISMATCH));
    }

    @Test
    @DisplayName("⚠️ 2106 大金额相加溢出 → 抛（不是静默回绕成负数）")
    void 溢出必须抛() {
        Money huge = cny(Long.MAX_VALUE - 1);
        assertThatThrownBy(() -> huge.plus(cny(10)))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_AMOUNT_INVALID));
    }

    @Test
    @DisplayName("2107 total = subtotal - discount（结果恒非负）")
    void 应付计算() {
        assertThat(MoneyMath.total(cny(9900), cny(990)).amountMinor()).isEqualTo(8910L);
        assertThat(MoneyMath.total(cny(100), cny(100)).amountMinor()).isZero();
        assertThatThrownBy(() -> MoneyMath.total(cny(100), cny(101)))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("2108 百分比边界：0% → 0；100% → 全额")
    void 百分比边界() {
        assertThat(MoneyMath.percentDiscount(cny(9900), PercentBp.of(0), null).amountMinor())
                .isZero();
        assertThat(MoneyMath.percentDiscount(cny(9900), PercentBp.of(10_000), null).amountMinor())
                .isEqualTo(9900L);
    }

    @Test
    @DisplayName("⚠️ 2132 退款按<b>累计</b>校验：已退 800 + 再退 300（已付 1000）→ 400")
    void 退款累计() {
        MoneyMath.requireRefundWithinPaid(1000L, 800L, 200L);
        assertThatThrownBy(() -> MoneyMath.requireRefundWithinPaid(1000L, 800L, 300L))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_REFUND_EXCEEDS_PAID));
    }

    @Test
    @DisplayName("退款金额 0 / 负 → 400（不是「无操作」）")
    void 退款金额必须为正() {
        assertThatThrownBy(() -> MoneyMath.requireRefundWithinPaid(1000L, 0L, 0L))
                .isInstanceOf(NexoraException.class)
                .satisfies(error -> assertThat(((NexoraException) error).getErrorCode())
                        .isEqualTo(BillingErrorCode.BILLING_AMOUNT_INVALID));
    }

    @Test
    @DisplayName("固定额折扣同样夹到小计")
    void 固定额折扣() {
        assertThat(MoneyMath.fixedDiscount(cny(500), cny(800)).amountMinor()).isEqualTo(500L);
        assertThat(MoneyMath.fixedDiscount(cny(500), cny(300)).amountMinor()).isEqualTo(300L);
    }
}

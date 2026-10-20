package com.nexora.billing.domain.model;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 金额（{@code 01} D2102 —— <b>最小货币单位的 long</b>，不是 {@code BigDecimal}）。
 *
 * <h2>⚠️⚠️ 为什么不用 {@code BigDecimal} / {@code double}</h2>
 * <ul>
 *   <li>{@code double}：浮点误差（{@code 0.1 + 0.2 ≠ 0.3}）—— 钱上不可接受；</li>
 *   <li>{@code BigDecimal}：scale 在 jsonb 往返会漂移（{@code 1.50} ↔ {@code 1.5}），
 *       而库里是 {@code numeric}、Java 是 {@code BigDecimal}、JSON 是数字 ——
 *       三处 scale 不同步时<b>静默丢精度</b>；</li>
 *   <li><b>整数</b>：无误差、库里 {@code bigint}、JSON 里是数字。业界同款（Stripe / 支付宝）。</li>
 * </ul>
 *
 * <h2>⚠️ 金额恒非负</h2>
 * <p>构造器<b>拒绝负数</b>：退款用 {@link com.nexora.billing.domain.model.Refund#amountMinor()}
 * （正数表示「退多少」），不用「负的支付」—— 这样「金额非负」是一条<b>类型级</b>保证。
 *
 * @param amountMinor 最小货币单位（人民币的「分」）
 * @param currency    三字母币种码（大写，如 {@code CNY}）
 */
public record Money(long amountMinor, String currency) {

    /** 币种正则。 */
    private static final Pattern CURRENCY = Pattern.compile("^[A-Z]{3}$");

    /**
     * 构造（校验形状）。
     *
     * @param amountMinor 最小单位金额
     * @param currency    币种
     */
    public Money {
        if (amountMinor < 0) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "金额不能为负：" + amountMinor);
        }
        if (currency == null || !CURRENCY.matcher(currency).matches()) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID,
                    "币种必须是 3 个大写字母，实际：" + currency);
        }
        currency = currency.toUpperCase(Locale.ROOT);
    }

    /**
     * 构造。
     *
     * @param amountMinor 最小单位金额
     * @param currency    币种
     * @return 金额
     */
    public static Money of(long amountMinor, String currency) {
        return new Money(amountMinor, currency);
    }

    /**
     * 零。
     *
     * @param currency 币种
     * @return 零金额
     */
    public static Money zero(String currency) {
        return new Money(0L, currency);
    }

    /**
     * 加（⚠️ 溢出<b>抛</b>而不是静默回绕）。
     *
     * @param other 另一个金额（币种必须一致）
     * @return 和
     */
    public Money plus(Money other) {
        requireSameCurrency(other);
        try {
            return new Money(Math.addExact(amountMinor, other.amountMinor), currency);
        } catch (ArithmeticException overflow) {
            throw new NexoraException(BillingErrorCode.BILLING_AMOUNT_INVALID, "金额超出可表示范围");
        }
    }

    /**
     * 减（结果为负 → 400，不静默夹到 0）。
     *
     * @param other 另一个金额（币种必须一致）
     * @return 差
     */
    public Money minus(Money other) {
        requireSameCurrency(other);
        long result = amountMinor - other.amountMinor;
        if (result < 0) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID,
                    "金额相减为负（" + amountMinor + " - " + other.amountMinor + "）");
        }
        return new Money(result, currency);
    }

    /**
     * 要求币种一致（⚠️ 跨对象金额运算前的<b>唯一</b>检查点）。
     *
     * @param other 另一个金额
     */
    public void requireSameCurrency(Money other) {
        if (!currency.equals(other.currency)) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_CURRENCY_MISMATCH,
                    "币种不一致：" + currency + " vs " + other.currency);
        }
    }

    /**
     * 是否为零。
     *
     * @return {@code true} 表示零
     */
    public boolean isZero() {
        return amountMinor == 0L;
    }
}

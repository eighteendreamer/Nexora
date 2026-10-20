package com.nexora.billing.domain.model;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.Locale;

/**
 * 支付渠道（{@code 02} §九 —— <b>5 个值，v1 只实现 1 个</b>）。
 *
 * <h2>⚠️ 为什么枚举里有 4 个「未实现」的渠道</h2>
 * <p>它们是**契约的一部分**（{@code payment.provider} 列的 CHECK 也认这 5 个）——
 * 接真渠道时不用改表、不用改枚举，只加一个 {@code PaymentProvider} 实现（{@code 01} D2104）。
 *
 * <p>⚠️ 但 {@code 09} 的架构守卫**断言实现只有一个**（`MANUAL`）：
 * 「枚举里有」≠「已经能用」，多一个实现会红，逼人回来改 {@code 00} §三 与 `ROADMAP`。
 */
public enum ProviderCode {

    /** 线下付款 + 人工确认（v1 唯一实现）。 */
    MANUAL,

    /** Stripe（未实现）。 */
    STRIPE,

    /** 支付宝（未实现）。 */
    ALIPAY,

    /** 微信支付（未实现）。 */
    WECHAT_PAY,

    /** PayPal（未实现）。 */
    PAYPAL;

    /**
     * 解析（大小写不敏感；可空 → {@link #MANUAL}）。
     *
     * @param raw 原始值
     * @return 渠道
     * @throws NexoraException 非法（400）
     */
    public static ProviderCode parseOrManual(String raw) {
        if (raw == null || raw.isBlank()) {
            return MANUAL;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (ProviderCode code : values()) {
            if (code.name().equals(normalized)) {
                return code;
            }
        }
        throw new NexoraException(
                BillingErrorCode.BILLING_PROVIDER_UNAVAILABLE,
                "未知的支付渠道：" + raw + "（可选 MANUAL / STRIPE / ALIPAY / WECHAT_PAY / PAYPAL）");
    }
}

package com.nexora.billing.domain.model;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 百分比（<b>万分比整数</b>：{@code 1000} = 10.00%）。
 *
 * <h2>⚠️ 为什么不是 {@code 0.1} / {@code BigDecimal}</h2>
 * <p>与 {@link Money} 同族理由：小数会漂移。{@code 1000} 表示 10.00%，
 * 计算时 {@code amount * bp / 10000}（<b>向下取整</b>，见 {@code MoneyMath}）。
 *
 * @param basisPoints 万分比（`[0, 10000]`）
 */
public record PercentBp(int basisPoints) {

    /** 100%（万分比满值）。 */
    public static final int FULL = 10_000;

    /**
     * 构造（校验范围）。
     *
     * @param basisPoints 万分比
     */
    public PercentBp {
        if (basisPoints < 0 || basisPoints > FULL) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID,
                    "百分比必须在 0–10000 万分比之间，实际：" + basisPoints);
        }
    }

    /**
     * 构造。
     *
     * @param basisPoints 万分比
     * @return 百分比
     */
    public static PercentBp of(int basisPoints) {
        return new PercentBp(basisPoints);
    }
}

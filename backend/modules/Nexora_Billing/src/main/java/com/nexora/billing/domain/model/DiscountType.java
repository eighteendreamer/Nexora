package com.nexora.billing.domain.model;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.Locale;

/** 折扣类型（{@code 02} §7.2 —— 只有两种）。 */
public enum DiscountType {

    /** 固定金额（最小货币单位）。 */
    FIXED,

    /** 百分比（**万分比**：{@code 1000} = 10.00%）。 */
    PERCENT;

    /**
     * 解析（大小写不敏感）。
     *
     * @param raw 原始值
     * @return 类型
     * @throws NexoraException 非法（400）
     */
    public static DiscountType parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "必须指定折扣类型（FIXED / PERCENT）");
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        for (DiscountType type : values()) {
            if (type.name().equals(normalized)) {
                return type;
            }
        }
        throw new NexoraException(
                BillingErrorCode.BILLING_AMOUNT_INVALID,
                "折扣类型只能是 FIXED 或 PERCENT，实际：" + raw);
    }
}

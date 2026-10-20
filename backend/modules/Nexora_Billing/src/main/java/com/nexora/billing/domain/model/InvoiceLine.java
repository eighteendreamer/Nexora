package com.nexora.billing.domain.model;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 账单明细行（{@code 02} §五 —— 账单的<b>组成部分</b>，不单独建表）。
 *
 * <p>⚠️ {@code amountMinor = quantity * unitPriceMinor} <b>由构造器算</b>，不接受外部传入 ——
 * 否则「数量 × 单价 ≠ 金额」会变成一条**可以存进去的坏数据**。
 *
 * @param description    描述（如「专业版（月付）」）
 * @param quantity       数量（`> 0`）
 * @param unitPriceMinor 单价（最小货币单位，`>= 0`）
 * @param amountMinor    金额（**算出来的**）
 */
public record InvoiceLine(String description, int quantity, long unitPriceMinor, long amountMinor) {

    /**
     * 构造（校验并<b>计算</b>金额）。
     *
     * @param description    描述
     * @param quantity       数量
     * @param unitPriceMinor 单价
     */
    public InvoiceLine {
        if (description == null || description.isBlank()) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "明细行必须有一句描述");
        }
        description = description.trim();
        if (quantity <= 0) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "明细行数量必须大于 0：" + quantity);
        }
        if (unitPriceMinor < 0) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "明细行单价不能为负：" + unitPriceMinor);
        }
        long computed;
        try {
            computed = Math.multiplyExact((long) quantity, unitPriceMinor);
        } catch (ArithmeticException overflow) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "明细行金额超出可表示范围");
        }
        if (amountMinor != 0L && amountMinor != computed) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID,
                    "明细行金额与「数量 × 单价」不符：" + amountMinor + " vs " + computed);
        }
        amountMinor = computed;
    }

    /**
     * 构造（金额自动算）。
     *
     * @param description    描述
     * @param quantity       数量
     * @param unitPriceMinor 单价
     * @return 明细行
     */
    public static InvoiceLine of(String description, int quantity, long unitPriceMinor) {
        return new InvoiceLine(description, quantity, unitPriceMinor, 0L);
    }
}

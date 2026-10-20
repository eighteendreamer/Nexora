package com.nexora.billing.domain.model;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.billing.domain.service.MoneyMath;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;
import java.util.List;

/**
 * 账单聚合（{@code 02} §五）。
 *
 * <h2>⚠️⚠️ 金额三件套由<b>本类</b>维护，不由调用方拼</h2>
 * <p>{@code total = subtotal - discount} 且三者非负 —— 折扣<b>只能</b>经
 * {@link #applyDiscount} 改（它内部走 {@link MoneyMath#total}，会拒绝折扣 > 小计）。
 * 库层还有一条 CHECK 兜底（{@code ck_billing_invoice_amounts}）。
 *
 * <h2>⚠️ {@code PAID} 不可作废</h2>
 * <p>钱已收 —— 要退走 {@link Refund}（{@code InvoiceStatus#allowedTargets} 里没有出口）。
 */
public final class Invoice {

    private final Long id;
    private final long tenantId;
    private final long subscriptionId;
    private final Instant periodStart;
    private final Instant periodEnd;
    private final Money subtotal;
    private final Money discount;
    private final Money total;
    private final List<InvoiceLine> lines;
    private final Long couponId;
    private final InvoiceStatus status;
    private final Instant dueAt;
    private final Instant paidAt;
    private final Instant voidedAt;
    private final long version;
    private final Instant createdAt;
    private final Instant updatedAt;

    private Invoice(
            Long id,
            long tenantId,
            long subscriptionId,
            Instant periodStart,
            Instant periodEnd,
            Money subtotal,
            Money discount,
            Money total,
            List<InvoiceLine> lines,
            Long couponId,
            InvoiceStatus status,
            Instant dueAt,
            Instant paidAt,
            Instant voidedAt,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.subscriptionId = subscriptionId;
        this.periodStart = periodStart;
        this.periodEnd = periodEnd;
        this.subtotal = subtotal;
        this.discount = discount;
        this.total = total;
        this.lines = lines;
        this.couponId = couponId;
        this.status = status;
        this.dueAt = dueAt;
        this.paidAt = paidAt;
        this.voidedAt = voidedAt;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * 生成一张草稿账单（{@code 01} D2108 —— 由人点，不自动）。
     *
     * @param tenantId       租户
     * @param subscriptionId 订阅
     * @param periodStart    账期开始
     * @param periodEnd      账期结束
     * @param lines          明细（至少 1 行）
     * @param dueAt          到期日（可空）
     * @param now            时间
     * @return 聚合（`DRAFT`、折扣为 0）
     * @throws NexoraException 明细为空 / 币种不一致（400）
     */
    public static Invoice draft(
            long tenantId,
            long subscriptionId,
            Instant periodStart,
            Instant periodEnd,
            List<InvoiceLine> lines,
            Instant dueAt,
            Instant now) {
        if (lines == null || lines.isEmpty()) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "账单至少要有一行明细");
        }
        if (!periodEnd.isAfter(periodStart)) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "账期结束必须晚于开始");
        }
        return new Invoice(
                null, tenantId, subscriptionId, periodStart, periodEnd,
                Money.zero("CNY"), Money.zero("CNY"), Money.zero("CNY"),
                List.copyOf(lines), null, InvoiceStatus.DRAFT, dueAt, null, null, 0L, now, now);
    }

    /**
     * 从持久化恢复。
     *
     * @param id             标识
     * @param tenantId       租户
     * @param subscriptionId 订阅
     * @param periodStart    账期开始
     * @param periodEnd      账期结束
     * @param currency       币种
     * @param subtotalMinor  小计
     * @param discountMinor  折扣
     * @param totalMinor     应付
     * @param lines          明细
     * @param couponId       券（可空）
     * @param status         状态
     * @param dueAt          到期日（可空）
     * @param paidAt         付款时刻（可空）
     * @param voidedAt       作废时刻（可空）
     * @param version        版本
     * @param createdAt      创建
     * @param updatedAt      更新
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static Invoice restore(
            Long id,
            long tenantId,
            long subscriptionId,
            Instant periodStart,
            Instant periodEnd,
            String currency,
            long subtotalMinor,
            long discountMinor,
            long totalMinor,
            List<InvoiceLine> lines,
            Long couponId,
            InvoiceStatus status,
            Instant dueAt,
            Instant paidAt,
            Instant voidedAt,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        return new Invoice(
                id, tenantId, subscriptionId, periodStart, periodEnd,
                Money.of(subtotalMinor, currency),
                Money.of(discountMinor, currency),
                Money.of(totalMinor, currency),
                lines == null ? List.of() : List.copyOf(lines),
                couponId, status, dueAt, paidAt, voidedAt, version, createdAt, updatedAt);
    }

    /**
     * 按明细重算小计（⚠️ 币种由调用方给 —— 明细里只有数字，没有币种）。
     *
     * @param currency 币种（与套餐一致）
     * @param now      时间
     * @return 新实例（`subtotal` 已重算，`discount` 归零）
     */
    public Invoice priceWith(String currency, Instant now) {
        long subtotalMinor = 0L;
        for (InvoiceLine line : lines) {
            subtotalMinor = Math.addExact(subtotalMinor, line.amountMinor());
        }
        Money newSubtotal = Money.of(subtotalMinor, currency);
        return new Invoice(
                id, tenantId, subscriptionId, periodStart, periodEnd,
                newSubtotal, Money.zero(currency), newSubtotal, lines, null, status, dueAt,
                paidAt, voidedAt, version, createdAt, now);
    }

    /**
     * 用券（改折扣与应付）。
     *
     * @param newDiscount 折扣额（{@link MoneyMath} 算好并夹过）
     * @param newCouponId 券
     * @param now         时间
     * @return 新实例
     * @throws NexoraException 状态不可改折扣（409）/ 折扣超过小计（400）
     */
    public Invoice applyDiscount(Money newDiscount, long newCouponId, Instant now) {
        if (!status.isDiscountable()) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_ILLEGAL_TRANSITION,
                    "账单状态 " + status + " 不能改折扣（钱已定）");
        }
        Money newTotal = MoneyMath.total(subtotal, newDiscount);
        return new Invoice(
                id, tenantId, subscriptionId, periodStart, periodEnd,
                subtotal, newDiscount, newTotal, lines, newCouponId, status, dueAt, paidAt,
                voidedAt, version, createdAt, now);
    }

    /**
     * 开单（`DRAFT → OPEN`）。
     *
     * @param now 时间
     * @return 新实例
     * @throws NexoraException 非法转换（409）
     */
    public Invoice open(Instant now) {
        status.requireTransitionTo(InvoiceStatus.OPEN);
        return copyWith(InvoiceStatus.OPEN, paidAt, voidedAt, now);
    }

    /**
     * 标记已付（`OPEN → PAID`）。
     *
     * @param now 时间
     * @return 新实例
     * @throws NexoraException 非法转换（409）
     */
    public Invoice markPaid(Instant now) {
        status.requireTransitionTo(InvoiceStatus.PAID);
        return copyWith(InvoiceStatus.PAID, now, voidedAt, now);
    }

    /**
     * 作废（`DRAFT/OPEN → VOID`；⚠️ `PAID` 不行）。
     *
     * @param now 时间
     * @return 新实例
     * @throws NexoraException 非法转换（409）
     */
    public Invoice voidInvoice(Instant now) {
        status.requireTransitionTo(InvoiceStatus.VOID);
        return copyWith(InvoiceStatus.VOID, paidAt, now, now);
    }

    /**
     * 要求可收款（发起支付的前置）。
     *
     * @throws NexoraException 不在 `OPEN`（409）
     */
    public void requirePayable() {
        if (!status.isPayable()) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_INVOICE_NOT_OPEN,
                    "账单状态 " + status + " 不可收款（需要先开单）");
        }
    }

    private Invoice copyWith(
            InvoiceStatus nextStatus, Instant nextPaidAt, Instant nextVoidedAt, Instant now) {
        return new Invoice(
                id, tenantId, subscriptionId, periodStart, periodEnd, subtotal, discount, total,
                lines, couponId, nextStatus, dueAt, nextPaidAt, nextVoidedAt, version, createdAt,
                now);
    }

    /** @return 标识 */
    public Long id() {
        return id;
    }

    /** @return 租户 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 订阅 */
    public long subscriptionId() {
        return subscriptionId;
    }

    /** @return 账期开始 */
    public Instant periodStart() {
        return periodStart;
    }

    /** @return 账期结束 */
    public Instant periodEnd() {
        return periodEnd;
    }

    /** @return 小计 */
    public Money subtotal() {
        return subtotal;
    }

    /** @return 折扣 */
    public Money discount() {
        return discount;
    }

    /** @return 应付 */
    public Money total() {
        return total;
    }

    /** @return 明细 */
    public List<InvoiceLine> lines() {
        return lines;
    }

    /** @return 券（可空） */
    public Long couponId() {
        return couponId;
    }

    /** @return 状态 */
    public InvoiceStatus status() {
        return status;
    }

    /** @return 到期日（可空） */
    public Instant dueAt() {
        return dueAt;
    }

    /** @return 付款时刻（可空） */
    public Instant paidAt() {
        return paidAt;
    }

    /** @return 作废时刻（可空） */
    public Instant voidedAt() {
        return voidedAt;
    }

    /** @return 版本 */
    public long version() {
        return version;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 更新时间 */
    public Instant updatedAt() {
        return updatedAt;
    }
}

package com.nexora.billing.domain.model;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;

/**
 * 支付聚合（{@code 02} §6.1 —— 一次渠道交互）。
 *
 * <h2>⚠️ 只能对 {@code OPEN} 账单发起</h2>
 * <p>{@link Invoice#requirePayable()} 是唯一判据（不在本类重写）。
 *
 * <h2>⚠️ 金额由账单决定，不由调用方传</h2>
 * <p>{@link #create} 直接取 {@code invoice.total()} —— 「支付金额 ≠ 应付」是一条
 * **不该能构造出来**的坏数据（`MEMORY.md` 1.9：错向静默失效侧）。
 */
public final class Payment {

    private final Long id;
    private final long tenantId;
    private final long invoiceId;
    private final ProviderCode provider;
    private final String externalId;
    private final Money amount;
    private final PaymentStatus status;
    private final Instant confirmedAt;
    private final String failedReason;
    private final long version;
    private final Instant createdAt;
    private final Instant updatedAt;

    private Payment(
            Long id,
            long tenantId,
            long invoiceId,
            ProviderCode provider,
            String externalId,
            Money amount,
            PaymentStatus status,
            Instant confirmedAt,
            String failedReason,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.invoiceId = invoiceId;
        this.provider = provider;
        this.externalId = externalId;
        this.amount = amount;
        this.status = status;
        this.confirmedAt = confirmedAt;
        this.failedReason = failedReason;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * 发起支付。
     *
     * @param invoice    账单（必须是 `OPEN`）
     * @param provider   渠道
     * @param externalId 渠道外部 id（`MANUAL` 由本平台生成）
     * @param now        时间
     * @return 聚合（`PENDING`）
     * @throws NexoraException 账单不可收款（409）
     */
    public static Payment create(
            Invoice invoice, ProviderCode provider, String externalId, Instant now) {
        invoice.requirePayable();
        // ⚠️ 支付必须针对**已落库**的账单（外部 id 唯一索引要挂到 invoice_id 上）。
        //    这是**程序错误**（不是用户错误）→ IllegalStateException，让它在开发期就炸，
        //    而不是在库里留一条 invoice_id = null 的支付记录。
        if (invoice.id() == null) {
            throw new IllegalStateException("发起支付前账单必须先落库（invoice.id 为空）");
        }
        if (externalId == null || externalId.isBlank()) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "外部流水号不能为空");
        }
        return new Payment(
                null, invoice.tenantId(), invoice.id(), provider, externalId.trim(),
                invoice.total(), PaymentStatus.PENDING, null, null, 0L, now, now);
    }

    /**
     * 从持久化恢复。
     *
     * @param id           标识
     * @param tenantId     租户
     * @param invoiceId    账单
     * @param provider     渠道
     * @param externalId   外部 id
     * @param currency     币种
     * @param amountMinor  金额
     * @param status       状态
     * @param confirmedAt  确认时刻（可空）
     * @param failedReason 失败原因（可空）
     * @param version      版本
     * @param createdAt    创建
     * @param updatedAt    更新
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static Payment restore(
            Long id,
            long tenantId,
            long invoiceId,
            ProviderCode provider,
            String externalId,
            String currency,
            long amountMinor,
            PaymentStatus status,
            Instant confirmedAt,
            String failedReason,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        return new Payment(
                id, tenantId, invoiceId, provider, externalId, Money.of(amountMinor, currency),
                status, confirmedAt, failedReason, version, createdAt, updatedAt);
    }

    /**
     * 确认到账（⚠️ `MANUAL` 渠道下这是**纯声明**）。
     *
     * @param now 时间
     * @return 新实例
     * @throws NexoraException 非法转换（409）
     */
    public Payment confirm(Instant now) {
        status.requireTransitionTo(PaymentStatus.SUCCEEDED);
        return copy(PaymentStatus.SUCCEEDED, now, null, now);
    }

    /**
     * 标记失败。
     *
     * @param reason 原因（必填）
     * @param now    时间
     * @return 新实例
     * @throws NexoraException 非法转换（409）
     */
    public Payment fail(String reason, Instant now) {
        status.requireTransitionTo(PaymentStatus.FAILED);
        if (reason == null || reason.isBlank()) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "标记失败必须写原因");
        }
        return copy(PaymentStatus.FAILED, null, reason.trim(), now);
    }

    /**
     * 取消。
     *
     * @param now 时间
     * @return 新实例
     * @throws NexoraException 非法转换（409）
     */
    public Payment cancel(Instant now) {
        status.requireTransitionTo(PaymentStatus.CANCELLED);
        return copy(PaymentStatus.CANCELLED, null, null, now);
    }

    /**
     * 要求已成功（发起退款的前置）。
     *
     * @throws NexoraException 未成功（400）
     */
    public void requireSucceeded() {
        if (status != PaymentStatus.SUCCEEDED) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_REFUND_EXCEEDS_PAID,
                    "只有已成功的支付可以退款（当前：" + status + "）");
        }
    }

    private Payment copy(
            PaymentStatus nextStatus, Instant nextConfirmedAt, String nextReason, Instant now) {
        return new Payment(
                id, tenantId, invoiceId, provider, externalId, amount, nextStatus,
                nextConfirmedAt, nextReason, version, createdAt, now);
    }

    /** @return 标识 */
    public Long id() {
        return id;
    }

    /** @return 租户 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 账单 */
    public long invoiceId() {
        return invoiceId;
    }

    /** @return 渠道 */
    public ProviderCode provider() {
        return provider;
    }

    /** @return 外部 id */
    public String externalId() {
        return externalId;
    }

    /** @return 金额 */
    public Money amount() {
        return amount;
    }

    /** @return 状态 */
    public PaymentStatus status() {
        return status;
    }

    /** @return 确认时刻（可空） */
    public Instant confirmedAt() {
        return confirmedAt;
    }

    /** @return 失败原因（可空） */
    public String failedReason() {
        return failedReason;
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

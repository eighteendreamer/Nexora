package com.nexora.billing.domain.model;

import com.nexora.billing.domain.BillingErrorCode;
import com.nexora.billing.domain.service.MoneyMath;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;

/**
 * 退款聚合（{@code 02} §6.2）。
 *
 * <h2>⚠️⚠️ 校验的是<b>累计</b>，不是单次</h2>
 * <p>{@link #create} 的第三个参数是「这笔支付<b>已退</b>了多少」——
 * 单次不超不代表累计不超（`MEMORY.md` 3.6：单条合法 ≠ 集合合法）。
 * 累计的读侧由仓储提供（{@code sumSucceededByPayment}）。
 */
public final class Refund {

    /** 原因上限（与库层 `varchar(200)` 同宽）。 */
    public static final int MAX_REASON_LENGTH = 200;

    private final Long id;
    private final long tenantId;
    private final long paymentId;
    private final Money amount;
    private final RefundStatus status;
    private final String reason;
    private final Instant confirmedAt;
    private final String failedReason;
    private final long version;
    private final Instant createdAt;
    private final Instant updatedAt;

    private Refund(
            Long id,
            long tenantId,
            long paymentId,
            Money amount,
            RefundStatus status,
            String reason,
            Instant confirmedAt,
            String failedReason,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.paymentId = paymentId;
        this.amount = amount;
        this.status = status;
        this.reason = reason;
        this.confirmedAt = confirmedAt;
        this.failedReason = failedReason;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * 发起退款。
     *
     * @param payment            支付（必须 `SUCCEEDED`）
     * @param amountMinor        本次退款额
     * @param alreadyRefunded    这笔支付**已退**的累计金额
     * @param reason             理由（必填）
     * @param now                时间
     * @return 聚合（`PENDING`）
     * @throws NexoraException 未成功（400）/ 累计超额（400）/ 理由为空（400）
     */
    public static Refund create(
            Payment payment,
            long amountMinor,
            long alreadyRefunded,
            String reason,
            Instant now) {
        payment.requireSucceeded();
        // ⚠️ 同 Payment.create：退款要挂到 payment_id 上 → 支付必须已落库。
        //    这是**程序错误**（不是用户错误）→ IllegalStateException。
        if (payment.id() == null) {
            throw new IllegalStateException("发起退款前支付必须先落库（payment.id 为空）");
        }
        MoneyMath.requireRefundWithinPaid(
                payment.amount().amountMinor(), alreadyRefunded, amountMinor);
        String trimmed = normalizeReason(reason);
        return new Refund(
                null, payment.tenantId(), payment.id(),
                Money.of(amountMinor, payment.amount().currency()),
                RefundStatus.PENDING, trimmed, null, null, 0L, now, now);
    }

    /**
     * 从持久化恢复。
     *
     * @param id           标识
     * @param tenantId     租户
     * @param paymentId    支付
     * @param currency     币种
     * @param amountMinor  金额
     * @param status       状态
     * @param reason       理由
     * @param confirmedAt  确认时刻（可空）
     * @param failedReason 失败原因（可空）
     * @param version      版本
     * @param createdAt    创建
     * @param updatedAt    更新
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static Refund restore(
            Long id,
            long tenantId,
            long paymentId,
            String currency,
            long amountMinor,
            RefundStatus status,
            String reason,
            Instant confirmedAt,
            String failedReason,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        return new Refund(
                id, tenantId, paymentId, Money.of(amountMinor, currency), status, reason,
                confirmedAt, failedReason, version, createdAt, updatedAt);
    }

    /**
     * 确认退款成功。
     *
     * @param now 时间
     * @return 新实例
     * @throws NexoraException 非法转换（409）
     */
    public Refund confirm(Instant now) {
        status.requireTransitionTo(RefundStatus.SUCCEEDED);
        return copy(RefundStatus.SUCCEEDED, now, null, now);
    }

    /**
     * 标记退款失败。
     *
     * @param reason 原因（必填）
     * @param now    时间
     * @return 新实例
     * @throws NexoraException 非法转换（409）
     */
    public Refund fail(String reason, Instant now) {
        status.requireTransitionTo(RefundStatus.FAILED);
        if (reason == null || reason.isBlank()) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID, "标记退款失败必须写原因");
        }
        return copy(RefundStatus.FAILED, null, reason.trim(), now);
    }

    private static String normalizeReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new NexoraException(BillingErrorCode.BILLING_AMOUNT_INVALID, "退款必须写理由");
        }
        String trimmed = reason.trim();
        if (trimmed.length() > MAX_REASON_LENGTH) {
            throw new NexoraException(
                    BillingErrorCode.BILLING_AMOUNT_INVALID,
                    "退款理由不能超过 " + MAX_REASON_LENGTH + " 个字符");
        }
        return trimmed;
    }

    private Refund copy(
            RefundStatus nextStatus, Instant nextConfirmedAt, String nextReason, Instant now) {
        return new Refund(
                id, tenantId, paymentId, amount, nextStatus, reason, nextConfirmedAt, nextReason,
                version, createdAt, now);
    }

    /** @return 标识 */
    public Long id() {
        return id;
    }

    /** @return 租户 */
    public long tenantId() {
        return tenantId;
    }

    /** @return 支付 */
    public long paymentId() {
        return paymentId;
    }

    /** @return 金额 */
    public Money amount() {
        return amount;
    }

    /** @return 状态 */
    public RefundStatus status() {
        return status;
    }

    /** @return 理由 */
    public String reason() {
        return reason;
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

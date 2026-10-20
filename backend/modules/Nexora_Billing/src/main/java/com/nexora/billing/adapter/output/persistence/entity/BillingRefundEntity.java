package com.nexora.billing.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 退款。
 */
@Table(value = "billing_refund", schema = "platform")
public class BillingRefundEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 支付 */
    private Long paymentId;

    /** 金额 */
    private Long amountMinor;

    /** 币种 */
    private String currency;

    /** 状态 */
    private String status;

    /** 理由 */
    private String reason;

    /** 确认时刻（可空） */
    private Instant confirmedAt;

    /** 失败原因（可空） */
    private String failedReason;

    /** 版本 */
    private Long version;

    /** 创建 */
    private Instant createdAt;

    /** 更新 */
    private Instant updatedAt;

    /** @return 标识 */
    public Long getId() {
        return id;
    }

    /** @param id 标识 */
    public void setId(Long id) {
        this.id = id;
    }

    /** @return 租户 */
    public Long getTenantId() {
        return tenantId;
    }

    /** @param tenantId 租户 */
    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    /** @return 支付 */
    public Long getPaymentId() {
        return paymentId;
    }

    /** @param paymentId 支付 */
    public void setPaymentId(Long paymentId) {
        this.paymentId = paymentId;
    }

    /** @return 金额 */
    public Long getAmountMinor() {
        return amountMinor;
    }

    /** @param amountMinor 金额 */
    public void setAmountMinor(Long amountMinor) {
        this.amountMinor = amountMinor;
    }

    /** @return 币种 */
    public String getCurrency() {
        return currency;
    }

    /** @param currency 币种 */
    public void setCurrency(String currency) {
        this.currency = currency;
    }

    /** @return 状态 */
    public String getStatus() {
        return status;
    }

    /** @param status 状态 */
    public void setStatus(String status) {
        this.status = status;
    }

    /** @return 理由 */
    public String getReason() {
        return reason;
    }

    /** @param reason 理由 */
    public void setReason(String reason) {
        this.reason = reason;
    }

    /** @return 确认时刻（可空） */
    public Instant getConfirmedAt() {
        return confirmedAt;
    }

    /** @param confirmedAt 确认时刻（可空） */
    public void setConfirmedAt(Instant confirmedAt) {
        this.confirmedAt = confirmedAt;
    }

    /** @return 失败原因（可空） */
    public String getFailedReason() {
        return failedReason;
    }

    /** @param failedReason 失败原因（可空） */
    public void setFailedReason(String failedReason) {
        this.failedReason = failedReason;
    }

    /** @return 版本 */
    public Long getVersion() {
        return version;
    }

    /** @param version 版本 */
    public void setVersion(Long version) {
        this.version = version;
    }

    /** @return 创建 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 创建 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    /** @return 更新 */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** @param updatedAt 更新 */
    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}

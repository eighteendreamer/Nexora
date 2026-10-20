package com.nexora.billing.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 券核销记录（append-only）。
 */
@Table(value = "billing_coupon_redemption", schema = "platform")
public class BillingCouponRedemptionEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 券 */
    private Long couponId;

    /** 账单 */
    private Long invoiceId;

    /** 折扣额 */
    private Long amountMinor;

    /** 创建 */
    private Instant createdAt;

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

    /** @return 券 */
    public Long getCouponId() {
        return couponId;
    }

    /** @param couponId 券 */
    public void setCouponId(Long couponId) {
        this.couponId = couponId;
    }

    /** @return 账单 */
    public Long getInvoiceId() {
        return invoiceId;
    }

    /** @param invoiceId 账单 */
    public void setInvoiceId(Long invoiceId) {
        this.invoiceId = invoiceId;
    }

    /** @return 折扣额 */
    public Long getAmountMinor() {
        return amountMinor;
    }

    /** @param amountMinor 折扣额 */
    public void setAmountMinor(Long amountMinor) {
        this.amountMinor = amountMinor;
    }

    /** @return 创建 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 创建 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}

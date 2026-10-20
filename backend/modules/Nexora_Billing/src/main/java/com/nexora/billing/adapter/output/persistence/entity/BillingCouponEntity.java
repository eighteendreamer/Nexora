package com.nexora.billing.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 优惠券。
 */
@Table(value = "billing_coupon", schema = "platform")
public class BillingCouponEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户（固定 0） */
    private Long tenantId;

    /** 编码 */
    private String code;

    /** 类型 */
    private String discountType;

    /** 折扣值 */
    private Long discountValue;

    /** 百分比封顶（可空） */
    private Long maxDiscountMinor;

    /** 生效 */
    private Instant validFrom;

    /** 失效 */
    private Instant validTo;

    /** 总量（可空） */
    private Integer maxRedemptions;

    /** 已兑 */
    private Integer redeemedCount;

    /** 启用态 */
    private Boolean enabled;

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

    /** @return 租户（固定 0） */
    public Long getTenantId() {
        return tenantId;
    }

    /** @param tenantId 租户（固定 0） */
    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    /** @return 编码 */
    public String getCode() {
        return code;
    }

    /** @param code 编码 */
    public void setCode(String code) {
        this.code = code;
    }

    /** @return 类型 */
    public String getDiscountType() {
        return discountType;
    }

    /** @param discountType 类型 */
    public void setDiscountType(String discountType) {
        this.discountType = discountType;
    }

    /** @return 折扣值 */
    public Long getDiscountValue() {
        return discountValue;
    }

    /** @param discountValue 折扣值 */
    public void setDiscountValue(Long discountValue) {
        this.discountValue = discountValue;
    }

    /** @return 百分比封顶（可空） */
    public Long getMaxDiscountMinor() {
        return maxDiscountMinor;
    }

    /** @param maxDiscountMinor 百分比封顶（可空） */
    public void setMaxDiscountMinor(Long maxDiscountMinor) {
        this.maxDiscountMinor = maxDiscountMinor;
    }

    /** @return 生效 */
    public Instant getValidFrom() {
        return validFrom;
    }

    /** @param validFrom 生效 */
    public void setValidFrom(Instant validFrom) {
        this.validFrom = validFrom;
    }

    /** @return 失效 */
    public Instant getValidTo() {
        return validTo;
    }

    /** @param validTo 失效 */
    public void setValidTo(Instant validTo) {
        this.validTo = validTo;
    }

    /** @return 总量（可空） */
    public Integer getMaxRedemptions() {
        return maxRedemptions;
    }

    /** @param maxRedemptions 总量（可空） */
    public void setMaxRedemptions(Integer maxRedemptions) {
        this.maxRedemptions = maxRedemptions;
    }

    /** @return 已兑 */
    public Integer getRedeemedCount() {
        return redeemedCount;
    }

    /** @param redeemedCount 已兑 */
    public void setRedeemedCount(Integer redeemedCount) {
        this.redeemedCount = redeemedCount;
    }

    /** @return 启用态 */
    public Boolean getEnabled() {
        return enabled;
    }

    /** @param enabled 启用态 */
    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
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

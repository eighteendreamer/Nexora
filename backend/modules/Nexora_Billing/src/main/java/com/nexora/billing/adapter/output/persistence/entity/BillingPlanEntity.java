package com.nexora.billing.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 套餐（⚠️ 价格建后不可改）。
 */
@Table(value = "billing_plan", schema = "platform")
public class BillingPlanEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户（固定 0） */
    private Long tenantId;

    /** 商品 */
    private Long productId;

    /** 编码 */
    private String code;

    /** 名字 */
    private String name;

    /** 描述（可空） */
    private String description;

    /** 价格（最小单位） */
    private Long priceMinor;

    /** 币种 */
    private String currency;

    /** 周期 */
    private String billingPeriod;

    /** 试用天数 */
    private Integer trialDays;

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

    /** @return 商品 */
    public Long getProductId() {
        return productId;
    }

    /** @param productId 商品 */
    public void setProductId(Long productId) {
        this.productId = productId;
    }

    /** @return 编码 */
    public String getCode() {
        return code;
    }

    /** @param code 编码 */
    public void setCode(String code) {
        this.code = code;
    }

    /** @return 名字 */
    public String getName() {
        return name;
    }

    /** @param name 名字 */
    public void setName(String name) {
        this.name = name;
    }

    /** @return 描述（可空） */
    public String getDescription() {
        return description;
    }

    /** @param description 描述（可空） */
    public void setDescription(String description) {
        this.description = description;
    }

    /** @return 价格（最小单位） */
    public Long getPriceMinor() {
        return priceMinor;
    }

    /** @param priceMinor 价格（最小单位） */
    public void setPriceMinor(Long priceMinor) {
        this.priceMinor = priceMinor;
    }

    /** @return 币种 */
    public String getCurrency() {
        return currency;
    }

    /** @param currency 币种 */
    public void setCurrency(String currency) {
        this.currency = currency;
    }

    /** @return 周期 */
    public String getBillingPeriod() {
        return billingPeriod;
    }

    /** @param billingPeriod 周期 */
    public void setBillingPeriod(String billingPeriod) {
        this.billingPeriod = billingPeriod;
    }

    /** @return 试用天数 */
    public Integer getTrialDays() {
        return trialDays;
    }

    /** @param trialDays 试用天数 */
    public void setTrialDays(Integer trialDays) {
        this.trialDays = trialDays;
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

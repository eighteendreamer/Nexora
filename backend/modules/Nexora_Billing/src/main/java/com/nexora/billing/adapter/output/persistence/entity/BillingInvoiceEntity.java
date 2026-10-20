package com.nexora.billing.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.core.common.persistence.JsonbStringTypeHandler;
import java.time.Instant;

/**
 * 账单（明细进 jsonb）。
 */
@Table(value = "billing_invoice", schema = "platform")
public class BillingInvoiceEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 订阅 */
    private Long subscriptionId;

    /** 账期开始 */
    private Instant periodStart;

    /** 账期结束 */
    private Instant periodEnd;

    /** 币种 */
    private String currency;

    /** 小计 */
    private Long subtotalMinor;

    /** 折扣 */
    private Long discountMinor;

    /** 应付 */
    private Long totalMinor;

    /** 明细（jsonb） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String lines;

    /** 券（可空） */
    private Long couponId;

    /** 状态 */
    private String status;

    /** 到期日（可空） */
    private Instant dueAt;

    /** 付款时刻（可空） */
    private Instant paidAt;

    /** 作废时刻（可空） */
    private Instant voidedAt;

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

    /** @return 订阅 */
    public Long getSubscriptionId() {
        return subscriptionId;
    }

    /** @param subscriptionId 订阅 */
    public void setSubscriptionId(Long subscriptionId) {
        this.subscriptionId = subscriptionId;
    }

    /** @return 账期开始 */
    public Instant getPeriodStart() {
        return periodStart;
    }

    /** @param periodStart 账期开始 */
    public void setPeriodStart(Instant periodStart) {
        this.periodStart = periodStart;
    }

    /** @return 账期结束 */
    public Instant getPeriodEnd() {
        return periodEnd;
    }

    /** @param periodEnd 账期结束 */
    public void setPeriodEnd(Instant periodEnd) {
        this.periodEnd = periodEnd;
    }

    /** @return 币种 */
    public String getCurrency() {
        return currency;
    }

    /** @param currency 币种 */
    public void setCurrency(String currency) {
        this.currency = currency;
    }

    /** @return 小计 */
    public Long getSubtotalMinor() {
        return subtotalMinor;
    }

    /** @param subtotalMinor 小计 */
    public void setSubtotalMinor(Long subtotalMinor) {
        this.subtotalMinor = subtotalMinor;
    }

    /** @return 折扣 */
    public Long getDiscountMinor() {
        return discountMinor;
    }

    /** @param discountMinor 折扣 */
    public void setDiscountMinor(Long discountMinor) {
        this.discountMinor = discountMinor;
    }

    /** @return 应付 */
    public Long getTotalMinor() {
        return totalMinor;
    }

    /** @param totalMinor 应付 */
    public void setTotalMinor(Long totalMinor) {
        this.totalMinor = totalMinor;
    }

    /** @return 明细（jsonb） */
    public String getLines() {
        return lines;
    }

    /** @param lines 明细（jsonb） */
    public void setLines(String lines) {
        this.lines = lines;
    }

    /** @return 券（可空） */
    public Long getCouponId() {
        return couponId;
    }

    /** @param couponId 券（可空） */
    public void setCouponId(Long couponId) {
        this.couponId = couponId;
    }

    /** @return 状态 */
    public String getStatus() {
        return status;
    }

    /** @param status 状态 */
    public void setStatus(String status) {
        this.status = status;
    }

    /** @return 到期日（可空） */
    public Instant getDueAt() {
        return dueAt;
    }

    /** @param dueAt 到期日（可空） */
    public void setDueAt(Instant dueAt) {
        this.dueAt = dueAt;
    }

    /** @return 付款时刻（可空） */
    public Instant getPaidAt() {
        return paidAt;
    }

    /** @param paidAt 付款时刻（可空） */
    public void setPaidAt(Instant paidAt) {
        this.paidAt = paidAt;
    }

    /** @return 作废时刻（可空） */
    public Instant getVoidedAt() {
        return voidedAt;
    }

    /** @param voidedAt 作废时刻（可空） */
    public void setVoidedAt(Instant voidedAt) {
        this.voidedAt = voidedAt;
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

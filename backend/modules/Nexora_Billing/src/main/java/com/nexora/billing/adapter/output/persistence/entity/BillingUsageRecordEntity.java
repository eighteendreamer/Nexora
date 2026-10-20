package com.nexora.billing.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 用量（append-only，无版本）。
 */
@Table(value = "billing_usage_record", schema = "platform")
public class BillingUsageRecordEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 指标 */
    private String metric;

    /** 数量 */
    private Long quantity;

    /** 发生时间 */
    private Instant occurredAt;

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

    /** @return 指标 */
    public String getMetric() {
        return metric;
    }

    /** @param metric 指标 */
    public void setMetric(String metric) {
        this.metric = metric;
    }

    /** @return 数量 */
    public Long getQuantity() {
        return quantity;
    }

    /** @param quantity 数量 */
    public void setQuantity(Long quantity) {
        this.quantity = quantity;
    }

    /** @return 发生时间 */
    public Instant getOccurredAt() {
        return occurredAt;
    }

    /** @param occurredAt 发生时间 */
    public void setOccurredAt(Instant occurredAt) {
        this.occurredAt = occurredAt;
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

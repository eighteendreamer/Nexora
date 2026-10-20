package com.nexora.billing.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 订阅（⚠️ 一个租户至多一个活跃订阅）。
 */
@Table(value = "billing_subscription", schema = "platform")
public class BillingSubscriptionEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 套餐 */
    private Long planId;

    /** 状态 */
    private String status;

    /** 开始 */
    private Instant startedAt;

    /** 当前周期开始 */
    private Instant currentPeriodStart;

    /** 当前周期结束 */
    private Instant currentPeriodEnd;

    /** 试用结束（可空） */
    private Instant trialEndsAt;

    /** 取消时刻（可空） */
    private Instant cancelledAt;

    /** 到期时刻（可空） */
    private Instant expiredAt;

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

    /** @return 套餐 */
    public Long getPlanId() {
        return planId;
    }

    /** @param planId 套餐 */
    public void setPlanId(Long planId) {
        this.planId = planId;
    }

    /** @return 状态 */
    public String getStatus() {
        return status;
    }

    /** @param status 状态 */
    public void setStatus(String status) {
        this.status = status;
    }

    /** @return 开始 */
    public Instant getStartedAt() {
        return startedAt;
    }

    /** @param startedAt 开始 */
    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    /** @return 当前周期开始 */
    public Instant getCurrentPeriodStart() {
        return currentPeriodStart;
    }

    /** @param currentPeriodStart 当前周期开始 */
    public void setCurrentPeriodStart(Instant currentPeriodStart) {
        this.currentPeriodStart = currentPeriodStart;
    }

    /** @return 当前周期结束 */
    public Instant getCurrentPeriodEnd() {
        return currentPeriodEnd;
    }

    /** @param currentPeriodEnd 当前周期结束 */
    public void setCurrentPeriodEnd(Instant currentPeriodEnd) {
        this.currentPeriodEnd = currentPeriodEnd;
    }

    /** @return 试用结束（可空） */
    public Instant getTrialEndsAt() {
        return trialEndsAt;
    }

    /** @param trialEndsAt 试用结束（可空） */
    public void setTrialEndsAt(Instant trialEndsAt) {
        this.trialEndsAt = trialEndsAt;
    }

    /** @return 取消时刻（可空） */
    public Instant getCancelledAt() {
        return cancelledAt;
    }

    /** @param cancelledAt 取消时刻（可空） */
    public void setCancelledAt(Instant cancelledAt) {
        this.cancelledAt = cancelledAt;
    }

    /** @return 到期时刻（可空） */
    public Instant getExpiredAt() {
        return expiredAt;
    }

    /** @param expiredAt 到期时刻（可空） */
    public void setExpiredAt(Instant expiredAt) {
        this.expiredAt = expiredAt;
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

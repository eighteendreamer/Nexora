package com.nexora.notification.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 投递持久化实体，对应 {@code platform.notification_delivery}（{@code V2000}）。
 *
 * <p>⚠️⚠️ <strong>本表<u>没有</u> {@code version} 列</strong> ——
 * 并发控制靠<strong>条件更新</strong>（{@code WHERE status = 期望值}），
 * 不是乐观锁：它的并发点是「两个任务同时领取同一条」，
 * 而问题<strong>不是</strong>「谁先写谁赢」，是「<strong>只能有一个人领到</strong>」。
 *
 * <p>⚠️ 也<strong>没有</strong> {@code created_by} / {@code updated_by} ——
 * 投递由<strong>定时任务</strong>驱动（{@code 01} D102），没有「人」这个维度；
 * 「谁触发的」在 {@code notification} 行上。
 *
 * <p>⚠️ {@code outcome_message} 必须<strong>已脱敏</strong>（{@code 02} §四 第 5 条）：
 * 供应商响应体可能回显收件人地址，存进去就等于把 PII 复制了一份。
 */
@Table(value = "notification_delivery", schema = "platform")
public class NotificationDeliveryEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 所属通知标识（复合外键，保证同租户） */
    private Long notificationId;

    /** 渠道 */
    private String channel;

    /** Provider 编码，{@code IN_APP} 时为 {@code null} */
    private String providerCode;

    /** 状态（PENDING / SENDING / DELIVERED / FAILED / SUPPRESSED） */
    private String status;

    /** 已尝试次数 */
    private Integer attemptCount;

    /** 重试上限 */
    private Integer maxAttempts;

    /** 供应商响应码 */
    private String outcomeCode;

    /** **已脱敏**的结果说明 */
    private String outcomeMessage;

    /**
     * 被偏好拦掉的原因（{@code SUPPRESSED} 行才有值，{@code V2004} 新增）。
     *
     * <p>⚠️ 与 {@link #outcomeCode} 分开：那个是「<strong>供应商</strong>返回了什么」，
     * 本列是「<strong>本模块</strong>为什么没发」。库层 {@code ck_..._suppressed_reason}
     * 用布尔等值钉住「{@code status = 'SUPPRESSED'} ⟺ 本列非空」。
     */
    private String suppressedReason;

    /** 送达时刻，未送达为 {@code null} */
    private Instant deliveredAt;

    /** 创建时刻 */
    private Instant createdAt;

    /** 更新时刻 */
    private Instant updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getTenantId() {
        return tenantId;
    }

    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    public Long getNotificationId() {
        return notificationId;
    }

    public void setNotificationId(Long notificationId) {
        this.notificationId = notificationId;
    }

    public String getChannel() {
        return channel;
    }

    public void setChannel(String channel) {
        this.channel = channel;
    }

    public String getProviderCode() {
        return providerCode;
    }

    public void setProviderCode(String providerCode) {
        this.providerCode = providerCode;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Integer getAttemptCount() {
        return attemptCount;
    }

    public void setAttemptCount(Integer attemptCount) {
        this.attemptCount = attemptCount;
    }

    public Integer getMaxAttempts() {
        return maxAttempts;
    }

    public void setMaxAttempts(Integer maxAttempts) {
        this.maxAttempts = maxAttempts;
    }

    public String getOutcomeCode() {
        return outcomeCode;
    }

    public void setOutcomeCode(String outcomeCode) {
        this.outcomeCode = outcomeCode;
    }

    public String getOutcomeMessage() {
        return outcomeMessage;
    }

    public void setOutcomeMessage(String outcomeMessage) {
        this.outcomeMessage = outcomeMessage;
    }

    public String getSuppressedReason() {
        return suppressedReason;
    }

    public void setSuppressedReason(String suppressedReason) {
        this.suppressedReason = suppressedReason;
    }

    public Instant getDeliveredAt() {
        return deliveredAt;
    }

    public void setDeliveredAt(Instant deliveredAt) {
        this.deliveredAt = deliveredAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}

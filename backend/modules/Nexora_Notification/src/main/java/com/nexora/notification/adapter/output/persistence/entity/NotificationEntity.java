package com.nexora.notification.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 通知持久化实体，对应 {@code platform.notification}（{@code V2000}）。
 *
 * <p>⚠️ <strong>{@code title} / {@code body} 是<u>渲染后</u>的快照</strong>
 * （{@code 02} §2.3）—— 模板会被编辑，「昨天那条长什么样」必须可复现。
 *
 * <p>⚠️ <strong>收件人是账号 id，不是邮箱/手机号</strong>（{@code 02} §2.2）：
 * 邮箱会变，快照会让历史通知指向<strong>已属于别人的旧地址</strong>。
 *
 * <p>⚠️ <strong>{@code status} 是派生但物化的状态</strong>（{@code 02} §3.1）——
 * 只有 {@code Notification.recomputeStatus} 能改它。
 *
 * <p>⚠️ <strong>没有 {@code deleted} 列</strong>：通知是收件人的历史，
 * 没有「删除通知」这个动作（{@code 04} §六）。
 */
@Table(value = "notification", schema = "platform")
public class NotificationEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 收件人**账号** id（不是邮箱/手机号） */
    private Long recipientUserId;

    /** 模板码 */
    private String templateCode;

    /** 渲染后的标题快照 */
    private String title;

    /** 渲染后的正文快照（**不得残留 {@code ${}}**） */
    private String body;

    /** 汇总状态（PENDING / DELIVERING / DELIVERED / PARTIAL / FAILED） */
    private String status;

    /** 被用户偏好拦掉的渠道数（{@code 02} §3.4） */
    private Integer suppressedCount;

    /** 已读时刻，未读为 {@code null} */
    private Instant readAt;

    /** 乐观锁版本 */
    private Long version;

    /** 创建人 */
    private String createdBy;

    /** 创建时刻 */
    private Instant createdAt;

    /** 更新人 */
    private String updatedBy;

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

    public Long getRecipientUserId() {
        return recipientUserId;
    }

    public void setRecipientUserId(Long recipientUserId) {
        this.recipientUserId = recipientUserId;
    }

    public String getTemplateCode() {
        return templateCode;
    }

    public void setTemplateCode(String templateCode) {
        this.templateCode = templateCode;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getBody() {
        return body;
    }

    public void setBody(String body) {
        this.body = body;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Integer getSuppressedCount() {
        return suppressedCount;
    }

    public void setSuppressedCount(Integer suppressedCount) {
        this.suppressedCount = suppressedCount;
    }

    public Instant getReadAt() {
        return readAt;
    }

    public void setReadAt(Instant readAt) {
        this.readAt = readAt;
    }

    public Long getVersion() {
        return version;
    }

    public void setVersion(Long version) {
        this.version = version;
    }

    public String getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}

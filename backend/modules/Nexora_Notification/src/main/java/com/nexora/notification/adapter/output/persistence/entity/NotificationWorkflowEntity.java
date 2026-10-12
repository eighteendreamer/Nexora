package com.nexora.notification.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.core.common.persistence.LongArrayTypeHandler;
import com.nexora.core.common.persistence.StringArrayTypeHandler;
import java.time.Instant;

/**
 * 工作流持久化实体，对应 {@code platform.notification_workflow}（{@code V2000}）。
 *
 * <p>⚠️ <strong>{@code channels} 是 PostgreSQL 原生数组列（{@code varchar(16)[]}）</strong> ——
 * 必须显式指定 {@link StringArrayTypeHandler}：默认的 {@code StringTypeHandler}
 * 用 {@code setString} 绑定，PG 会把它声明成 {@code varchar}，而
 * <strong>{@code varchar} 不能隐式转 {@code varchar[]}</strong> →
 * 保存工作流直接失败。⚠️ 这类错误<strong>只在真实数据库上出现</strong>。
 *
 * <p>⚠️ 库层的 {@code ck_notification_workflow_channels_valid}（{@code channels <@ ARRAY[...]}）
 * <strong>只保证取值在四个之内，管不了重复</strong> ——
 * 「无重复」那条不变式只在领域层（{@code NotificationWorkflow}）。
 *
 * <p>⚠️ <strong>没有 {@code delete}</strong>：历史通知要靠事件码解释（{@code 04} §六）。
 */
@Table(value = "notification_workflow", schema = "platform")
public class NotificationWorkflowEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 事件码（形如 {@code task.assigned}，租户内唯一） */
    private String eventCode;

    /** 指向的模板码 */
    private String templateCode;

    /** 渠道列表（PG 数组列，见类注释） */
    @Column(typeHandler = StringArrayTypeHandler.class)
    private String[] channels;

    /**
     * 收件人账号 id（{@code V2002}，⚠️ 原生 {@code bigint[]} 数组列）。
     *
     * <p>⚠️ 处理器来自 Core（{@code LongArrayTypeHandler}）—— 它与
     * {@code StringArrayTypeHandler} <strong>共用同一个骨架</strong>
     * （{@code PgArrayTypeHandler}），不要在这里另写一份。
     *
     * <p>⚠️ 它是<strong>账号 id</strong>，不是邮箱/手机号 ——
     * 地址在<strong>投递那一刻</strong>从 IAM 取（{@code 02} §2.2）。
     */
    @Column(typeHandler = LongArrayTypeHandler.class)
    private Long[] recipientUserIds;

    /** 是否启用 */
    private Boolean enabled;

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

    public String getEventCode() {
        return eventCode;
    }

    public void setEventCode(String eventCode) {
        this.eventCode = eventCode;
    }

    public String getTemplateCode() {
        return templateCode;
    }

    public void setTemplateCode(String templateCode) {
        this.templateCode = templateCode;
    }

    public String[] getChannels() {
        return channels;
    }

    public void setChannels(String[] channels) {
        this.channels = channels;
    }

    public Long[] getRecipientUserIds() {
        return recipientUserIds == null ? null : recipientUserIds.clone();
    }

    public void setRecipientUserIds(Long[] recipientUserIds) {
        this.recipientUserIds = recipientUserIds == null ? null : recipientUserIds.clone();
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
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

package com.nexora.notification.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 用户偏好持久化实体，对应 {@code platform.notification_preference}（{@code V2000}）。
 *
 * <p>⚠️ 唯一键是 {@code (tenant_id, user_id, channel, category)} ——
 * 一个组合<strong>只有一行</strong>。
 *
 * <p>⚠️⚠️ <strong>没有行 ≠ 关闭</strong>：那是「用默认值（<strong>开启</strong>）」——
 * 见 {@code ChannelPreferencePolicy}。⚠️ 反过来会让「新加一个渠道」使
 * 所有老用户默认收不到通知。
 *
 * <p>⚠️ <strong>没有 {@code delete} 的单行方法</strong>：接口是<strong>整体替换</strong>
 * （{@code 04} §3.5），仓储只暴露 {@code listByUser} 与 {@code replaceAll}。
 */
@Table(value = "notification_preference", schema = "platform")
public class NotificationPreferenceEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 用户账号 id（**按用户而不是按租户**，{@code 00-scope} D5） */
    private Long userId;

    /** 渠道 */
    private String channel;

    /** 分类（模板码的第一段） */
    private String category;

    /** 是否接收 */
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

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getChannel() {
        return channel;
    }

    public void setChannel(String channel) {
        this.channel = channel;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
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

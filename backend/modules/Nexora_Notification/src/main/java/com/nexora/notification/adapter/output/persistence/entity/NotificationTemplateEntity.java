package com.nexora.notification.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 模板持久化实体，对应 {@code platform.notification_template}（{@code V2000}）。
 *
 * <p>⚠️ <strong>正文只做 {@code ${name}} 变量替换</strong>（{@code 01} D104）——
 * 因此本表<strong>没有</strong>「模板引擎」相关的列。
 *
 * <p>⚠️ <strong>没有 {@code delete}</strong>：历史通知的 {@code template_code}
 * 指向本表，删掉会让引用悬空（{@code 04} §六）。停用走 {@code enabled = false}。
 *
 * <p>⚠️ 本表<strong>没有 jsonb 列</strong>，因此不需要 {@code JsonbStringTypeHandler}。
 */
@Table(value = "notification_template", schema = "platform")
public class NotificationTemplateEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 模板码（形如 {@code task.assigned}，租户内唯一） */
    private String code;

    /** 标题（可含占位符） */
    private String title;

    /** 正文（可含占位符） */
    private String body;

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

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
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

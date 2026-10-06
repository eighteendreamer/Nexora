package com.nexora.resource.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.core.common.persistence.JsonbStringTypeHandler;
import java.time.Instant;

/**
 * 差异实体，对应 {@code infra.discovery_change}（{@code V1101}）。
 *
 * <p>⚠️ {@code CHANGED} 必须有 {@code changedFields}；{@code ADDED} / {@code REMOVED} 必须没有 ——
 * 库层有 {@code ck_change_fields_shape} 守着。
 */
@Table(value = "discovery_change", schema = "infra")
public class DiscoveryChangeEntity {


    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 轮次标识 */
    private Long runId;

    /** 服务器标识 */
    private Long serverId;

    /** 资源类型 */
    private String resourceType;

    /** 变化类型 */
    private String changeType;

    /** 自然键 */
    private String naturalKey;

    /** 展示名 */
    private String displayName;

    /** 字段变化（jsonb） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String changedFields;

    /** 创建时间 */
    private Instant createdAt;

    /**
     * 取标识。
     *
     * @return 标识
     */
    public Long getId() {
        return id;
    }

    /**
     * 设标识。
     *
     * @param id 标识
     */
    public void setId(Long id) {
        this.id = id;
    }

    /**
     * 取租户标识。
     *
     * @return 租户标识
     */
    public Long getTenantId() {
        return tenantId;
    }

    /**
     * 设租户标识。
     *
     * @param tenantId 租户标识
     */
    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    /**
     * 取轮次标识。
     *
     * @return 轮次标识
     */
    public Long getRunId() {
        return runId;
    }

    /**
     * 设轮次标识。
     *
     * @param runId 轮次标识
     */
    public void setRunId(Long runId) {
        this.runId = runId;
    }

    /**
     * 取服务器标识。
     *
     * @return 服务器标识
     */
    public Long getServerId() {
        return serverId;
    }

    /**
     * 设服务器标识。
     *
     * @param serverId 服务器标识
     */
    public void setServerId(Long serverId) {
        this.serverId = serverId;
    }

    /**
     * 取资源类型。
     *
     * @return 资源类型
     */
    public String getResourceType() {
        return resourceType;
    }

    /**
     * 设资源类型。
     *
     * @param resourceType 资源类型
     */
    public void setResourceType(String resourceType) {
        this.resourceType = resourceType;
    }

    /**
     * 取变化类型。
     *
     * @return 变化类型
     */
    public String getChangeType() {
        return changeType;
    }

    /**
     * 设变化类型。
     *
     * @param changeType 变化类型
     */
    public void setChangeType(String changeType) {
        this.changeType = changeType;
    }

    /**
     * 取自然键。
     *
     * @return 自然键
     */
    public String getNaturalKey() {
        return naturalKey;
    }

    /**
     * 设自然键。
     *
     * @param naturalKey 自然键
     */
    public void setNaturalKey(String naturalKey) {
        this.naturalKey = naturalKey;
    }

    /**
     * 取展示名。
     *
     * @return 展示名
     */
    public String getDisplayName() {
        return displayName;
    }

    /**
     * 设展示名。
     *
     * @param displayName 展示名
     */
    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    /**
     * 取字段变化（jsonb）。
     *
     * @return 字段变化（jsonb）
     */
    public String getChangedFields() {
        return changedFields;
    }

    /**
     * 设字段变化（jsonb）。
     *
     * @param changedFields 字段变化（jsonb）
     */
    public void setChangedFields(String changedFields) {
        this.changedFields = changedFields;
    }

    /**
     * 取创建时间。
     *
     * @return 创建时间
     */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /**
     * 设创建时间。
     *
     * @param createdAt 创建时间
     */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}

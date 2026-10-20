package com.nexora.report.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.core.common.persistence.JsonbStringTypeHandler;
import java.time.Instant;

/**
 * 看板持久化实体，对应 {@code data.dashboard}（{@code V1800}）。
 * <p>⚠️ {@code items} 是 <b>jsonb</b>；⚠️ 布局更新是<b>整体替换</b>（先删后插由
 * 应用层保证 —— 这里只存整份 JSON，没有「先删后插」的问题）。
 */
@Table(value = "dashboard", schema = "data")
public class DashboardEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 名称（租户内唯一） */
    private String name;

    /** 描述（可空） */
    private String description;

    /** 网格布局（jsonb 数组） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String items;

    /** 乐观锁版本 */
    private Long version;

    /** 创建时间 */
    private Instant createdAt;

    /** 更新时间 */
    private Instant updatedAt;

    /** 删除时间（可空） */
    private Instant deletedAt;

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

    /** @return 名称（租户内唯一） */
    public String getName() {
        return name;
    }

    /** @param name 名称（租户内唯一） */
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

    /** @return 网格布局（jsonb 数组） */
    public String getItems() {
        return items;
    }

    /** @param items 网格布局（jsonb 数组） */
    public void setItems(String items) {
        this.items = items;
    }

    /** @return 乐观锁版本 */
    public Long getVersion() {
        return version;
    }

    /** @param version 乐观锁版本 */
    public void setVersion(Long version) {
        this.version = version;
    }

    /** @return 创建时间 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 创建时间 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    /** @return 更新时间 */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** @param updatedAt 更新时间 */
    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    /** @return 删除时间（可空） */
    public Instant getDeletedAt() {
        return deletedAt;
    }

    /** @param deletedAt 删除时间（可空） */
    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }
}

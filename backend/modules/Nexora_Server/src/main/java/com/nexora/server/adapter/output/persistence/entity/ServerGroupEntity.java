package com.nexora.server.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 服务器分组持久化实体，对应 {@code infra.server_group}（{@code V1000}）。
 *
 * <p>列名由 MyBatis-Flex 的 camelToUnderline 自动转换，因此字段名必须与
 * {@code V1000} 的列名逐一对齐。
 *
 * <p><strong>⚠️ 没有 {@code parentId}</strong> —— 分组是<strong>平铺</strong>的
 * （{@code 00-scope.md} D5）。做成树会引入「移动子树」等一整类问题。
 *
 * <p>本表无 {@code jsonb} / 数组 / {@code inet} 列，因此不需要 {@code TypeHandler}。
 */
@Table(value = "server_group", schema = "infra")
public class ServerGroupEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 名称 */
    private String name;

    /** 描述 */
    private String description;

    /** 排序值 */
    private Integer sortOrder;

    /** 乐观锁版本 */
    private Long version;

    /** 创建时间 */
    private Instant createdAt;

    /** 创建人 */
    private String createdBy;

    /** 更新时间 */
    private Instant updatedAt;

    /** 更新人 */
    private String updatedBy;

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
     * 取名称。
     *
     * @return 名称
     */
    public String getName() {
        return name;
    }

    /**
     * 设名称。
     *
     * @param name 名称
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 取描述。
     *
     * @return 描述
     */
    public String getDescription() {
        return description;
    }

    /**
     * 设描述。
     *
     * @param description 描述
     */
    public void setDescription(String description) {
        this.description = description;
    }

    /**
     * 取排序值。
     *
     * @return 排序值
     */
    public Integer getSortOrder() {
        return sortOrder;
    }

    /**
     * 设排序值。
     *
     * @param sortOrder 排序值
     */
    public void setSortOrder(Integer sortOrder) {
        this.sortOrder = sortOrder;
    }

    /**
     * 取乐观锁版本。
     *
     * @return 乐观锁版本
     */
    public Long getVersion() {
        return version;
    }

    /**
     * 设乐观锁版本。
     *
     * @param version 乐观锁版本
     */
    public void setVersion(Long version) {
        this.version = version;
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

    /**
     * 取创建人。
     *
     * @return 创建人
     */
    public String getCreatedBy() {
        return createdBy;
    }

    /**
     * 设创建人。
     *
     * @param createdBy 创建人
     */
    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    /**
     * 取更新时间。
     *
     * @return 更新时间
     */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /**
     * 设更新时间。
     *
     * @param updatedAt 更新时间
     */
    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    /**
     * 取更新人。
     *
     * @return 更新人
     */
    public String getUpdatedBy() {
        return updatedBy;
    }

    /**
     * 设更新人。
     *
     * @param updatedBy 更新人
     */
    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }

}

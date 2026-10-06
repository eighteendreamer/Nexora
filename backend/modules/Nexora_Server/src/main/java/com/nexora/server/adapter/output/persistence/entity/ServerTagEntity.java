package com.nexora.server.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 服务器标签持久化实体，对应 {@code infra.server_tag}（{@code V1000}）。
 *
 * <p>⚠️ <strong>独立于 M06 的 {@code project_label}</strong>（{@code 00-scope.md} D6）：
 * M06 的标签以 {@code project_id} 为第一维，而<strong>服务器不属于任何项目</strong>。
 */
@Table(value = "server_tag", schema = "infra")
public class ServerTagEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 名称 */
    private String name;

    /** 颜色（#RGB 或 #RRGGBB），可为 null */
    private String color;

    /** 排序值 */
    private Integer sortOrder;

    /** 创建时间 */
    private Instant createdAt;

    /** 创建人 */
    private String createdBy;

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
     * 取颜色（#RGB 或 #RRGGBB），可为 null。
     *
     * @return 颜色（#RGB 或 #RRGGBB），可为 null
     */
    public String getColor() {
        return color;
    }

    /**
     * 设颜色（#RGB 或 #RRGGBB），可为 null。
     *
     * @param color 颜色（#RGB 或 #RRGGBB），可为 null
     */
    public void setColor(String color) {
        this.color = color;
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

}

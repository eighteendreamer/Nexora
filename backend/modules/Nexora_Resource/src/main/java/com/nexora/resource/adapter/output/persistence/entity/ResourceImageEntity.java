package com.nexora.resource.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 镜像实体，对应 {@code infra.resource_image}（{@code V1100}）。
 *
 * <p>⚠️ {@code sizeText} / {@code createdText} <strong>原样存不解析</strong>：
 * Docker 有 {@code Size} / {@code SharedSize} / {@code UniqueSize} 三列，语义本身有歧义。
 * <p>⚠️ {@code createdText}（{@code 2 weeks ago}）是<strong>相对时间</strong>，**绝不进差异判定**。
 */
@Table(value = "resource_image", schema = "infra")
public class ResourceImageEntity {


    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 服务器标识 */
    private Long serverId;

    /** 镜像 id（sha256: + 64 位） */
    private String imageId;

    /** 仓库 */
    private String repository;

    /** 标签 */
    private String tag;

    /** 人读大小（**只展示**） */
    private String sizeText;

    /** 人读创建时间（**只展示**） */
    private String createdText;

    /** 发现时间 */
    private Instant discoveredAt;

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
     * 取镜像 id（sha256: + 64 位）。
     *
     * @return 镜像 id（sha256: + 64 位）
     */
    public String getImageId() {
        return imageId;
    }

    /**
     * 设镜像 id（sha256: + 64 位）。
     *
     * @param imageId 镜像 id（sha256: + 64 位）
     */
    public void setImageId(String imageId) {
        this.imageId = imageId;
    }

    /**
     * 取仓库。
     *
     * @return 仓库
     */
    public String getRepository() {
        return repository;
    }

    /**
     * 设仓库。
     *
     * @param repository 仓库
     */
    public void setRepository(String repository) {
        this.repository = repository;
    }

    /**
     * 取标签。
     *
     * @return 标签
     */
    public String getTag() {
        return tag;
    }

    /**
     * 设标签。
     *
     * @param tag 标签
     */
    public void setTag(String tag) {
        this.tag = tag;
    }

    /**
     * 取人读大小（**只展示**）。
     *
     * @return 人读大小（**只展示**）
     */
    public String getSizeText() {
        return sizeText;
    }

    /**
     * 设人读大小（**只展示**）。
     *
     * @param sizeText 人读大小（**只展示**）
     */
    public void setSizeText(String sizeText) {
        this.sizeText = sizeText;
    }

    /**
     * 取人读创建时间（**只展示**）。
     *
     * @return 人读创建时间（**只展示**）
     */
    public String getCreatedText() {
        return createdText;
    }

    /**
     * 设人读创建时间（**只展示**）。
     *
     * @param createdText 人读创建时间（**只展示**）
     */
    public void setCreatedText(String createdText) {
        this.createdText = createdText;
    }

    /**
     * 取发现时间。
     *
     * @return 发现时间
     */
    public Instant getDiscoveredAt() {
        return discoveredAt;
    }

    /**
     * 设发现时间。
     *
     * @param discoveredAt 发现时间
     */
    public void setDiscoveredAt(Instant discoveredAt) {
        this.discoveredAt = discoveredAt;
    }
}

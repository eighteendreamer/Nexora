package com.nexora.resource.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 网络实体，对应 {@code infra.resource_network}（{@code V1100}）。
 *
 * <p>⚠️ 自然键是 {@code name} 而不是 {@code networkId} ——
 * 实测 {@code docker network ls} 的 ID 不加 {@code --no-trunc} 时是 12 位。
 */
@Table(value = "resource_network", schema = "infra")
public class ResourceNetworkEntity {


    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 服务器标识 */
    private Long serverId;

    /** 网络 id（**展示用，不做键**） */
    private String networkId;

    /** 网络名 —— **自然键** */
    private String name;

    /** 驱动 */
    private String driver;

    /** 作用域 */
    private String scope;

    /** 是否内部网络 */
    private Boolean internal;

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
     * 取网络 id（**展示用，不做键**）。
     *
     * @return 网络 id（**展示用，不做键**）
     */
    public String getNetworkId() {
        return networkId;
    }

    /**
     * 设网络 id（**展示用，不做键**）。
     *
     * @param networkId 网络 id（**展示用，不做键**）
     */
    public void setNetworkId(String networkId) {
        this.networkId = networkId;
    }

    /**
     * 取网络名 —— **自然键**。
     *
     * @return 网络名 —— **自然键**
     */
    public String getName() {
        return name;
    }

    /**
     * 设网络名 —— **自然键**。
     *
     * @param name 网络名 —— **自然键**
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 取驱动。
     *
     * @return 驱动
     */
    public String getDriver() {
        return driver;
    }

    /**
     * 设驱动。
     *
     * @param driver 驱动
     */
    public void setDriver(String driver) {
        this.driver = driver;
    }

    /**
     * 取作用域。
     *
     * @return 作用域
     */
    public String getScope() {
        return scope;
    }

    /**
     * 设作用域。
     *
     * @param scope 作用域
     */
    public void setScope(String scope) {
        this.scope = scope;
    }

    /**
     * 取是否内部网络。
     *
     * @return 是否内部网络
     */
    public Boolean getInternal() {
        return internal;
    }

    /**
     * 设是否内部网络。
     *
     * @param internal 是否内部网络
     */
    public void setInternal(Boolean internal) {
        this.internal = internal;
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

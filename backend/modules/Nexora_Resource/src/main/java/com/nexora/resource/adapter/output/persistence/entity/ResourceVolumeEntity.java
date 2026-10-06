package com.nexora.resource.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 卷实体，对应 {@code infra.resource_volume}（{@code V1100}）。
 */
@Table(value = "resource_volume", schema = "infra")
public class ResourceVolumeEntity {


    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 服务器标识 */
    private Long serverId;

    /** 卷名 —— **自然键** */
    private String name;

    /** 驱动 */
    private String driver;

    /** 作用域 */
    private String scope;

    /** 挂载点 */
    private String mountpoint;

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
     * 取卷名 —— **自然键**。
     *
     * @return 卷名 —— **自然键**
     */
    public String getName() {
        return name;
    }

    /**
     * 设卷名 —— **自然键**。
     *
     * @param name 卷名 —— **自然键**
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
     * 取挂载点。
     *
     * @return 挂载点
     */
    public String getMountpoint() {
        return mountpoint;
    }

    /**
     * 设挂载点。
     *
     * @param mountpoint 挂载点
     */
    public void setMountpoint(String mountpoint) {
        this.mountpoint = mountpoint;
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

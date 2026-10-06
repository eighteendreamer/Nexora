package com.nexora.resource.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.core.common.persistence.JsonbStringTypeHandler;
import java.time.Instant;

/**
 * Compose 项目实体，对应 {@code infra.resource_compose_project}（{@code V1100}）。
 *
 * <p>⚠️ <strong>{@code configFiles} 是 jsonb 数组</strong>，不是逗号拼接的串 ——
 * 实测原始形态是逗号拼接的（{@code docker compose ls} 的 {@code ConfigFiles}），
 * 而<strong>路径可以含逗号</strong>。存数组是把「已经解析好的结构」交出去。
 *
 * <p>⚠️ {@code status} 是<strong>带退出码的串</strong>（{@code exited(14)} / {@code running}），不是枚举值。
 */
@Table(value = "resource_compose_project", schema = "infra")
public class ResourceComposeProjectEntity {


    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 服务器标识 */
    private Long serverId;

    /** 项目名 —— **自然键** */
    private String name;

    /** 状态串 */
    private String status;

    /** 配置文件路径（jsonb 数组） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String configFiles;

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
     * 取项目名 —— **自然键**。
     *
     * @return 项目名 —— **自然键**
     */
    public String getName() {
        return name;
    }

    /**
     * 设项目名 —— **自然键**。
     *
     * @param name 项目名 —— **自然键**
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 取状态串。
     *
     * @return 状态串
     */
    public String getStatus() {
        return status;
    }

    /**
     * 设状态串。
     *
     * @param status 状态串
     */
    public void setStatus(String status) {
        this.status = status;
    }

    /**
     * 取配置文件路径（jsonb 数组）。
     *
     * @return 配置文件路径（jsonb 数组）
     */
    public String getConfigFiles() {
        return configFiles;
    }

    /**
     * 设配置文件路径（jsonb 数组）。
     *
     * @param configFiles 配置文件路径（jsonb 数组）
     */
    public void setConfigFiles(String configFiles) {
        this.configFiles = configFiles;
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

package com.nexora.resource.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.core.common.persistence.JsonbStringTypeHandler;
import java.time.Instant;

/**
 * Nginx 站点实体，对应 {@code infra.resource_nginx_site}（{@code V1100}）。
 *
 * <p>⚠️ 三个 jsonb 列都要走 {@link com.nexora.core.common.persistence.JsonbStringTypeHandler}。
 *
 * <p>⚠️⚠️ {@code siteKey} 是<strong>哈希</strong>：自然键是「server_name 组合 + listen 组合」，
 * 而它是<strong>变长列表的组合</strong> ——
 * ① jsonb 数组顺序不同就不相等（不能直接比）；
 * ② 拼成文本会超 btree 上限（约 2704 字节）。
 * <p>代价：键不可读；缓解是 {@code serverNames} / {@code listenPorts} 都存着，查询展示走它们。
 */
@Table(value = "resource_nginx_site", schema = "infra")
public class ResourceNginxSiteEntity {


    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 服务器标识 */
    private Long serverId;

    /** 自然键（sha256 十六进制） */
    private String siteKey;

    /** server_name 列表（jsonb） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String serverNames;

    /** listen 列表（jsonb） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String listenPorts;

    /** 配置文件路径 */
    private String configFile;

    /** root 指令 */
    private String rootPath;

    /** proxy_pass 列表（jsonb） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String proxyPasses;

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
     * 取自然键（sha256 十六进制）。
     *
     * @return 自然键（sha256 十六进制）
     */
    public String getSiteKey() {
        return siteKey;
    }

    /**
     * 设自然键（sha256 十六进制）。
     *
     * @param siteKey 自然键（sha256 十六进制）
     */
    public void setSiteKey(String siteKey) {
        this.siteKey = siteKey;
    }

    /**
     * 取server_name 列表（jsonb）。
     *
     * @return server_name 列表（jsonb）
     */
    public String getServerNames() {
        return serverNames;
    }

    /**
     * 设server_name 列表（jsonb）。
     *
     * @param serverNames server_name 列表（jsonb）
     */
    public void setServerNames(String serverNames) {
        this.serverNames = serverNames;
    }

    /**
     * 取listen 列表（jsonb）。
     *
     * @return listen 列表（jsonb）
     */
    public String getListenPorts() {
        return listenPorts;
    }

    /**
     * 设listen 列表（jsonb）。
     *
     * @param listenPorts listen 列表（jsonb）
     */
    public void setListenPorts(String listenPorts) {
        this.listenPorts = listenPorts;
    }

    /**
     * 取配置文件路径。
     *
     * @return 配置文件路径
     */
    public String getConfigFile() {
        return configFile;
    }

    /**
     * 设配置文件路径。
     *
     * @param configFile 配置文件路径
     */
    public void setConfigFile(String configFile) {
        this.configFile = configFile;
    }

    /**
     * 取root 指令。
     *
     * @return root 指令
     */
    public String getRootPath() {
        return rootPath;
    }

    /**
     * 设root 指令。
     *
     * @param rootPath root 指令
     */
    public void setRootPath(String rootPath) {
        this.rootPath = rootPath;
    }

    /**
     * 取proxy_pass 列表（jsonb）。
     *
     * @return proxy_pass 列表（jsonb）
     */
    public String getProxyPasses() {
        return proxyPasses;
    }

    /**
     * 设proxy_pass 列表（jsonb）。
     *
     * @param proxyPasses proxy_pass 列表（jsonb）
     */
    public void setProxyPasses(String proxyPasses) {
        this.proxyPasses = proxyPasses;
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

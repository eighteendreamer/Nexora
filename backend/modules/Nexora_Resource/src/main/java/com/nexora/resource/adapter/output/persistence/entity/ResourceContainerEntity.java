package com.nexora.resource.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.core.common.persistence.JsonbStringTypeHandler;
import java.time.Instant;

/**
 * 容器实体，对应 {@code infra.resource_container}（{@code V1100}）。
 *
 * <p>⚠️ <strong>{@code publishedPorts} 是 jsonb 列</strong>，写入必须走
 * {@link com.nexora.core.common.persistence.JsonbStringTypeHandler} ——
 * MyBatis 默认的 {@code StringTypeHandler} 用 {@code setString} 绑定，
 * PostgreSQL 会把它声明为 {@code varchar}，而 {@code varchar}
 * <strong>不能隐式转成 {@code jsonb}</strong>，插入直接失败。
 * <p><strong>这正是 M04 踩过的坑</strong>（jsonb 列用 varchar 写 → 静默拒绝 → 功能从交付起就是坏的）。
 *
 * <p>⚠️ {@code statusText}（{@code Up 2 days}）是<strong>人读措辞</strong>，
 * <strong>绝不进差异判定</strong> —— 它每天都在变。
 */
@Table(value = "resource_container", schema = "infra")
public class ResourceContainerEntity {


    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 服务器标识 */
    private Long serverId;

    /** 所属应用（**可为 null**） */
    private Long applicationId;

    /** 容器 id（64 位十六进制）—— **自然键** */
    private String containerId;

    /** 容器名 */
    private String name;

    /** 镜像引用 */
    private String imageRef;

    /** 运行状态 */
    private String state;

    /** 人读状态（**只展示**） */
    private String statusText;

    /** Compose 项目名 */
    private String composeProject;

    /** Compose 服务名 */
    private String composeService;

    /** Compose 工作目录 */
    private String composeWorkingDir;

    /** 已发布端口（jsonb 数组） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String publishedPorts;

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
     * 取所属应用（**可为 null**）。
     *
     * @return 所属应用（**可为 null**）
     */
    public Long getApplicationId() {
        return applicationId;
    }

    /**
     * 设所属应用（**可为 null**）。
     *
     * @param applicationId 所属应用（**可为 null**）
     */
    public void setApplicationId(Long applicationId) {
        this.applicationId = applicationId;
    }

    /**
     * 取容器 id（64 位十六进制）—— **自然键**。
     *
     * @return 容器 id（64 位十六进制）—— **自然键**
     */
    public String getContainerId() {
        return containerId;
    }

    /**
     * 设容器 id（64 位十六进制）—— **自然键**。
     *
     * @param containerId 容器 id（64 位十六进制）—— **自然键**
     */
    public void setContainerId(String containerId) {
        this.containerId = containerId;
    }

    /**
     * 取容器名。
     *
     * @return 容器名
     */
    public String getName() {
        return name;
    }

    /**
     * 设容器名。
     *
     * @param name 容器名
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 取镜像引用。
     *
     * @return 镜像引用
     */
    public String getImageRef() {
        return imageRef;
    }

    /**
     * 设镜像引用。
     *
     * @param imageRef 镜像引用
     */
    public void setImageRef(String imageRef) {
        this.imageRef = imageRef;
    }

    /**
     * 取运行状态。
     *
     * @return 运行状态
     */
    public String getState() {
        return state;
    }

    /**
     * 设运行状态。
     *
     * @param state 运行状态
     */
    public void setState(String state) {
        this.state = state;
    }

    /**
     * 取人读状态（**只展示**）。
     *
     * @return 人读状态（**只展示**）
     */
    public String getStatusText() {
        return statusText;
    }

    /**
     * 设人读状态（**只展示**）。
     *
     * @param statusText 人读状态（**只展示**）
     */
    public void setStatusText(String statusText) {
        this.statusText = statusText;
    }

    /**
     * 取Compose 项目名。
     *
     * @return Compose 项目名
     */
    public String getComposeProject() {
        return composeProject;
    }

    /**
     * 设Compose 项目名。
     *
     * @param composeProject Compose 项目名
     */
    public void setComposeProject(String composeProject) {
        this.composeProject = composeProject;
    }

    /**
     * 取Compose 服务名。
     *
     * @return Compose 服务名
     */
    public String getComposeService() {
        return composeService;
    }

    /**
     * 设Compose 服务名。
     *
     * @param composeService Compose 服务名
     */
    public void setComposeService(String composeService) {
        this.composeService = composeService;
    }

    /**
     * 取Compose 工作目录。
     *
     * @return Compose 工作目录
     */
    public String getComposeWorkingDir() {
        return composeWorkingDir;
    }

    /**
     * 设Compose 工作目录。
     *
     * @param composeWorkingDir Compose 工作目录
     */
    public void setComposeWorkingDir(String composeWorkingDir) {
        this.composeWorkingDir = composeWorkingDir;
    }

    /**
     * 取已发布端口（jsonb 数组）。
     *
     * @return 已发布端口（jsonb 数组）
     */
    public String getPublishedPorts() {
        return publishedPorts;
    }

    /**
     * 设已发布端口（jsonb 数组）。
     *
     * @param publishedPorts 已发布端口（jsonb 数组）
     */
    public void setPublishedPorts(String publishedPorts) {
        this.publishedPorts = publishedPorts;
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

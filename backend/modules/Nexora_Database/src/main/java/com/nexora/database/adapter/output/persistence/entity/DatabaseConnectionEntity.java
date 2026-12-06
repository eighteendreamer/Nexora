package com.nexora.database.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Column;
import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import com.nexora.core.common.persistence.JsonbStringTypeHandler;
import java.time.Instant;

/**
 * 数据库连接持久化实体，对应 {@code infra.database_connection}（{@code V1700}）。
 *
 * <p>⚠️ <strong>{@code params} 是 jsonb 列</strong>，写入必须走
 * {@link JsonbStringTypeHandler} —— MyBatis 默认的 {@code StringTypeHandler} 用
 * {@code setString} 绑定，PostgreSQL 会把它声明为 {@code varchar}，而 {@code varchar}
 * <strong>不能隐式转成 {@code jsonb}</strong>，插入直接失败（M04 踩过的坑，M10 逐字记录）。
 *
 * <p>⚠️ 枚举列（{@code kind}/{@code status}）存**字符串**（不是 ordinal）——
 * 库层 CHECK 按字符串校验，且枚举顺序调整不会造成静默的数据错位（照 M10 同款判据）。
 */
@Table(value = "database_connection", schema = "infra")
public class DatabaseConnectionEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 名称（租户内唯一，软删后释放） */
    private String name;

    /** 家族（POSTGRESQL / MYSQL —— 创建后不可变） */
    private String kind;

    /** 主机（禁 ? / / / 空白 —— 注入面闸门） */
    private String host;

    /** 端口 */
    private Integer port;

    /** 默认库（可空） */
    private String databaseName;

    /** 连接参数（jsonb —— 必须走 JsonbStringTypeHandler） */
    @Column(typeHandler = JsonbStringTypeHandler.class)
    private String params;

    /** 服务器引用（可空） */
    private Long serverId;

    /** 所属项目引用（可空） */
    private Long projectId;

    /** 凭据引用（1:1） */
    private Long credentialId;

    /** 状态（ENABLED / DISABLED） */
    private String status;

    /** 乐观锁版本（递增只在仓储一处） */
    private Long version;

    /** 创建人 */
    private String createdBy;

    /** 创建时间 */
    private Instant createdAt;

    /** 更新人 */
    private String updatedBy;

    /** 更新时间 */
    private Instant updatedAt;

    /** 软删时间（可空） */
    private Instant deletedAt;

    /** @return 标识 */
    public Long getId() {
        return id;
    }

    /** @param id 标识 */
    public void setId(Long id) {
        this.id = id;
    }

    /** @return 租户标识 */
    public Long getTenantId() {
        return tenantId;
    }

    /** @param tenantId 租户标识 */
    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    /** @return 名称 */
    public String getName() {
        return name;
    }

    /** @param name 名称 */
    public void setName(String name) {
        this.name = name;
    }

    /** @return 家族 */
    public String getKind() {
        return kind;
    }

    /** @param kind 家族 */
    public void setKind(String kind) {
        this.kind = kind;
    }

    /** @return 主机 */
    public String getHost() {
        return host;
    }

    /** @param host 主机 */
    public void setHost(String host) {
        this.host = host;
    }

    /** @return 端口 */
    public Integer getPort() {
        return port;
    }

    /** @param port 端口 */
    public void setPort(Integer port) {
        this.port = port;
    }

    /** @return 默认库 */
    public String getDatabaseName() {
        return databaseName;
    }

    /** @param databaseName 默认库 */
    public void setDatabaseName(String databaseName) {
        this.databaseName = databaseName;
    }

    /** @return 连接参数（jsonb 字符串） */
    public String getParams() {
        return params;
    }

    /** @param params 连接参数（jsonb 字符串） */
    public void setParams(String params) {
        this.params = params;
    }

    /** @return 服务器引用 */
    public Long getServerId() {
        return serverId;
    }

    /** @param serverId 服务器引用 */
    public void setServerId(Long serverId) {
        this.serverId = serverId;
    }

    /** @return 所属项目引用 */
    public Long getProjectId() {
        return projectId;
    }

    /** @param projectId 所属项目引用 */
    public void setProjectId(Long projectId) {
        this.projectId = projectId;
    }

    /** @return 凭据引用 */
    public Long getCredentialId() {
        return credentialId;
    }

    /** @param credentialId 凭据引用 */
    public void setCredentialId(Long credentialId) {
        this.credentialId = credentialId;
    }

    /** @return 状态 */
    public String getStatus() {
        return status;
    }

    /** @param status 状态 */
    public void setStatus(String status) {
        this.status = status;
    }

    /** @return 乐观锁版本 */
    public Long getVersion() {
        return version;
    }

    /** @param version 乐观锁版本 */
    public void setVersion(Long version) {
        this.version = version;
    }

    /** @return 创建人 */
    public String getCreatedBy() {
        return createdBy;
    }

    /** @param createdBy 创建人 */
    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    /** @return 创建时间 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 创建时间 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    /** @return 更新人 */
    public String getUpdatedBy() {
        return updatedBy;
    }

    /** @param updatedBy 更新人 */
    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }

    /** @return 更新时间 */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** @param updatedAt 更新时间 */
    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    /** @return 软删时间 */
    public Instant getDeletedAt() {
        return deletedAt;
    }

    /** @param deletedAt 软删时间 */
    public void setDeletedAt(Instant deletedAt) {
        this.deletedAt = deletedAt;
    }
}

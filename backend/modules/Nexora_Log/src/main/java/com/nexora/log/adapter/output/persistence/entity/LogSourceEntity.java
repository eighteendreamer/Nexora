package com.nexora.log.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 日志源持久化实体，对应 {@code observability.log_source}（{@code V1300}）。
 *
 * <h2>⚠️ 三个配置列可空，但「按 kind 恰好一个」由库层 CHECK 与领域各守一道</h2>
 * <p>{@code ck_log_source_shape} 保证 {@code kind = 'SYSTEMD'} ⇔ 有 {@code unitName} 且
 * 其余两个为 {@code null}。⚠️ 更新时必须用 {@code ignoreNulls = false}
 * （「从 FILE 改成 DOCKER」要把 {@code log_path} 真正清成 NULL —— 否则被 CHECK 拒掉，
 * 而错误离原因很远；M12 的 {@code alert_rule} 踩过同款）。
 *
 * <h2>⚠️ 字符集的库层第二道</h2>
 * <p>{@code ck_log_source_*_charset} / {@code ck_log_source_path_shape} 是防绕过的第二道
 * （应用层的值对象是主判）——本层<strong>不做</strong>校验（校验只在领域值对象，
 * 两处各写一遍必然分叉）。
 */
@Table(value = "log_source", schema = "observability")
public class LogSourceEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 服务器标识 */
    private Long serverId;

    /** 源名（同一服务器内唯一） */
    private String name;

    /** 类型（{@code SourceKind.name()}） */
    private String kind;

    /** 单元名（仅 SYSTEMD，其余为 NULL） */
    private String unitName;

    /** 文件路径（仅 FILE，其余为 NULL） */
    private String logPath;

    /** 容器名（仅 DOCKER，其余为 NULL） */
    private String containerName;

    /** 采集间隔（秒） */
    private Integer intervalSeconds;

    /** 可选多行合并正则 */
    private String multilinePattern;

    /** 是否启用 */
    private Boolean enabled;

    /** 乐观锁版本 */
    private Long version;

    /** 创建人 */
    private String createdBy;

    /** 创建时刻 */
    private Instant createdAt;

    /** 更新人 */
    private String updatedBy;

    /** 更新时刻 */
    private Instant updatedAt;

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

    /** @return 服务器标识 */
    public Long getServerId() {
        return serverId;
    }

    /** @param serverId 服务器标识 */
    public void setServerId(Long serverId) {
        this.serverId = serverId;
    }

    /** @return 源名 */
    public String getName() {
        return name;
    }

    /** @param name 源名 */
    public void setName(String name) {
        this.name = name;
    }

    /** @return 类型 */
    public String getKind() {
        return kind;
    }

    /** @param kind 类型 */
    public void setKind(String kind) {
        this.kind = kind;
    }

    /** @return 单元名 */
    public String getUnitName() {
        return unitName;
    }

    /** @param unitName 单元名 */
    public void setUnitName(String unitName) {
        this.unitName = unitName;
    }

    /** @return 文件路径 */
    public String getLogPath() {
        return logPath;
    }

    /** @param logPath 文件路径 */
    public void setLogPath(String logPath) {
        this.logPath = logPath;
    }

    /** @return 容器名 */
    public String getContainerName() {
        return containerName;
    }

    /** @param containerName 容器名 */
    public void setContainerName(String containerName) {
        this.containerName = containerName;
    }

    /** @return 采集间隔（秒） */
    public Integer getIntervalSeconds() {
        return intervalSeconds;
    }

    /** @param intervalSeconds 采集间隔（秒） */
    public void setIntervalSeconds(Integer intervalSeconds) {
        this.intervalSeconds = intervalSeconds;
    }

    /** @return 多行合并正则 */
    public String getMultilinePattern() {
        return multilinePattern;
    }

    /** @param multilinePattern 多行合并正则 */
    public void setMultilinePattern(String multilinePattern) {
        this.multilinePattern = multilinePattern;
    }

    /** @return 是否启用 */
    public Boolean getEnabled() {
        return enabled;
    }

    /** @param enabled 是否启用 */
    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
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

    /** @return 创建时刻 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 创建时刻 */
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

    /** @return 更新时刻 */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** @param updatedAt 更新时刻 */
    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}

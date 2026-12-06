package com.nexora.deployment.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 部署目标持久化实体，对应 {@code devops.deployment_target}（{@code V1500}）。
 *
 * <p>⚠️ `serverId` 是 <strong>M10 的 id</strong>，只存 id、不建跨模块外键
 * （AGENTS.md：模块自持数据库对象）。悬空引用由执行期显式报错兜底。
 */
@Table(value = "deployment_target", schema = "devops")
public class DeployTargetEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 环境 */
    private Long environmentId;

    /** M10 服务器 */
    private Long serverId;

    /** 所属项目（可空） */
    private Long projectId;

    /** 名称（同环境内唯一，软删后释放） */
    private String name;

    /** 部署目录 */
    private String deployPath;

    /** 前置检查命令（可空） */
    private String preCheckCommand;

    /** 备份命令（可空） */
    private String backupCommand;

    /** 部署命令（必有） */
    private String deployCommand;

    /** 健康检查命令（可空） */
    private String healthCheckCommand;

    /** 回滚命令（可空） */
    private String rollbackCommand;

    /** 健康检查重试 */
    private Integer healthCheckRetries;

    /** 健康检查间隔（秒） */
    private Integer healthCheckIntervalSeconds;

    /** 启用态 */
    private Boolean enabled;

    /** 乐观锁版本 */
    private Long version;

    /** 创建时间 */
    private Instant createdAt;

    /** 更新时间 */
    private Instant updatedAt;

    /** 软删时间 */
    private Instant deletedAt;

    /** @return 标识 */
    public Long getId() {
        return id;
    }

    /** @param id 标识 */
    public void setId(Long id) {
        this.id = id;
    }

    /** @return 租户 */
    public Long getTenantId() {
        return tenantId;
    }

    /** @param tenantId 租户 */
    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    /** @return 环境 */
    public Long getEnvironmentId() {
        return environmentId;
    }

    /** @param environmentId 环境 */
    public void setEnvironmentId(Long environmentId) {
        this.environmentId = environmentId;
    }

    /** @return 服务器 */
    public Long getServerId() {
        return serverId;
    }

    /** @param serverId 服务器 */
    public void setServerId(Long serverId) {
        this.serverId = serverId;
    }

    public Long getProjectId() {
        return projectId;
    }

    public void setProjectId(Long projectId) {
        this.projectId = projectId;
    }

    /** @return 名称 */
    public String getName() {
        return name;
    }

    /** @param name 名称 */
    public void setName(String name) {
        this.name = name;
    }

    /** @return 部署目录 */
    public String getDeployPath() {
        return deployPath;
    }

    /** @param deployPath 部署目录 */
    public void setDeployPath(String deployPath) {
        this.deployPath = deployPath;
    }

    /** @return 前置检查命令 */
    public String getPreCheckCommand() {
        return preCheckCommand;
    }

    /** @param preCheckCommand 前置检查命令 */
    public void setPreCheckCommand(String preCheckCommand) {
        this.preCheckCommand = preCheckCommand;
    }

    /** @return 备份命令 */
    public String getBackupCommand() {
        return backupCommand;
    }

    /** @param backupCommand 备份命令 */
    public void setBackupCommand(String backupCommand) {
        this.backupCommand = backupCommand;
    }

    /** @return 部署命令 */
    public String getDeployCommand() {
        return deployCommand;
    }

    /** @param deployCommand 部署命令 */
    public void setDeployCommand(String deployCommand) {
        this.deployCommand = deployCommand;
    }

    /** @return 健康检查命令 */
    public String getHealthCheckCommand() {
        return healthCheckCommand;
    }

    /** @param healthCheckCommand 健康检查命令 */
    public void setHealthCheckCommand(String healthCheckCommand) {
        this.healthCheckCommand = healthCheckCommand;
    }

    /** @return 回滚命令 */
    public String getRollbackCommand() {
        return rollbackCommand;
    }

    /** @param rollbackCommand 回滚命令 */
    public void setRollbackCommand(String rollbackCommand) {
        this.rollbackCommand = rollbackCommand;
    }

    /** @return 健康检查重试 */
    public Integer getHealthCheckRetries() {
        return healthCheckRetries;
    }

    /** @param healthCheckRetries 健康检查重试 */
    public void setHealthCheckRetries(Integer healthCheckRetries) {
        this.healthCheckRetries = healthCheckRetries;
    }

    /** @return 健康检查间隔 */
    public Integer getHealthCheckIntervalSeconds() {
        return healthCheckIntervalSeconds;
    }

    /** @param healthCheckIntervalSeconds 健康检查间隔 */
    public void setHealthCheckIntervalSeconds(Integer healthCheckIntervalSeconds) {
        this.healthCheckIntervalSeconds = healthCheckIntervalSeconds;
    }

    /** @return 启用态 */
    public Boolean getEnabled() {
        return enabled;
    }

    /** @param enabled 启用态 */
    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    /** @return 版本 */
    public Long getVersion() {
        return version;
    }

    /** @param version 版本 */
    public void setVersion(Long version) {
        this.version = version;
    }

    /** @return 创建时间 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 创建时间 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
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

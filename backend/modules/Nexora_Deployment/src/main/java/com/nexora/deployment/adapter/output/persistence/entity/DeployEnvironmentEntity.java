package com.nexora.deployment.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 环境持久化实体，对应 {@code devops.deployment_environment}（{@code V1500}）。
 *
 * <p>⚠️ 本表<strong>没有</strong> `deleted_at`：环境不可删（{@code 02} §2.3）。
 * 因此也没有「软删后释放名字」的部分唯一索引 —— 用的是普通唯一索引
 * （{@code uk_deploy_env_name}）。
 */
@Table(value = "deployment_environment", schema = "devops")
public class DeployEnvironmentEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 名称（租户内唯一） */
    private String name;

    /** 保护级别（`NORMAL` / `PROTECTED`） */
    private String protectionLevel;

    /** 描述（可空） */
    private String description;

    /** 乐观锁版本 */
    private Long version;

    /** 创建时间 */
    private Instant createdAt;

    /** 更新时间 */
    private Instant updatedAt;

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

    /** @return 名称 */
    public String getName() {
        return name;
    }

    /** @param name 名称 */
    public void setName(String name) {
        this.name = name;
    }

    /** @return 保护级别 */
    public String getProtectionLevel() {
        return protectionLevel;
    }

    /** @param protectionLevel 保护级别 */
    public void setProtectionLevel(String protectionLevel) {
        this.protectionLevel = protectionLevel;
    }

    /** @return 描述 */
    public String getDescription() {
        return description;
    }

    /** @param description 描述 */
    public void setDescription(String description) {
        this.description = description;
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
}

package com.nexora.cicd.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 仓库持久化实体，对应 {@code devops.ci_repository}（{@code V1400}）。
 *
 * <p>⚠️ 枚举列（{@code provider_kind}）存**字符串**（库层 CHECK 按字符串校验——照 M17）。
 */
@Table(value = "ci_repository", schema = "devops")
public class CiRepositoryEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 名称（租户内唯一，软删后释放） */
    private String name;

    /** 提供商（GITEA / GITLAB / GITHUB） */
    private String providerKind;

    /** 地址（https 强约束——库层 CHECK） */
    private String repoUrl;

    /** 默认分支 */
    private String defaultBranch;

    /** webhook token 的**哈希**（只存哈希——库层形状 CHECK 防存明文） */
    private String webhookTokenHash;

    /** checkout 密钥键名（可空；创建后不可改） */
    private String checkoutSecretKey;

    /** 启用态 */
    private Boolean enabled;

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

    /** @return 提供商 */
    public String getProviderKind() {
        return providerKind;
    }

    /** @param providerKind 提供商 */
    public void setProviderKind(String providerKind) {
        this.providerKind = providerKind;
    }

    /** @return 地址 */
    public String getRepoUrl() {
        return repoUrl;
    }

    /** @param repoUrl 地址 */
    public void setRepoUrl(String repoUrl) {
        this.repoUrl = repoUrl;
    }

    /** @return 默认分支 */
    public String getDefaultBranch() {
        return defaultBranch;
    }

    /** @param defaultBranch 默认分支 */
    public void setDefaultBranch(String defaultBranch) {
        this.defaultBranch = defaultBranch;
    }

    /** @return token 哈希 */
    public String getWebhookTokenHash() {
        return webhookTokenHash;
    }

    /** @param webhookTokenHash token 哈希 */
    public void setWebhookTokenHash(String webhookTokenHash) {
        this.webhookTokenHash = webhookTokenHash;
    }

    /** @return checkout 密钥键名 */
    public String getCheckoutSecretKey() {
        return checkoutSecretKey;
    }

    /** @param checkoutSecretKey checkout 密钥键名 */
    public void setCheckoutSecretKey(String checkoutSecretKey) {
        this.checkoutSecretKey = checkoutSecretKey;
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

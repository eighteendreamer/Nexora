package com.nexora.database.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 数据库凭据持久化实体，对应 {@code infra.database_credential}（{@code V1700}）。
 *
 * <p>⚠️ {@code encryptedSecret} <strong>永不出现在任何响应里</strong>（{@code 01} D113）——
 * 它是仓储与 {@code JdbcDatabaseAccessAdapter} 之间的内部值。
 */
@Table(value = "database_credential", schema = "infra")
public class DatabaseCredentialEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 连接标识（1:1 —— 部分唯一索引保证） */
    private Long connectionId;

    /** 账号名（明文——它不是秘密） */
    private String username;

    /** 密文（v<keyVersion>:base64(nonce||ciphertext||tag)） */
    private String encryptedSecret;

    /** 主密钥版本 */
    private String keyVersion;

    /** 轮换计数 */
    private Integer rotationNo;

    /** 乐观锁版本 */
    private Long version;

    /** 创建人 */
    private String createdBy;

    /** 创建时间 */
    private Instant createdAt;

    /** 更新人 */
    private String updatedBy;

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

    /** @return 租户标识 */
    public Long getTenantId() {
        return tenantId;
    }

    /** @param tenantId 租户标识 */
    public void setTenantId(Long tenantId) {
        this.tenantId = tenantId;
    }

    /** @return 连接标识 */
    public Long getConnectionId() {
        return connectionId;
    }

    /** @param connectionId 连接标识 */
    public void setConnectionId(Long connectionId) {
        this.connectionId = connectionId;
    }

    /** @return 账号名 */
    public String getUsername() {
        return username;
    }

    /** @param username 账号名 */
    public void setUsername(String username) {
        this.username = username;
    }

    /** @return 密文 */
    public String getEncryptedSecret() {
        return encryptedSecret;
    }

    /** @param encryptedSecret 密文 */
    public void setEncryptedSecret(String encryptedSecret) {
        this.encryptedSecret = encryptedSecret;
    }

    /** @return 主密钥版本 */
    public String getKeyVersion() {
        return keyVersion;
    }

    /** @param keyVersion 主密钥版本 */
    public void setKeyVersion(String keyVersion) {
        this.keyVersion = keyVersion;
    }

    /** @return 轮换计数 */
    public Integer getRotationNo() {
        return rotationNo;
    }

    /** @param rotationNo 轮换计数 */
    public void setRotationNo(Integer rotationNo) {
        this.rotationNo = rotationNo;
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

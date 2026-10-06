package com.nexora.server.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 服务器凭据持久化实体，对应 {@code infra.server_credential}（{@code V1000}）。
 *
 * <p>⚠️ <strong>{@code encryptedSecret} 是密文</strong>，不是明文 ——
 * 加解密由 {@code infrastructure} 层的 {@code ServerSecretPort} 实现负责。
 * <strong>本实体永远不持有明文。</strong>
 *
 * <p>⚠️ <strong>库层 {@code ck_server_credential_secret_prefix} 要求密文以
 * {@code v<数字>:} 开头</strong> —— 它拦住「忘了加密、把明文存进去了」这类事故。
 * 这类事故<strong>不报错</strong>，只有 dump 数据库时才发现。
 */
@Table(value = "server_credential", schema = "infra")
public class ServerCredentialEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户标识 */
    private Long tenantId;

    /** 名称 */
    private String name;

    /** 类型（SSH_KEY / PASSWORD） */
    private String type;

    /** 密文（v<版本>:base64(nonce||ct||tag)） */
    private String encryptedSecret;

    /** 主密钥版本 */
    private String keyVersion;

    /** 公钥指纹，PASSWORD 时为 null */
    private String fingerprint;

    /** 轮换次数 */
    private Integer rotationNo;

    /** 状态（ACTIVE / RETIRED） */
    private String status;

    /** 乐观锁版本 */
    private Long version;

    /** 创建时间 */
    private Instant createdAt;

    /** 创建人 */
    private String createdBy;

    /** 更新时间 */
    private Instant updatedAt;

    /** 更新人 */
    private String updatedBy;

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
     * 取名称。
     *
     * @return 名称
     */
    public String getName() {
        return name;
    }

    /**
     * 设名称。
     *
     * @param name 名称
     */
    public void setName(String name) {
        this.name = name;
    }

    /**
     * 取类型（SSH_KEY / PASSWORD）。
     *
     * @return 类型（SSH_KEY / PASSWORD）
     */
    public String getType() {
        return type;
    }

    /**
     * 设类型（SSH_KEY / PASSWORD）。
     *
     * @param type 类型（SSH_KEY / PASSWORD）
     */
    public void setType(String type) {
        this.type = type;
    }

    /**
     * 取密文（v<版本>:base64(nonce||ct||tag)）。
     *
     * @return 密文（v<版本>:base64(nonce||ct||tag)）
     */
    public String getEncryptedSecret() {
        return encryptedSecret;
    }

    /**
     * 设密文（v<版本>:base64(nonce||ct||tag)）。
     *
     * @param encryptedSecret 密文（v<版本>:base64(nonce||ct||tag)）
     */
    public void setEncryptedSecret(String encryptedSecret) {
        this.encryptedSecret = encryptedSecret;
    }

    /**
     * 取主密钥版本。
     *
     * @return 主密钥版本
     */
    public String getKeyVersion() {
        return keyVersion;
    }

    /**
     * 设主密钥版本。
     *
     * @param keyVersion 主密钥版本
     */
    public void setKeyVersion(String keyVersion) {
        this.keyVersion = keyVersion;
    }

    /**
     * 取公钥指纹，PASSWORD 时为 null。
     *
     * @return 公钥指纹，PASSWORD 时为 null
     */
    public String getFingerprint() {
        return fingerprint;
    }

    /**
     * 设公钥指纹，PASSWORD 时为 null。
     *
     * @param fingerprint 公钥指纹，PASSWORD 时为 null
     */
    public void setFingerprint(String fingerprint) {
        this.fingerprint = fingerprint;
    }

    /**
     * 取轮换次数。
     *
     * @return 轮换次数
     */
    public Integer getRotationNo() {
        return rotationNo;
    }

    /**
     * 设轮换次数。
     *
     * @param rotationNo 轮换次数
     */
    public void setRotationNo(Integer rotationNo) {
        this.rotationNo = rotationNo;
    }

    /**
     * 取状态（ACTIVE / RETIRED）。
     *
     * @return 状态（ACTIVE / RETIRED）
     */
    public String getStatus() {
        return status;
    }

    /**
     * 设状态（ACTIVE / RETIRED）。
     *
     * @param status 状态（ACTIVE / RETIRED）
     */
    public void setStatus(String status) {
        this.status = status;
    }

    /**
     * 取乐观锁版本。
     *
     * @return 乐观锁版本
     */
    public Long getVersion() {
        return version;
    }

    /**
     * 设乐观锁版本。
     *
     * @param version 乐观锁版本
     */
    public void setVersion(Long version) {
        this.version = version;
    }

    /**
     * 取创建时间。
     *
     * @return 创建时间
     */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /**
     * 设创建时间。
     *
     * @param createdAt 创建时间
     */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    /**
     * 取创建人。
     *
     * @return 创建人
     */
    public String getCreatedBy() {
        return createdBy;
    }

    /**
     * 设创建人。
     *
     * @param createdBy 创建人
     */
    public void setCreatedBy(String createdBy) {
        this.createdBy = createdBy;
    }

    /**
     * 取更新时间。
     *
     * @return 更新时间
     */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /**
     * 设更新时间。
     *
     * @param updatedAt 更新时间
     */
    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    /**
     * 取更新人。
     *
     * @return 更新人
     */
    public String getUpdatedBy() {
        return updatedBy;
    }

    /**
     * 设更新人。
     *
     * @param updatedBy 更新人
     */
    public void setUpdatedBy(String updatedBy) {
        this.updatedBy = updatedBy;
    }

}

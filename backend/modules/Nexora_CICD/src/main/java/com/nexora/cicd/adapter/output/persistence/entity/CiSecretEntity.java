package com.nexora.cicd.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/** 秘密持久化实体，对应 {@code devops.ci_secret}（{@code V1400} —— 硬删、行内轮换）。 */
@Table(value = "ci_secret", schema = "devops")
public class CiSecretEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** 作用域（可空 = 租户级） */
    private Long pipelineId;

    /** 键名 */
    private String secretKey;

    /** **密文**（库层 CHECK：`^v[0-9]+:` 前缀——防存明文） */
    private String encryptedValue;

    /** 加密密钥版本 */
    private String keyVersion;

    /** 轮换号 */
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

    /** @return 作用域 */
    public Long getPipelineId() {
        return pipelineId;
    }

    /** @param pipelineId 作用域 */
    public void setPipelineId(Long pipelineId) {
        this.pipelineId = pipelineId;
    }

    /** @return 键名 */
    public String getSecretKey() {
        return secretKey;
    }

    /** @param secretKey 键名 */
    public void setSecretKey(String secretKey) {
        this.secretKey = secretKey;
    }

    /** @return 密文 */
    public String getEncryptedValue() {
        return encryptedValue;
    }

    /** @param encryptedValue 密文 */
    public void setEncryptedValue(String encryptedValue) {
        this.encryptedValue = encryptedValue;
    }

    /** @return 密钥版本 */
    public String getKeyVersion() {
        return keyVersion;
    }

    /** @param keyVersion 密钥版本 */
    public void setKeyVersion(String keyVersion) {
        this.keyVersion = keyVersion;
    }

    /** @return 轮换号 */
    public Integer getRotationNo() {
        return rotationNo;
    }

    /** @param rotationNo 轮换号 */
    public void setRotationNo(Integer rotationNo) {
        this.rotationNo = rotationNo;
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
}

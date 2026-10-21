package com.nexora.ai.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/**
 * 模型配置（{@code platform.ai_provider}，平台级）。
 *
 * <p>⚠️ {@code encryptedApiKey} 是**密文**（Core 的 {@code SecretCipher} 产出），不是明文 ——
 * 任何地方都不该把它解密后放进日志。
 */
@Table(value = "ai_provider", schema = "platform")
public class AiProviderEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户（恒 0 —— 平台级） */
    private Long tenantId;

    /** 编码 */
    private String code;

    /** 协议种类 */
    private String kind;

    /** 基地址 */
    private String baseUrl;

    /** 模型名 */
    private String model;

    /** 密文密钥 */
    private String encryptedApiKey;

    /** 超时（秒） */
    private Integer timeoutSeconds;

    /** 输出上限 */
    private Integer maxOutputTokens;

    /** 是否支持 json_schema */
    private Boolean supportsJsonSchema;

    /** 启用态 */
    private Boolean enabled;

    /** 版本 */
    private Long version;

    /** 创建 */
    private Instant createdAt;

    /** 更新 */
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

    /** @return 编码 */
    public String getCode() {
        return code;
    }

    /** @param code 编码 */
    public void setCode(String code) {
        this.code = code;
    }

    /** @return 协议种类 */
    public String getKind() {
        return kind;
    }

    /** @param kind 协议种类 */
    public void setKind(String kind) {
        this.kind = kind;
    }

    /** @return 基地址 */
    public String getBaseUrl() {
        return baseUrl;
    }

    /** @param baseUrl 基地址 */
    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    /** @return 模型名 */
    public String getModel() {
        return model;
    }

    /** @param model 模型名 */
    public void setModel(String model) {
        this.model = model;
    }

    /** @return 密文密钥 */
    public String getEncryptedApiKey() {
        return encryptedApiKey;
    }

    /** @param encryptedApiKey 密文密钥 */
    public void setEncryptedApiKey(String encryptedApiKey) {
        this.encryptedApiKey = encryptedApiKey;
    }

    /** @return 超时（秒） */
    public Integer getTimeoutSeconds() {
        return timeoutSeconds;
    }

    /** @param timeoutSeconds 超时 */
    public void setTimeoutSeconds(Integer timeoutSeconds) {
        this.timeoutSeconds = timeoutSeconds;
    }

    /** @return 输出上限 */
    public Integer getMaxOutputTokens() {
        return maxOutputTokens;
    }

    /** @param maxOutputTokens 输出上限 */
    public void setMaxOutputTokens(Integer maxOutputTokens) {
        this.maxOutputTokens = maxOutputTokens;
    }

    /** @return 是否支持 json_schema */
    public Boolean getSupportsJsonSchema() {
        return supportsJsonSchema;
    }

    /** @param supportsJsonSchema 是否支持 */
    public void setSupportsJsonSchema(Boolean supportsJsonSchema) {
        this.supportsJsonSchema = supportsJsonSchema;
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

    /** @return 创建 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 创建 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    /** @return 更新 */
    public Instant getUpdatedAt() {
        return updatedAt;
    }

    /** @param updatedAt 更新 */
    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}

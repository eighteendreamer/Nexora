package com.nexora.ai.adapter.output.persistence.entity;

import com.mybatisflex.annotation.Id;
import com.mybatisflex.annotation.KeyType;
import com.mybatisflex.annotation.Table;
import java.time.Instant;

/** 调用记录（{@code platform.ai_invocation}，append-only）。 */
@Table(value = "ai_invocation", schema = "platform")
public class AiInvocationEntity {

    /** 标识 */
    @Id(keyType = KeyType.Auto)
    private Long id;

    /** 租户 */
    private Long tenantId;

    /** provider 标识 */
    private Long providerId;

    /** provider 编码快照 */
    private String providerCode;

    /** 模型快照 */
    private String model;

    /** 用途 */
    private String purpose;

    /** 状态 */
    private String status;

    /** 输入 token */
    private Integer promptTokens;

    /** 输出 token */
    private Integer completionTokens;

    /** 是否估算 */
    private Boolean tokensEstimated;

    /** 延迟（毫秒） */
    private Integer latencyMs;

    /** 错误码 */
    private String errorCode;

    /** 请求摘要 */
    private String requestDigest;

    /** 创建 */
    private Instant createdAt;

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

    /** @return provider 标识 */
    public Long getProviderId() {
        return providerId;
    }

    /** @param providerId provider 标识 */
    public void setProviderId(Long providerId) {
        this.providerId = providerId;
    }

    /** @return provider 编码快照 */
    public String getProviderCode() {
        return providerCode;
    }

    /** @param providerCode provider 编码快照 */
    public void setProviderCode(String providerCode) {
        this.providerCode = providerCode;
    }

    /** @return 模型快照 */
    public String getModel() {
        return model;
    }

    /** @param model 模型快照 */
    public void setModel(String model) {
        this.model = model;
    }

    /** @return 用途 */
    public String getPurpose() {
        return purpose;
    }

    /** @param purpose 用途 */
    public void setPurpose(String purpose) {
        this.purpose = purpose;
    }

    /** @return 状态 */
    public String getStatus() {
        return status;
    }

    /** @param status 状态 */
    public void setStatus(String status) {
        this.status = status;
    }

    /** @return 输入 token */
    public Integer getPromptTokens() {
        return promptTokens;
    }

    /** @param promptTokens 输入 token */
    public void setPromptTokens(Integer promptTokens) {
        this.promptTokens = promptTokens;
    }

    /** @return 输出 token */
    public Integer getCompletionTokens() {
        return completionTokens;
    }

    /** @param completionTokens 输出 token */
    public void setCompletionTokens(Integer completionTokens) {
        this.completionTokens = completionTokens;
    }

    /** @return 是否估算 */
    public Boolean getTokensEstimated() {
        return tokensEstimated;
    }

    /** @param tokensEstimated 是否估算 */
    public void setTokensEstimated(Boolean tokensEstimated) {
        this.tokensEstimated = tokensEstimated;
    }

    /** @return 延迟 */
    public Integer getLatencyMs() {
        return latencyMs;
    }

    /** @param latencyMs 延迟 */
    public void setLatencyMs(Integer latencyMs) {
        this.latencyMs = latencyMs;
    }

    /** @return 错误码 */
    public String getErrorCode() {
        return errorCode;
    }

    /** @param errorCode 错误码 */
    public void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
    }

    /** @return 请求摘要 */
    public String getRequestDigest() {
        return requestDigest;
    }

    /** @param requestDigest 请求摘要 */
    public void setRequestDigest(String requestDigest) {
        this.requestDigest = requestDigest;
    }

    /** @return 创建 */
    public Instant getCreatedAt() {
        return createdAt;
    }

    /** @param createdAt 创建 */
    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}

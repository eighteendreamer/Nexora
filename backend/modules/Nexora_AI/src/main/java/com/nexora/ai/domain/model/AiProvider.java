package com.nexora.ai.domain.model;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;

/**
 * 模型配置聚合（{@code 02} §4.1 —— <b>平台级</b>，{@code tenantId} 恒 0）。
 *
 * <h2>⚠️ 密钥只以<b>密文</b>形式出现在本类里</h2>
 * <p>字段叫 {@code encryptedApiKey} 而不是 {@code apiKey}：
 * 领域对象**从不持有明文**（明文只在应用层的两个瞬间存在：接收请求、发请求前解密）。
 * 这样「谁把它写进日志」这件事在类型上就无从发生。
 *
 * <h2>⚠️ 没有 {@code clearApiKey} 之外的「顺手清空」</h2>
 * <p>形状保证（{@code MEMORY.md} 1.8④）：要清空必须显式调 {@link #clearApiKey}，
 * 不存在「传 null 就清空」的便捷方法 —— 后者会让「没传」与「要清空」混成一个。
 */
public final class AiProvider {

    /** 超时下限（秒）。 */
    public static final int MIN_TIMEOUT_SECONDS = 1;

    /** 超时上限（秒）。 */
    public static final int MAX_TIMEOUT_SECONDS = 120;

    /** 输出 token 下限。 */
    public static final int MIN_OUTPUT_TOKENS = 1;

    /** 输出 token 上限。 */
    public static final int MAX_OUTPUT_TOKENS = 32_768;

    private final Long id;
    private final long tenantId;
    private final ProviderCode code;
    private final AiProviderKind kind;
    private final BaseUrl baseUrl;
    private final ModelName model;
    private final String encryptedApiKey;
    private final int timeoutSeconds;
    private final int maxOutputTokens;
    private final boolean supportsJsonSchema;
    private final boolean enabled;
    private final long version;
    private final Instant createdAt;
    private final Instant updatedAt;

    @SuppressWarnings("ParameterNumber")
    private AiProvider(
            Long id,
            long tenantId,
            ProviderCode code,
            AiProviderKind kind,
            BaseUrl baseUrl,
            ModelName model,
            String encryptedApiKey,
            int timeoutSeconds,
            int maxOutputTokens,
            boolean supportsJsonSchema,
            boolean enabled,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.code = code;
        this.kind = kind;
        this.baseUrl = baseUrl;
        this.model = model;
        this.encryptedApiKey = encryptedApiKey;
        this.timeoutSeconds = timeoutSeconds;
        this.maxOutputTokens = maxOutputTokens;
        this.supportsJsonSchema = supportsJsonSchema;
        this.enabled = enabled;
        this.version = version;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    /**
     * 新建（未落库）。
     *
     * @param code               编码
     * @param baseUrl            基地址
     * @param model              模型名
     * @param encryptedApiKey    密文密钥（可空 —— 本地 Ollama 不需要）
     * @param timeoutSeconds     超时
     * @param maxOutputTokens    输出上限
     * @param supportsJsonSchema 是否支持 {@code json_schema}
     * @param now                时间
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static AiProvider create(
            ProviderCode code,
            BaseUrl baseUrl,
            ModelName model,
            String encryptedApiKey,
            int timeoutSeconds,
            int maxOutputTokens,
            boolean supportsJsonSchema,
            Instant now) {
        return new AiProvider(
                null, 0L, code, AiProviderKind.OPENAI_COMPATIBLE, baseUrl, model,
                normalizeKey(encryptedApiKey), requireTimeout(timeoutSeconds),
                requireMaxTokens(maxOutputTokens), supportsJsonSchema, true, 0L, now, now);
    }

    /**
     * 从持久化恢复。
     *
     * @param id                 标识
     * @param tenantId           租户（恒 0）
     * @param code               编码
     * @param kind               协议种类
     * @param baseUrl            基地址
     * @param model              模型名
     * @param encryptedApiKey    密文密钥
     * @param timeoutSeconds     超时
     * @param maxOutputTokens    输出上限
     * @param supportsJsonSchema 是否支持 json_schema
     * @param enabled            启用态
     * @param version            版本
     * @param createdAt          创建
     * @param updatedAt          更新
     * @return 聚合
     */
    @SuppressWarnings("ParameterNumber")
    public static AiProvider restore(
            Long id,
            long tenantId,
            ProviderCode code,
            AiProviderKind kind,
            BaseUrl baseUrl,
            ModelName model,
            String encryptedApiKey,
            int timeoutSeconds,
            int maxOutputTokens,
            boolean supportsJsonSchema,
            boolean enabled,
            long version,
            Instant createdAt,
            Instant updatedAt) {
        return new AiProvider(
                id, tenantId, code, kind, baseUrl, model, encryptedApiKey, timeoutSeconds,
                maxOutputTokens, supportsJsonSchema, enabled, version, createdAt, updatedAt);
    }

    /**
     * 改设置（⚠️ **不碰密钥**）。
     *
     * @param newBaseUrl            新基地址
     * @param newModel              新模型
     * @param newTimeoutSeconds     新超时
     * @param newMaxOutputTokens    新输出上限
     * @param newSupportsJsonSchema 新能力标记
     * @param now                   时间
     * @return 新实例
     */
    @SuppressWarnings("ParameterNumber")
    public AiProvider changeSettings(
            BaseUrl newBaseUrl,
            ModelName newModel,
            int newTimeoutSeconds,
            int newMaxOutputTokens,
            boolean newSupportsJsonSchema,
            Instant now) {
        return new AiProvider(
                id, tenantId, code, kind, newBaseUrl, newModel, encryptedApiKey,
                requireTimeout(newTimeoutSeconds), requireMaxTokens(newMaxOutputTokens),
                newSupportsJsonSchema, enabled, version, createdAt, now);
    }

    /**
     * 换密钥。
     *
     * @param newEncryptedApiKey 新密文（非空）
     * @param now                时间
     * @return 新实例
     */
    public AiProvider changeApiKey(String newEncryptedApiKey, Instant now) {
        if (newEncryptedApiKey == null || newEncryptedApiKey.isBlank()) {
            throw new NexoraException(
                    AiErrorCode.AI_PROVIDER_NOT_FOUND, "换密钥必须提供新密钥（清空请用 clearApiKey）");
        }
        return new AiProvider(
                id, tenantId, code, kind, baseUrl, model, newEncryptedApiKey, timeoutSeconds,
                maxOutputTokens, supportsJsonSchema, enabled, version, createdAt, now);
    }

    /**
     * 清空密钥（本地 Ollama 一类不需要密钥的场景）。
     *
     * @param now 时间
     * @return 新实例
     */
    public AiProvider clearApiKey(Instant now) {
        return new AiProvider(
                id, tenantId, code, kind, baseUrl, model, null, timeoutSeconds, maxOutputTokens,
                supportsJsonSchema, enabled, version, createdAt, now);
    }

    /**
     * 启停。
     *
     * @param newEnabled 启用态
     * @param now        时间
     * @return 新实例
     */
    public AiProvider changeEnabled(boolean newEnabled, Instant now) {
        return new AiProvider(
                id, tenantId, code, kind, baseUrl, model, encryptedApiKey, timeoutSeconds,
                maxOutputTokens, supportsJsonSchema, newEnabled, version, createdAt, now);
    }

    /**
     * ⚠️ 调用前的前置检查（停用的 provider 不能发起新调用）。
     *
     * @throws NexoraException 已停用（409）
     */
    public void requireUsable() {
        if (!enabled) {
            throw new NexoraException(
                    AiErrorCode.AI_PROVIDER_DISABLED, "模型配置「" + code.value() + "」已停用");
        }
    }

    /**
     * 是否配了密钥。
     *
     * @return {@code true} 表示有密文
     */
    public boolean hasApiKey() {
        return encryptedApiKey != null && !encryptedApiKey.isBlank();
    }

    /** @return 标识 */
    public Long id() {
        return id;
    }

    /** @return 租户（恒 0） */
    public long tenantId() {
        return tenantId;
    }

    /** @return 编码 */
    public ProviderCode code() {
        return code;
    }

    /** @return 协议种类 */
    public AiProviderKind kind() {
        return kind;
    }

    /** @return 基地址 */
    public BaseUrl baseUrl() {
        return baseUrl;
    }

    /** @return 模型名 */
    public ModelName model() {
        return model;
    }

    /** @return 密文密钥（⚠️ 不是明文） */
    public String encryptedApiKey() {
        return encryptedApiKey;
    }

    /** @return 超时（秒） */
    public int timeoutSeconds() {
        return timeoutSeconds;
    }

    /** @return 输出上限 */
    public int maxOutputTokens() {
        return maxOutputTokens;
    }

    /** @return 是否支持 json_schema */
    public boolean supportsJsonSchema() {
        return supportsJsonSchema;
    }

    /** @return 启用态 */
    public boolean enabled() {
        return enabled;
    }

    /** @return 版本 */
    public long version() {
        return version;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    /** @return 更新时间 */
    public Instant updatedAt() {
        return updatedAt;
    }

    private static String normalizeKey(String encrypted) {
        return encrypted == null || encrypted.isBlank() ? null : encrypted;
    }

    private static int requireTimeout(int value) {
        if (value < MIN_TIMEOUT_SECONDS || value > MAX_TIMEOUT_SECONDS) {
            throw new NexoraException(
                    AiErrorCode.AI_PROVIDER_NOT_FOUND,
                    "超时必须介于 " + MIN_TIMEOUT_SECONDS + "–" + MAX_TIMEOUT_SECONDS + " 秒，实际：" + value);
        }
        return value;
    }

    private static int requireMaxTokens(int value) {
        if (value < MIN_OUTPUT_TOKENS || value > MAX_OUTPUT_TOKENS) {
            throw new NexoraException(
                    AiErrorCode.AI_PROVIDER_NOT_FOUND,
                    "输出上限必须介于 " + MIN_OUTPUT_TOKENS + "–" + MAX_OUTPUT_TOKENS + "，实际：" + value);
        }
        return value;
    }
}

package com.nexora.ai.domain.model;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.time.Instant;

/**
 * 一次调用的事实记录（{@code 02} §4.2 —— 租户级、<b>一次写定</b>）。
 *
 * <h2>⚠️ 本类没有「改」的方法，这是刻意的</h2>
 * <p>{@code ai_invocation} 是<b>不可变事实</b>：它回答「花了多少、慢在哪、失败原因」。
 * 一旦允许改，这些答案就不再可信（`MEMORY.md` 1.8④ 形状保证）。
 * → 只有 {@link #succeeded} / {@link #failed} 两个工厂，没有 setter、没有 {@code update}。
 *
 * <h2>⚠️ {@code providerCode} 与 {@code model} 是<b>快照</b></h2>
 * <p>provider 后来改了 model 或换了 baseUrl，历史记录必须仍然反映**当时**用的什么 ——
 * 所以这里存字符串，不是存 provider 的引用。
 */
public final class AiInvocation {

    private final Long id;
    private final long tenantId;
    private final long providerId;
    private final String providerCode;
    private final String model;
    private final InvocationPurpose purpose;
    private final InvocationStatus status;
    private final TokenUsage usage;
    private final int latencyMs;
    private final String errorCode;
    private final PromptDigest requestDigest;
    private final Instant createdAt;

    @SuppressWarnings("ParameterNumber")
    private AiInvocation(
            Long id,
            long tenantId,
            long providerId,
            String providerCode,
            String model,
            InvocationPurpose purpose,
            InvocationStatus status,
            TokenUsage usage,
            int latencyMs,
            String errorCode,
            PromptDigest requestDigest,
            Instant createdAt) {
        this.id = id;
        this.tenantId = tenantId;
        this.providerId = providerId;
        this.providerCode = providerCode;
        this.model = model;
        this.purpose = purpose;
        this.status = status;
        this.usage = usage;
        this.latencyMs = latencyMs;
        this.errorCode = errorCode;
        this.requestDigest = requestDigest;
        this.createdAt = createdAt;
    }

    /**
     * 记录一次**成功**调用。
     *
     * @param tenantId     租户
     * @param provider     当时的 provider
     * @param purpose      用途
     * @param usage        用量
     * @param latencyMs    延迟
     * @param requestDigest 请求摘要
     * @param now          时间
     * @return 记录
     */
    @SuppressWarnings("ParameterNumber")
    public static AiInvocation succeeded(
            long tenantId,
            AiProvider provider,
            InvocationPurpose purpose,
            TokenUsage usage,
            int latencyMs,
            PromptDigest requestDigest,
            Instant now) {
        return new AiInvocation(
                null, tenantId, requireProviderId(provider), provider.code().value(),
                provider.model().value(), purpose, InvocationStatus.SUCCEEDED, usage,
                requireLatency(latencyMs), null, requestDigest, now);
    }

    /**
     * 记录一次**失败**调用。
     *
     * @param tenantId     租户
     * @param provider     当时的 provider
     * @param purpose      用途
     * @param usage        用量（失败也可能已经烧了 token —— 上游报错前就生成了）
     * @param latencyMs    延迟
     * @param errorCode    错误码（非空）
     * @param requestDigest 请求摘要
     * @param now          时间
     * @return 记录
     */
    @SuppressWarnings("ParameterNumber")
    public static AiInvocation failed(
            long tenantId,
            AiProvider provider,
            InvocationPurpose purpose,
            TokenUsage usage,
            int latencyMs,
            String errorCode,
            PromptDigest requestDigest,
            Instant now) {
        if (errorCode == null || errorCode.isBlank()) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "失败的调用必须带错误码");
        }
        return new AiInvocation(
                null, tenantId, requireProviderId(provider), provider.code().value(),
                provider.model().value(), purpose, InvocationStatus.FAILED, usage,
                requireLatency(latencyMs), errorCode, requestDigest, now);
    }

    /**
     * 从持久化恢复。
     *
     * @param id            标识
     * @param tenantId      租户
     * @param providerId    provider 标识
     * @param providerCode  provider 编码快照
     * @param model         模型快照
     * @param purpose       用途
     * @param status        状态
     * @param usage         用量
     * @param latencyMs     延迟
     * @param errorCode     错误码
     * @param requestDigest 摘要
     * @param createdAt     创建
     * @return 记录
     */
    @SuppressWarnings("ParameterNumber")
    public static AiInvocation restore(
            Long id,
            long tenantId,
            long providerId,
            String providerCode,
            String model,
            InvocationPurpose purpose,
            InvocationStatus status,
            TokenUsage usage,
            int latencyMs,
            String errorCode,
            PromptDigest requestDigest,
            Instant createdAt) {
        return new AiInvocation(
                id, tenantId, providerId, providerCode, model, purpose, status, usage,
                latencyMs, errorCode, requestDigest, createdAt);
    }

    /**
     * ⚠️ 一致性：成功不许有错误码、失败必须有（与库层 {@code ck_ai_invocation_error} 同源）。
     *
     * @return 是否自洽
     */
    public boolean isConsistent() {
        return status == InvocationStatus.SUCCEEDED ? errorCode == null : errorCode != null;
    }

    /** @return 标识 */
    public Long id() {
        return id;
    }

    /** @return 租户 */
    public long tenantId() {
        return tenantId;
    }

    /** @return provider 标识 */
    public long providerId() {
        return providerId;
    }

    /** @return provider 编码快照 */
    public String providerCode() {
        return providerCode;
    }

    /** @return 模型快照 */
    public String model() {
        return model;
    }

    /** @return 用途 */
    public InvocationPurpose purpose() {
        return purpose;
    }

    /** @return 状态 */
    public InvocationStatus status() {
        return status;
    }

    /** @return 用量 */
    public TokenUsage usage() {
        return usage;
    }

    /** @return 延迟（毫秒） */
    public int latencyMs() {
        return latencyMs;
    }

    /** @return 错误码（成功时为 {@code null}） */
    public String errorCode() {
        return errorCode;
    }

    /** @return 请求摘要 */
    public PromptDigest requestDigest() {
        return requestDigest;
    }

    /** @return 创建时间 */
    public Instant createdAt() {
        return createdAt;
    }

    private static long requireProviderId(AiProvider provider) {
        if (provider.id() == null) {
            // ⚠️ 程序错误：调用发生前 provider 一定已经落库（否则它的密文密钥读不出来）
            throw new IllegalStateException("记录调用前 provider 必须已落库（id 不能为空）");
        }
        return provider.id();
    }

    private static int requireLatency(int latencyMs) {
        if (latencyMs < 0) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "延迟不能为负");
        }
        return latencyMs;
    }
}

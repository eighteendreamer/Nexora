package com.nexora.ai.domain.model;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 模型服务基地址（{@code 02} §二）。
 *
 * <h2>⚠️ 为什么禁止以 {@code /} 结尾</h2>
 * <p>调用时拼的是 {@code baseUrl + "/chat/completions"}。
 * 若 baseUrl 以 {@code /} 结尾会得到 {@code https://x/v1//chat/completions} ——
 * ⚠️ **某些网关会 404，某些会正常**，于是「同一个配置在不同环境表现不同」，
 * 排查时会怀疑到网络/密钥上。→ 构造期就拒（与库层 {@code ck_ai_provider_base_url} 同源）。
 *
 * @param value 基地址
 */
public record BaseUrl(String value) {

    /** 长度上限（与库层 {@code VARCHAR(500)} 一致）。 */
    public static final int MAX_LENGTH = 500;

    /**
     * 构造（校验）。
     *
     * @param value 基地址
     */
    public BaseUrl {
        if (value == null || value.isBlank()) {
            throw new NexoraException(AiErrorCode.AI_PROVIDER_NOT_FOUND, "模型基地址不能为空");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    AiErrorCode.AI_PROVIDER_NOT_FOUND, "模型基地址最长 " + MAX_LENGTH + " 字符");
        }
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            throw new NexoraException(
                    AiErrorCode.AI_PROVIDER_NOT_FOUND, "模型基地址必须以 http:// 或 https:// 开头");
        }
        if (trimmed.endsWith("/")) {
            throw new NexoraException(
                    AiErrorCode.AI_PROVIDER_NOT_FOUND,
                    "模型基地址不能以 / 结尾（拼接路径时会出现 //，部分网关会 404）");
        }
        value = trimmed;
    }

    /**
     * 构造。
     *
     * @param value 基地址
     * @return 值对象
     */
    public static BaseUrl of(String value) {
        return new BaseUrl(value);
    }

    /**
     * 拼出完整的 chat completions 地址。
     *
     * @return 完整 URL
     */
    public String chatCompletionsUrl() {
        return value + "/chat/completions";
    }
}

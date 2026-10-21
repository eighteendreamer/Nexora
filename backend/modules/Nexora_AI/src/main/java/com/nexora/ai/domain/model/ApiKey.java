package com.nexora.ai.domain.model;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 模型服务的 API 密钥（{@code 02} §二）。
 *
 * <h2>⚠️⚠️ {@link #toString()} 必须打码</h2>
 * <p>{@code record} 的默认 {@code toString} 会把分量原样打印，而
 * {@code log.info("provider={}", provider)} 这种写法在本仓出现过多次 ——
 * 一次日志就把密钥写进了日志文件（再被 M13 的日志检索翻出来）。
 * → 这里**覆写** {@code toString}，且**不复写 {@code equals}**（值对象按内容比较，
 * 但本类实际上不会被当作 Map key）。
 *
 * <h2>⚠️ 明文只应在两个地方存在</h2>
 * <ol>
 *   <li>请求体反序列化后 → 立刻交给 {@code AiSecretPort} 加密；</li>
 *   <li>调用模型前 → 从密文解出来，用完即弃（不进缓存、不进日志、不进审计）。</li>
 * </ol>
 *
 * @param value 明文密钥
 */
public record ApiKey(String value) {

    /** 最短长度（多数 provider 的 key 都远长于它；这只是挡「明显不是 key」的输入）。 */
    public static final int MIN_LENGTH = 8;

    /**
     * 构造（校验）。
     *
     * @param value 明文密钥
     */
    public ApiKey {
        if (value == null || value.length() < MIN_LENGTH) {
            throw new NexoraException(
                    AiErrorCode.AI_PROVIDER_NOT_FOUND, "API 密钥至少 " + MIN_LENGTH + " 个字符");
        }
    }

    /**
     * 构造。
     *
     * @param value 明文密钥
     * @return 值对象
     */
    public static ApiKey of(String value) {
        return new ApiKey(value);
    }

    /**
     * ⚠️ 打码输出 —— 防止日志泄露。
     *
     * @return 固定字符串
     */
    @Override
    public String toString() {
        return "ApiKey(***)";
    }
}

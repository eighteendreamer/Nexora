package com.nexora.ai.domain.model;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * token 用量（{@code 02} §二 / `01` D2206）。
 *
 * <h2>⚠️⚠️ {@code estimated} 不是装饰</h2>
 * <p>上游响应里有 {@code usage} 就用它（`estimated = false`）；
 * 没有就按「字符数 / 4」估算（`estimated = true`）。
 * → 两者的可信度完全不同：**估算值不能用来对账**，只能用来发现「这次特别贵」。
 * 把它们混在一起（不标记）会让「本月花了多少」变成一个无法复核的数字。
 *
 * @param promptTokens     输入 token
 * @param completionTokens 输出 token
 * @param estimated        {@code true} = 估算值（上游没给 usage）
 */
public record TokenUsage(int promptTokens, int completionTokens, boolean estimated) {

    /**
     * 构造（校验）。
     *
     * @param promptTokens     输入 token
     * @param completionTokens 输出 token
     * @param estimated        是否估算
     */
    public TokenUsage {
        if (promptTokens < 0 || completionTokens < 0) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "token 数不能为负");
        }
    }

    /**
     * 精确用量（上游给了 {@code usage}）。
     *
     * @param promptTokens     输入
     * @param completionTokens 输出
     * @return 用量
     */
    public static TokenUsage exact(int promptTokens, int completionTokens) {
        return new TokenUsage(promptTokens, completionTokens, false);
    }

    /**
     * 估算用量（上游没给 {@code usage}）。
     *
     * @param promptTokens     输入
     * @param completionTokens 输出
     * @return 用量
     */
    public static TokenUsage estimated(int promptTokens, int completionTokens) {
        return new TokenUsage(promptTokens, completionTokens, true);
    }

    /**
     * 按字符数粗估（1 token ≈ 4 字符 —— 英文经验值；中文实际更费，因此**只用于兜底**）。
     *
     * @param promptChars     prompt 字符数
     * @param completionChars 输出字符数
     * @return 估算用量
     */
    public static TokenUsage approximate(int promptChars, int completionChars) {
        return estimated(Math.max(0, promptChars / 4), Math.max(0, completionChars / 4));
    }

    /**
     * 总量。
     *
     * @return 输入 + 输出
     */
    public int total() {
        return promptTokens + completionTokens;
    }
}

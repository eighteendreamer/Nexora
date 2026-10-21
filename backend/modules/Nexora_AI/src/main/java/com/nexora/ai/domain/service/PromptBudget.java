package com.nexora.ai.domain.service;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 上下文预算裁判（{@code 02} §二 / `01` D2208）。
 *
 * <h2>⚠️⚠️ 只<b>拒绝</b>，不<b>截断</b></h2>
 * <p>静默截断会让模型基于**残缺数据**给出「像是对的」结论 —— 那比报错危险得多：
 * 报错用户会删减重试；截断用户会**相信那个结论**。
 * → 本类**没有** {@code truncate} 方法，这是刻意的（`MEMORY.md` 1.8④ 形状保证）。
 *
 * <h2>⚠️ 计数按 <b>code point</b>，不按 {@code String.length()}</h2>
 * <p>{@code length()} 数的是 UTF-16 单元：一个 emoji / 生僻字算 2。
 * 按它算预算会让「全是 emoji 的日志」在字符数没超时就被拒 —— 而用户的直觉是「我才贴了一半」。
 */
public final class PromptBudget {

    private PromptBudget() {
    }

    /**
     * 计字符数（按 code point）。
     *
     * @param text 文本（可空 → 0）
     * @return code point 数
     */
    public static int count(String text) {
        return text == null ? 0 : text.codePointCount(0, text.length());
    }

    /**
     * 判是否超预算。
     *
     * @param text     文本
     * @param maxChars 上限
     * @throws NexoraException 超限（400 {@code AI_CONTEXT_TOO_LARGE}）
     */
    public static void requireWithin(String text, int maxChars) {
        int actual = count(text);
        if (actual > maxChars) {
            throw new NexoraException(
                    AiErrorCode.AI_CONTEXT_TOO_LARGE,
                    "上下文 " + actual + " 字符，超过上限 " + maxChars + "（请删减后重试）");
        }
    }

    /**
     * 把多段文本合成一段并校验总量。
     *
     * <p>⚠️ 校验的是**总量**：分开校验会让「三段各 40%」通过，合起来 120%。
     *
     * @param maxChars 上限
     * @param parts    各段
     * @return 合成后的文本（用两个换行分隔）
     * @throws NexoraException 超限
     */
    public static String joinWithin(int maxChars, String... parts) {
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            if (part == null || part.isBlank()) {
                continue;
            }
            if (builder.length() > 0) {
                builder.append("\n\n");
            }
            builder.append(part);
        }
        String joined = builder.toString();
        requireWithin(joined, maxChars);
        return joined;
    }
}

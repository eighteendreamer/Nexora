package com.nexora.ai.domain.port;

import com.nexora.ai.domain.model.TokenUsage;

/**
 * 一次模型调用的结果（端口出参）。
 *
 * @param content 模型输出的文本（⚠️ 可能是<b>不合 schema</b> 的 JSON —— 由调用方校验）
 * @param usage   token 用量（上游没给时是估算值，见 {@link TokenUsage#estimated()}）
 * @param model   上游回显的模型名（可空 —— 有些网关不回显）
 */
public record ChatResponse(String content, TokenUsage usage, String model) {

    /**
     * 构造（校验）。
     *
     * @param content 输出
     * @param usage   用量
     * @param model   模型名
     */
    public ChatResponse {
        if (content == null) {
            throw new IllegalArgumentException("模型输出不能为 null（空字符串可以）");
        }
        if (usage == null) {
            throw new IllegalArgumentException("必须给出 token 用量（可估算，但不能缺）");
        }
    }

    /**
     * 输出是否为空（⚠️ 空输出**不是**成功：它等于「模型没答」）。
     *
     * @return {@code true} 表示空白
     */
    public boolean isBlank() {
        return content.isBlank();
    }
}

package com.nexora.ai.domain.model;

/**
 * Provider 协议种类（{@code 01} D2201 —— **v1 只有一种**）。
 *
 * <h2>⚠️ 为什么只有一个值还要做成枚举</h2>
 * <p>因为「将来要加」是**确定会发生的**（§32 列了 5 类），
 * 而把 {@code kind} 写成字符串会让「加第二种」变成「散落在各处的 if」。
 * 做成枚举 + 库层 CHECK，加值时会有**两处编译/运行期提醒**：
 * 枚举的 switch、库层约束。
 *
 * <p>⚠️ 加值时**必须**同时改：本枚举、`V2200` 的 {@code ck_ai_provider_kind}、
 * `00` §3.1、`08`（参考项目）、以及 `09` 的 2218 守卫（它会红）。
 */
public enum AiProviderKind {

    /**
     * OpenAI 兼容协议（{@code POST {baseUrl}/chat/completions}）。
     *
     * <p>覆盖：OpenAI / DeepSeek / 通义（DashScope 兼容模式）/ Moonshot / 智谱 /
     * Ollama / vLLM / LM Studio / 任何自建 OpenAI 兼容网关。
     */
    OPENAI_COMPATIBLE
}

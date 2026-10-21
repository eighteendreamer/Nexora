package com.nexora.ai.domain.port;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.List;

/**
 * 一次模型调用请求（端口入参）。
 *
 * <h2>⚠️ {@code jsonSchema} 与 {@code responseFormat} 的搭配</h2>
 * <p>{@code JSON_SCHEMA} 时 {@code jsonSchema} **必须**非空（否则 provider 会 400，
 * 而错误信息通常是「schema 缺失」—— 与我们自己的 bug 混在一起，很难定位）；
 * 其余档位时它**必须**为空（传了会被某些网关拒）。
 * → 在构造器里互锁，而不是留给适配器「看情况」。
 *
 * @param messages       消息列表（非空）
 * @param maxOutputTokens 输出上限
 * @param responseFormat 结构化档位
 * @param jsonSchema     JSON Schema 文本（仅 {@code JSON_SCHEMA} 时非空）
 */
public record ChatRequest(
        List<ChatMessage> messages,
        int maxOutputTokens,
        ResponseFormat responseFormat,
        String jsonSchema) {

    /**
     * 构造（校验）。
     *
     * @param messages        消息
     * @param maxOutputTokens 输出上限
     * @param responseFormat  档位
     * @param jsonSchema      schema
     */
    public ChatRequest {
        if (messages == null || messages.isEmpty()) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "请求必须至少有一条消息");
        }
        if (maxOutputTokens <= 0) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "输出上限必须大于 0");
        }
        if (responseFormat == null) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "必须指定结构化档位");
        }
        boolean needsSchema = responseFormat == ResponseFormat.JSON_SCHEMA;
        if (needsSchema && (jsonSchema == null || jsonSchema.isBlank())) {
            throw new NexoraException(
                    AiErrorCode.AI_OUTPUT_INVALID, "JSON_SCHEMA 档位必须提供 schema");
        }
        if (!needsSchema && jsonSchema != null && !jsonSchema.isBlank()) {
            throw new NexoraException(
                    AiErrorCode.AI_OUTPUT_INVALID,
                    "只有 JSON_SCHEMA 档位可以带 schema（当前：" + responseFormat + "）");
        }
        messages = List.copyOf(messages);
        jsonSchema = needsSchema ? jsonSchema.trim() : null;
    }

    /**
     * 构造一个「要求 JSON 对象」的请求。
     *
     * @param messages        消息
     * @param maxOutputTokens 输出上限
     * @return 请求
     */
    public static ChatRequest jsonObject(List<ChatMessage> messages, int maxOutputTokens) {
        return new ChatRequest(messages, maxOutputTokens, ResponseFormat.JSON_OBJECT, null);
    }

    /**
     * 构造一个「强约束 JSON」的请求。
     *
     * @param messages        消息
     * @param maxOutputTokens 输出上限
     * @param jsonSchema      schema
     * @return 请求
     */
    public static ChatRequest jsonSchema(
            List<ChatMessage> messages, int maxOutputTokens, String jsonSchema) {
        return new ChatRequest(messages, maxOutputTokens, ResponseFormat.JSON_SCHEMA, jsonSchema);
    }
}

package com.nexora.billing.adapter.output.persistence;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.List;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * jsonb 列与领域值对象之间的**唯一**转换点（package-private）。
 *
 * <p>⚠️ 与 M18 的 {@code ReportJson} 同款理由：6 个 jsonb 列如果各自 try/catch，
 * 「坏数据怎么办」会有 6 个答案（{@code MEMORY.md} 1.8①）。这里统一：**不降级** ——
 * 吞掉异常会把「库里的数据坏了」变成「这张账单没有明细」（看起来正常）。
 */
final class BillingJson {

    private final JsonMapper jsonMapper;

    /**
     * 构造。
     *
     * @param jsonMapper 平台注入的 JSON 映射器
     */
    BillingJson(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    /**
     * 序列化（{@code null} → {@code null}）。
     *
     * @param value 值
     * @param field 字段名
     * @return JSON 原文
     */
    String write(Object value, String field) {
        if (value == null) {
            return null;
        }
        try {
            return jsonMapper.writeValueAsString(value);
        } catch (JacksonException error) {
            throw new NexoraException(ErrorCode.INTERNAL_ERROR, field + "序列化失败");
        }
    }

    /**
     * 反序列化列表（{@code null} → 空列表）。
     *
     * @param raw   原文
     * @param type  元素类型
     * @param field 字段名
     * @param <T>   元素类型
     * @return 列表
     */
    <T> List<T> readList(String raw, Class<T> type, String field) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        try {
            JavaType javaType = jsonMapper.getTypeFactory().constructCollectionType(List.class, type);
            List<T> values = jsonMapper.readValue(raw, javaType);
            return values == null ? List.of() : List.copyOf(values);
        } catch (JacksonException error) {
            throw new NexoraException(ErrorCode.INTERNAL_ERROR, field + "读取失败（数据异常）");
        }
    }
}

package com.nexora.report.adapter.output.persistence;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import java.util.List;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * jsonb 列与领域值对象之间的**唯一**转换点（package-private）。
 *
 * <h2>⚠️ 为什么集中在一处</h2>
 * <p>三张表有 6 个 jsonb 列（{@code parameters} / {@code columns_snapshot} /
 * {@code group_by} / {@code metrics} / {@code options} / {@code items}），
 * 每处都写一遍 {@code try/catch JacksonException} 会让「坏数据怎么办」有 6 个答案
 * （{@code MEMORY.md} 1.8①）。这里统一：**不降级** —— 坏数据直说。
 *
 * <h2>⚠️ 为什么不吞异常降级成空列表</h2>
 * <p>吞掉会把「库里的数据坏了」变成「这个图表没有度量 / 这个看板是空的」——
 * 用户看到的是一个**看起来正常**的空图表（{@code MEMORY.md} 5.7）。
 */
final class ReportJson {

    private final JsonMapper jsonMapper;

    /**
     * 构造。
     *
     * @param jsonMapper 平台注入的 JSON 映射器
     */
    ReportJson(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    /**
     * 序列化（{@code null} → {@code null} —— 库层用 NULL 表达「没有」）。
     *
     * @param value 值（可空）
     * @param field 字段名（进错误消息）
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
     * 反序列化列表。
     *
     * @param raw   原文（可空 → 空列表）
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
            // ⚠️ 用 JavaType 而不是 TypeReference：泛型在运行时被擦除，
            //    TypeReference 需要显式携带元素类型，而 JavaType 直接构造得出（Jackson 3 推荐）。
            JavaType javaType = jsonMapper.getTypeFactory().constructCollectionType(List.class, type);
            List<T> values = jsonMapper.readValue(raw, javaType);
            return values == null ? List.of() : List.copyOf(values);
        } catch (JacksonException error) {
            throw new NexoraException(ErrorCode.INTERNAL_ERROR, field + "读取失败（数据异常）");
        }
    }

    /**
     * 反序列化单个对象。
     *
     * @param raw   原文（可空 → {@code null}）
     * @param type  类型
     * @param field 字段名
     * @param <T>   类型
     * @return 对象或 {@code null}
     */
    <T> T read(String raw, Class<T> type, String field) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return jsonMapper.readValue(raw, type);
        } catch (JacksonException error) {
            throw new NexoraException(ErrorCode.INTERNAL_ERROR, field + "读取失败（数据异常）");
        }
    }
}

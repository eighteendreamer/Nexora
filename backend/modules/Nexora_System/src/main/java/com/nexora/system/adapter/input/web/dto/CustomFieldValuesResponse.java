package com.nexora.system.adapter.input.web.dto;

import java.util.Map;

/**
 * 自定义字段取值响应。
 *
 * <p>对应 {@code 04-api-contract.md} §7 的 {@code GET /custom-field-values}。
 *
 * <p><strong>取值只做搬运，不解释语义</strong>：{@code user} / {@code department}
 * 类型的值是否是本租户的有效对象，由使用方业务模块负责——本模块要解释就得认识
 * 所有业务模型，模块边界会彻底破裂（决策 D14）。
 *
 * @param entityType 业务对象类型
 * @param entityId   业务对象标识
 * @param values     字段标识 → 取值；无取值时为空映射
 */
public record CustomFieldValuesResponse(
        String entityType, long entityId, Map<Long, String> values) {

    public CustomFieldValuesResponse {
        values = values == null ? Map.of() : Map.copyOf(values);
    }

    /**
     * 构造取值响应。
     *
     * @param entityType 业务对象类型
     * @param entityId   业务对象标识
     * @param values     字段标识 → 取值
     * @return 取值响应
     */
    public static CustomFieldValuesResponse of(
            String entityType, long entityId, Map<Long, String> values) {
        return new CustomFieldValuesResponse(entityType, entityId, values);
    }
}

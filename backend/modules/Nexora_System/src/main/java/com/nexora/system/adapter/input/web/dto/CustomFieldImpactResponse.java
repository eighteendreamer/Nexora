package com.nexora.system.adapter.input.web.dto;

import java.util.List;

/**
 * 删除字段定义的影响评估响应。
 *
 * <p>对应 {@code 04-api-contract.md} §7 的 {@code GET /custom-fields/{fieldId}/impact}
 * （决策 D26）。删除字段定义会<strong>连带删除该字段的所有取值</strong>（外键 CASCADE），
 * 界面据此提示「将删除 N 条取值」并要求二次确认。
 * <strong>没有这个接口，管理员就是在不知情的情况下丢数据。</strong>
 *
 * @param fieldId     字段标识
 * @param valueCount  将被连带删除的取值条数
 * @param entityTypes 该字段挂载的业务对象类型（字段定义只属于一个类型，故为单元素列表）
 */
public record CustomFieldImpactResponse(
        Long fieldId, long valueCount, List<String> entityTypes) {

    public CustomFieldImpactResponse {
        entityTypes = entityTypes == null ? List.of() : List.copyOf(entityTypes);
    }

    /**
     * 构造影响评估响应。
     *
     * @param fieldId     字段标识
     * @param valueCount  取值条数
     * @param entityTypes 业务对象类型列表
     * @return 影响评估响应
     */
    public static CustomFieldImpactResponse of(
            Long fieldId, long valueCount, List<String> entityTypes) {
        return new CustomFieldImpactResponse(fieldId, valueCount, entityTypes);
    }
}

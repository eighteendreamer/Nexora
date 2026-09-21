package com.nexora.requirement.application.query;

import java.util.List;

/**
 * 需求模板列表读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §10.1 的 {@code { items, total }}。
 *
 * <p><strong>刻意不是 {@code PageSlice}</strong>：模板是<strong>配置</strong>而不是
 * 业务数据——一个租户的模板数是个位到十位量级，分页对它是纯粹的额外复杂度
 * （且会引入「第 2 页的模板在创建需求时选不到」这类问题）。
 * 这与树视图不用 {@code PageSlice} 是同一个取舍的两处体现。
 *
 * <p>{@code total} 与 {@code items.size()} 在正常情况下相等；分开返回是为了让
 * 「列表被截断」这件事在形状上<strong>可表达</strong>——将来若加了条数上限，
 * 前端不必改契约。
 *
 * @param items 模板列表
 * @param total 模板总数
 */
public record RequirementTemplateListView(List<RequirementTemplateView> items, long total) {

    /**
     * 规范化集合字段（不返回 {@code null} 列表，前端不必判空）。
     */
    public RequirementTemplateListView {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * 空列表。
     *
     * @return 空读模型
     */
    public static RequirementTemplateListView empty() {
        return new RequirementTemplateListView(List.of(), 0L);
    }
}

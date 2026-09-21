package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.query.RequirementTemplateListView;
import java.util.List;

/**
 * 需求模板列表响应。
 *
 * <p>对应 {@code 04-api-contract.md} §10.1 的 {@code {items, total}} 形状。
 *
 * <p><strong>为什么不直接返回应用层的 {@code RequirementTemplateListView}</strong>：
 * 那个读模型的 {@code items} 是 {@code List<RequirementTemplateView>}（应用层类型），
 * 直接返回会让 Web 层暴露应用层类型——改一次应用层字段名就等于改接口契约。
 * 本响应是接口契约的形状，应用层类型只在 {@code from} 里出现一次。
 *
 * <p><strong>为什么不是 {@code PageResult}</strong>：模板数量天然很少
 * （租户级 + 单项目的模板是个位数量级），分页只会增加一层前端不需要的复杂度。
 * 契约 §10.1 明确用简化的 {@code {items, total}}。
 *
 * @param items 模板列表（空数组表示没有可用模板，不是 {@code null}）
 * @param total 模板总数
 */
public record RequirementTemplateListResponse(
        List<RequirementTemplateResponse> items, long total) {

    /**
     * 构造响应并归一集合字段（不返回 {@code null} 列表，前端不必判空）。
     */
    public RequirementTemplateListResponse {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static RequirementTemplateListResponse from(RequirementTemplateListView view) {
        return new RequirementTemplateListResponse(
                view.items().stream().map(RequirementTemplateResponse::from).toList(),
                view.total());
    }
}

package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.query.RequirementCustomFieldView;
import java.util.List;
import java.util.Map;

/**
 * 需求自定义字段响应（定义 + 取值）。
 *
 * <p>对应 {@code 04-api-contract.md} §8.1。
 *
 * <p><strong>与详情里的同名区域形状完全一致</strong>（契约 §8.1）：
 * 两者由同一个读模型产出（{@code RequirementCustomFieldService.list}），
 * 本响应只是转发——形状不一致会让前端为同一个区域写两套渲染逻辑。
 *
 * <p>{@code values} 的键是字段标识的字符串形式：JSON 的对象键只能是字符串，
 * 而 PUT 提交的也是 {@code {"12": "值"}}，两者对称（契约 §3.3.1 的理由）。
 *
 * @param definitions 字段定义
 * @param values      字段标识 → 取值
 */
public record RequirementCustomFieldResponse(
        List<CustomFieldDefinitionResponse> definitions,
        Map<String, String> values) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static RequirementCustomFieldResponse from(RequirementCustomFieldView view) {
        return new RequirementCustomFieldResponse(
                view.definitions().stream().map(CustomFieldDefinitionResponse::from).toList(),
                view.values());
    }
}

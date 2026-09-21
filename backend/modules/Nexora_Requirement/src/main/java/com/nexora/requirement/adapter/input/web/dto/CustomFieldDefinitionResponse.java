package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.query.RequirementCustomFieldDefinitionView;

/**
 * 自定义字段定义响应。
 *
 * <p>对应 {@code 04-api-contract.md} §3.3 / §8.1 的
 * {@code { id, code, name, type, required }}。
 *
 * <p><strong>为什么不用应用层读模型直接作为响应</strong>：读模型是<strong>应用层</strong>
 * 的类型，把它放进响应会让「改一次应用层的字段名」直接变成一次<strong>接口契约变更</strong>
 * （前端会收到 500 或字段消失）。多一层 DTO 的价值就是这层隔离。
 *
 * <p>只返回<strong>启用中</strong>的定义：停用的定义不再展示，但历史取值不删
 * （删掉会让「这条需求曾经填过什么」无从追溯）。
 *
 * @param id       字段定义标识（写入时用作 {@code values} 的键）
 * @param code     字段编码
 * @param name     字段显示名
 * @param type     字段类型（{@code STRING} / {@code NUMBER} / {@code DATE} / {@code USER} / …）
 * @param required 是否必填
 */
public record CustomFieldDefinitionResponse(
        long id, String code, String name, String type, boolean required) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static CustomFieldDefinitionResponse from(RequirementCustomFieldDefinitionView view) {
        return new CustomFieldDefinitionResponse(
                view.id(), view.code(), view.name(), view.type(), view.required());
    }
}

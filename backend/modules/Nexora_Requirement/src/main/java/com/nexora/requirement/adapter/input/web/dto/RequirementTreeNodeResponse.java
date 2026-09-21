package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.query.RequirementTreeNodeView;
import java.util.List;

/**
 * 需求树节点响应。
 *
 * <p>对应 {@code 04-api-contract.md} §5.1。
 *
 * <p><strong>{@code children} 是空数组而不是 {@code null}</strong>：前端不需要判空
 * （空数组与「无子节点」语义相同，而 {@code null} 会让 {@code map} 报错）。
 * 该归一由读模型保证，本响应只是转发。
 *
 * @param id              需求标识
 * @param code            需求编码
 * @param title           标题
 * @param requirementType 类型
 * @param status          状态
 * @param priority        优先级编码，可为 {@code null}
 * @param depth           深度
 * @param childCount      直接子需求数
 * @param children        子节点（空数组表示无子节点）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record RequirementTreeNodeResponse(
        Long id,
        String code,
        String title,
        String requirementType,
        String status,
        String priority,
        int depth,
        long childCount,
        List<RequirementTreeNodeResponse> children) {

    /**
     * 由读模型递归转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static RequirementTreeNodeResponse from(RequirementTreeNodeView view) {
        return new RequirementTreeNodeResponse(
                view.id(),
                view.code(),
                view.title(),
                view.requirementType(),
                view.status(),
                view.priority(),
                view.depth(),
                view.childCount(),
                view.children().stream().map(RequirementTreeNodeResponse::from).toList());
    }
}

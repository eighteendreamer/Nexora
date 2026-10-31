package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.query.RequirementTreeView;
import java.util.List;

/**
 * 需求树响应。
 *
 * <p>对应 {@code 04-api-contract.md} §5.1。形状是 {@code { items, total }}，
 * <strong>不是 {@code PageSlice}</strong>——树不能分页（分页会切断父子关系）。
 *
 * <p><strong>{@code total} 是加载到的节点总数</strong>，不受 {@code maxDepth} 影响：
 * 前端据此判断「树里还有没展开的东西」。若本次响应因节点数超限被收窄为只返回顶层，
 * 响应里会带一条降级记录（{@code requirement} / {@code TREE_TRUNCATED}）。
 * ⚠️ 它<strong>不</strong>是 {@code VISIBLE_SCOPE_TRUNCATED}（那是「可见项目过多」，
 * 属于跨项目列表）—— 两者的下一步动作不同，见 O-67。
 *
 * @param items 顶层节点
 * @param total 加载到的节点总数
 */
public record RequirementTreeResponse(List<RequirementTreeNodeResponse> items, long total) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static RequirementTreeResponse from(RequirementTreeView view) {
        return new RequirementTreeResponse(
                view.items().stream().map(RequirementTreeNodeResponse::from).toList(),
                view.total());
    }
}

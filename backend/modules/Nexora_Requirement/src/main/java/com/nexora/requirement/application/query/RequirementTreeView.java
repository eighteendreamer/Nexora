package com.nexora.requirement.application.query;

import java.util.List;

/**
 * 需求树读模型。
 *
 * <p>对应 {@code 04-api-contract.md} §5.1。
 *
 * <p><strong>为什么不是 {@code PageSlice}</strong>：树<strong>不能分页</strong>
 * （分页会切断父子关系）。这里用 {@code { items, total }} 的简化形状，
 * {@code total} 是<strong>加载到的节点总数</strong>（不是顶层节点数），
 * 且<strong>不受 {@code maxDepth} 影响</strong>——前端据此判断
 * 「树里还有没展开的东西」。
 *
 * @param items     顶层节点
 * @param total     加载到的节点总数
 * @param truncated 是否因节点数超限而收窄为「只返回顶层」（决策 D69）
 */
public record RequirementTreeView(
        List<RequirementTreeNodeView> items, long total, boolean truncated) {

    /**
     * 构造树并归一顶层节点。
     */
    public RequirementTreeView {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /**
     * 空树。
     *
     * @return 空树
     */
    public static RequirementTreeView empty() {
        return new RequirementTreeView(List.of(), 0L, false);
    }
}

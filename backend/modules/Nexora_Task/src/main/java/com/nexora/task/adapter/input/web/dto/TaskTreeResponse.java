package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskTreeView;
import java.util.List;

/**
 * 子任务树响应。
 *
 * <p>对应 {@code 04-api-contract.md} §5.3。形状是 {@code { items, total }}，
 * <strong>不是分页结构</strong>——树不能分页（分页会切断父子关系，决策 D53）。
 *
 * <p><strong>{@code total} 是树里的节点总数</strong>（不是根数）：
 * 前端据此判断「树里还有没有没展开的东西」。
 *
 * <p>排序固定为 {@code path ASC, id ASC}（<strong>必须按 {@code path}</strong>，
 * 否则树的前序关系会乱，契约 §1.5）。它由仓储保证，本响应不重排。
 *
 * @param items 顶层节点
 * @param total 树里的节点总数
 */
public record TaskTreeResponse(List<TaskTreeNodeResponse> items, long total) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TaskTreeResponse from(TaskTreeView view) {
        return new TaskTreeResponse(
                view.items().stream().map(TaskTreeNodeResponse::from).toList(), view.total());
    }
}

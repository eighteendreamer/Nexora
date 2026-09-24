package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskCommentListView;
import java.util.List;

/**
 * 评论列表响应。
 *
 * <p>对应 {@code 04-api-contract.md} §6.1。形状是 {@code { items, total }}。
 *
 * <p><strong>不分页的观感、但带 {@code total}</strong>：应用层按
 * {@code COALESCE(parent_comment_id, id)} 分组，让顶层评论与它的回复相邻
 * （契约 §6.1），因此列表项是<strong>顶层评论</strong>，{@code total} 是
 * 加载到的评论条数。
 *
 * @param items 顶层评论（内联一级回复）
 * @param total 评论总数
 */
public record TaskCommentListResponse(List<TaskCommentResponse> items, long total) {

    /**
     * 由读模型转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TaskCommentListResponse from(TaskCommentListView view) {
        return new TaskCommentListResponse(
                view.items().stream().map(TaskCommentResponse::from).toList(), view.total());
    }
}

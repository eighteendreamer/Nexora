package com.nexora.task.application.query;

import java.util.List;

/**
 * 评论列表读模型（对应 {@code GET /api/v1/tasks/{taskId}/comments}）。
 *
 * <p>对应 {@code 04-api-contract.md} §6.1。
 * <strong>{@code total} 含被删除的评论</strong>（软删除的评论仍占位——
 * 否则回复的上下文会断裂）。
 *
 * @param items 顶层评论列表（每个内联其一级回复）
 * @param total 评论总数（含已删除）
 */
public record TaskCommentListView(List<TaskCommentView> items, long total) {
}

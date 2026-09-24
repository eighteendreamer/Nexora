package com.nexora.task.application.query;

import java.time.Instant;
import java.util.List;

/**
 * 评论读模型（对应 {@code GET /api/v1/tasks/{taskId}/comments}）。
 *
 * <p>对应 {@code 04-api-contract.md} §6.1。列表<strong>按
 * {@code COALESCE(parent_comment_id, id)} 分组</strong>，让顶层与回复相邻。
 *
 * <p>被删除的评论 {@code content} 返回 {@code null}、{@code deletedAt} 非空
 * （前端显示「该评论已删除」）。<strong>只支持一级回复</strong>：
 * {@code replies} 里的项<strong>没有</strong> {@code replies}（恒为空列表）。
 *
 * @param id               评论标识
 * @param content          正文；已删除时为 {@code null}
 * @param parentCommentId  父评论标识，顶层为 {@code null}
 * @param authorEmployeeId 作者员工标识，可为 {@code null}
 * @param authorId         作者账号标识，可为 {@code null}
 * @param createdAt        创建时间
 * @param deletedAt        删除时间，可为 {@code null}
 * @param replies          一级回复（顶层评论才有；回复项恒为空列表）
 */
public record TaskCommentView(
        Long id,
        String content,
        Long parentCommentId,
        Long authorEmployeeId,
        String authorId,
        Instant createdAt,
        Instant deletedAt,
        List<TaskCommentView> replies) {
}

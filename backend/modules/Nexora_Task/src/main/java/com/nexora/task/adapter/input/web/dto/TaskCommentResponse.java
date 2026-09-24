package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.query.TaskCommentView;
import java.time.Instant;
import java.util.List;

/**
 * 评论响应（顶层评论内联其一级回复）。
 *
 * <p>对应 {@code 04-api-contract.md} §6.1 与 §6.2。
 *
 * <p><strong>被软删除的评论返回 {@code content = null} + {@code deletedAt} 非空</strong>
 * （契约 §6.1）：前端显示「该评论已删除」占位。软删除的目的是让回复的上下文不断裂，
 * 而不是隐藏「这里曾经有过一条评论」这个事实——{@code total} 也<strong>含</strong>
 * 被删除的评论。
 *
 * <p><strong>只支持一级回复</strong>：{@code replies} 里的项<strong>没有</strong>
 * {@code replies}（永远是空数组）——无限层级会让展示与折叠都失去明确语义。
 *
 * @param id              评论标识
 * @param content         评论内容，已删除时为 {@code null}
 * @param parentCommentId 父评论标识，顶层评论为 {@code null}
 * @param authorEmployeeId 作者员工标识，可为 {@code null}
 * @param authorId        作者账号标识，可为 {@code null}
 * @param createdAt       创建时间
 * @param deletedAt       删除时间，未删除时为 {@code null}
 * @param replies         一级回复（空数组表示无回复）
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record TaskCommentResponse(
        Long id,
        String content,
        Long parentCommentId,
        Long authorEmployeeId,
        String authorId,
        Instant createdAt,
        Instant deletedAt,
        List<TaskCommentResponse> replies) {

    /**
     * 由读模型递归转换。
     *
     * @param view 读模型
     * @return 响应
     */
    public static TaskCommentResponse from(TaskCommentView view) {
        return new TaskCommentResponse(
                view.id(),
                view.content(),
                view.parentCommentId(),
                view.authorEmployeeId(),
                view.authorId(),
                view.createdAt(),
                view.deletedAt(),
                view.replies().stream().map(TaskCommentResponse::from).toList());
    }
}

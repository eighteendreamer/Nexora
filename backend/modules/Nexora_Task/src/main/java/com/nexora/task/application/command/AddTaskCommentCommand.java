package com.nexora.task.application.command;

/**
 * 添加评论的命令（对应 {@code POST /api/v1/tasks/{taskId}/comments}）。
 *
 * <p>对应 {@code 04-api-contract.md} §6.2。{@code parentCommentId} 只能指向
 * <strong>顶层评论</strong>，否则 {@code TASK_COMMENT_REPLY_DEPTH}（只支持一级回复）。
 *
 * @param content         评论正文（必填，去空白后 1–4000）
 * @param parentCommentId 回复的顶层评论，{@code null} 表示顶层评论
 */
public record AddTaskCommentCommand(String content, Long parentCommentId) {
}

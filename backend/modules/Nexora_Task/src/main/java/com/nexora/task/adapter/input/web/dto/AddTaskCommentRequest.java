package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.command.AddTaskCommentCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 添加任务评论请求。
 *
 * <p>对应 {@code 04-api-contract.md} §6.2。
 *
 * <p><strong>只支持一级回复</strong>（{@code 02-domain-model.md} §4.2）：
 * {@code parentCommentId} 只能指向<strong>顶层评论</strong>，指向回复会返回
 * {@code TASK_COMMENT_REPLY_DEPTH}（400）。无限层级会让「按时间正序展示」与
 * 「折叠」都失去明确语义。
 *
 * <p><strong>评论是协作痕迹，不受任务终态限制</strong>：{@code DONE} /
 * {@code CANCELLED} 的任务仍可评论——「这条取消了，但我们讨论一下为什么」
 * 是合理场景（与 M07 的决策 D66 同源）。
 *
 * @param content         评论正文（1–4000，非空白），必填
 * @param parentCommentId 父评论标识，可为 {@code null}（顶层评论）
 */
public record AddTaskCommentRequest(
        @NotBlank(message = "评论内容不能为空")
        @Size(max = 4000, message = "评论内容不能超过 4000 个字符")
        String content,
        Long parentCommentId) {

    /**
     * 转成应用层命令。
     *
     * @return 添加评论命令
     */
    public AddTaskCommentCommand toCommand() {
        return new AddTaskCommentCommand(content, parentCommentId);
    }
}

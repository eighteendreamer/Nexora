package com.nexora.requirement.adapter.input.web.dto;

import com.nexora.requirement.application.command.AddRequirementCommentCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 添加评论请求。
 *
 * <p>对应 {@code 04-api-contract.md} §6.2。
 *
 * <p><strong>{@code parentCommentId} 必须指向一个顶层评论</strong>（本模块只支持
 * 一级回复）且属于同一条需求。这两条判定在应用层完成——它们需要读库，
 * 而请求体的 {@code @Size} 只能表达长度。
 *
 * @param content         评论内容（1–4000，Markdown 纯文本），必填
 * @param parentCommentId 父评论标识，可为 {@code null}（顶层评论）
 */
public record AddRequirementCommentRequest(
        @NotBlank(message = "评论内容不能为空")
        @Size(max = 4000, message = "评论内容不能超过 4000 个字符")
        String content,
        Long parentCommentId) {

    /**
     * 转成应用层命令。
     *
     * @return 添加评论命令
     */
    public AddRequirementCommentCommand toCommand() {
        return new AddRequirementCommentCommand(content, parentCommentId);
    }
}

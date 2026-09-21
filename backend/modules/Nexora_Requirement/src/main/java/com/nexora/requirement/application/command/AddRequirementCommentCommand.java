package com.nexora.requirement.application.command;

/**
 * 添加需求评论的命令。
 *
 * <p>对应 {@code 04-api-contract.md} §6.2。
 *
 * @param content         评论正文（必填，1–4000 字符）
 * @param parentCommentId 父评论标识；可空，非空时<strong>必须指向一个顶层评论</strong>
 *                        且必须属于同一条需求
 */
public record AddRequirementCommentCommand(String content, Long parentCommentId) {
}

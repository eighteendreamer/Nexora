package com.nexora.requirement.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.requirement.domain.RequirementErrorCode;

/**
 * 评论内容（Markdown 纯文本）。
 *
 * <p>约束：去首尾空白后非空、长度 ≤ 4000（与库层
 * {@code requirement_comment.content varchar(4000)} 一致）。
 *
 * <p><strong>上限由配置项控制</strong>：{@code requirement.comment.max-length}
 * 默认 4000，<strong>必须 ≤ 库层的 {@code varchar(4000)}</strong>
 * （{@code 03-database-design.md} §9）。库层是绝对上限，配置只能更严。
 *
 * <p><strong>内容不转义、不净化</strong>：它按 Markdown 纯文本存储，
 * 渲染侧的责任是「先纯文本 + {@code textContent} 转义」（10-open-questions.md §8 A7）。
 * 领域层不做 HTML 净化——那会把「存储形态」与「渲染形态」混在一起。
 *
 * <p><strong>为什么用平台通用 400</strong>：契约里没有「评论内容非法」这一项，
 * 借用 {@code REQUIREMENT_COMMENT_NOT_FOUND} 会把「内容超长」提示成「评论不存在」。
 *
 * @param value 去首尾空白后的内容
 */
public record CommentContent(String value) {

    /** 内容最大长度，与库层 {@code requirement_comment.content varchar(4000)} 一致。 */
    public static final int MAX_LENGTH = 4000;

    /**
     * 构造评论内容并校验。
     *
     * @param value 原始内容
     * @throws NexoraException 去空白后为空或超长
     */
    public CommentContent {
        String trimmed = value == null ? null : value.trim();
        if (trimmed == null || trimmed.isEmpty()) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST, "评论内容不能为空");
        }
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "评论内容长度不能超过 " + MAX_LENGTH + "，实际：" + trimmed.length());
        }
        value = trimmed;
    }
}

package com.nexora.task.domain.model;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 评论内容（Markdown 纯文本，照抄 M07 的 {@code CommentContent}）。
 *
 * <p>约束：去首尾空白后非空、长度 ≤ 4000（与库层
 * {@code task_comment.content varchar(4000)} 一致）。
 *
 * <p><strong>内容不转义、不净化</strong>：它按 Markdown 纯文本存储，
 * 渲染侧的责任是「先纯文本 + {@code textContent} 转义」。
 * 领域层不做 HTML 净化——那会把「存储形态」与「渲染形态」混在一起。
 *
 * @param value 去首尾空白后的内容
 */
public record CommentContent(String value) {

    /** 内容最大长度，与库层 {@code task_comment.content varchar(4000)} 一致。 */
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
            throw new NexoraException(ErrorCode.BAD_REQUEST, "评论内容不能为空");
        }
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    ErrorCode.BAD_REQUEST,
                    "评论内容长度不能超过 " + MAX_LENGTH + "，实际：" + trimmed.length());
        }
        value = trimmed;
    }
}

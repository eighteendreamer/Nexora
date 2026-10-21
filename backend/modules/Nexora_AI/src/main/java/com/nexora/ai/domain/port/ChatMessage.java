package com.nexora.ai.domain.port;

import com.nexora.ai.domain.AiErrorCode;
import com.nexora.core.common.exception.NexoraException;

/**
 * 一条对话消息。
 *
 * @param role    角色
 * @param content 内容（非空、≤ 200_000 code points）
 */
public record ChatMessage(ChatRole role, String content) {

    /** 单条内容上限（防「一次贴一个日志文件」）。 */
    public static final int MAX_CONTENT_CODE_POINTS = 200_000;

    /**
     * 构造（校验）。
     *
     * @param role    角色
     * @param content 内容
     */
    public ChatMessage {
        if (role == null) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "消息必须指定角色");
        }
        if (content == null || content.isBlank()) {
            throw new NexoraException(AiErrorCode.AI_OUTPUT_INVALID, "消息内容不能为空");
        }
        // ⚠️ 按 **code point** 计数，不按 char —— 否则 emoji 会被算成 2 个（MEMORY.md 2.25）
        if (content.codePointCount(0, content.length()) > MAX_CONTENT_CODE_POINTS) {
            throw new NexoraException(
                    AiErrorCode.AI_CONTEXT_TOO_LARGE,
                    "单条消息超过 " + MAX_CONTENT_CODE_POINTS + " 个字符");
        }
    }

    /**
     * 构造。
     *
     * @param role    角色
     * @param content 内容
     * @return 消息
     */
    public static ChatMessage of(ChatRole role, String content) {
        return new ChatMessage(role, content);
    }
}

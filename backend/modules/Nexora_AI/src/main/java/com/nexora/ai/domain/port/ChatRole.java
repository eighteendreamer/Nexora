package com.nexora.ai.domain.port;

/**
 * 对话消息的角色（OpenAI 兼容协议的三值）。
 *
 * <p>⚠️ 没有 {@code TOOL} / {@code FUNCTION}：v1 不做工具调用（`01` D2203）——
 * 加了这两个值就等于给「模型触发动作」留了门。
 */
public enum ChatRole {

    /** 系统提示（约束模型行为）。 */
    SYSTEM,

    /** 用户输入。 */
    USER,

    /** 模型输出（v1 只在「需要多轮样例」时用，不做会话持久化）。 */
    ASSISTANT
}

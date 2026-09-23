package com.nexora.task.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;

/**
 * 任务标题。
 *
 * <p>约束：去首尾空白后非空、长度 ≤ 256（与库层 {@code task.title varchar(256)} 一致）。
 *
 * <p><strong>为什么单独做值对象而不是直接用 {@code String}</strong>：
 * 「标题非空」这条规则在创建、更新两条路径上都要成立，而 {@code String}
 * 无法携带这条约束——漏掉其中一条不会报错，只会在库里留下一行空标题。
 * 值对象让「不合法就构造不出来」（与 M07 的 {@code RequirementTitle} 同一取舍）。
 *
 * <p><strong>两个错误码分开</strong>（{@code 04-api-contract.md} §2.1 第 7、8 项）：
 * 空白用 {@code TASK_TITLE_BLANK}、超长用 {@code TASK_TITLE_TOO_LONG}——
 * 两者的用户动作不同（前者是「忘了填」，后者是「填太长了」）。
 *
 * @param value 去首尾空白后的标题
 */
public record TaskTitle(String value) {

    /** 标题最大长度，与库层 {@code task.title varchar(256)} 一致。 */
    public static final int MAX_LENGTH = 256;

    /**
     * 构造标题并校验。
     *
     * @param value 原始标题
     * @throws NexoraException 去空白后为空或超长
     */
    public TaskTitle {
        String trimmed = value == null ? null : value.trim();
        if (trimmed == null || trimmed.isEmpty()) {
            throw new NexoraException(TaskErrorCode.TASK_TITLE_BLANK, "任务标题不能为空");
        }
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    TaskErrorCode.TASK_TITLE_TOO_LONG,
                    "任务标题长度不能超过 " + MAX_LENGTH + "，实际：" + trimmed.length());
        }
        value = trimmed;
    }
}

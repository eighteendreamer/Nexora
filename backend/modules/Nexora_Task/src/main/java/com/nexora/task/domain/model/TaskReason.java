package com.nexora.task.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.task.domain.TaskErrorCode;

/**
 * 任务的操作理由（{@code cancel} / {@code reopen} / {@code request-changes} 必填）。
 *
 * <p>约束：去首尾空白后非空、长度 ≤ 1000（与库层 {@code task.cancelled_reason} /
 * {@code task.reopen_reason} {@code varchar(1000)} 一致）。
 *
 * <p><strong>为什么三个动作共用一个值对象</strong>：{@code 04-api-contract.md} §2.1
 * 第 14 项把三者合并为<strong>一个</strong>错误码 {@code TASK_REASON_REQUIRED}——
 * 因为对用户而言「这个操作要填理由」是同一条提示，不需要区分。
 * 库层也只有 {@code cancelled_reason} / {@code reopen_reason} 两列
 * （{@code request-changes} 的理由<strong>不落库</strong>，见 {@code 02-domain-model.md} §3.2
 * 第 4 行的「副作用：无（打回）」）。
 *
 * <p><strong>「必须有理由」是刻意保留的摩擦</strong>：{@code CANCELLED} 与
 * {@code REOPENED} 都改变了任务的口径（前者终止、后者让回归失败可见），
 * 要求一句理由，是让它们成为有意识的操作，而不是误点。
 *
 * @param value 去首尾空白后的理由
 */
public record TaskReason(String value) {

    /** 理由最大长度，与库层 {@code task.cancelled_reason varchar(1000)} 一致。 */
    public static final int MAX_LENGTH = 1000;

    /**
     * 构造理由并校验。
     *
     * @param value 原始理由
     * @throws NexoraException 去空白后为空或超长
     */
    public TaskReason {
        String trimmed = value == null ? null : value.trim();
        if (trimmed == null || trimmed.isEmpty()) {
            throw new NexoraException(TaskErrorCode.TASK_REASON_REQUIRED, "该操作必须填写理由");
        }
        if (trimmed.length() > MAX_LENGTH) {
            throw new NexoraException(
                    TaskErrorCode.TASK_REASON_REQUIRED,
                    "理由长度不能超过 " + MAX_LENGTH + "，实际：" + trimmed.length());
        }
        value = trimmed;
    }
}

package com.nexora.task.application.command;

/**
 * 重新打开（{@code DONE → REOPENED}，仅 Bug）的命令。
 *
 * <p>对应 {@code 04-api-contract.md} §4.1。理由<strong>必填</strong>
 * （{@code TASK_REASON_REQUIRED}）——{@code REOPENED} 的全部价值就是
 * 「让回归失败这件事在状态上可见」。
 *
 * <p>非 Bug 任务返回 {@code TASK_REOPEN_ONLY_FOR_BUG}（409），
 * 与「状态不允许」区分开——合并会让用户拿着错误提示去找错地方。
 *
 * @param reason  重新打开理由（必填，≤ 1000，落库到 {@code reopen_reason}）
 * @param version 乐观锁版本（必填）
 */
public record ReopenTaskCommand(String reason, Long version) {
}

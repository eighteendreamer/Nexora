package com.nexora.task.application.command;

/**
 * 打回（{@code REVIEW → IN_PROGRESS}）的命令。
 *
 * <p>对应 {@code 04-api-contract.md} §4.1。理由<strong>必填</strong>
 * （{@code TASK_REASON_REQUIRED}）——没有理由的打回等于一个更长的 {@code REVIEW}，
 * 负责人不知道该改什么。
 *
 * <p>理由<strong>不落库</strong>：它只用于告知负责人，而「打回」这个事实由状态表达。
 *
 * @param reason  打回理由（必填，≤ 1000）
 * @param version 乐观锁版本（必填）
 */
public record RequestChangesCommand(String reason, Long version) {
}

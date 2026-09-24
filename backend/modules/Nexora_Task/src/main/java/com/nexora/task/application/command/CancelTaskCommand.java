package com.nexora.task.application.command;

/**
 * 取消任务的命令（{@code → CANCELLED}）。
 *
 * <p>对应 {@code 04-api-contract.md} §4.1。<strong>高危动作</strong>
 * （终态，不可逆），要求二次确认。
 *
 * @param reason    取消理由（必填，≤ 1000，落库到 {@code cancelled_reason}）
 * @param version   乐观锁版本（必填）
 * @param confirmed 二次确认标志（必须为 {@code true}，否则 428）
 */
public record CancelTaskCommand(String reason, Long version, Boolean confirmed) {
}

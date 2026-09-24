package com.nexora.task.application.command;

/**
 * 变更任务类型的命令（对应 {@code POST /api/v1/tasks/{taskId}/type}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.5。<strong>高危动作</strong>，
 * 要求二次确认（{@code confirmed} 必须为 {@code true}）。
 *
 * <p>为什么单独一个端点而不是 {@code PATCH} 的一个字段：「改类型」会改变任务的
 * <strong>可达状态集合</strong>（{@code TaskType.supportsVerification}），
 * 因此它需要自己的二次确认与自己的审计动作（{@code task.type.change}）。
 *
 * @param version   乐观锁版本（必填）
 * @param taskType  新类型（必填，5 个取值之一）
 * @param confirmed 二次确认标志（必须为 {@code true}，否则 428）
 */
public record ChangeTaskTypeCommand(Long version, String taskType, Boolean confirmed) {
}

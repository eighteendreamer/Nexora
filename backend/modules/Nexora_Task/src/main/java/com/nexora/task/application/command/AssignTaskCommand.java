package com.nexora.task.application.command;

/**
 * 分配 / 变更负责人的命令（对应 {@code PUT /api/v1/tasks/{taskId}/assignee}）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.6。{@code PUT} 语义：
 * 把负责人<strong>整体替换</strong>为该值（含设为 {@code null} = 取消分配）。
 * 用 {@code PUT} 而不是 {@code PATCH}：{@code PATCH} 无法区分「不改」与「设为 null」。
 *
 * <p>约束：负责人必须是项目的 ACTIVE 成员，否则
 * {@code TASK_ASSIGNEE_NOT_PROJECT_MEMBER}。
 *
 * @param version            乐观锁版本（必填）
 * @param assigneeEmployeeId 新负责人，{@code null} 表示取消分配
 */
public record AssignTaskCommand(Long version, Long assigneeEmployeeId) {
}

package com.nexora.task.adapter.input.web.dto;

import com.nexora.task.application.command.AssignTaskCommand;
import jakarta.validation.constraints.NotNull;

/**
 * 分配 / 变更负责人请求。
 *
 * <p>对应 {@code 04-api-contract.md} §3.6。
 *
 * <p><strong>为什么用 {@code PUT} 而不是 {@code PATCH}</strong>（契约 §3.6）：
 * 「负责人」是<strong>一个槽位</strong>，{@code PUT} 表达「把它设成这个值」，
 * 而 {@code PATCH} 无法区分「不改」与「设为 {@code null}」。
 * {@code assigneeEmployeeId} 为 {@code null} = <strong>取消分配</strong>（合法）。
 *
 * <p>负责人必须是项目的 ACTIVE 成员，否则
 * {@code TASK_ASSIGNEE_NOT_PROJECT_MEMBER}（由应用层调 M06 校验）。
 *
 * @param version            乐观锁版本，必填
 * @param assigneeEmployeeId 负责人员工标识，可为 {@code null}（取消分配）
 */
public record AssignTaskRequest(
        @NotNull(message = "分配负责人必须提供 version（乐观锁）")
        Long version,
        Long assigneeEmployeeId) {

    /**
     * 转成应用层命令。
     *
     * @return 分配命令
     */
    public AssignTaskCommand toCommand() {
        return new AssignTaskCommand(version, assigneeEmployeeId);
    }
}

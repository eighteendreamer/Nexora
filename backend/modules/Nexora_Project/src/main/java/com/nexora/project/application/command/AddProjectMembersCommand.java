package com.nexora.project.application.command;

import com.nexora.project.domain.model.ProjectRole;
import java.util.List;

/**
 * 批量添加项目成员命令。
 *
 * <p>对应 {@code 04-api-contract.md} §3.2。<strong>支持批量且整批失败</strong>（决策 D63）：
 * 加成员几乎总是批量操作（拉一个小组进项目），逐个调用会让「部分成功」成为常态，
 * 而用户很难判断哪些成功了。整批失败让人修正输入后重试，语义清晰。
 *
 * @param employeeIds 员工标识列表（同一事务内全部成功或全部失败）
 * @param role        应用于本批全部成员的项目角色
 */
public record AddProjectMembersCommand(List<Long> employeeIds, ProjectRole role) {

    public AddProjectMembersCommand {
        employeeIds = employeeIds == null ? List.of() : List.copyOf(employeeIds);
    }
}

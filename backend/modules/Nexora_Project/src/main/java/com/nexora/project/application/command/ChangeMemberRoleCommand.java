package com.nexora.project.application.command;

import com.nexora.project.domain.model.ProjectRole;

/**
 * 变更项目成员角色命令（高危动作）。
 *
 * <p>对应 {@code 04-api-contract.md} §3.3。降级 {@code OWNER → MEMBER} 与移除成员的
 * 影响相同（都会收窄他的数据范围），因此审计是 {@code highRisk = true}；
 * 但它<strong>不要求二次确认</strong>——降级是可逆的，而移除后重新加入会丢掉
 * {@code joinedAt} 等历史（§9.1）。
 *
 * @param role 新角色
 */
public record ChangeMemberRoleCommand(ProjectRole role) {
}

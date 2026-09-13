package com.nexora.organization.application.command;

import java.time.LocalDate;

/**
 * 添加员工团队归属命令。
 *
 * @param teamId   团队标识
 * @param teamRole 团队内角色描述，可为 {@code null}
 * @param joinedAt 加入日期，可为 {@code null}
 */
public record AddEmployeeTeamCommand(Long teamId, String teamRole, LocalDate joinedAt) {
}

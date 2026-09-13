package com.nexora.organization.application.query;

import java.time.LocalDate;

/**
 * 员工所属团队视图。
 *
 * <p>对应 {@code 04-api-contract.md} §6.2：员工详情需返回团队列表。
 *
 * @param teamId   团队标识
 * @param teamCode 团队编码
 * @param teamName 团队名称
 * @param teamRole 团队内角色描述，可为 {@code null}
 * @param joinedAt 加入日期，可为 {@code null}
 */
public record EmployeeTeamView(
        Long teamId,
        String teamCode,
        String teamName,
        String teamRole,
        LocalDate joinedAt) {
}

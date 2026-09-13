package com.nexora.organization.adapter.input.web.dto;

import com.nexora.organization.application.query.EmployeeTeamView;
import java.time.LocalDate;

/**
 * 员工所属团队响应。
 *
 * @param teamId   团队标识
 * @param teamCode 团队编码
 * @param teamName 团队名称
 * @param teamRole 团队内角色描述，可为空
 * @param joinedAt 加入日期，可为空
 */
public record EmployeeTeamResponse(
        Long teamId,
        String teamCode,
        String teamName,
        String teamRole,
        LocalDate joinedAt) {

    /**
     * 由读模型转换。
     *
     * @param view 团队视图
     * @return 响应 DTO
     */
    public static EmployeeTeamResponse from(EmployeeTeamView view) {
        return new EmployeeTeamResponse(
                view.teamId(),
                view.teamCode(),
                view.teamName(),
                view.teamRole(),
                view.joinedAt());
    }
}

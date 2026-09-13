package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * 新增员工-团队归属请求。
 *
 * @param teamId   团队标识
 * @param teamRole 团队内角色描述，可为空
 * @param joinedAt 加入日期，可为空
 */
public record AddEmployeeTeamRequest(
        @NotNull(message = "团队标识不能为空") Long teamId,
        @Size(max = 64, message = "团队角色不能超过 64 个字符") String teamRole,
        LocalDate joinedAt) {
}

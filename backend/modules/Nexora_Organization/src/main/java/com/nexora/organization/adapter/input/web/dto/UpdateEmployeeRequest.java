package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

/**
 * 修改员工档案请求。
 *
 * <p>为 {@code null} 的字段视为「未提供」而保持原值（PATCH 语义）。
 * 工号不可修改——它是租户内的人事主键。
 *
 * @param name       姓名，可为空表示不修改
 * @param email      邮箱，可为空表示不修改
 * @param phone      手机号，可为空表示不修改
 * @param positionId 岗位标识，可为空表示不修改
 */
public record UpdateEmployeeRequest(
        @Size(max = 32, message = "员工姓名不能超过 32 个字符") String name,
        @Email(message = "邮箱格式不合法")
                @Size(max = 128, message = "邮箱不能超过 128 个字符")
                String email,
        @Size(max = 32, message = "手机号不能超过 32 个字符") String phone,
        Long positionId) {
}

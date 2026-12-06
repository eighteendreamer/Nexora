package com.nexora.organization.adapter.input.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 创建员工档案请求。
 *
 * @param employeeNo 工号，租户内唯一且离职后不可复用
 * @param name       姓名
 * @param email      邮箱，可为空
 * @param phone      手机号，可为空
 * @param positionId 岗位标识，可为空
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record CreateEmployeeRequest(
        @NotBlank(message = "工号不能为空")
                @Pattern(regexp = "^[A-Za-z0-9_-]{1,32}$", message = "工号格式不合法")
                String employeeNo,
        @NotBlank(message = "员工姓名不能为空")
                @Size(max = 32, message = "员工姓名不能超过 32 个字符")
                String name,
        @Email(message = "邮箱格式不合法")
                @Size(max = 128, message = "邮箱不能超过 128 个字符")
                String email,
        @Size(max = 32, message = "手机号不能超过 32 个字符") String phone,
        Long positionId,
        @Size(max = 32, message = "雇佣类型不能超过 32 个字符") String employmentType,
        @Size(max = 128, message = "工作地不能超过 128 个字符") String workLocation,
        Long managerEmployeeId) {

    /** 兼容旧 5 参构造。 */
    public CreateEmployeeRequest(
            String employeeNo, String name, String email, String phone, Long positionId) {
        this(employeeNo, name, email, phone, positionId, null, null, null);
    }
}

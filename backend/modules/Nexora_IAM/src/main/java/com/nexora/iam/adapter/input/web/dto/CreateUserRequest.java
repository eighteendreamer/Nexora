package com.nexora.iam.adapter.input.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 创建用户请求。
 *
 * @param username    登录名
 * @param displayName 显示名
 * @param password    初始密码（明文，仅在本次请求中出现）
 * @param email       邮箱，可空
 * @param phone       手机号，可空
 * @param assignments 初始角色分配，省略时仅创建账号
 */
public record CreateUserRequest(
        @NotBlank(message = "登录名不能为空")
                @Pattern(
                        regexp = "^[a-zA-Z][a-zA-Z0-9_.-]{3,31}$",
                        message = "登录名格式不合法")
                String username,
        @NotBlank(message = "显示名不能为空") @Size(max = 32, message = "显示名不能超过 32 个字符")
                String displayName,
        @NotBlank(message = "密码不能为空") String password,
        @Email(message = "邮箱格式不合法") @Size(max = 128, message = "邮箱不能超过 128 个字符")
                String email,
        @Size(max = 32, message = "手机号不能超过 32 个字符") String phone,
        List<@NotNull @Valid UserRoleAssignmentRequest> assignments) {
}

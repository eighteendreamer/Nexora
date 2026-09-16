package com.nexora.iam.adapter.input.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

/**
 * 修改用户请求。**不含登录名与密码**——前者是审计稳定标识，后者走独立的改密接口。
 *
 * @param displayName 显示名，可空表示不修改
 * @param email       邮箱，可空表示不修改
 * @param phone       手机号，可空表示不修改
 */
public record UpdateUserRequest(
        @Size(max = 32, message = "显示名不能超过 32 个字符") String displayName,
        @Email(message = "邮箱格式不合法") @Size(max = 128, message = "邮箱不能超过 128 个字符")
                String email,
        @Size(max = 32, message = "手机号不能超过 32 个字符") String phone) {
}

package com.nexora.iam.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 登录请求。
 *
 * @param username 登录名
 * @param password 明文密码，只在本请求内使用
 */
public record LoginRequest(
        @NotBlank(message = "登录名不能为空") String username,
        @NotBlank(message = "密码不能为空") String password) {
}

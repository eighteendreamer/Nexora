package com.nexora.iam.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 自助改密请求。
 *
 * @param oldPassword 原密码
 * @param newPassword 新密码
 */
public record ChangePasswordRequest(
        @NotBlank(message = "原密码不能为空") String oldPassword,
        @NotBlank(message = "新密码不能为空") String newPassword) {
}

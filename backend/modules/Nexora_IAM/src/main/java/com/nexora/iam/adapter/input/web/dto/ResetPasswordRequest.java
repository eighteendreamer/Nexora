package com.nexora.iam.adapter.input.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 重置他人密码请求（高危）。
 *
 * <p>响应与日志中**绝不回显**该密码；重置成功后该用户其它会话会被强制失效。
 *
 * @param newPassword 新密码
 * @param confirmed   是否已二次确认
 */
public record ResetPasswordRequest(
        @NotBlank(message = "新密码不能为空") String newPassword,
        @NotNull(message = "必须显式声明是否已二次确认") Boolean confirmed) {
}

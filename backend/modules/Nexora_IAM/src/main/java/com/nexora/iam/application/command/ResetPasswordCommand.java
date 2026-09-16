package com.nexora.iam.application.command;

/**
 * 重置他人密码命令（高危，需二次确认）。
 *
 * <p>重置密码等于<strong>接管账号</strong>，是典型的横向移动手段，因此
 * 必须二次确认并留审计，且审计内容<strong>不含新密码</strong>
 * （{@code 05-permission-matrix.md} §2、§6）。
 *
 * @param newPassword 新密码
 * @param confirmed   是否已二次确认
 */
public record ResetPasswordCommand(String newPassword, boolean confirmed) {
}

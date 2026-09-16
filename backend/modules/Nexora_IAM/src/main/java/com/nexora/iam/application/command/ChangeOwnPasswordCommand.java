package com.nexora.iam.application.command;

/**
 * 自助改密命令。
 *
 * @param oldPassword 原密码
 * @param newPassword 新密码
 */
public record ChangeOwnPasswordCommand(String oldPassword, String newPassword) {
}

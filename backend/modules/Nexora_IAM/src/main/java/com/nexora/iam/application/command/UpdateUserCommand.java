package com.nexora.iam.application.command;

/**
 * 修改用户命令。
 *
 * <p>刻意<strong>不含</strong> {@code username} 与 {@code password}：
 * 登录名创建后不可修改（它是审计与排障的稳定标识），密码走独立的高危路径。
 *
 * @param displayName 显示名，为 {@code null} 表示不修改
 * @param email       邮箱，为 {@code null} 表示不修改
 * @param phone       手机号，为 {@code null} 表示不修改
 */
public record UpdateUserCommand(String displayName, String email, String phone) {
}

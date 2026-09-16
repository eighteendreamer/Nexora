package com.nexora.iam.application.command;

/**
 * 创建用户命令。
 *
 * @param username    登录名，租户内唯一
 * @param displayName 显示名
 * @param password    明文密码，由应用服务按强度策略校验后散列
 * @param email       邮箱，可为 {@code null}
 * @param phone       手机号，可为 {@code null}
 */
public record CreateUserCommand(
        String username, String displayName, String password, String email, String phone) {
}

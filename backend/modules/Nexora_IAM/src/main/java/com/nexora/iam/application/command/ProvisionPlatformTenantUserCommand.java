package com.nexora.iam.application.command;

import java.util.List;

/**
 * 平台级「在指定租户内建账号」命令。
 *
 * <p>对应 {@code docs/OPEN-DECISIONS.md} O-21 方案 A。与
 * {@link CreateUserCommand} 的差别只有两点：目标租户由调用方显式给出（而不是取自
 * 当前租户上下文），以及可一并授予该租户内的角色。
 *
 * @param username    登录名
 * @param displayName 显示名
 * @param password    初始密码（明文，仅在本次请求中出现）
 * @param email       邮箱，可空
 * @param phone       手机号，可空
 * @param roleCodes   一并授予的角色编码，可空；按<strong>目标租户</strong>解析
 * @param confirmed   是否已二次确认；跨租户建账号为高危操作
 */
public record ProvisionPlatformTenantUserCommand(
        String username,
        String displayName,
        String password,
        String email,
        String phone,
        List<String> roleCodes,
        boolean confirmed) {
}

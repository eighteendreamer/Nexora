package com.nexora.tenant.application.command;

import java.time.Instant;

/**
 * 创建租户命令。
 *
 * @param code        租户编码
 * @param name        租户名称
 * @param ownerUserId 所有者用户标识
 * @param expiredAt   到期时间，可为空表示不过期
 */
public record CreateTenantCommand(
        String code, String name, String ownerUserId, Instant expiredAt) {
}

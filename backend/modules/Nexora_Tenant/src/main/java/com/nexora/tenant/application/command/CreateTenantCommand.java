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
@SuppressWarnings("checkstyle:ParameterNumber")
public record CreateTenantCommand(
        String code,
        String name,
        String ownerUserId,
        Instant expiredAt,
        String contactName,
        String contactEmail,
        String contactPhone,
        String industry,
        String remark) {

    /** 兼容旧 4 参构造。 */
    public CreateTenantCommand(String code, String name, String ownerUserId, Instant expiredAt) {
        this(code, name, ownerUserId, expiredAt, null, null, null, null, null);
    }
}

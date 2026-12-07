package com.nexora.tenant.application.command;

import java.time.Instant;

/**
 * 修改租户命令。编码不可修改，故不在命令中。
 *
 * @param name      新名称，为空表示不修改
 * @param expiredAt 新到期时间，为空表示不修改
 */
public record UpdateTenantCommand(
        String name,
        Instant expiredAt,
        Boolean clearExpiredAt,
        String contactName,
        String contactEmail,
        String contactPhone,
        String industry,
        String remark) {

    /** 兼容旧 2 参构造。 */
    public UpdateTenantCommand(String name, Instant expiredAt) {
        this(name, expiredAt, null, null, null, null, null, null);
    }

    /** 兼容旧 7 参构造。 */
    public UpdateTenantCommand(
            String name,
            Instant expiredAt,
            String contactName,
            String contactEmail,
            String contactPhone,
            String industry,
            String remark) {
        this(name, expiredAt, null, contactName, contactEmail, contactPhone, industry, remark);
    }
}

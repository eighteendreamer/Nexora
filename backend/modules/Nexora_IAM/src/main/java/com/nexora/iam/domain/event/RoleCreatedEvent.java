package com.nexora.iam.domain.event;

import java.time.Instant;

/**
 * 角色创建事件。
 *
 * <p>订阅方：M05 Audit。
 *
 * @param tenantId   租户标识
 * @param roleId     角色标识
 * @param code       角色编码
 * @param occurredAt 发生时间
 */
public record RoleCreatedEvent(long tenantId, long roleId, String code, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param roleId   角色标识
     * @param code     角色编码
     * @return 角色创建事件
     */
    public static RoleCreatedEvent of(long tenantId, long roleId, String code) {
        return new RoleCreatedEvent(tenantId, roleId, code, Instant.now());
    }
}

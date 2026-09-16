package com.nexora.iam.domain.event;

import java.time.Instant;

/**
 * 角色撤销事件。
 *
 * <p>订阅方：M05 Audit。
 *
 * @param tenantId   租户标识
 * @param userId     用户标识
 * @param roleId     角色标识
 * @param scopeId    作用域标识
 * @param occurredAt 发生时间
 */
public record RoleRevokedEvent(
        long tenantId, long userId, long roleId, long scopeId, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @param roleId   角色标识
     * @param scopeId  作用域标识
     * @return 角色撤销事件
     */
    public static RoleRevokedEvent of(long tenantId, long userId, long roleId, long scopeId) {
        return new RoleRevokedEvent(tenantId, userId, roleId, scopeId, Instant.now());
    }
}

package com.nexora.iam.domain.event;

import java.time.Instant;

/**
 * 角色授予事件。
 *
 * <p>订阅方：M05 Audit。{@code scopeId} 必须随载荷携带，否则审计无法区分
 * 「在 A 企业授予」与「在 B 企业授予」。
 *
 * @param tenantId   租户标识
 * @param userId     用户标识
 * @param roleId     角色标识
 * @param scopeId    作用域标识
 * @param occurredAt 发生时间
 */
public record RoleAssignedEvent(
        long tenantId, long userId, long roleId, long scopeId, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @param roleId   角色标识
     * @param scopeId  作用域标识
     * @return 角色授予事件
     */
    public static RoleAssignedEvent of(long tenantId, long userId, long roleId, long scopeId) {
        return new RoleAssignedEvent(tenantId, userId, roleId, scopeId, Instant.now());
    }
}

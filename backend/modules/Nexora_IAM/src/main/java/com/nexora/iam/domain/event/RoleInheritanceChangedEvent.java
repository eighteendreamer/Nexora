package com.nexora.iam.domain.event;

import java.time.Instant;

/**
 * 角色继承关系变更事件。
 *
 * <p>订阅方：M05 Audit。继承变更会改变整条继承链上所有角色的有效权限。
 *
 * @param tenantId     租户标识
 * @param childRoleId  子角色标识
 * @param parentRoleId 父角色标识
 * @param occurredAt   发生时间
 */
public record RoleInheritanceChangedEvent(
        long tenantId, long childRoleId, long parentRoleId, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId     租户标识
     * @param childRoleId  子角色标识
     * @param parentRoleId 父角色标识
     * @return 角色继承变更事件
     */
    public static RoleInheritanceChangedEvent of(
            long tenantId, long childRoleId, long parentRoleId) {
        return new RoleInheritanceChangedEvent(
                tenantId, childRoleId, parentRoleId, Instant.now());
    }
}

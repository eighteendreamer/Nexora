package com.nexora.iam.domain.event;

import java.time.Instant;

/**
 * 角色权限点变更事件。
 *
 * <p>订阅方：M05 Audit。这是<strong>影响面最大</strong>的角色事件：
 * 改一个角色的权限点会同时改变所有持有该角色的人的权限
 * （{@code 05-permission-matrix.md} §2）。
 *
 * @param tenantId   租户标识
 * @param roleId     角色标识
 * @param occurredAt 发生时间
 */
public record RolePermissionChangedEvent(long tenantId, long roleId, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param roleId   角色标识
     * @return 角色权限点变更事件
     */
    public static RolePermissionChangedEvent of(long tenantId, long roleId) {
        return new RolePermissionChangedEvent(tenantId, roleId, Instant.now());
    }
}

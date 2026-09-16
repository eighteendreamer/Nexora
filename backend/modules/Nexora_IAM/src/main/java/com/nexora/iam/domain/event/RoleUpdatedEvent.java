package com.nexora.iam.domain.event;

import java.time.Instant;

/**
 * 角色更新事件（改名、改描述、启停）。
 *
 * <p>订阅方：M05 Audit。角色权限点变更另发
 * {@link RolePermissionChangedEvent}，便于审计追溯变更来源（决策 D39）。
 *
 * @param tenantId   租户标识
 * @param roleId     角色标识
 * @param code       角色编码
 * @param occurredAt 发生时间
 */
public record RoleUpdatedEvent(long tenantId, long roleId, String code, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param roleId   角色标识
     * @param code     角色编码
     * @return 角色更新事件
     */
    public static RoleUpdatedEvent of(long tenantId, long roleId, String code) {
        return new RoleUpdatedEvent(tenantId, roleId, code, Instant.now());
    }
}

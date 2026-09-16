package com.nexora.iam.domain.event;

import java.time.Instant;

/**
 * 角色删除事件。
 *
 * <p>订阅方：M05 Audit（记录操作人、角色编码、影响用户数）。
 *
 * @param tenantId   租户标识
 * @param roleId     角色标识
 * @param code       角色编码
 * @param occurredAt 发生时间
 */
public record RoleDeletedEvent(long tenantId, long roleId, String code, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param roleId   角色标识
     * @param code     角色编码
     * @return 角色删除事件
     */
    public static RoleDeletedEvent of(long tenantId, long roleId, String code) {
        return new RoleDeletedEvent(tenantId, roleId, code, Instant.now());
    }
}

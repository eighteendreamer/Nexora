package com.nexora.tenant.domain.event;

import java.time.Instant;

/**
 * 租户改名事件。
 *
 * @param tenantId   租户标识
 * @param oldName    原名称
 * @param newName    新名称
 * @param occurredAt 发生时间
 */
public record TenantRenamedEvent(long tenantId, String oldName, String newName, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param oldName  原名称
     * @param newName  新名称
     * @return 租户改名事件
     */
    public static TenantRenamedEvent of(long tenantId, String oldName, String newName) {
        return new TenantRenamedEvent(tenantId, oldName, newName, Instant.now());
    }
}

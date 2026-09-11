package com.nexora.tenant.domain.event;

import java.time.Instant;

/**
 * 租户创建事件。
 *
 * <p>在默认配置与默认开关写入完成后发布。订阅方：M04 System（初始化菜单可见性）、
 * M05 Audit（审计）、M21 Billing（建立订阅，P3 阶段）。
 *
 * @param tenantId    租户标识
 * @param code        租户编码
 * @param name        租户名称
 * @param ownerUserId 创建时指定的所有者
 * @param occurredAt  发生时间
 */
public record TenantCreatedEvent(
        long tenantId, String code, String name, String ownerUserId, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId    租户标识
     * @param code        租户编码
     * @param name        租户名称
     * @param ownerUserId 所有者用户标识
     * @return 租户创建事件
     */
    public static TenantCreatedEvent of(long tenantId, String code, String name, String ownerUserId) {
        return new TenantCreatedEvent(tenantId, code, name, ownerUserId, Instant.now());
    }
}

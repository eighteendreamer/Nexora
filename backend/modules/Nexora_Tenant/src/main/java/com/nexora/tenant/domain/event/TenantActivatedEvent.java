package com.nexora.tenant.domain.event;

import java.time.Instant;

/**
 * 租户启用事件（DISABLED -&gt; ACTIVE）。
 *
 * @param tenantId   租户标识
 * @param reason     启用原因
 * @param occurredAt 发生时间
 */
public record TenantActivatedEvent(long tenantId, String reason, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param reason   原因
     * @return 租户启用事件
     */
    public static TenantActivatedEvent of(long tenantId, String reason) {
        return new TenantActivatedEvent(tenantId, reason, Instant.now());
    }
}

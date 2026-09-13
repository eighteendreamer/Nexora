package com.nexora.organization.domain.event;

import java.time.Instant;

/**
 * 企业启用事件。
 *
 * <p>订阅方：M05 Audit。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param reason         启用原因
 * @param occurredAt     发生时间
 */
public record OrganizationEnabledEvent(
        long tenantId, long organizationId, String reason, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param reason         启用原因
     * @return 企业启用事件
     */
    public static OrganizationEnabledEvent of(long tenantId, long organizationId, String reason) {
        return new OrganizationEnabledEvent(tenantId, organizationId, reason, Instant.now());
    }
}

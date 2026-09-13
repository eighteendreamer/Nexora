package com.nexora.organization.domain.event;

import java.time.Instant;

/**
 * 企业停用事件。
 *
 * <p>订阅方：M05 Audit、M06 Project（该企业下项目标记不可用）。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param reason         停用原因
 * @param occurredAt     发生时间
 */
public record OrganizationDisabledEvent(
        long tenantId, long organizationId, String reason, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param reason         停用原因
     * @return 企业停用事件
     */
    public static OrganizationDisabledEvent of(long tenantId, long organizationId, String reason) {
        return new OrganizationDisabledEvent(tenantId, organizationId, reason, Instant.now());
    }
}

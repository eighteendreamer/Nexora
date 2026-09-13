package com.nexora.organization.domain.event;

import java.time.Instant;

/**
 * 企业信息变更事件。
 *
 * <p>名称、简称、Logo、行业、规模任一变更时发布。订阅方：M05 Audit。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param occurredAt     发生时间
 */
public record OrganizationUpdatedEvent(long tenantId, long organizationId, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @return 企业信息变更事件
     */
    public static OrganizationUpdatedEvent of(long tenantId, long organizationId) {
        return new OrganizationUpdatedEvent(tenantId, organizationId, Instant.now());
    }
}

package com.nexora.organization.domain.event;

import java.time.Instant;

/**
 * 团队创建事件。
 *
 * <p>订阅方：M05 Audit。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param teamId         团队标识
 * @param occurredAt     发生时间
 */
public record TeamCreatedEvent(
        long tenantId, long organizationId, long teamId, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param teamId         团队标识
     * @return 团队创建事件
     */
    public static TeamCreatedEvent of(long tenantId, long organizationId, long teamId) {
        return new TeamCreatedEvent(tenantId, organizationId, teamId, Instant.now());
    }
}

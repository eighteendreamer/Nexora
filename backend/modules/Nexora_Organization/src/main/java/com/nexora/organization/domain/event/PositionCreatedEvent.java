package com.nexora.organization.domain.event;

import java.time.Instant;

/**
 * 岗位创建事件。
 *
 * <p>订阅方：M05 Audit。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param positionId     岗位标识
 * @param occurredAt     发生时间
 */
public record PositionCreatedEvent(
        long tenantId, long organizationId, long positionId, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param positionId     岗位标识
     * @return 岗位创建事件
     */
    public static PositionCreatedEvent of(long tenantId, long organizationId, long positionId) {
        return new PositionCreatedEvent(tenantId, organizationId, positionId, Instant.now());
    }
}

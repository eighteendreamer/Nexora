package com.nexora.organization.domain.event;

import java.time.Instant;

/**
 * 岗位停用事件。
 *
 * <p>订阅方：M05 Audit。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param positionId     岗位标识
 * @param occurredAt     发生时间
 */
public record PositionDisabledEvent(
        long tenantId, long organizationId, long positionId, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param positionId     岗位标识
     * @return 岗位停用事件
     */
    public static PositionDisabledEvent of(long tenantId, long organizationId, long positionId) {
        return new PositionDisabledEvent(tenantId, organizationId, positionId, Instant.now());
    }
}

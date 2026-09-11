package com.nexora.tenant.domain.event;

import java.time.Instant;

/**
 * 租户功能开关变更事件。
 *
 * @param tenantId   租户标识
 * @param featureKey 开关标识
 * @param enabled    变更后的启用状态
 * @param occurredAt 发生时间
 */
public record TenantFeatureChangedEvent(
        long tenantId, String featureKey, boolean enabled, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId   租户标识
     * @param featureKey 开关标识
     * @param enabled    启用状态
     * @return 开关变更事件
     */
    public static TenantFeatureChangedEvent of(long tenantId, String featureKey, boolean enabled) {
        return new TenantFeatureChangedEvent(tenantId, featureKey, enabled, Instant.now());
    }
}

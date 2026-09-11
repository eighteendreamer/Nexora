package com.nexora.tenant.domain.event;

import java.time.Instant;

/**
 * 租户成员加入事件（含从 REMOVED 状态恢复）。
 *
 * @param tenantId   租户标识
 * @param userId     用户标识
 * @param memberType 成员类型
 * @param occurredAt 发生时间
 */
public record TenantMemberAddedEvent(
        long tenantId, String userId, String memberType, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId   租户标识
     * @param userId     用户标识
     * @param memberType 成员类型
     * @return 成员加入事件
     */
    public static TenantMemberAddedEvent of(long tenantId, String userId, String memberType) {
        return new TenantMemberAddedEvent(tenantId, userId, memberType, Instant.now());
    }
}

package com.nexora.tenant.domain.event;

import java.time.Instant;

/**
 * 租户成员移除事件。
 *
 * <p>订阅方：M05 Audit（审计）、M03 IAM（回收该用户在租户内的角色绑定）、
 * M20 Notification（通知）。
 *
 * @param tenantId   租户标识
 * @param userId     用户标识
 * @param reason     移除原因
 * @param occurredAt 发生时间
 */
public record TenantMemberRemovedEvent(
        long tenantId, String userId, String reason, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @param reason   原因
     * @return 成员移除事件
     */
    public static TenantMemberRemovedEvent of(long tenantId, String userId, String reason) {
        return new TenantMemberRemovedEvent(tenantId, userId, reason, Instant.now());
    }
}

package com.nexora.iam.domain.event;

import java.time.Instant;

/**
 * 用户账号启用事件。
 *
 * <p>订阅方：M05 Audit。
 *
 * @param tenantId   租户标识
 * @param userId     用户标识
 * @param occurredAt 发生时间
 */
public record UserEnabledEvent(long tenantId, long userId, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @return 用户启用事件
     */
    public static UserEnabledEvent of(long tenantId, long userId) {
        return new UserEnabledEvent(tenantId, userId, Instant.now());
    }
}

package com.nexora.iam.domain.event;

import java.time.Instant;

/**
 * 用户账号解锁事件。
 *
 * <p>订阅方：M05 Audit。锁定到期后的自动解除<strong>不发事件</strong>——
 * 那是判定时的隐式状态，发事件会在每个请求上产生噪声。
 *
 * @param tenantId   租户标识
 * @param userId     用户标识
 * @param occurredAt 发生时间
 */
public record UserUnlockedEvent(long tenantId, long userId, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @return 用户解锁事件
     */
    public static UserUnlockedEvent of(long tenantId, long userId) {
        return new UserUnlockedEvent(tenantId, userId, Instant.now());
    }
}

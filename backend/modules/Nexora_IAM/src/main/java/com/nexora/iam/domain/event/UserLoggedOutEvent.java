package com.nexora.iam.domain.event;

import java.time.Instant;

/**
 * 登出事件。
 *
 * <p>订阅方：M05 Audit。载荷不含会话 id 与令牌（实施文档 §57）。
 *
 * @param tenantId   租户标识
 * @param userId     用户标识
 * @param occurredAt 发生时间
 */
public record UserLoggedOutEvent(long tenantId, long userId, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @return 登出事件
     */
    public static UserLoggedOutEvent of(long tenantId, long userId) {
        return new UserLoggedOutEvent(tenantId, userId, Instant.now());
    }
}

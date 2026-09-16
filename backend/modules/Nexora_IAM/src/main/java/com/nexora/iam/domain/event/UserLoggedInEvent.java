package com.nexora.iam.domain.event;

import java.time.Instant;

/**
 * 登录成功事件。
 *
 * <p>订阅方：M05 Audit。载荷<strong>不含令牌</strong>（实施文档 §57）。
 *
 * @param tenantId   租户标识
 * @param userId     用户标识
 * @param username   登录名
 * @param occurredAt 发生时间
 */
public record UserLoggedInEvent(long tenantId, long userId, String username, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @param username 登录名
     * @return 登录成功事件
     */
    public static UserLoggedInEvent of(long tenantId, long userId, String username) {
        return new UserLoggedInEvent(tenantId, userId, username, Instant.now());
    }
}

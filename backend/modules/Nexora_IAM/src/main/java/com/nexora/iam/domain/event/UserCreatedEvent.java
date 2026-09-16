package com.nexora.iam.domain.event;

import java.time.Instant;

/**
 * 用户账号创建事件。
 *
 * <p>订阅方：M02 Organization（回填 {@code employee.user_id}）、M05 Audit。
 * 载荷只含标识与必要标量，<strong>不含任何密码材料</strong>
 * （{@code 06-event-contract.md} §2.1 凭据禁令）。
 *
 * @param tenantId   租户标识
 * @param userId     用户标识
 * @param username   登录名
 * @param occurredAt 发生时间
 */
public record UserCreatedEvent(long tenantId, long userId, String username, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @param username 登录名
     * @return 用户创建事件
     */
    public static UserCreatedEvent of(long tenantId, long userId, String username) {
        return new UserCreatedEvent(tenantId, userId, username, Instant.now());
    }
}

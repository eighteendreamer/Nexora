package com.nexora.iam.domain.event;

import java.time.Instant;

/**
 * 用户账号禁用事件。
 *
 * <p>订阅方：M02 Organization（同步账号状态）、M06 Project（回收项目成员身份）、
 * M05 Audit。
 *
 * @param tenantId   租户标识
 * @param userId     用户标识
 * @param reason     禁用原因
 * @param occurredAt 发生时间
 */
public record UserDisabledEvent(long tenantId, long userId, String reason, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @param reason   禁用原因
     * @return 用户禁用事件
     */
    public static UserDisabledEvent of(long tenantId, long userId, String reason) {
        return new UserDisabledEvent(tenantId, userId, reason, Instant.now());
    }
}

package com.nexora.iam.domain.event;

import java.time.Instant;

/**
 * 数据范围变更事件。
 *
 * <p>订阅方：M02 Organization、M06 Project（失效各自的数据范围缓存）、M05 Audit。
 * 数据范围是分配时的上下文，不随角色变化，因此变更只在授予/撤销/调整时发生。
 *
 * @param tenantId   租户标识
 * @param userId     用户标识
 * @param scopeId    作用域标识
 * @param occurredAt 发生时间
 */
public record DataScopeChangedEvent(long tenantId, long userId, long scopeId, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @param scopeId  作用域标识
     * @return 数据范围变更事件
     */
    public static DataScopeChangedEvent of(long tenantId, long userId, long scopeId) {
        return new DataScopeChangedEvent(tenantId, userId, scopeId, Instant.now());
    }
}

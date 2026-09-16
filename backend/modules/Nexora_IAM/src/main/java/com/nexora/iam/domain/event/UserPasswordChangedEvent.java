package com.nexora.iam.domain.event;

import java.time.Instant;

/**
 * 用户密码变更事件（改密与重置共用）。
 *
 * <p>订阅方：M05 Audit（记录操作人、目标用户、时间）。
 * <strong>只带标识与操作人，不带任何密码材料</strong>——这是本模块最重要的
 * 凭据禁令之一（{@code 06-event-contract.md} §2.1、实施文档 §57）。
 *
 * @param tenantId   租户标识
 * @param userId     目标用户标识
 * @param operatorId 操作人；自助改密时与 {@code userId} 相同
 * @param occurredAt 发生时间
 */
public record UserPasswordChangedEvent(
        long tenantId, long userId, String operatorId, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId   租户标识
     * @param userId     目标用户标识
     * @param operatorId 操作人
     * @return 密码变更事件
     */
    public static UserPasswordChangedEvent of(long tenantId, long userId, String operatorId) {
        return new UserPasswordChangedEvent(tenantId, userId, operatorId, Instant.now());
    }
}

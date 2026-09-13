package com.nexora.organization.domain.event;

import java.time.Instant;

/**
 * 邀请撤销事件。
 *
 * <p>订阅方：M05 Audit。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param invitationId   邀请标识
 * @param occurredAt     发生时间
 */
public record InvitationRevokedEvent(
        long tenantId, long organizationId, long invitationId, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param invitationId   邀请标识
     * @return 邀请撤销事件
     */
    public static InvitationRevokedEvent of(
            long tenantId, long organizationId, long invitationId) {
        return new InvitationRevokedEvent(
                tenantId, organizationId, invitationId, Instant.now());
    }
}

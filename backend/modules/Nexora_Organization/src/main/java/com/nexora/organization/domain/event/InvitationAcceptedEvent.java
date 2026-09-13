package com.nexora.organization.domain.event;

import java.time.Instant;

/**
 * 邀请接受事件。
 *
 * <p>订阅方：M03 IAM（绑定账号）、M05 Audit。接受后员工状态由 {@code PENDING}
 * 转为 {@code ACTIVE} 并回填 {@code user_id}。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param invitationId   邀请标识
 * @param employeeId     员工标识，邀请时未关联档案时为 {@code null}
 * @param userId         接受邀请的账号标识
 * @param occurredAt     发生时间
 */
public record InvitationAcceptedEvent(
        long tenantId,
        long organizationId,
        long invitationId,
        Long employeeId,
        String userId,
        Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param invitationId   邀请标识
     * @param employeeId     员工标识，可为 {@code null}
     * @param userId         接受邀请的账号标识
     * @return 邀请接受事件
     */
    public static InvitationAcceptedEvent of(
            long tenantId,
            long organizationId,
            long invitationId,
            Long employeeId,
            String userId) {
        return new InvitationAcceptedEvent(
                tenantId, organizationId, invitationId, employeeId, userId, Instant.now());
    }
}

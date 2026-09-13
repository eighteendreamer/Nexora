package com.nexora.organization.domain.event;

import java.time.Instant;

/**
 * 邀请发出事件。
 *
 * <p>订阅方：M20 Notification（发送邮件）。
 *
 * <p><strong>刻意不携带邀请令牌</strong>（{@code 06-event-contract.md} §2.6、
 * 实施文档 §57）：令牌等同凭据，事件会被日志与审计记录，写入即泄露。
 * 通知模块通过 {@code invitationId} 自行取用。
 *
 * @param tenantId       租户标识
 * @param organizationId 企业标识
 * @param invitationId   邀请标识
 * @param email          被邀请人邮箱
 * @param occurredAt     发生时间
 */
public record InvitationSentEvent(
        long tenantId, long organizationId, long invitationId, String email, Instant occurredAt) {

    /**
     * 构造事件。
     *
     * @param tenantId       租户标识
     * @param organizationId 企业标识
     * @param invitationId   邀请标识
     * @param email          被邀请人邮箱
     * @return 邀请发出事件
     */
    public static InvitationSentEvent of(
            long tenantId, long organizationId, long invitationId, String email) {
        return new InvitationSentEvent(
                tenantId, organizationId, invitationId, email, Instant.now());
    }
}

package com.nexora.organization.application.command;

/**
 * 发出企业邀请命令。
 *
 * @param email         被邀请人邮箱
 * @param employeeId    关联的员工档案标识，可为 {@code null}（允许先邀请再补档案）
 * @param expiresInDays 有效期天数，可为 {@code null} 表示取默认值
 */
public record SendInvitationCommand(String email, Long employeeId, Integer expiresInDays) {
}

package com.nexora.tenant.application.command;

/**
 * 移除租户成员命令。
 *
 * @param reason 移除原因，写入审计
 */
public record RemoveTenantMemberCommand(String reason) {
}

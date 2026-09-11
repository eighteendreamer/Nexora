package com.nexora.tenant.application.command;

/**
 * 添加租户成员命令。
 *
 * @param userId     用户标识
 * @param memberType 成员类型
 */
public record AddTenantMemberCommand(String userId, String memberType) {
}

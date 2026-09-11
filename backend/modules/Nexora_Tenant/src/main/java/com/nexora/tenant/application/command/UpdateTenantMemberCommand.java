package com.nexora.tenant.application.command;

/**
 * 修改租户成员类型命令。
 *
 * @param memberType 新的成员类型
 */
public record UpdateTenantMemberCommand(String memberType) {
}

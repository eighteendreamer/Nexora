package com.nexora.iam.application.command;

import java.util.List;

/**
 * 同步内置角色权限的命令（{@code O-55} 方案 ②）。
 *
 * @param tenantId   目标租户
 * @param roleCodes  只处理这些内置角色（空 = 全部）
 * @param dryRun     {@code true} = 只算差异不写库（⚠️ **缺省应为 true**，见下）
 * @param confirmed  二次确认（仅 {@code dryRun=false} 时要求）
 * @param operatorId 操作人（审计用）
 */
public record SyncBuiltInRolesCommand(
        long tenantId,
        List<String> roleCodes,
        boolean dryRun,
        Boolean confirmed,
        long operatorId) {
}

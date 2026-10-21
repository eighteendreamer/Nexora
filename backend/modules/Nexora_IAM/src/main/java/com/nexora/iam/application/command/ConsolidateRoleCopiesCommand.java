package com.nexora.iam.application.command;

import java.util.List;

/**
 * 角色副本合并命令（{@code O-55} 收尾）。
 *
 * @param tenantId  目标租户
 * @param roleCodes 只处理这些内置角色编码（空 = 全部）
 * @param dryRun    只算不写（**缺省 true** —— 缺省值选安全的一侧）
 * @param confirmed 执行时的二次确认（{@code dryRun=false} 时必填 {@code true}）
 * @param operatorId 操作人
 */
public record ConsolidateRoleCopiesCommand(
        long tenantId,
        List<String> roleCodes,
        boolean dryRun,
        Boolean confirmed,
        long operatorId) {
}

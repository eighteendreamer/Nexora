package com.nexora.iam.adapter.input.web.dto;

import com.nexora.iam.application.BuiltInRoleSyncService;
import java.util.List;

/**
 * 同步内置角色权限的响应。
 *
 * @param tenantId   租户
 * @param dryRun     是否只算不写
 * @param totalToAdd 一共要补多少个权限点（⚠️ dry-run 时是「将要加」的数量）
 * @param roles      每个角色的差异
 */
public record SyncBuiltInRolesResponse(
        long tenantId, boolean dryRun, int totalToAdd, List<RoleDiff> roles) {

    /**
     * 装配。
     *
     * @param result 服务结果
     * @return 响应
     */
    public static SyncBuiltInRolesResponse of(BuiltInRoleSyncService.SyncResult result) {
        return new SyncBuiltInRolesResponse(
                result.tenantId(),
                result.dryRun(),
                result.totalToAdd(),
                result.roles().stream()
                        .map(item -> new RoleDiff(
                                item.roleCode(),
                                item.current(),
                                item.expected(),
                                item.toAdd(),
                                item.roleMissing()))
                        .toList());
    }

    /**
     * 单个角色的差异。
     *
     * @param roleCode    角色编码
     * @param current     当前持有几个点
     * @param expected    按目录应有几个点
     * @param toAdd       要补的点（⚠️ 这些点会被加进去）
     * @param roleMissing ⚠️ 该租户没有这个内置角色副本 —— **不创建**，只报告
     */
    public record RoleDiff(
            String roleCode, int current, int expected, List<String> toAdd, boolean roleMissing) {
    }
}

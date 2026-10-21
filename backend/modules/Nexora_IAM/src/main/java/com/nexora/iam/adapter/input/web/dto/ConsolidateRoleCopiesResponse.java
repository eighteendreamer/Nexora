package com.nexora.iam.adapter.input.web.dto;

import com.nexora.iam.application.RoleConsolidationService;
import java.util.List;

/**
 * 合并内置角色副本的结果。
 *
 * @param tenantId       租户
 * @param dryRun         是否只算不写
 * @param totalRepointed 改挂的授权数
 * @param totalDeduped   因「已持有模板角色」而删除的授权数
 * @param totalRemoved   删除的副本数
 * @param roles          每个角色的结果
 */
public record ConsolidateRoleCopiesResponse(
        long tenantId,
        boolean dryRun,
        int totalRepointed,
        int totalDeduped,
        int totalRemoved,
        List<RoleConsolidation> roles) {

    /**
     * 由应用层结果转换。
     *
     * @param result 应用层结果
     * @return 响应
     */
    public static ConsolidateRoleCopiesResponse of(
            RoleConsolidationService.ConsolidateResult result) {
        return new ConsolidateRoleCopiesResponse(
                result.tenantId(),
                result.dryRun(),
                result.totalRepointed(),
                result.totalDeduped(),
                result.totalRemoved(),
                result.roles().stream()
                        .map(item -> new RoleConsolidation(
                                item.roleCode(),
                                item.hasCopy(),
                                item.sameAsTemplate(),
                                item.permissionCount(),
                                item.holderCount(),
                                item.repointed(),
                                item.deduped(),
                                item.removed()))
                        .toList());
    }

    /**
     * 单个角色的结果。
     *
     * @param roleCode        角色编码
     * @param hasCopy         是否存在租户副本
     * @param sameAsTemplate  副本权限集与模板一致（无需覆盖行）
     * @param permissionCount 副本持有的权限点数
     * @param holderCount     引用副本的授权行数
     * @param repointed       改挂的授权行数
     * @param deduped         去重删除的授权行数
     * @param removed         是否已删除副本
     */
    public record RoleConsolidation(
            String roleCode,
            boolean hasCopy,
            boolean sameAsTemplate,
            int permissionCount,
            int holderCount,
            int repointed,
            int deduped,
            boolean removed) {
    }
}

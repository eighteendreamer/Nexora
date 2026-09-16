package com.nexora.iam.domain.model;

import java.util.Objects;

/**
 * 角色-权限点关联。
 *
 * <p>对应 {@code 02-domain-model.md} §7.1。单独成聚合：一个角色可能挂很多权限点，
 * 每次调整一条关系都加载并锁住整个 {@code Role} 聚合会在批量授权时冲突严重。
 *
 * <p>不变式：{@code (tenantId, roleId, permissionCode)} 唯一；
 * 权限点必须已注册（由领域服务 {@code PermissionGrantPolicy} 校验）。
 *
 * @param id             主键
 * @param tenantId       归属租户
 * @param roleId         角色
 * @param permissionCode 权限点
 */
public record RolePermission(Long id, Long tenantId, Long roleId, PermissionCode permissionCode) {

    public RolePermission {
        Objects.requireNonNull(tenantId, "租户标识不能为空");
        Objects.requireNonNull(roleId, "角色标识不能为空");
        Objects.requireNonNull(permissionCode, "权限点不能为空");
    }

    /**
     * 构造关联。
     *
     * @param tenantId       租户标识
     * @param roleId         角色标识
     * @param permissionCode 权限点
     * @return 角色-权限点关联
     */
    public static RolePermission of(long tenantId, long roleId, PermissionCode permissionCode) {
        return new RolePermission(null, tenantId, roleId, permissionCode);
    }
}

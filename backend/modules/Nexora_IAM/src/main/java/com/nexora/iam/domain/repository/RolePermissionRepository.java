package com.nexora.iam.domain.repository;

import com.nexora.iam.domain.model.PermissionCode;
import java.util.Collection;
import java.util.List;

/**
 * 角色-权限点仓储。
 *
 * <p>{@link #replace(long, long, Collection)} 是<strong>全量替换</strong>而非增量：
 * 权限集合的正确性靠「一次提交一个完整集合」比「逐个增删」更容易审计与回滚
 * （{@code 04-api-contract.md} §4，决策 D27）。
 *
 * <p><strong>查询会回退到平台默认</strong>：内置角色存放在 {@code tenant_id = 0}，
 * 因此 {@link #findByRole(long, long)} / {@link #findByRoles(long, Collection)}
 * 对「本租户未配置」的角色返回平台保留租户的权限点；本租户已配置的角色以本租户为准
 * （决策 D16：内置角色权限点可被裁剪，裁剪后不得把平台默认值并回来）。
 */
public interface RolePermissionRepository {

    /**
     * 全量替换角色的权限点集合。
     *
     * @param tenantId    租户标识
     * @param roleId      角色标识
     * @param permissions 新的权限点集合，为空表示清空
     */
    void replace(long tenantId, long roleId, Collection<PermissionCode> permissions);

    /**
     * 查询角色的权限点。
     *
     * @param tenantId 租户标识
     * @param roleId   角色标识
     * @return 权限点列表
     */
    List<PermissionCode> findByRole(long tenantId, long roleId);

    /**
     * 批量查询多个角色的权限点（有效权限展开用，避免逐角色打库）。
     *
     * @param tenantId 租户标识
     * @param roleIds  角色标识集合
     * @return 权限点列表，可能含重复
     */
    List<PermissionCode> findByRoles(long tenantId, Collection<Long> roleIds);

    /**
     * 统计引用某权限点的角色数。删除或裁剪权限点前用它评估影响面。
     *
     * @param permissionCode 权限编码
     * @return 引用数
     */
    long countByPermission(String permissionCode);
}

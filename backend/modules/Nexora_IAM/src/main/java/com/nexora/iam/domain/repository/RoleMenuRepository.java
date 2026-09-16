package com.nexora.iam.domain.repository;

import java.util.Collection;
import java.util.List;

/**
 * 角色-菜单可见性仓储。
 *
 * <p>与 {@link RolePermissionRepository} 同理，采用<strong>全量替换</strong>语义。
 */
public interface RoleMenuRepository {

    /**
     * 全量替换角色可见的菜单集合。
     *
     * @param tenantId 租户标识
     * @param roleId   角色标识
     * @param menuIds  菜单标识集合，为空表示清空
     */
    void replace(long tenantId, long roleId, Collection<Long> menuIds);

    /**
     * 查询角色可见的菜单标识。
     *
     * @param tenantId 租户标识
     * @param roleId   角色标识
     * @return 菜单标识列表
     */
    List<Long> findMenuIdsByRole(long tenantId, long roleId);

    /**
     * 批量查询多个角色可见的菜单标识（组装用户可见菜单树用）。
     *
     * @param tenantId 租户标识
     * @param roleIds  角色标识集合
     * @return 菜单标识列表，可能含重复
     */
    List<Long> findMenuIdsByRoles(long tenantId, Collection<Long> roleIds);
}

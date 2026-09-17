package com.nexora.iam.domain.repository;

import com.nexora.iam.domain.model.MenuCode;
import java.util.Collection;
import java.util.List;

/**
 * 角色-菜单可见性仓储。
 *
 * <p>与 {@link RolePermissionRepository} 同理，采用<strong>全量替换</strong>语义。
 *
 * <p>关联键是<strong>菜单编码</strong>而不是菜单标识（决策 D1）：菜单目录已迁至 M04，
 * 本模块只持有编码引用，菜单重建或换 id 不会打断已有角色配置。
 * 编码是否真实存在由写入用例经 {@code MenuCatalogFacade} 校验，本仓储不做跨模块校验。
 */
public interface RoleMenuRepository {

    /**
     * 全量替换角色可见的菜单集合。
     *
     * @param tenantId  租户标识
     * @param roleId    角色标识
     * @param menuCodes 菜单编码集合，为空表示清空
     */
    void replace(long tenantId, long roleId, Collection<MenuCode> menuCodes);

    /**
     * 查询角色可见的菜单编码。
     *
     * @param tenantId 租户标识
     * @param roleId   角色标识
     * @return 菜单编码列表
     */
    List<MenuCode> findMenuCodesByRole(long tenantId, long roleId);

    /**
     * 批量查询多个角色可见的菜单编码（组装用户可见菜单树用）。
     *
     * @param tenantId 租户标识
     * @param roleIds  角色标识集合
     * @return 菜单编码列表，可能含重复
     */
    List<MenuCode> findMenuCodesByRoles(long tenantId, Collection<Long> roleIds);
}

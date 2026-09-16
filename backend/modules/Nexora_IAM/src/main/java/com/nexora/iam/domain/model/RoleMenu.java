package com.nexora.iam.domain.model;

import java.util.Objects;

/**
 * 角色-菜单可见性关联。
 *
 * <p>对应 {@code 02-domain-model.md} §7.2。菜单本身是平台级元数据，
 * 但「哪个角色能看见哪个菜单」是租户私有数据，因此本关联带 {@code tenant_id}。
 *
 * @param id       主键
 * @param tenantId 归属租户
 * @param roleId   角色
 * @param menuId   菜单
 */
public record RoleMenu(Long id, Long tenantId, Long roleId, Long menuId) {

    public RoleMenu {
        Objects.requireNonNull(tenantId, "租户标识不能为空");
        Objects.requireNonNull(roleId, "角色标识不能为空");
        Objects.requireNonNull(menuId, "菜单标识不能为空");
    }

    /**
     * 构造关联。
     *
     * @param tenantId 租户标识
     * @param roleId   角色标识
     * @param menuId   菜单标识
     * @return 角色-菜单关联
     */
    public static RoleMenu of(long tenantId, long roleId, long menuId) {
        return new RoleMenu(null, tenantId, roleId, menuId);
    }
}

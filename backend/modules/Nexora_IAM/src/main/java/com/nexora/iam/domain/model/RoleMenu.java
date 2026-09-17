package com.nexora.iam.domain.model;

import java.util.Objects;

/**
 * 角色-菜单可见性关联。
 *
 * <p>对应 {@code 02-domain-model.md} §7.2。菜单目录是平台级元数据，权威来源在
 * M04 的 {@code core.sys_menu}；「哪个角色能看见哪个菜单」是租户私有数据，
 * 因此本关联带 {@code tenant_id}。
 *
 * <p><strong>按 {@code menuCode} 而不是 {@code menuId} 关联</strong>（决策 D1）：
 * 编码是跨模块引用的稳定标识，菜单结构变化（重建、换 id）不会打断已有的角色配置。
 * 代价是失去外键保护，一致性改由写入时经 {@code MenuCatalogFacade} 校验编码存在来保证。
 *
 * @param id       主键
 * @param tenantId 归属租户
 * @param roleId   角色
 * @param menuCode 菜单编码
 */
public record RoleMenu(Long id, Long tenantId, Long roleId, MenuCode menuCode) {

    public RoleMenu {
        Objects.requireNonNull(tenantId, "租户标识不能为空");
        Objects.requireNonNull(roleId, "角色标识不能为空");
        Objects.requireNonNull(menuCode, "菜单编码不能为空");
    }

    /**
     * 构造关联。
     *
     * @param tenantId 租户标识
     * @param roleId   角色标识
     * @param menuCode 菜单编码
     * @return 角色-菜单关联
     */
    public static RoleMenu of(long tenantId, long roleId, MenuCode menuCode) {
        return new RoleMenu(null, tenantId, roleId, menuCode);
    }
}

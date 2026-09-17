package com.nexora.iam.application.query;

import com.nexora.iam.domain.model.Role;
import java.util.List;

/**
 * 角色详情读模型。
 *
 * <p>把角色详情页需要的四块内容一次查全：基本信息、权限点、可见菜单、父角色。
 * 刻意不把权限点内联进 {@code Role} 聚合：那会让每次加载角色都拖着整个权限集合，
 * 而权限集合的读取有独立的仓储与替换语义。
 *
 * <p>菜单用<strong>编码</strong>而不是标识：菜单目录归 M04，按编码关联后
 * 菜单重建不会打断角色配置。
 *
 * @param role        角色聚合
 * @param permissions 已授予的权限点编码
 * @param menuCodes   可见菜单编码
 * @param parentRoles 直接父角色
 */
public record RoleDetail(
        Role role, List<String> permissions, List<String> menuCodes, List<Role> parentRoles) {

    public RoleDetail {
        permissions = permissions == null ? List.of() : List.copyOf(permissions);
        menuCodes = menuCodes == null ? List.of() : List.copyOf(menuCodes);
        parentRoles = parentRoles == null ? List.of() : List.copyOf(parentRoles);
    }
}

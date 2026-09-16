package com.nexora.iam.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.IamErrorCode;
import java.util.Objects;

/**
 * 菜单聚合根。
 *
 * <p>对应 {@code 02-domain-model.md} §5。菜单是<strong>权限点的可视化载体</strong>：
 * 用户能看到某菜单 ⟺ 其角色集合包含该菜单的 {@code permissionCode}。
 *
 * <p>本模块只管「谁能看见」，不管「长什么样」——图标、排序展示、前端路由注册
 * 归 M04 System。{@code path} 只作为路由标识透出，不解释其内容。
 *
 * <p>与权限点一样是<strong>平台级元数据</strong>（决策 D3），不带 {@code tenant_id}；
 * 「角色能看见哪些菜单」才带租户（{@code iam_role_menu}）。
 *
 * @param id             主键
 * @param parentId       上级菜单标识，可为 {@code null}
 * @param code           菜单编码，全局唯一
 * @param name           菜单名称
 * @param type           类型
 * @param path           前端路由，可为 {@code null}
 * @param permissionCode 关联权限点，目录类为 {@code null}
 * @param sortOrder      同级排序
 */
public record Menu(
        Long id,
        Long parentId,
        MenuCode code,
        String name,
        MenuType type,
        String path,
        PermissionCode permissionCode,
        int sortOrder) {

    public Menu {
        Objects.requireNonNull(code, "菜单编码不能为空");
        Objects.requireNonNull(type, "菜单类型不能为空");
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("菜单名称不能为空");
        }
        if (type.requiresPermission() && permissionCode == null) {
            throw new NexoraException(
                    IamErrorCode.IAM_MENU_CODE_INVALID,
                    "菜单 " + code.value() + " 的类型为 " + type + "，必须关联权限点");
        }
    }

    /**
     * 注册一个菜单。
     *
     * @param parentId       上级菜单标识，可为 {@code null}
     * @param code           菜单编码
     * @param name           菜单名称
     * @param type           类型
     * @param path           前端路由，可为 {@code null}
     * @param permissionCode 关联权限点，目录类可为 {@code null}
     * @param sortOrder      同级排序
     * @return 菜单
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Menu of(
            Long parentId,
            MenuCode code,
            String name,
            MenuType type,
            String path,
            PermissionCode permissionCode,
            int sortOrder) {
        return new Menu(null, parentId, code, name, type, path, permissionCode, sortOrder);
    }
}

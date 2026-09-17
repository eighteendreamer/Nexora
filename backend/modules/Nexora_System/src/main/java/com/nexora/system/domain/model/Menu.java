package com.nexora.system.domain.model;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.system.domain.SystemErrorCode;
import java.util.Objects;

/**
 * 菜单目录。
 *
 * <p>平台级元数据（无租户维度）：菜单是代码契约的一部分，所有租户共用一份。
 *
 * @param id             菜单标识
 * @param parentId       上级菜单，可空
 * @param code           编码（跨模块引用的稳定标识）
 * @param name           名称
 * @param type           类型
 * @param path           前端路由，目录类可空
 * @param icon           图标名
 * @param i18nKey        国际化 key，可空
 * @param permissionCode 绑定权限点，目录类为空
 * @param sortOrder      同级排序
 * @param visible        是否在侧栏显示
 */
public record Menu(
        Long id,
        Long parentId,
        MenuCode code,
        String name,
        MenuType type,
        String path,
        String icon,
        String i18nKey,
        String permissionCode,
        int sortOrder,
        boolean visible) {

    public Menu {
        Objects.requireNonNull(code, "菜单编码不能为空");
        Objects.requireNonNull(type, "菜单类型不能为空");
        if (name == null || name.isBlank()) {
            throw new NexoraException(
                    SystemErrorCode.CONFIG_VALUE_INVALID, "菜单名称不能为空");
        }
        // 菜单与按钮必须绑定权限点，否则会出现「看得见却进不去」或「看不见却能调接口」
        if (type.requiresPermission() && (permissionCode == null || permissionCode.isBlank())) {
            throw new NexoraException(
                    SystemErrorCode.CONFIG_VALUE_INVALID,
                    "菜单类型 " + type + " 必须绑定权限点，菜单：" + code.value());
        }
        // 自环由数据库 CHECK 兜底，这里提前拦一道以给出可读错误
        if (id != null && id.equals(parentId)) {
            throw new NexoraException(
                    SystemErrorCode.MENU_CYCLE, "菜单不能以自己为上级：" + code.value());
        }
    }

    /**
     * 构造菜单。
     *
     * @param id             标识，新建时为 {@code null}
     * @param parentId       上级
     * @param code           编码
     * @param name           名称
     * @param type           类型
     * @param path           路由
     * @param icon           图标
     * @param i18nKey        国际化 key
     * @param permissionCode 权限点
     * @param sortOrder      排序
     * @param visible        是否显示
     * @return 菜单
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static Menu of(
            Long id,
            Long parentId,
            MenuCode code,
            String name,
            MenuType type,
            String path,
            String icon,
            String i18nKey,
            String permissionCode,
            int sortOrder,
            boolean visible) {
        return new Menu(
                id, parentId, code, name, type, path, icon, i18nKey, permissionCode, sortOrder, visible);
    }

    /**
     * 修改可变属性（编码与类型不可改：编码是跨模块引用键，改类型会破坏权限绑定语义）。
     *
     * @param newName           新名称
     * @param newPath           新路由
     * @param newIcon           新图标
     * @param newI18nKey        新国际化 key
     * @param newPermissionCode 新权限点
     * @param newSortOrder      新排序
     * @param newVisible        是否显示
     * @return 修改后的菜单
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public Menu update(
            String newName,
            String newPath,
            String newIcon,
            String newI18nKey,
            String newPermissionCode,
            int newSortOrder,
            boolean newVisible) {
        return new Menu(
                id,
                parentId,
                code,
                newName == null || newName.isBlank() ? name : newName,
                type,
                newPath == null ? path : newPath,
                newIcon == null ? icon : newIcon,
                newI18nKey == null ? i18nKey : newI18nKey,
                newPermissionCode == null ? permissionCode : newPermissionCode,
                newSortOrder,
                newVisible);
    }

    /** 是否允许删除（有下级时由应用层拒绝）。 */
    public boolean isDirectory() {
        return type == MenuType.DIRECTORY;
    }
}

package com.nexora.system.domain.model;

/**
 * 菜单类型。
 *
 * <p>目录类不绑定权限点（它只是分组容器），菜单与按钮类必须绑定——
 * 否则「能看见入口但点进去 403」或「看不见但能直接调接口」的错位就会出现。
 */
public enum MenuType {

    /** 目录：只用于分组，不绑定权限点。 */
    DIRECTORY,

    /** 菜单：可路由到页面，必须绑定权限点。 */
    MENU,

    /** 按钮：页面内的操作点，必须绑定权限点。 */
    BUTTON;

    /** 是否要求绑定权限点。 */
    public boolean requiresPermission() {
        return this != DIRECTORY;
    }
}

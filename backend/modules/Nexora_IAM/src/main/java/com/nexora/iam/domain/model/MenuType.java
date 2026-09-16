package com.nexora.iam.domain.model;

/**
 * 菜单类型。
 *
 * <p>对应 {@code 02-domain-model.md} §5.1：{@link #MENU} 与 {@link #BUTTON}
 * 必须有权限点，否则「看不见」就无从判定；{@link #DIRECTORY} 是纯分组节点。
 */
public enum MenuType {

    /** 目录：纯分组节点，无需权限点。 */
    DIRECTORY,

    /** 菜单：可路由页面，必须有权限点。 */
    MENU,

    /** 按钮：页面内操作点，必须有权限点。 */
    BUTTON;

    /**
     * 是否必须关联权限点。
     *
     * @return 菜单与按钮返回 {@code true}
     */
    public boolean requiresPermission() {
        return this != DIRECTORY;
    }
}

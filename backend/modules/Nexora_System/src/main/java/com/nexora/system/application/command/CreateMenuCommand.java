package com.nexora.system.application.command;

/**
 * 创建菜单命令。
 *
 * <p>{@code code} 只在创建时给出：它是 M03 角色-菜单关联的引用键，
 * 修改会打断已有角色配置，因此<strong>不提供改码接口</strong>（决策 D29）。
 *
 * @param parentId       上级菜单，可为 {@code null}（根节点）
 * @param code           菜单编码，全局唯一且创建后不可变
 * @param name           菜单名称
 * @param type           类型：DIRECTORY / MENU / BUTTON
 * @param path           前端路由，目录类可为 {@code null}
 * @param icon           图标名，可为 {@code null}
 * @param i18nKey        国际化 key，可为 {@code null}
 * @param permissionCode 绑定权限点，MENU / BUTTON 必填，DIRECTORY 必须为空
 * @param sortOrder      同级排序
 * @param visible        是否在侧栏显示
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record CreateMenuCommand(
        Long parentId,
        String code,
        String name,
        String type,
        String path,
        String icon,
        String i18nKey,
        String permissionCode,
        int sortOrder,
        boolean visible) {
}

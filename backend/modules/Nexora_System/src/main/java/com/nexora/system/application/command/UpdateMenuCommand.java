package com.nexora.system.application.command;

/**
 * 修改菜单命令（部分更新）。
 *
 * <p>编码与类型不在命令里：编码是跨模块引用键，类型决定权限绑定语义，
 * 二者一旦发布就不可改——要改只能删了重建（决策 D29）。
 *
 * <p>{@code sortOrder} 与 {@code visible} 用装箱类型：{@code null} 表示「不改」。
 * 用基本类型的话，漏传会被静默当作 {@code false} / {@code 0}，
 * 表现为「只想改个名字，菜单却从侧栏消失了」。
 *
 * @param name           新名称，{@code null} 表示不改
 * @param path           新路由，{@code null} 表示不改
 * @param icon           新图标，{@code null} 表示不改
 * @param i18nKey        新国际化 key，{@code null} 表示不改
 * @param permissionCode 新权限点，{@code null} 表示不改
 * @param sortOrder      新排序，{@code null} 表示不改
 * @param visible        是否显示，{@code null} 表示不改
 */
public record UpdateMenuCommand(
        String name,
        String path,
        String icon,
        String i18nKey,
        String permissionCode,
        Integer sortOrder,
        Boolean visible) {
}

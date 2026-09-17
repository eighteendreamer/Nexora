package com.nexora.system.api;

import java.util.List;

/**
 * 菜单只读快照（嵌套结构）。
 *
 * <p>带 {@code children} 而不是只给扁平列表：调用方（前端侧栏、M03 的可见性裁剪）
 * 拿到的就是可直接渲染的树，不需要自己再拼一次——让每个调用方各拼一次树，
 * 等于把「孤儿节点怎么处理」这条规则复制到各处，迟早不一致。
 *
 * <p>{@code code} 是跨模块引用的稳定标识（M03 的角色-菜单关联按它建立），
 * 因此它是本快照里唯一可用于关联的字段；{@code id} 会随菜单重建而变化。
 *
 * @param id             菜单标识
 * @param parentId       上级菜单标识，根节点为 {@code null}
 * @param code           菜单编码
 * @param name           菜单名称
 * @param type           类型：DIRECTORY / MENU / BUTTON
 * @param path           前端路由，可为 {@code null}
 * @param icon           图标名，可为 {@code null}
 * @param i18nKey        国际化 key，可为 {@code null}
 * @param permissionCode 关联权限点，目录类为 {@code null}
 * @param sortOrder      同级排序
 * @param visible        是否在侧栏显示
 * @param children       直接下级
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record MenuSnapshot(
        Long id,
        Long parentId,
        String code,
        String name,
        String type,
        String path,
        String icon,
        String i18nKey,
        String permissionCode,
        int sortOrder,
        boolean visible,
        List<MenuSnapshot> children) {

    public MenuSnapshot {
        children = children == null ? List.of() : List.copyOf(children);
    }
}

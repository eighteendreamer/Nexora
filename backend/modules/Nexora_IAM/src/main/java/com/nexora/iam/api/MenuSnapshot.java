package com.nexora.iam.api;

import java.util.List;

/**
 * 菜单只读快照（嵌套结构）。
 *
 * <p>本模块只管「谁能看见」，不管「长什么样」——图标、排序展示、前端路由注册
 * 归 M04 System。{@code path} 只作为路由标识透出。
 *
 * @param id             菜单标识
 * @param parentId       上级菜单标识，可为 {@code null}
 * @param code           菜单编码
 * @param name           菜单名称
 * @param type           类型：DIRECTORY / MENU / BUTTON
 * @param path           前端路由，可为 {@code null}
 * @param permissionCode 关联权限点，目录类为 {@code null}
 * @param sortOrder      同级排序
 * @param children       直接下级
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record MenuSnapshot(
        long id,
        Long parentId,
        String code,
        String name,
        String type,
        String path,
        String permissionCode,
        int sortOrder,
        List<MenuSnapshot> children) {

    public MenuSnapshot {
        children = children == null ? List.of() : List.copyOf(children);
    }
}

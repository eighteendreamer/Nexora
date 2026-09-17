package com.nexora.system.adapter.input.web.dto;

import com.nexora.system.domain.model.Menu;

/**
 * 菜单响应（扁平）。
 *
 * <p>对应 {@code 04-api-contract.md} §2 的 {@code GET /menus}。管理界面的表格视图
 * 需要扁平结构以便搜索与批量操作，树形视图见 {@link MenuTreeResponse}。
 *
 * @param id             菜单标识
 * @param parentId       上级菜单标识，根节点为 {@code null}
 * @param code           菜单编码
 * @param name           菜单名称
 * @param type           类型：DIRECTORY / MENU / BUTTON
 * @param path           前端路由，可为 {@code null}
 * @param icon           图标名，可为 {@code null}
 * @param i18nKey        国际化 key，可为 {@code null}
 * @param permissionCode 绑定权限点，目录类为 {@code null}
 * @param sortOrder      同级排序
 * @param visible        是否在侧栏显示
 */
public record MenuResponse(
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
        boolean visible) {

    /**
     * 由领域菜单转换。
     *
     * @param menu 领域菜单
     * @return 菜单响应
     */
    public static MenuResponse from(Menu menu) {
        return new MenuResponse(
                menu.id(),
                menu.parentId(),
                menu.code().value(),
                menu.name(),
                menu.type().name(),
                menu.path(),
                menu.icon(),
                menu.i18nKey(),
                menu.permissionCode(),
                menu.sortOrder(),
                menu.visible());
    }
}

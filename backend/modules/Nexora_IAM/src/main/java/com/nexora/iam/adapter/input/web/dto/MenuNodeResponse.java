package com.nexora.iam.adapter.input.web.dto;

import com.nexora.iam.application.query.MenuTreeNode;
import java.util.List;

/**
 * 菜单节点响应（嵌套），用于 {@code GET /auth/me} 的可见菜单树。
 *
 * <p><strong>不带 {@code id}</strong>：跨模块与前后端引用菜单一律用 {@code code}。
 * 菜单标识会随菜单重建变化，用它做关联的配置（如 {@code PUT /roles/{id}/menus}）
 * 会在重建后静默失效——那正是这次迁移要消除的问题。
 *
 * <p>完整菜单目录（图标、排序、国际化 key）请走 M04 的
 * {@code GET /api/v1/system/menus/tree}；这里只回答「这个人能看见哪些」。
 *
 * @param code     菜单编码
 * @param name     菜单名称
 * @param path     前端路由，目录类为 {@code null}
 * @param children 直接下级
 */
public record MenuNodeResponse(String code, String name, String path, List<MenuNodeResponse> children) {

    public MenuNodeResponse {
        children = children == null ? List.of() : List.copyOf(children);
    }

    /**
     * 由树节点转换。
     *
     * @param node 树节点
     * @return 菜单节点响应
     */
    public static MenuNodeResponse from(MenuTreeNode node) {
        return new MenuNodeResponse(
                node.code(),
                node.name(),
                node.path(),
                node.children().stream().map(MenuNodeResponse::from).toList());
    }
}

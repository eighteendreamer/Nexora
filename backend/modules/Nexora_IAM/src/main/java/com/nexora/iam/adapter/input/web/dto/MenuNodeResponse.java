package com.nexora.iam.adapter.input.web.dto;

import com.nexora.iam.application.query.MenuTreeNode;
import java.util.List;

/**
 * 菜单节点响应（嵌套）。
 *
 * <p>只含「谁能看见」所需的字段；图标、展示配置归 M04 System。
 *
 * <p><strong>必须带 {@code id}</strong>：角色配置菜单可见性时提交的是 {@code menuIds}
 * （见 04-api-contract.md §4 的 PUT /roles/{id}/menus），前端只有拿到 id 才能把树节点
 * 映射成可提交的集合。早期版本漏了这个字段，导致菜单权限在前端根本无法配置。
 *
 * @param id       菜单标识
 * @param code     菜单编码
 * @param name     菜单名称
 * @param path     前端路由，可为 {@code null}
 * @param children 直接下级
 */
public record MenuNodeResponse(
        Long id, String code, String name, String path, List<MenuNodeResponse> children) {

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
                node.id(),
                node.code(),
                node.name(),
                node.path(),
                node.children().stream().map(MenuNodeResponse::from).toList());
    }
}

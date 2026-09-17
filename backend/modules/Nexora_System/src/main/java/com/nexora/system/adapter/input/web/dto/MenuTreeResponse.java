package com.nexora.system.adapter.input.web.dto;

import com.nexora.system.application.query.MenuTreeNode;
import java.util.List;

/**
 * 菜单树节点响应（嵌套）。
 *
 * <p>对应 {@code 04-api-contract.md} §2 的 {@code GET /menus/tree}。树由后端组装
 * （{@code MenuTreeAssembler}），前端一次查询即可渲染，不需要逐层递归打库。
 *
 * <p>比 M03 的侧栏节点多了 {@code icon} / {@code i18nKey} / {@code visible}：
 * 这里服务的是管理界面，编辑表单要能回填全部可编辑属性。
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
 * @param children       直接下级，无下级时为空列表
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record MenuTreeResponse(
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
        List<MenuTreeResponse> children) {

    public MenuTreeResponse {
        children = children == null ? List.of() : List.copyOf(children);
    }

    /**
     * 由树节点读模型转换。
     *
     * @param node 树节点
     * @return 菜单树节点响应
     */
    public static MenuTreeResponse from(MenuTreeNode node) {
        return new MenuTreeResponse(
                node.id(),
                node.parentId(),
                node.code(),
                node.name(),
                node.type(),
                node.path(),
                node.icon(),
                node.i18nKey(),
                node.permissionCode(),
                node.sortOrder(),
                node.visible(),
                node.children().stream().map(MenuTreeResponse::from).toList());
    }
}

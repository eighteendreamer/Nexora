package com.nexora.iam.application.query;

import com.nexora.iam.domain.model.Menu;
import java.util.List;

/**
 * 菜单树节点读模型。
 *
 * <p>树由<strong>后端组装</strong>：前端拿到嵌套结构而非扁平列表，
 * 一次查询即可完成，不需要逐层递归打库。
 *
 * @param id             菜单标识
 * @param parentId       上级菜单标识，根节点为 {@code null}
 * @param code           菜单编码
 * @param name           菜单名称
 * @param type           类型
 * @param path           前端路由，可为 {@code null}
 * @param permissionCode 关联权限点，目录类为 {@code null}
 * @param sortOrder      同级排序
 * @param children       直接下级
 */
@SuppressWarnings("checkstyle:ParameterNumber")
public record MenuTreeNode(
        Long id,
        Long parentId,
        String code,
        String name,
        String type,
        String path,
        String permissionCode,
        int sortOrder,
        List<MenuTreeNode> children) {

    public MenuTreeNode {
        children = children == null ? List.of() : List.copyOf(children);
    }

    /**
     * 由菜单构造叶子节点。
     *
     * @param menu 菜单
     * @return 树节点
     */
    public static MenuTreeNode leaf(Menu menu) {
        return new MenuTreeNode(
                menu.id(),
                menu.parentId(),
                menu.code().value(),
                menu.name(),
                menu.type().name(),
                menu.path(),
                menu.permissionCode() == null ? null : menu.permissionCode().value(),
                menu.sortOrder(),
                List.of());
    }

    /**
     * 由菜单与已组装好的下级构造分支节点。
     *
     * @param menu     菜单
     * @param children 直接下级
     * @return 树节点
     */
    public static MenuTreeNode branch(Menu menu, List<MenuTreeNode> children) {
        return new MenuTreeNode(
                menu.id(),
                menu.parentId(),
                menu.code().value(),
                menu.name(),
                menu.type().name(),
                menu.path(),
                menu.permissionCode() == null ? null : menu.permissionCode().value(),
                menu.sortOrder(),
                children);
    }
}

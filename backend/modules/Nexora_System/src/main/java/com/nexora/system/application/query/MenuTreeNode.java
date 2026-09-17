package com.nexora.system.application.query;

import com.nexora.system.domain.model.Menu;
import java.util.List;

/**
 * 菜单树节点读模型。
 *
 * <p>树由<strong>后端组装</strong>（见 {@code MenuTreeAssembler}）：前端拿到嵌套结构，
 * 一次查询即可渲染，不需要逐层递归打库。
 *
 * <p>比 M03 的侧栏节点多了 {@code icon}、{@code i18nKey}、{@code visible}：
 * 这里服务的是管理界面，编辑表单要能回填全部可编辑属性，否则管理员改一次图标
 * 就得再发一次详情请求。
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
public record MenuTreeNode(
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
        List<MenuTreeNode> children) {

    public MenuTreeNode {
        children = children == null ? List.of() : List.copyOf(children);
    }

    /**
     * 由菜单与已组装好的下级构造节点。
     *
     * @param menu     菜单
     * @param children 直接下级，可为 {@code null}
     * @return 树节点
     */
    public static MenuTreeNode of(Menu menu, List<MenuTreeNode> children) {
        return new MenuTreeNode(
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
                menu.visible(),
                children);
    }
}

package com.nexora.iam.application;

import com.nexora.iam.application.query.MenuTreeNode;
import com.nexora.system.api.MenuSnapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 可见菜单组装器：把 M04 的完整菜单树裁剪成「这个用户能看见的侧栏」。
 *
 * <p>输入是 M04 {@code MenuCatalogFacade#tree()} 的快照（
 * {@link com.nexora.system.api.MenuSnapshot}），输出是本模块的
 * {@link MenuTreeNode}——本模块不持有菜单结构，只在其上做一次可见性裁剪。
 *
 * <p>与 M04 的同名工具（{@code com.nexora.system.application.MenuTreeAssembler}）
 * 有一处<strong>刻意不同</strong>：M04 组装的是管理界面的菜单维护树，
 * 空目录必须保留（管理员正要编辑那个刚建好的目录）；这里组装的是用户侧栏，
 * 空目录对用户毫无意义所以要剪掉。
 *
 * <p>刻意做成无状态工具而非 Spring Bean：它没有依赖、没有状态，
 * 注册成 Bean 只会让调用方多一层注入。
 */
final class VisibleMenuAssembler {

    /** 目录类型标识，与 M04 {@code MenuType.DIRECTORY} 对应。 */
    private static final String DIRECTORY = "DIRECTORY";

    private VisibleMenuAssembler() {
    }

    /**
     * 裁剪菜单树。
     *
     * <p>可见性判定（{@code 02-domain-model.md} §5.2）：
     * <ul>
     *   <li>菜单挂了权限点 → 该权限点在用户的有效权限集合内即可见；</li>
     *   <li>角色-菜单映射里显式勾选过 → 可见（允许平台方在权限点之外做额外裁剪）；</li>
     *   <li>目录（无权限点）→ 仅当有可见下级时才出现在树里。</li>
     * </ul>
     *
     * @param roots            完整菜单树（M04 提供，已按同级排序）
     * @param permissions      用户的有效权限点编码集合
     * @param grantedMenuCodes 用户所属角色显式勾选过的菜单编码集合
     * @return 可见菜单树（根节点列表）
     */
    static List<MenuTreeNode> filter(
            List<MenuSnapshot> roots, Set<String> permissions, Set<String> grantedMenuCodes) {
        if (roots == null || roots.isEmpty()) {
            return List.of();
        }
        List<MenuTreeNode> visible = new ArrayList<>();
        for (MenuSnapshot root : roots) {
            MenuTreeNode node = filterNode(root, permissions, grantedMenuCodes);
            if (node != null) {
                visible.add(node);
            }
        }
        return List.copyOf(visible);
    }

    /**
     * 递归裁剪单个节点：不可见返回 {@code null}，由调用方丢弃。
     *
     * <p>父节点不可见时其整棵子树一并丢弃，而不是把可见的下级提到根上：
     * 下级脱离父级出现在侧栏顶层，用户既找不到位置，也无从判断这是配置错误。
     */
    private static MenuTreeNode filterNode(
            MenuSnapshot node, Set<String> permissions, Set<String> grantedMenuCodes) {
        List<MenuTreeNode> children = new ArrayList<>();
        for (MenuSnapshot child : node.children()) {
            MenuTreeNode filtered = filterNode(child, permissions, grantedMenuCodes);
            if (filtered != null) {
                children.add(filtered);
            }
        }
        boolean directory = DIRECTORY.equals(node.type());
        if (directory) {
            // 目录没有权限点，可见性完全由「有没有看得见的下级」决定
            return children.isEmpty()
                    ? null
                    : new MenuTreeNode(node.code(), node.name(), node.path(), children);
        }
        boolean granted = grantedMenuCodes.contains(node.code())
                || (node.permissionCode() != null && permissions.contains(node.permissionCode()));
        return granted
                ? new MenuTreeNode(node.code(), node.name(), node.path(), children)
                : null;
    }
}

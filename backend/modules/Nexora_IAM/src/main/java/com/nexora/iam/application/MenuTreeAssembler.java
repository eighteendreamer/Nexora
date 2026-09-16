package com.nexora.iam.application;

import com.nexora.iam.application.query.MenuTreeNode;
import com.nexora.iam.domain.model.Menu;
import com.nexora.iam.domain.model.MenuType;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 菜单树组装器。
 *
 * <p>树由后端组装（与 M02 部门树同一取舍）：前端拿到嵌套结构，
 * 一次查询即可完成，不需要逐层递归打库。
 *
 * <p>刻意做成包级工具而非 Spring Bean：它没有依赖、没有状态，
 * 注册成 Bean 只会让调用方多一层注入。
 */
final class MenuTreeAssembler {

    /** 同级排序：先排序值，再主键，保证结果稳定可断言。 */
    private static final Comparator<Menu> ORDER =
            Comparator.comparingInt(Menu::sortOrder).thenComparing(Menu::id);

    private MenuTreeAssembler() {
    }

    /**
     * 组装菜单树，并裁剪掉没有任何可见下级的目录。
     *
     * <p>裁剪的理由：目录本身没有权限点，若不加裁剪，一个没有任何子菜单可见的
     * 用户仍会看到空的目录节点——前端只能显示一个点不开的入口。
     *
     * @param menus 可见菜单的扁平列表
     * @return 根节点列表
     */
    static List<MenuTreeNode> build(List<Menu> menus) {
        if (menus == null || menus.isEmpty()) {
            return List.of();
        }
        Map<Long, List<Menu>> childrenByParent = new LinkedHashMap<>();
        List<Menu> roots = new ArrayList<>();
        Map<Long, Menu> byId = new LinkedHashMap<>();
        menus.forEach(menu -> byId.put(menu.id(), menu));
        for (Menu menu : menus) {
            Long parentId = menu.parentId();
            if (parentId == null || !byId.containsKey(parentId)) {
                roots.add(menu);
            } else {
                childrenByParent.computeIfAbsent(parentId, key -> new ArrayList<>()).add(menu);
            }
        }
        roots.sort(ORDER);
        return roots.stream()
                .map(root -> assemble(root, childrenByParent))
                .filter(node -> node != null)
                .toList();
    }

    private static MenuTreeNode assemble(Menu menu, Map<Long, List<Menu>> childrenByParent) {
        List<Menu> children = childrenByParent.getOrDefault(menu.id(), List.of());
        List<MenuTreeNode> assembled = new ArrayList<>();
        for (Menu child : children.stream().sorted(ORDER).toList()) {
            MenuTreeNode node = assemble(child, childrenByParent);
            if (node != null) {
                assembled.add(node);
            }
        }
        if (menu.type() == MenuType.DIRECTORY && assembled.isEmpty()) {
            return null;
        }
        return assembled.isEmpty()
                ? MenuTreeNode.leaf(menu)
                : MenuTreeNode.branch(menu, assembled);
    }
}

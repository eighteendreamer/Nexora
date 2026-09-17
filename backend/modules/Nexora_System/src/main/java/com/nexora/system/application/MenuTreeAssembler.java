package com.nexora.system.application;

import com.nexora.system.application.query.MenuTreeNode;
import com.nexora.system.domain.model.Menu;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 菜单树组装器。
 *
 * <p>树由后端组装：前端拿到嵌套结构而非扁平列表，一次查询即可完成，
 * 不需要逐层递归打库。
 *
 * <p>与 M03 的同名工具（{@code com.nexora.iam.application.MenuTreeAssembler}）
 * 有一处<strong>刻意不同</strong>：这里<strong>不裁剪空目录</strong>。M03 组装的是
 * 用户可见侧栏，空目录对用户毫无意义所以要剪掉；本模块组装的是<strong>管理界面</strong>
 * 的菜单维护树，管理员正要看到一个还没挂子菜单的空目录——剪掉它，管理员就
 * 再也找不到自己刚建的那个目录了。
 *
 * <p>刻意做成无状态工具而非 Spring Bean：它没有依赖、没有状态，
 * 注册成 Bean 只会让调用方多一层注入。
 *
 * <p><strong>{@code public} 而非包级</strong>：{@code MenuCatalogFacadeImpl} 位于
 * {@code infrastructure}（它需要缓存），也要组装同一棵树。让那份实现自己再写一遍
 * 拼树规则，等于把「孤儿节点怎么处理」这条规则复制到两处，迟早不一致。
 */
public final class MenuTreeAssembler {

    /** 同级排序：先排序值，再主键，保证结果稳定可断言。 */
    private static final Comparator<Menu> ORDER =
            Comparator.comparingInt(Menu::sortOrder).thenComparing(Menu::id);

    private MenuTreeAssembler() {
    }

    /**
     * 组装菜单树。
     *
     * <p><strong>孤儿节点当根处理</strong>：{@code parentId} 指向一个不存在（或已被删）的
     * 菜单时，该节点会被挂到根上而不是被丢弃。丢弃等于让管理界面「少了几条菜单」，
     * 而管理员完全不知道发生了什么——把它摆在根上，他至少能看见并去修父子关系。
     *
     * @param menus 菜单扁平列表
     * @return 根节点列表
     */
    public static List<MenuTreeNode> build(List<Menu> menus) {
        if (menus == null || menus.isEmpty()) {
            return List.of();
        }
        Map<Long, Menu> byId = new LinkedHashMap<>();
        menus.forEach(menu -> byId.put(menu.id(), menu));

        Map<Long, List<Menu>> childrenByParent = new LinkedHashMap<>();
        List<Menu> roots = new ArrayList<>();
        for (Menu menu : menus) {
            Long parentId = menu.parentId();
            if (parentId == null || !byId.containsKey(parentId)) {
                roots.add(menu);
            } else {
                childrenByParent.computeIfAbsent(parentId, key -> new ArrayList<>()).add(menu);
            }
        }
        roots.sort(ORDER);
        return roots.stream().map(root -> assemble(root, childrenByParent)).toList();
    }

    private static MenuTreeNode assemble(Menu menu, Map<Long, List<Menu>> childrenByParent) {
        List<MenuTreeNode> children = new ArrayList<>();
        for (Menu child : childrenByParent.getOrDefault(menu.id(), List.of()).stream()
                .sorted(ORDER)
                .toList()) {
            children.add(assemble(child, childrenByParent));
        }
        return MenuTreeNode.of(menu, children);
    }
}

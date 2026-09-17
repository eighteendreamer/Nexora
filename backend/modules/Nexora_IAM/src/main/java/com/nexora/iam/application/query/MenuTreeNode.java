package com.nexora.iam.application.query;

import java.util.List;

/**
 * 可见菜单树节点读模型。
 *
 * <p>树由<strong>后端组装</strong>：前端拿到嵌套结构而非扁平列表，
 * 一次查询即可完成，不需要逐层递归打库。
 *
 * <p><strong>只有「谁能看见」这一层的信息</strong>：菜单目录本身（图标、排序、
 * 国际化 key、权限点绑定）归 M04 的 {@code MenuCatalogFacade}，
 * 本读模型是它在 M03 侧被权限裁剪后的结果。
 *
 * <p>不带菜单标识：跨模块与前后端引用菜单一律用 {@code code}——
 * 标识会随菜单重建变化，拿它做关联的配置会在重建后静默失效。
 *
 * @param code     菜单编码
 * @param name     菜单名称
 * @param path     前端路由，目录类为 {@code null}
 * @param children 直接下级
 */
public record MenuTreeNode(String code, String name, String path, List<MenuTreeNode> children) {

    public MenuTreeNode {
        children = children == null ? List.of() : List.copyOf(children);
    }
}

package com.nexora.iam.api;

import java.util.List;

/**
 * 用户可见菜单快照（嵌套结构）。
 *
 * <p><strong>这是「谁能看见」的结果，不是菜单目录</strong>：菜单目录（结构、路由、图标、
 * 国际化 key）的权威来源是 M04 的 {@code MenuCatalogFacade}，本模块按角色与权限裁剪后
 * 才产出这份快照。需要完整菜单树时请直接依赖 M04 的门面。
 *
 * <p>不带菜单标识：跨模块引用菜单一律用 {@code code}——标识会随菜单重建变化，
 * 拿它做关联的配置会在重建后静默失效。
 *
 * @param code     菜单编码
 * @param name     菜单名称
 * @param path     前端路由，目录类为 {@code null}
 * @param children 直接下级
 */
public record MenuSnapshot(String code, String name, String path, List<MenuSnapshot> children) {

    public MenuSnapshot {
        children = children == null ? List.of() : List.copyOf(children);
    }
}

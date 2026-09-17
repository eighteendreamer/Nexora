package com.nexora.system.adapter.input.web.dto;

import jakarta.validation.constraints.Size;

/**
 * 修改菜单请求（部分更新）。
 *
 * <p>对应 {@code 04-api-contract.md} §2。**编码与类型不在请求里**：
 * 编码是跨模块引用键，类型决定权限绑定语义，二者一旦发布就不可改
 * ——要改只能删了重建（决策 D29）。
 *
 * <p>所有字段 {@code null} 一律表示「不修改」。因此 {@code visible} 必须是
 * {@link Boolean} 而不是 {@code boolean}：用基本类型时漏传会被静默当作
 * {@code false}，表现为「只想改个名字，菜单却从侧栏消失了」（契约 §1.2）。
 *
 * @param name           新名称，{@code null} 表示不修改
 * @param path           新路由，{@code null} 表示不修改
 * @param icon           新图标名，{@code null} 表示不修改
 * @param i18nKey        新国际化 key，{@code null} 表示不修改
 * @param permissionCode 新权限点，{@code null} 表示不修改
 * @param sortOrder      新排序，{@code null} 表示不修改
 * @param visible        是否在侧栏显示，{@code null} 表示不修改
 */
public record UpdateMenuRequest(
        @Size(max = 64, message = "菜单名称不能超过 64 个字符") String name,
        @Size(max = 255, message = "前端路由不能超过 255 个字符") String path,
        @Size(max = 64, message = "图标名不能超过 64 个字符") String icon,
        @Size(max = 128, message = "国际化 key 不能超过 128 个字符") String i18nKey,
        @Size(max = 128, message = "权限点不能超过 128 个字符") String permissionCode,
        Integer sortOrder,
        Boolean visible) {
}

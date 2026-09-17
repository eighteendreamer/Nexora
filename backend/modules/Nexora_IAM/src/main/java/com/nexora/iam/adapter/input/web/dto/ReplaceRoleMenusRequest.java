package com.nexora.iam.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 替换角色菜单可见性请求（**全量替换**语义）。
 *
 * <p>提交菜单<strong>编码</strong>而不是标识：编码是跨模块引用的稳定标识，
 * 菜单重建（换 id）不会打断已有角色配置。编码取自
 * {@code GET /api/v1/system/menus/tree}（M04）。
 *
 * @param menuCodes 该角色可见的菜单编码集合
 */
public record ReplaceRoleMenusRequest(
        @NotNull(message = "菜单集合不能为空") List<String> menuCodes) {
}

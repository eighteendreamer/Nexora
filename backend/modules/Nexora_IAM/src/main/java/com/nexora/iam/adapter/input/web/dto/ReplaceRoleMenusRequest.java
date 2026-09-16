package com.nexora.iam.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 替换角色菜单可见性请求（**全量替换**语义）。
 *
 * @param menuIds 该角色可见的菜单标识集合
 */
public record ReplaceRoleMenusRequest(
        @NotNull(message = "菜单集合不能为空") List<Long> menuIds) {
}

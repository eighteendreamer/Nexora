package com.nexora.iam.adapter.input.web.dto;

import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * 替换角色权限点请求（**全量替换**语义）。
 *
 * @param permissions 该角色的完整权限点集合
 * @param confirmed   是否已二次确认
 */
public record ReplaceRolePermissionsRequest(
        @NotNull(message = "权限点集合不能为空") List<String> permissions,
        @NotNull(message = "必须显式声明是否已二次确认") Boolean confirmed) {
}

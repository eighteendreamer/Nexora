package com.nexora.iam.adapter.input.web.dto;

import com.nexora.iam.application.query.RoleDetail;
import java.util.List;

/**
 * 角色详情响应。
 *
 * @param role        角色本身
 * @param permissions 已授予的权限点
 * @param menuIds     可见菜单标识
 * @param parentRoles 父角色（继承来源）
 */
public record RoleDetailResponse(
        RoleResponse role,
        List<String> permissions,
        List<Long> menuIds,
        List<RoleResponse> parentRoles) {

    /**
     * 由读模型转换。
     *
     * @param detail 角色详情读模型
     * @return 响应 DTO
     */
    public static RoleDetailResponse from(RoleDetail detail) {
        return new RoleDetailResponse(
                RoleResponse.from(detail.role()),
                List.copyOf(detail.permissions()),
                List.copyOf(detail.menuIds()),
                detail.parentRoles().stream().map(RoleResponse::from).toList());
    }
}

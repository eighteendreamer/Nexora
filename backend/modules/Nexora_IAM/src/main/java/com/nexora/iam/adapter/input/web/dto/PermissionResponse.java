package com.nexora.iam.adapter.input.web.dto;

import com.nexora.iam.domain.model.Permission;

/**
 * 权限点响应（只读）。
 *
 * @param code        权限编码
 * @param resource    资源
 * @param action      动作
 * @param description 说明
 * @param highRisk    是否高危
 */
public record PermissionResponse(
        String code, String resource, String action, String description, boolean highRisk) {

    /**
     * 由权限点转换。
     *
     * @param permission 权限点
     * @return 响应 DTO
     */
    public static PermissionResponse from(Permission permission) {
        return new PermissionResponse(
                permission.codeValue(),
                permission.resource(),
                permission.action(),
                permission.description(),
                permission.highRisk());
    }
}

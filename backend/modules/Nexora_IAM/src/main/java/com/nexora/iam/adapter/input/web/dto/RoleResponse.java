package com.nexora.iam.adapter.input.web.dto;

import com.nexora.iam.domain.model.Role;
import java.time.Instant;

/**
 * 角色响应。
 *
 * @param id          角色标识
 * @param tenantId    角色定义归属，0 表示平台
 * @param code        角色编码
 * @param name        角色名称
 * @param scope       作用域
 * @param description 描述，可空
 * @param builtIn     是否内置角色
 * @param status      状态
 * @param createdAt   创建时间
 * @param updatedAt   更新时间
 */
public record RoleResponse(
        long id,
        long tenantId,
        String code,
        String name,
        String scope,
        String description,
        boolean builtIn,
        String status,
        Instant createdAt,
        Instant updatedAt) {

    /**
     * 由角色聚合转换。
     *
     * @param role 角色聚合
     * @return 响应 DTO
     */
    public static RoleResponse from(Role role) {
        return new RoleResponse(
                role.getId(),
                role.getTenantId(),
                role.getCode().value(),
                role.getName().value(),
                role.getScope().name(),
                role.getDescription(),
                role.isBuiltIn(),
                role.getStatus().name(),
                role.getCreatedAt(),
                role.getUpdatedAt());
    }
}

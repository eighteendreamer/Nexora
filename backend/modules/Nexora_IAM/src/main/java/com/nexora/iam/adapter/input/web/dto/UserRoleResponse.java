package com.nexora.iam.adapter.input.web.dto;

import com.nexora.iam.domain.model.UserRole;
import java.time.Instant;

/**
 * 角色分配响应。
 *
 * @param id             分配标识
 * @param userId         用户标识
 * @param roleId         角色标识
 * @param scopeType      作用域类型
 * @param scopeId        作用域标识
 * @param dataScopeType  数据范围类型
 * @param dataScopeValue 数据范围参数，可空
 * @param grantedAt      授予时间
 * @param grantedBy      授予人
 */
public record UserRoleResponse(
        long id,
        long userId,
        long roleId,
        String scopeType,
        long scopeId,
        String dataScopeType,
        String dataScopeValue,
        Instant grantedAt,
        String grantedBy) {

    /**
     * 由分配记录转换。
     *
     * @param userRole 角色分配
     * @return 响应 DTO
     */
    public static UserRoleResponse from(UserRole userRole) {
        return new UserRoleResponse(
                userRole.id(),
                userRole.userId(),
                userRole.roleId(),
                userRole.scopeType().name(),
                userRole.scopeId(),
                userRole.dataScopeType().name(),
                userRole.dataScopeValue(),
                userRole.grantedAt(),
                userRole.grantedBy());
    }
}

package com.nexora.iam.adapter.input.web.dto;

import com.nexora.iam.domain.model.OrganizationRoleAssignment;
import java.time.Instant;

/** 企业角色分配视图响应。 */
public record OrganizationRoleAssignmentResponse(
        long id,
        long userId,
        String username,
        long roleId,
        String roleCode,
        String roleName,
        String scopeType,
        long scopeId,
        String dataScopeType,
        String dataScopeValue,
        Instant grantedAt,
        String grantedBy) {

    /** 从领域快照转换为响应。 */
    public static OrganizationRoleAssignmentResponse from(OrganizationRoleAssignment source) {
        return new OrganizationRoleAssignmentResponse(
                source.id(), source.userId(), source.username(), source.roleId(), source.roleCode(),
                source.roleName(), source.scopeType(), source.scopeId(), source.dataScopeType(),
                source.dataScopeValue(), source.grantedAt(), source.grantedBy());
    }
}

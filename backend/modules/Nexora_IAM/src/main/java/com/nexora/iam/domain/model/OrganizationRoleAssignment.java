package com.nexora.iam.domain.model;

import java.time.Instant;

/** 企业角色分配只读快照，数据范围来自分配而非角色定义。 */
public record OrganizationRoleAssignment(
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
}

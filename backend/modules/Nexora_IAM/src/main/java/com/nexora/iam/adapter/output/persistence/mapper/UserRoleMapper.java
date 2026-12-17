package com.nexora.iam.adapter.output.persistence.mapper;

import com.mybatisflex.core.BaseMapper;
import com.nexora.iam.adapter.output.persistence.entity.UserRoleEntity;
import com.nexora.iam.domain.model.OrganizationRoleAssignment;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 用户-角色分配 Mapper。
 *
 * <p>仅承载数据访问，禁止在本层写业务逻辑（实施文档 §51）。
 */
@Mapper
public interface UserRoleMapper extends BaseMapper<UserRoleEntity> {

    /** 一次读取分配及成员、角色摘要，角色允许引用平台共享模板。 */
    @Select("""
            SELECT a.id, a.user_id AS "userId", u.username, a.role_id AS "roleId",
                   r.code AS "roleCode", r.name AS "roleName", a.scope_type AS "scopeType",
                   a.scope_id AS "scopeId", a.data_scope_type AS "dataScopeType",
                   a.data_scope_value AS "dataScopeValue", a.granted_at AS "grantedAt",
                   a.granted_by AS "grantedBy"
            FROM core.iam_user_role a
            JOIN core.iam_user u ON u.id = a.user_id AND u.tenant_id = a.tenant_id
            JOIN core.iam_role r ON r.id = a.role_id AND r.tenant_id IN (a.tenant_id, #{platformTenantId})
            WHERE a.tenant_id = #{tenantId} AND a.scope_type = 'ORGANIZATION'
              AND a.scope_id = #{organizationId}
            ORDER BY a.user_id, a.id
            """)
    List<OrganizationRoleAssignment> selectByOrganization(
            @Param("tenantId") long tenantId,
            @Param("organizationId") long organizationId,
            @Param("platformTenantId") long platformTenantId);
}

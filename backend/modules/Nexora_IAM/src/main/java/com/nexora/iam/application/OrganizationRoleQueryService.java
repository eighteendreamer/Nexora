package com.nexora.iam.application;

import com.nexora.iam.domain.model.OrganizationRoleAssignment;
import com.nexora.iam.domain.repository.UserRoleRepository;
import com.nexora.iam.domain.service.OrganizationMembershipPort;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 企业维度的角色分配查询。 */
@Service
@Transactional(readOnly = true)
public class OrganizationRoleQueryService {

    private final UserRoleRepository userRoles;
    private final OrganizationMembershipPort organizations;

    public OrganizationRoleQueryService(UserRoleRepository userRoles, OrganizationMembershipPort organizations) {
        this.userRoles = userRoles;
        this.organizations = organizations;
    }

    /** 先校验企业归属，再按租户与企业读取分配。 */
    public List<OrganizationRoleAssignment> list(long tenantId, long organizationId) {
        organizations.requireOwned(tenantId, organizationId);
        return userRoles.findByOrganization(tenantId, organizationId);
    }
}

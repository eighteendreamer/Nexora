package com.nexora.iam.infrastructure;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.IamErrorCode;
import com.nexora.iam.domain.service.OrganizationMembershipPort;
import com.nexora.organization.api.OrganizationQueryFacade;
import org.springframework.stereotype.Component;

@Component
public class OrganizationMembershipAdapter implements OrganizationMembershipPort {
    private final OrganizationQueryFacade organizations;

    public OrganizationMembershipAdapter(OrganizationQueryFacade organizations) {
        this.organizations = organizations;
    }

    @Override
    public void requireOwned(long tenantId, long organizationId) {
        if (organizationId <= 0 || organizations.findOrganization(tenantId, organizationId).isEmpty()) {
            throw new NexoraException(IamErrorCode.IAM_ROLE_SCOPE_VIOLATION, "企业不存在或不属于当前租户");
        }
    }
}

package com.nexora.iam.application;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.IamErrorCode;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.model.RoleStatus;
import com.nexora.iam.domain.repository.RolePermissionRepository;
import com.nexora.iam.domain.service.EffectivePermissionResolver;
import com.nexora.iam.domain.service.PermissionGrantPolicy;
import com.nexora.iam.domain.service.RoleInheritancePolicy;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;

/** 候选、授权和建立继承共用同一上限；平台供给时仅操作人的上限取自租户 0。 */
@Service
public class RoleGrantPolicy {

    private final OperatorScopeResolver scopes;
    private final EffectivePermissionResolver resolver;
    private final PermissionGrantPolicy permissions;
    private final RoleInheritancePolicy inheritance;
    private final RolePermissionRepository rolePermissions;

    public RoleGrantPolicy(
            OperatorScopeResolver scopes,
            EffectivePermissionResolver resolver,
            PermissionGrantPolicy permissions,
            RoleInheritancePolicy inheritance,
            RolePermissionRepository rolePermissions) {
        this.scopes = scopes;
        this.resolver = resolver;
        this.permissions = permissions;
        this.inheritance = inheritance;
        this.rolePermissions = rolePermissions;
    }

    void assertScope(long tenantId, String operatorId, RoleScope scope) {
        if (!scopes.resolve(tenantId, operatorId).covers(scope)) {
            throw new NexoraException(IamErrorCode.IAM_ROLE_SCOPE_EXCEEDED);
        }
    }

    void assertPermissions(long tenantId, String operatorId, Set<PermissionCode> codes) {
        OperatorSupport.assertWithinCeiling(resolver, permissions, tenantId, operatorId, codes);
    }

    Ceiling ceiling(long tenantId, String operatorId) {
        Long userId = OperatorSupport.parseUserId(operatorId);
        return new Ceiling(tenantId, scopes.resolve(tenantId, operatorId),
                userId == null ? Set.of() : resolver.resolve(tenantId, userId, 0L));
    }

    boolean isCandidate(long tenantId, Role role, Ceiling ceiling) {
        if (role.isPlatformScope() || role.getTenantId() != tenantId || role.getStatus() != RoleStatus.ACTIVE) {
            return false;
        }
        try {
            assertGrantable(tenantId, role, ceiling);
            return true;
        } catch (NexoraException denied) {
            if (denied.getErrorCode() == IamErrorCode.IAM_ROLE_SCOPE_EXCEEDED
                    || denied.getErrorCode() == ErrorCode.FORBIDDEN) {
                return false;
            }
            throw denied;
        }
    }

    void assertGrantable(long tenantId, Role role, Ceiling ceiling) {
        boolean platformProvisioning = ceiling.tenantId() == Role.PLATFORM_TENANT_ID
                && tenantId != Role.PLATFORM_TENANT_ID;
        if (!ceiling.scope().covers(role.getScope())
                || (role.isPlatformScope() && tenantId != Role.PLATFORM_TENANT_ID)
                || (!platformProvisioning && TenantProvisioningService.TENANT_OWNER_CODE.equals(role.getCode().value()))) {
            throw new NexoraException(IamErrorCode.IAM_ROLE_SCOPE_EXCEEDED);
        }
        Set<Long> chain = inheritance.expandAncestors(tenantId, List.of(role.getId()));
        permissions.assertWithinCeiling(ceiling.codes(), rolePermissions.findByRoles(tenantId, chain));
    }

    record Ceiling(long tenantId, RoleScope scope, Set<String> codes) {
    }
}

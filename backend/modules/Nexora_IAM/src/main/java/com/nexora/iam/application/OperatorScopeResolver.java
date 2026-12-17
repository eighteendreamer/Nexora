package com.nexora.iam.application;

import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.model.RoleStatus;
import com.nexora.iam.domain.repository.RoleRepository;
import com.nexora.iam.domain.service.EffectivePermissionResolver;
import java.util.Comparator;
import java.util.Set;
import org.springframework.stereotype.Service;

/** 以当前租户的直接有效分配为准，历史越级分配不能赋予平台身份。 */
@Service
public class OperatorScopeResolver {

    private final EffectivePermissionResolver permissions;
    private final RoleRepository roles;

    public OperatorScopeResolver(EffectivePermissionResolver permissions, RoleRepository roles) {
        this.permissions = permissions;
        this.roles = roles;
    }

    public RoleScope resolve(long tenantId, String operatorId) {
        if (tenantId == Role.PLATFORM_TENANT_ID) {
            return RoleScope.PLATFORM;
        }
        Long userId = OperatorSupport.parseUserId(operatorId);
        if (userId == null) {
            return RoleScope.ORGANIZATION;
        }
        Set<Long> assigned = permissions.resolveAssignedRoleIds(tenantId, userId, 0L);
        return roles.findByIds(tenantId, assigned).stream()
                .filter(role -> role.getTenantId() == tenantId && role.getStatus() == RoleStatus.ACTIVE)
                .filter(role -> !role.isPlatformScope())
                .map(Role::getScope)
                .max(Comparator.comparingInt(RoleScope::level))
                .orElse(RoleScope.ORGANIZATION);
    }
}

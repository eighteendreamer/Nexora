package com.nexora.iam.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.security.PermissionChecker;
import com.nexora.iam.application.command.AssignRoleCommand;
import com.nexora.iam.application.command.CreateUserCommand;
import com.nexora.iam.domain.IamErrorCode;
import com.nexora.iam.domain.model.DataScopeType;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.repository.RoleRepository;
import com.nexora.iam.domain.service.OrganizationMembershipPort;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 本租户建号与初始授权必须同时提交；跨租户开户仍由平台专用入口处理。 */
@Service
public class UserProvisioningService {
    private final UserCommandService users;
    private final RoleRepository roles;
    private final RoleAssignmentCommandService assignments;
    private final PermissionChecker permissions;
    private final OrganizationMembershipPort organizations;

    public UserProvisioningService(
            UserCommandService users,
            RoleRepository roles,
            RoleAssignmentCommandService assignments,
            PermissionChecker permissions,
            OrganizationMembershipPort organizations) {
        this.users = users;
        this.roles = roles;
        this.assignments = assignments;
        this.permissions = permissions;
        this.organizations = organizations;
    }

    public record InitialRole(long roleId, Long organizationId) {
    }

    @Transactional
    public User createUser(
            long tenantId, CreateUserCommand command, List<InitialRole> initialRoles, String operatorId) {
        if (!initialRoles.isEmpty()) {
            permissions.require("iam:role:assign");
        }
        User user = users.createUser(tenantId, command, operatorId);
        for (InitialRole initial : initialRoles) {
            Role role = roles.findOwnedById(tenantId, initial.roleId())
                    .orElseThrow(() -> new NexoraException(IamErrorCode.IAM_ROLE_NOT_FOUND));
            if (role.isPlatformScope()) {
                throw new NexoraException(IamErrorCode.IAM_ROLE_SCOPE_EXCEEDED,
                        "平台角色须在用户详情中单独确认授予");
            }
            boolean enterprise = role.getScope() == RoleScope.ORGANIZATION;
            if (enterprise != (initial.organizationId() != null)) {
                throw new NexoraException(IamErrorCode.IAM_USER_ROLE_ASSIGN_FAILED,
                        role.getName().value() + "：仅企业级角色必须指定所属企业");
            }
            long scopeId = enterprise ? initial.organizationId() : tenantId;
            if (enterprise) {
                organizations.requireOwned(tenantId, scopeId);
            }
            AssignRoleCommand grant = new AssignRoleCommand(
                    initial.roleId(), role.getScope().name(), scopeId,
                    enterprise ? DataScopeType.ORGANIZATION.name() : DataScopeType.ALL.name(),
                    enterprise ? "[" + scopeId + "]" : null, false);
            try {
                assignments.assign(tenantId, user.getId(), grant, operatorId);
            } catch (NexoraException failure) {
                if (failure.getErrorCode().httpStatus() != HttpStatus.BAD_REQUEST) {
                    throw failure;
                }
                throw new NexoraException(IamErrorCode.IAM_USER_ROLE_ASSIGN_FAILED,
                        role.getName().value() + "：" + failure.getMessage(), failure);
            }
        }
        return user;
    }
}

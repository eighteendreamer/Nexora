package com.nexora.iam.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.application.command.AssignRoleCommand;
import com.nexora.iam.domain.IamErrorCode;
import com.nexora.iam.domain.event.DataScopeChangedEvent;
import com.nexora.iam.domain.event.RoleAssignedEvent;
import com.nexora.iam.domain.event.RoleRevokedEvent;
import com.nexora.iam.domain.model.DataScopeType;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.model.UserRole;
import com.nexora.iam.domain.repository.RolePermissionRepository;
import com.nexora.iam.domain.repository.RoleRepository;
import com.nexora.iam.domain.repository.UserRepository;
import com.nexora.iam.domain.repository.UserRoleRepository;
import com.nexora.iam.domain.service.EffectivePermissionResolver;
import com.nexora.iam.domain.service.PermissionGrantPolicy;
import com.nexora.iam.domain.service.RoleInheritancePolicy;
import java.util.List;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 角色分配写用例（含数据范围）。
 *
 * <p>对应 {@code 04-api-contract.md} §6。分配必须携带<strong>完整上下文</strong>：
 * 作用域类型 + 作用域标识 + 数据范围。缺了企业维度，同一用户在不同企业的
 * 权限就会互相污染（{@code 01-module-design.md} §8.1）。
 */
@Service
public class RoleAssignmentCommandService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final RoleInheritancePolicy roleInheritancePolicy;
    private final PermissionGrantPolicy permissionGrantPolicy;
    private final EffectivePermissionResolver effectivePermissionResolver;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    @SuppressWarnings("checkstyle:ParameterNumber")
    public RoleAssignmentCommandService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            UserRoleRepository userRoleRepository,
            RolePermissionRepository rolePermissionRepository,
            RoleInheritancePolicy roleInheritancePolicy,
            PermissionGrantPolicy permissionGrantPolicy,
            EffectivePermissionResolver effectivePermissionResolver,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.userRoleRepository = userRoleRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.roleInheritancePolicy = roleInheritancePolicy;
        this.permissionGrantPolicy = permissionGrantPolicy;
        this.effectivePermissionResolver = effectivePermissionResolver;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 授予角色。
     *
     * <p>校验顺序即失败优先级：用户存在 → 角色存在且可用 → 作用域与角色一致 →
     * 重复授予 → 授权上限 → 高危二次确认。把「存在性」放在最前，
     * 使错误信息指向真正的原因而不是被后续校验掩盖。
     *
     * @param tenantId   租户标识
     * @param userId     用户标识
     * @param command    授予命令
     * @param operatorId 操作人
     * @return 新建的分配
     * @throws NexoraException 校验失败
     */
    @Transactional
    public UserRole assign(
            long tenantId, long userId, AssignRoleCommand command, String operatorId) {
        requireUser(tenantId, userId);
        Role role = roleRepository
                .findById(tenantId, command.roleId())
                .orElseThrow(() -> new NexoraException(
                        IamErrorCode.IAM_ROLE_NOT_FOUND,
                        "角色不存在，id=" + command.roleId()));
        role.assertActive("授予角色");

        RoleScope scopeType = parseScope(command.scopeType());
        if (scopeType != role.getScope()) {
            throw new NexoraException(
                    IamErrorCode.IAM_ROLE_SCOPE_VIOLATION,
                    "分配作用域 " + scopeType + " 与角色 " + role.getCode().value()
                            + " 的作用域 " + role.getScope() + " 不一致");
        }
        if (userRoleRepository.existsByUserAndRole(
                tenantId, userId, role.getId(), command.scopeId())) {
            throw new NexoraException(
                    IamErrorCode.IAM_ASSIGNMENT_DUPLICATED,
                    "用户 " + userId + " 已在作用域 " + command.scopeId() + " 下持有角色 "
                            + role.getCode().value());
        }
        assertWithinCeiling(tenantId, role, operatorId);
        if (role.isPlatformScope()) {
            CommandSupport.requireConfirmed(command.confirmed(), "授予平台级角色");
        }

        UserRole assignment = UserRole.grant(
                tenantId,
                userId,
                role.getId(),
                scopeType,
                command.scopeId(),
                parseDataScopeType(command.dataScopeType()),
                command.dataScopeValue(),
                operatorId);
        UserRole saved = userRoleRepository.save(assignment);
        eventPublisher.publishEvent(
                RoleAssignedEvent.of(tenantId, userId, role.getId(), command.scopeId()));
        eventPublisher.publishEvent(
                DataScopeChangedEvent.of(tenantId, userId, command.scopeId()));
        CommandSupport.audit(
                auditPublisher,
                "iam",
                "iam.role.assign",
                String.valueOf(role.getId()),
                role.isPlatformScope(),
                "为用户 " + userId + " 授予角色 " + role.getCode().value()
                        + "，作用域 " + scopeType + ":" + command.scopeId());
        return saved;
    }

    /**
     * 撤销角色分配。
     *
     * @param tenantId     租户标识
     * @param assignmentId 分配标识
     * @param operatorId   操作人
     * @throws NexoraException 分配不存在
     */
    @Transactional
    public void revoke(long tenantId, long assignmentId, String operatorId) {
        UserRole assignment = userRoleRepository
                .findById(tenantId, assignmentId)
                .orElseThrow(() -> new NexoraException(
                        IamErrorCode.IAM_ASSIGNMENT_NOT_FOUND,
                        "角色分配不存在，id=" + assignmentId));
        userRoleRepository.delete(tenantId, assignmentId);
        eventPublisher.publishEvent(RoleRevokedEvent.of(
                tenantId, assignment.userId(), assignment.roleId(), assignment.scopeId()));
        eventPublisher.publishEvent(
                DataScopeChangedEvent.of(tenantId, assignment.userId(), assignment.scopeId()));
        CommandSupport.audit(
                auditPublisher,
                "iam",
                "iam.role.revoke",
                String.valueOf(assignment.roleId()),
                false,
                "撤销用户 " + assignment.userId() + " 的角色分配 " + assignmentId);
    }

    // ------------------------------------------------------------ 内部

    private void assertWithinCeiling(long tenantId, Role role, String operatorId) {
        Set<Long> chain = roleInheritancePolicy.expandAncestors(tenantId, List.of(role.getId()));
        List<PermissionCode> codes = rolePermissionRepository.findByRoles(tenantId, chain);
        OperatorSupport.assertWithinCeiling(
                effectivePermissionResolver, permissionGrantPolicy, tenantId, operatorId, codes);
    }

    private void requireUser(long tenantId, long userId) {
        userRepository.findById(tenantId, userId).orElseThrow(() -> new NexoraException(
                IamErrorCode.IAM_USER_NOT_FOUND, "用户不存在，id=" + userId));
    }

    private static RoleScope parseScope(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(IamErrorCode.IAM_ROLE_SCOPE_VIOLATION, "作用域类型不能为空");
        }
        try {
            return RoleScope.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException invalid) {
            throw new NexoraException(
                    IamErrorCode.IAM_ROLE_SCOPE_VIOLATION,
                    "作用域类型只支持 PLATFORM / TENANT / ORGANIZATION，实际：" + raw);
        }
    }

    private static DataScopeType parseDataScopeType(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(IamErrorCode.IAM_DATA_SCOPE_INVALID, "数据范围类型不能为空");
        }
        try {
            return DataScopeType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException invalid) {
            throw new NexoraException(
                    IamErrorCode.IAM_DATA_SCOPE_INVALID, "数据范围类型不合法，实际：" + raw);
        }
    }
}

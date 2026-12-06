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
     * <p>授权上限以<strong>分配所在租户</strong>为基准——这是租户内授权的正确语义。
     * 跨租户供给（平台管理员在目标租户内建号并授权）走
     * {@link #assignWithinCeiling(long, long, long, AssignRoleCommand, String)}。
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
        return assignWithinCeiling(tenantId, tenantId, userId, command, operatorId);
    }

    /**
     * 授予角色，并显式指定<strong>授权上限的判定租户</strong>。
     *
     * <p>存在的理由（{@code docs/OPEN-DECISIONS.md} O-21 方案 A）：平台管理员的角色分配
     * 位于<strong>平台保留租户（0）</strong>，当他在<strong>目标租户</strong>内为新建账号
     * 授权时，若仍以目标租户为上限基准，解析出的操作人权限集恒为空，
     * 于是一条合法的授权会被判成「授出自己没有的权限」。
     *
     * <p><strong>为什么不直接跳过上限校验</strong>：跳过等于把这道闸门摘掉，
     * 而它是「不能授出自己没有的权限」的唯一落点。这里只把<strong>基准租户</strong>
     * 换成操作人自己所在的租户——平台管理员在平台租户里的权限集就是他的真实上限，
     * 校验照旧生效，且对<strong>任何操作人</strong>都成立（普通租户调用方传入自己的租户，
     * 行为与 {@link #assign} 完全一致）。
     *
     * <p>除上限基准外，其余校验、事件、审计与 {@link #assign} 共用同一份实现。
     *
     * @param ceilingTenantId 授权上限的判定租户（操作人权限的解析上下文）
     * @param tenantId        分配归属租户
     * @param userId          用户标识
     * @param command         授予命令
     * @param operatorId      操作人
     * @return 新建的分配
     * @throws NexoraException 校验失败
     */
    @Transactional
    public UserRole assignWithinCeiling(
            long ceilingTenantId,
            long tenantId,
            long userId,
            AssignRoleCommand command,
            String operatorId) {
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
        assertWithinCeiling(ceilingTenantId, tenantId, role, operatorId);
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
        revokeForUser(tenantId, null, assignmentId, operatorId);
    }

    /**
     * 按路径用户校验并撤销角色分配（防止路径 {@code userId} 与 {@code assignmentId} 不匹配时的越权撤销）。
     *
     * @param tenantId     租户标识
     * @param userId       路径中的目标用户标识
     * @param assignmentId 分配标识
     * @param operatorId   操作人
     */
    @Transactional
    public void revoke(long tenantId, long userId, long assignmentId, String operatorId) {
        revokeForUser(tenantId, userId, assignmentId, operatorId);
    }

    private void revokeForUser(
            long tenantId, Long expectedUserId, long assignmentId, String operatorId) {
        UserRole assignment = userRoleRepository
                .findById(tenantId, assignmentId)
                .orElseThrow(() -> new NexoraException(
                        IamErrorCode.IAM_ASSIGNMENT_NOT_FOUND,
                        "角色分配不存在，id=" + assignmentId));
        if (expectedUserId != null && assignment.userId() != expectedUserId) {
            throw new NexoraException(
                    IamErrorCode.IAM_ASSIGNMENT_NOT_FOUND,
                    "角色分配不存在，id=" + assignmentId);
        }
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

    /**
     * 断言操作人没有授出自己不具备的权限点。
     *
     * <p>两个租户维度刻意分开：<strong>待授出的权限点</strong>按角色所属租户解析
     * （{@code roleTenantId}），<strong>操作人的权限上限</strong>按操作人自己所在的租户解析
     * （{@code ceilingTenantId}）。正常租户内授权时两者相同；跨租户供给时前者是目标租户、
     * 后者是平台租户——混用会让上限基准落在一个操作人没有任何角色的租户里，
     * 把合法授权误判为提权（O-21 现象）。
     *
     * @param ceilingTenantId 操作人权限的解析租户
     * @param roleTenantId    角色所属租户
     * @param role            目标角色
     * @param operatorId      操作人
     */
    private void assertWithinCeiling(
            long ceilingTenantId, long roleTenantId, Role role, String operatorId) {
        Set<Long> chain =
                roleInheritancePolicy.expandAncestors(roleTenantId, List.of(role.getId()));
        List<PermissionCode> codes = rolePermissionRepository.findByRoles(roleTenantId, chain);
        OperatorSupport.assertWithinCeiling(
                effectivePermissionResolver,
                permissionGrantPolicy,
                ceilingTenantId,
                operatorId,
                codes);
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

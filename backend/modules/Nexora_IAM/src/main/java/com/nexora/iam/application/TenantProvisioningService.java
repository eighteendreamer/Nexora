package com.nexora.iam.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.iam.domain.event.DataScopeChangedEvent;
import com.nexora.iam.domain.event.RoleAssignedEvent;
import com.nexora.iam.domain.model.DataScopeType;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.model.UserRole;
import com.nexora.iam.domain.repository.RoleRepository;
import com.nexora.iam.domain.repository.UserRepository;
import com.nexora.iam.domain.repository.UserRoleRepository;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 租户初始化用例：为新建租户建立首个 {@code TENANT_OWNER} 分配。
 *
 * <p>对应 {@code 01-module-design.md} §9.1 与 {@code 06-event-contract.md} §3.1。
 * 本类承载该能力的<strong>业务部分</strong>，与事件机制解耦，
 * 因此可独立测试，也可被运维脚本直接调用做历史数据补齐。
 *
 * <p><strong>与设计稿的一处偏差（必须记录）</strong>：设计稿写「若该用户在本模块尚无账号，
 * 只记录分配意图，账号建立后自动生效」。但 {@code iam_user_role.user_id} 对
 * {@code iam_user} 有外键（{@code fk_iam_user_role_user}），无法为不存在的账号建分配，
 * 且没有承载「分配意图」的表。因此本实现的选择是：<strong>账号不存在时跳过并记录日志</strong>，
 * 由账号建立方在开户时显式授予 {@code TENANT_OWNER}。这样既不伪造账号，
 * 也不违反外键约束。
 */
@Service
public class TenantProvisioningService {

    private static final Logger log =
            LoggerFactory.getLogger(TenantProvisioningService.class);

    /** 系统操作人标识，用于事件驱动的自动分配，便于在审计中与人工操作区分。 */
    public static final String SYSTEM_OPERATOR = "system";

    /** 租户所有者角色编码（M01 口径）。 */
    public static final String TENANT_OWNER_CODE = "TENANT_OWNER";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    @SuppressWarnings("checkstyle:ParameterNumber")
    public TenantProvisioningService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            UserRoleRepository userRoleRepository,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.userRoleRepository = userRoleRepository;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 为新租户建立首个租户所有者分配。
     *
     * <p><strong>幂等</strong>：分配已存在时直接返回空，事件重复投递不会产生第二条分配
     * （{@code 06-event-contract.md} §1：订阅方必须自行保证幂等）。
     *
     * @param tenantId    租户标识
     * @param ownerUserId 租户所有者用户标识（M01 口径，字符串）
     * @return 新建的分配；未建立时为空
     */
    @Transactional
    public Optional<UserRole> provisionTenantOwner(long tenantId, String ownerUserId) {
        Long userId = OperatorSupport.parseUserId(ownerUserId);
        if (userId == null) {
            log.warn("租户 {} 的 ownerUserId 不是数值用户标识（{}），跳过 TENANT_OWNER 分配",
                    tenantId, ownerUserId);
            return Optional.empty();
        }
        if (userRepository.findById(tenantId, userId).isEmpty()) {
            log.info("租户 {} 的用户 {} 在本模块尚无账号，跳过 TENANT_OWNER 分配",
                    tenantId, userId);
            return Optional.empty();
        }
        Role ownerRole = roleRepository.findByCode(tenantId, RoleCode.of(TENANT_OWNER_CODE))
                .orElse(null);
        if (ownerRole == null) {
            log.warn("内置角色 {} 未初始化，无法为租户 {} 建立所有者分配",
                    TENANT_OWNER_CODE, tenantId);
            return Optional.empty();
        }
        if (userRoleRepository.existsByUserAndRole(
                tenantId, userId, ownerRole.getId(), tenantId)) {
            return Optional.empty();
        }

        UserRole assignment = UserRole.grant(
                tenantId,
                userId,
                ownerRole.getId(),
                RoleScope.TENANT,
                tenantId,
                DataScopeType.ALL,
                null,
                SYSTEM_OPERATOR);
        UserRole saved = userRoleRepository.save(assignment);
        eventPublisher.publishEvent(
                RoleAssignedEvent.of(tenantId, userId, ownerRole.getId(), tenantId));
        eventPublisher.publishEvent(DataScopeChangedEvent.of(tenantId, userId, tenantId));
        CommandSupport.audit(
                auditPublisher,
                "iam",
                "iam.role.assign.tenant-owner",
                String.valueOf(ownerRole.getId()),
                false,
                "租户 " + tenantId + " 创建后自动授予用户 " + userId + " 角色 " + TENANT_OWNER_CODE);
        return Optional.of(saved);
    }
}

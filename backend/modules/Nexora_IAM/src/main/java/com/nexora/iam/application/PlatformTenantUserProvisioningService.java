package com.nexora.iam.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.core.tenant.TenantContext;
import com.nexora.iam.application.command.AssignRoleCommand;
import com.nexora.iam.application.command.CreateUserCommand;
import com.nexora.iam.application.command.ProvisionPlatformTenantUserCommand;
import com.nexora.iam.domain.IamErrorCode;
import com.nexora.iam.domain.model.DataScopeType;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.repository.RoleRepository;
import com.nexora.tenant.api.TenantQueryFacade;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 平台级「在指定租户内建账号」用例（{@code docs/OPEN-DECISIONS.md} O-21 方案 A）。
 *
 * <p><strong>为什么需要它</strong>：{@code PLATFORM_ADMIN} 的作用域是平台保留租户
 * （{@code tenant_id = 0}），一旦切到别的租户上下文，{@code EffectivePermissionResolver}
 * 在该租户内找不到任何角色，任何接口都是 403——于是「建了租户 → 建不了该租户的第一个账号
 * → 租户永远用不了」形成死锁。本用例让平台方在<strong>平台上下文</strong>下
 * 为目标租户建号，从根上解开这个死锁，而不是把平台管理员塞进每个租户。
 *
 * <p><strong>为什么是独立用例而不是给现有接口加 tenantId 参数</strong>：与 M05 的
 * {@code /audit/platform/logs} 同一理由（{@code Nexora_Audit/04-api-contract.md}）——
 * 一旦现有接口接受 {@code tenantId}，权限校验就必须在每个调用点判断
 * 「这个 tenantId 是不是他自己的」，而这个判断只要漏一处就是跨租户越权。
 *
 * <p><strong>复用而不是另写一套</strong>：建账号委托 {@link UserCommandService}
 * （密码强度、散列、领域事件、审计只有那一份实现），授角色委托
 * {@link RoleAssignmentCommandService}（作用域校验、重复授予、授权上限、事件、审计
 * 只有那一份实现）。本类只负责三件编排职责：
 * <ol>
 *   <li>校验目标租户<strong>存在</strong>——否则会建出一个不属于任何租户的孤儿账号；</li>
 *   <li>把角色解析限定在<strong>目标租户</strong>（不存在的编码显式报错）；</li>
 *   <li>为这次跨租户操作留一条<strong>高危审计</strong>——两个被复用的用例各自写的审计
 *       都不是高危（它们不知道自己是跨租户调用的）。</li>
 * </ol>
 *
 * <p><strong>授权上限的基准</strong>：授角色时把上限判定租户显式指定为
 * <strong>操作人自己所在的租户</strong>（{@link TenantContext}，即平台租户），
 * 详见 {@link RoleAssignmentCommandService#assignWithinCeiling}。
 */
@Service
public class PlatformTenantUserProvisioningService {

    /** 跨租户建账号的审计动作名。 */
    static final String AUDIT_ACTION = "iam.platform.user.provision";

    private final TenantQueryFacade tenantQueryFacade;
    private final UserCommandService userCommandService;
    private final RoleRepository roleRepository;
    private final RoleAssignmentCommandService roleAssignmentCommandService;
    private final AuditEventPublisher auditPublisher;

    @SuppressWarnings("checkstyle:ParameterNumber")
    public PlatformTenantUserProvisioningService(
            TenantQueryFacade tenantQueryFacade,
            UserCommandService userCommandService,
            RoleRepository roleRepository,
            RoleAssignmentCommandService roleAssignmentCommandService,
            AuditEventPublisher auditPublisher) {
        this.tenantQueryFacade = tenantQueryFacade;
        this.userCommandService = userCommandService;
        this.roleRepository = roleRepository;
        this.roleAssignmentCommandService = roleAssignmentCommandService;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 在指定租户内创建账号，并按需授予该租户内的角色。
     *
     * @param targetTenantId 目标租户标识
     * @param command        建号命令（含初始密码与待授角色编码）
     * @param operatorId     操作人（平台管理员）
     * @return 新建的账号
     * @throws NexoraException 目标租户不存在、未二次确认、角色不存在或作用域不允许
     */
    @Transactional
    public User provision(
            long targetTenantId, ProvisionPlatformTenantUserCommand command, String operatorId) {
        CommandSupport.requireConfirmed(command.confirmed(), "跨租户建账号");

        // 目标租户必须真实存在：否则账号会落在没有任何租户记录的主键下，
        // 既登录不了（登录按租户解析登录名），也没有任何页面能看到它。
        tenantQueryFacade
                .findById(targetTenantId)
                .orElseThrow(() -> new NexoraException(
                        IamErrorCode.IAM_TARGET_TENANT_NOT_FOUND,
                        "目标租户不存在，tenantId=" + targetTenantId));

        User user = userCommandService.createUser(
                targetTenantId,
                new CreateUserCommand(
                        command.username(),
                        command.displayName(),
                        command.password(),
                        command.email(),
                        command.phone()),
                operatorId);

        List<String> granted = grantRoles(targetTenantId, user.getId(), command.roleCodes(), operatorId);

        // 被复用的两个用例各自写的审计都不是高危（它们不知道这次调用是跨租户的），
        // 因此这里补一条明确的高危留痕。它落在平台租户下——平台级操作归平台审计，
        // 与 M05「平台级记录租户不可见」的归属约定一致。
        CommandSupport.audit(
                auditPublisher,
                "iam",
                AUDIT_ACTION,
                String.valueOf(user.getId()),
                true,
                "平台管理员在租户 " + targetTenantId + " 内创建账号 " + command.username()
                        + "，授予角色 " + granted);
        return user;
    }

    /**
     * 在目标租户内为新建账号授予指定角色。
     *
     * <p>只接受<strong>租户级</strong>角色：平台级角色（如 {@code PLATFORM_ADMIN}）的分配
     * 作用域是平台，把它授予某个租户的账号既没有业务场景，也会让「谁在什么上下文里有权限」
     * 变得难以解释；企业级角色需要具体企业上下文，这里也给不出。
     *
     * @param targetTenantId 目标租户标识
     * @param userId         用户标识
     * @param roleCodes      角色编码，可为空
     * @param operatorId     操作人
     * @return 实际授予的角色编码
     */
    private List<String> grantRoles(
            long targetTenantId, long userId, List<String> roleCodes, String operatorId) {
        if (roleCodes == null || roleCodes.isEmpty()) {
            return List.of();
        }
        // 操作人的授权上限在其自己所在的租户（平台租户）里判定，而不是在目标租户里——
        // 平台管理员在目标租户内没有任何角色，按目标租户判定会把合法授权误判成提权。
        long operatorTenantId = TenantContext.requireId();
        for (String code : roleCodes) {
            Role role = roleRepository
                    .findByCode(targetTenantId, RoleCode.of(code))
                    .orElseThrow(() -> new NexoraException(
                            IamErrorCode.IAM_ROLE_NOT_FOUND,
                            "角色不存在，code=" + code + "，tenantId=" + targetTenantId));
            if (role.getScope() != RoleScope.TENANT) {
                throw new NexoraException(
                        IamErrorCode.IAM_ROLE_SCOPE_VIOLATION,
                        "跨租户建号只能授予租户级角色，角色 " + code
                                + " 的作用域为 " + role.getScope());
            }
            roleAssignmentCommandService.assignWithinCeiling(
                    operatorTenantId,
                    targetTenantId,
                    userId,
                    new AssignRoleCommand(
                            role.getId(),
                            RoleScope.TENANT.name(),
                            targetTenantId,
                            DataScopeType.ALL.name(),
                            null,
                            true),
                    operatorId);
        }
        return List.copyOf(roleCodes);
    }
}

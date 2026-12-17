package com.nexora.iam.application;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.application.command.CreateRoleCommand;
import com.nexora.iam.application.command.DeleteRoleCommand;
import com.nexora.iam.application.command.ReplaceRoleMenusCommand;
import com.nexora.iam.application.command.ReplaceRolePermissionsCommand;
import com.nexora.iam.application.command.UpdateRoleCommand;
import com.nexora.iam.domain.IamErrorCode;
import com.nexora.iam.domain.event.RoleDeletedEvent;
import com.nexora.iam.domain.event.RoleInheritanceChangedEvent;
import com.nexora.iam.domain.event.RolePermissionChangedEvent;
import com.nexora.iam.domain.model.MenuCode;
import com.nexora.iam.domain.model.Permission;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.RoleName;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.repository.PermissionRepository;
import com.nexora.iam.domain.repository.RoleInheritanceRepository;
import com.nexora.iam.domain.repository.RoleMenuRepository;
import com.nexora.iam.domain.repository.RolePermissionRepository;
import com.nexora.iam.domain.repository.RoleRepository;
import com.nexora.iam.domain.repository.UserRoleRepository;
import com.nexora.iam.domain.service.PermissionGrantPolicy;
import com.nexora.iam.domain.service.RoleInheritancePolicy;
import com.nexora.system.api.MenuCatalogFacade;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 角色写用例。
 *
 * <p>对应 {@code 04-api-contract.md} §4。这里是本模块<strong>影响面最大</strong>的
 * 写路径：改一个角色的权限点会同时改变所有持有该角色的人的权限
 * （{@code 05-permission-matrix.md} §2），因此权限点与继承变更都强制走
 * 领域服务校验，并在内置角色或含高危权限点时要求二次确认。
 */
@Service
public class RoleCommandService {

    private final RoleRepository roleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final RoleMenuRepository roleMenuRepository;
    private final RoleInheritanceRepository roleInheritanceRepository;
    private final UserRoleRepository userRoleRepository;
    private final PermissionRepository permissionRepository;
    private final MenuCatalogFacade menuCatalogFacade;
    private final PermissionGrantPolicy permissionGrantPolicy;
    private final RoleInheritancePolicy roleInheritancePolicy;
    private final RoleGrantPolicy grants;
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    @SuppressWarnings("checkstyle:ParameterNumber")
    public RoleCommandService(
            RoleRepository roleRepository,
            RolePermissionRepository rolePermissionRepository,
            RoleMenuRepository roleMenuRepository,
            RoleInheritanceRepository roleInheritanceRepository,
            UserRoleRepository userRoleRepository,
            PermissionRepository permissionRepository,
            MenuCatalogFacade menuCatalogFacade,
            PermissionGrantPolicy permissionGrantPolicy,
            RoleInheritancePolicy roleInheritancePolicy,
            RoleGrantPolicy grants,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.roleRepository = roleRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.roleMenuRepository = roleMenuRepository;
        this.roleInheritanceRepository = roleInheritanceRepository;
        this.userRoleRepository = userRoleRepository;
        this.permissionRepository = permissionRepository;
        this.menuCatalogFacade = menuCatalogFacade;
        this.permissionGrantPolicy = permissionGrantPolicy;
        this.roleInheritancePolicy = roleInheritancePolicy;
        this.grants = grants;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
    }

    /**
     * 创建自定义角色。
     *
     * @param tenantId   租户标识
     * @param command    创建命令
     * @param operatorId 操作人
     * @return 新建的角色
     * @throws NexoraException 编码已存在或作用域非法
     */
    @Transactional
    public Role createRole(long tenantId, CreateRoleCommand command, String operatorId) {
        RoleScope scope = parseScope(command.scope());
        grants.assertScope(tenantId, operatorId, scope);
        RoleCode code = RoleCode.of(command.code());
        if (roleRepository.existsByCode(tenantId, code)) {
            throw new NexoraException(
                    IamErrorCode.IAM_ROLE_CODE_DUPLICATED,
                    "角色编码 " + code.value() + " 在该租户内已存在");
        }
        Role role = Role.create(
                tenantId,
                code,
                RoleName.of(command.name()),
                scope,
                normalize(command.description()),
                operatorId);
        roleRepository.save(role);
        CommandSupport.publish(eventPublisher, role.pullDomainEvents());
        CommandSupport.audit(
                auditPublisher,
                "iam",
                "iam.role.create",
                String.valueOf(role.getId()),
                false,
                "创建角色 " + code.value());
        return role;
    }

    /**
     * 修改角色名称与描述。编码与作用域不可修改。
     *
     * @param tenantId   租户标识
     * @param roleId     角色标识
     * @param command    修改命令
     * @param operatorId 操作人
     * @return 修改后的角色
     * @throws NexoraException 角色不存在
     */
    @Transactional
    public Role updateRole(
            long tenantId, long roleId, UpdateRoleCommand command, String operatorId) {
        Role role = requireOwnedRole(tenantId, roleId);
        role.assertCodeAndScopeMutable();
        if (command.name() != null && !command.name().isBlank()) {
            role.rename(RoleName.of(command.name()), operatorId);
        }
        if (command.description() != null) {
            role.changeDescription(normalize(command.description()), operatorId);
        }
        roleRepository.save(role);
        CommandSupport.publish(eventPublisher, role.pullDomainEvents());
        return role;
    }

    /**
     * 删除角色（高危，需二次确认）。
     *
     * <p>仍被用户引用时返回 {@code IAM_ROLE_IN_USE}：级联撤销会让一批人静默失去权限，
     * 如何处置应由操作者显式决定（{@code 04-api-contract.md} §4）。
     *
     * @param tenantId   租户标识
     * @param roleId     角色标识
     * @param command    删除命令
     * @param operatorId 操作人
     * @throws NexoraException 内置角色、仍被引用或未二次确认
     */
    @Transactional
    public void deleteRole(
            long tenantId, long roleId, DeleteRoleCommand command, String operatorId) {
        CommandSupport.requireConfirmed(command.confirmed(), "删除角色");
        Role role = requireOwnedRole(tenantId, roleId);
        role.assertDeletable();
        long affected = userRoleRepository.countByRole(tenantId, roleId);
        if (affected > 0L) {
            throw new NexoraException(
                    IamErrorCode.IAM_ROLE_IN_USE,
                    "角色 " + role.getCode().value() + " 仍被 " + affected + " 条分配引用，不可删除");
        }
        roleRepository.delete(tenantId, roleId);
        eventPublisher.publishEvent(
                RoleDeletedEvent.of(tenantId, roleId, role.getCode().value()));
        CommandSupport.audit(
                auditPublisher,
                "iam",
                "iam.role.delete",
                String.valueOf(roleId),
                true,
                "删除角色 " + role.getCode().value() + "，影响分配数 " + affected);
    }

    /**
     * 全量替换角色的权限点。
     *
     * <p>三重校验，缺一不可：
     * <ol>
     *   <li>权限点必须已注册（{@code PermissionGrantPolicy}）；</li>
     *   <li>权限点级别不得超出角色作用域允许范围；</li>
     *   <li>不得授出操作人自己没有的权限点（授权上限，决策 D31）。</li>
     * </ol>
     *
     * @param tenantId   租户标识
     * @param roleId     角色标识
     * @param command    替换命令
     * @param operatorId 操作人
     * @throws NexoraException 校验失败或未二次确认
     */
    @Transactional
    public void replacePermissions(
            long tenantId,
            long roleId,
            ReplaceRolePermissionsCommand command,
            String operatorId) {
        Role role = requireOwnedRole(tenantId, roleId);
        Set<PermissionCode> codes = command.permissions().stream()
                .map(PermissionCode::of)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        permissionGrantPolicy.assertGrantable(role, codes);
        grants.assertPermissions(tenantId, operatorId, codes);

        if (role.isBuiltIn() || containsHighRisk(codes)) {
            CommandSupport.requireConfirmed(command.confirmed(), "修改内置角色或含高危权限点的角色");
        }

        rolePermissionRepository.replace(tenantId, roleId, codes);
        eventPublisher.publishEvent(RolePermissionChangedEvent.of(tenantId, roleId));
        CommandSupport.audit(
                auditPublisher,
                "iam",
                "iam.role.permissions.replace",
                String.valueOf(roleId),
                true,
                "角色 " + role.getCode().value() + " 权限点变更为 " + codes.size() + " 项");
    }

    /**
     * 全量替换角色可见的菜单。
     *
     * <p><strong>按编码提交、按编码校验</strong>（决策 D1）：菜单目录的权威来源是
     * M04 的 {@code MenuCatalogFacade}，本模块只持有编码引用，因此这里逐个向门面
     * 确认编码真实存在——本模块没有菜单清单，也就无法「顺手」校验。
     * 逐个查而不是先拉全量：菜单树在 M04 侧有缓存，逐个查不会多打库。
     *
     * @param tenantId   租户标识
     * @param roleId     角色标识
     * @param command    替换命令
     * @param operatorId 操作人
     * @throws NexoraException 角色或菜单不存在
     */
    @Transactional
    public void replaceMenus(
            long tenantId, long roleId, ReplaceRoleMenusCommand command, String operatorId) {
        requireOwnedRole(tenantId, roleId);
        List<MenuCode> menuCodes = command.menuCodes().stream().map(MenuCode::of).toList();
        for (MenuCode menuCode : menuCodes) {
            if (menuCatalogFacade.findByCode(menuCode.value()).isEmpty()) {
                throw new NexoraException(
                        IamErrorCode.IAM_MENU_NOT_FOUND, "菜单不存在，code=" + menuCode.value());
            }
        }
        roleMenuRepository.replace(tenantId, roleId, menuCodes);
        CommandSupport.audit(
                auditPublisher,
                "iam",
                "iam.role.menus.replace",
                String.valueOf(roleId),
                false,
                "角色可见菜单变更为 " + menuCodes.size() + " 项");
    }

    /**
     * 建立角色继承。
     *
     * <p>幂等：已存在的继承关系直接返回，不报错——重复提交同一配置是常见操作。
     *
     * @param tenantId     租户标识
     * @param roleId       子角色标识
     * @param parentRoleId 父角色标识
     * @param operatorId   操作人
     * @throws NexoraException 成环或作用域越级
     */
    @Transactional
    public void addInheritance(long tenantId, long roleId, long parentRoleId, String operatorId) {
        Role child = requireOwnedRole(tenantId, roleId);
        Role parent = requireOwnedRole(tenantId, parentRoleId);
        child.assertActive("建立继承");
        parent.assertActive("被继承");
        roleInheritancePolicy.assertInheritable(tenantId, child, parent);
        if (roleInheritanceRepository.findParents(tenantId, roleId).contains(parentRoleId)) {
            return;
        }
        grants.assertGrantable(tenantId, parent, grants.ceiling(tenantId, operatorId));
        roleInheritanceRepository.save(tenantId, roleId, parentRoleId);
        eventPublisher.publishEvent(
                RoleInheritanceChangedEvent.of(tenantId, roleId, parentRoleId));
        CommandSupport.audit(
                auditPublisher,
                "iam",
                "iam.role.inheritance.add",
                String.valueOf(roleId),
                false,
                "角色 " + child.getCode().value() + " 继承 " + parent.getCode().value());
    }

    /**
     * 解除角色继承。
     *
     * @param tenantId     租户标识
     * @param roleId       子角色标识
     * @param parentRoleId 父角色标识
     * @param operatorId   操作人
     * @throws NexoraException 角色不存在
     */
    @Transactional
    public void removeInheritance(
            long tenantId, long roleId, long parentRoleId, String operatorId) {
        requireOwnedRole(tenantId, roleId);
        requireOwnedRole(tenantId, parentRoleId);
        roleInheritanceRepository.delete(tenantId, roleId, parentRoleId);
        eventPublisher.publishEvent(
                RoleInheritanceChangedEvent.of(tenantId, roleId, parentRoleId));
        CommandSupport.audit(
                auditPublisher,
                "iam",
                "iam.role.inheritance.remove",
                String.valueOf(roleId),
                false,
                "解除继承 " + roleId + " -> " + parentRoleId);
    }

    // ------------------------------------------------------------ 内部

    private Role requireOwnedRole(long tenantId, long roleId) {
        return roleRepository
                .findOwnedById(tenantId, roleId)
                .filter(role -> tenantId == Role.PLATFORM_TENANT_ID || !role.isPlatformScope())
                .orElseThrow(() -> new NexoraException(
                        IamErrorCode.IAM_ROLE_NOT_FOUND, "角色不存在，id=" + roleId));
    }

    private boolean containsHighRisk(Set<PermissionCode> codes) {
        if (codes.isEmpty()) {
            return false;
        }
        List<Permission> all = permissionRepository.findAll();
        Map<String, Permission> byCode = all.stream()
                .collect(Collectors.toMap(Permission::codeValue, Function.identity()));
        return codes.stream()
                .map(code -> byCode.get(code.value()))
                .anyMatch(permission -> permission != null && permission.highRisk());
    }

    private static RoleScope parseScope(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new NexoraException(
                    IamErrorCode.IAM_ROLE_SCOPE_VIOLATION, "角色作用域不能为空");
        }
        try {
            return RoleScope.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException invalid) {
            throw new NexoraException(
                    IamErrorCode.IAM_ROLE_SCOPE_VIOLATION,
                    "角色作用域只支持 PLATFORM / TENANT / ORGANIZATION，实际：" + raw);
        }
    }

    private static String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}

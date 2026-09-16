package com.nexora.iam.domain.service;

import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.model.RoleStatus;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.UserRole;
import com.nexora.iam.domain.repository.RolePermissionRepository;
import com.nexora.iam.domain.repository.RoleRepository;
import com.nexora.iam.domain.repository.UserRepository;
import com.nexora.iam.domain.repository.UserRoleRepository;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 有效权限解析领域服务——本模块<strong>最核心的读逻辑</strong>。
 *
 * <p>对应 {@code 02-domain-model.md} §12：
 * <pre>
 * 用户 → UserRole（按 scope 过滤）→ Role 集合
 *      → 递归展开继承（RoleInheritance）
 *      → RolePermission 并集
 *      → 有效权限集合
 * </pre>
 *
 * <p>借鉴 Casbin 的思想（{@code 08-reference-projects.md} §3.3）：判定是
 * <strong>纯函数</strong>——输入（租户、用户、企业）→ 输出权限集合，
 * 与「这个请求要不要放行」解耦，因此可以被大量单测覆盖。
 *
 * <p><strong>企业隔离</strong>：租户级角色在整个租户内生效，企业级角色只在其企业
 * 生效（{@code UserRole.effectiveIn}）。缺了这条，A 企业的 {@code ORG_ADMIN}
 * 会在 B 企业里也拿到权限——这是本模块最容易出的越权缺陷。
 *
 * <p><strong>状态过滤</strong>：已禁用用户返回空集；已禁用角色（含被继承的祖先角色）
 * 不参与展开。
 */
public class EffectivePermissionResolver {

    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final RoleRepository roleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final RoleInheritancePolicy roleInheritancePolicy;

    @SuppressWarnings("checkstyle:ParameterNumber")
    public EffectivePermissionResolver(
            UserRepository userRepository,
            UserRoleRepository userRoleRepository,
            RoleRepository roleRepository,
            RolePermissionRepository rolePermissionRepository,
            RoleInheritancePolicy roleInheritancePolicy) {
        this.userRepository = Objects.requireNonNull(userRepository, "用户仓储不能为空");
        this.userRoleRepository =
                Objects.requireNonNull(userRoleRepository, "用户-角色分配仓储不能为空");
        this.roleRepository = Objects.requireNonNull(roleRepository, "角色仓储不能为空");
        this.rolePermissionRepository =
                Objects.requireNonNull(rolePermissionRepository, "角色-权限点仓储不能为空");
        this.roleInheritancePolicy =
                Objects.requireNonNull(roleInheritancePolicy, "角色继承策略不能为空");
    }

    /**
     * 解析用户在某企业上下文下的有效权限点集合。
     *
     * @param tenantId       租户标识
     * @param userId         用户标识
     * @param organizationId 企业标识，0 表示无企业上下文
     * @return 有效权限点编码集合，无权限时为空集
     */
    public Set<String> resolve(long tenantId, long userId, long organizationId) {
        List<Role> roles = resolveEffectiveRoles(tenantId, userId, organizationId);
        if (roles.isEmpty()) {
            return Set.of();
        }
        List<Long> roleIds = roles.stream().map(Role::getId).toList();
        Set<String> permissions = new LinkedHashSet<>();
        for (PermissionCode code : rolePermissionRepository.findByRoles(tenantId, roleIds)) {
            permissions.add(code.value());
        }
        return Set.copyOf(permissions);
    }

    /**
     * 解析用户在某企业上下文下的有效角色（已展开继承、已过滤禁用）。
     *
     * @param tenantId       租户标识
     * @param userId         用户标识
     * @param organizationId 企业标识，0 表示无企业上下文
     * @return 生效角色列表
     */
    public List<Role> resolveEffectiveRoles(
            long tenantId, long userId, long organizationId) {
        Set<Long> assignedRoleIds = resolveAssignedRoleIds(tenantId, userId, organizationId);
        if (assignedRoleIds.isEmpty()) {
            return List.of();
        }
        Set<Long> expanded = roleInheritancePolicy.expandAncestors(tenantId, assignedRoleIds);
        return roleRepository.findByIds(tenantId, expanded).stream()
                .filter(role -> role.getStatus() == RoleStatus.ACTIVE)
                .toList();
    }

    /**
     * 解析用户在某企业上下文下直接持有的角色标识（不含继承展开）。
     *
     * @param tenantId       租户标识
     * @param userId         用户标识
     * @param organizationId 企业标识，0 表示无企业上下文
     * @return 角色标识集合
     */
    public Set<Long> resolveAssignedRoleIds(
            long tenantId, long userId, long organizationId) {
        User user = userRepository.findById(tenantId, userId).orElse(null);
        if (user == null || !user.canLogin()) {
            return Set.of();
        }
        Set<Long> roleIds = new LinkedHashSet<>();
        for (UserRole assignment : userRoleRepository.findByUser(tenantId, userId)) {
            if (assignment.effectiveIn(tenantId, organizationId)) {
                roleIds.add(assignment.roleId());
            }
        }
        return roleIds;
    }
}

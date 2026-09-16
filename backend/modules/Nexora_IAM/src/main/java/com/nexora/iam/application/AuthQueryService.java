package com.nexora.iam.application;

import com.nexora.core.common.exception.ErrorCode;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.application.query.CurrentUserProfile;
import com.nexora.iam.application.query.EffectiveRoleView;
import com.nexora.iam.application.query.MenuTreeNode;
import com.nexora.iam.domain.model.Menu;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.UserRole;
import com.nexora.iam.domain.repository.MenuRepository;
import com.nexora.iam.domain.repository.RoleMenuRepository;
import com.nexora.iam.domain.repository.UserRepository;
import com.nexora.iam.domain.repository.UserRoleRepository;
import com.nexora.iam.domain.service.EffectivePermissionResolver;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 认证相关读用例。
 *
 * <p>对应 {@code 04-api-contract.md} §2.3：{@code GET /auth/me} 是前端启动时的
 * 唯一引导接口，一次拿到身份、权限与可见菜单（决策 D26），
 * 避免前端为拼出首屏发三四个请求。
 */
@Service
@Transactional(readOnly = true)
public class AuthQueryService {

    /** 无企业上下文：{@code /auth/me} 只回答「这个账号在租户内能做什么」。 */
    private static final long NO_ORGANIZATION = 0L;

    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final MenuRepository menuRepository;
    private final RoleMenuRepository roleMenuRepository;
    private final EffectivePermissionResolver effectivePermissionResolver;

    @SuppressWarnings("checkstyle:ParameterNumber")
    public AuthQueryService(
            UserRepository userRepository,
            UserRoleRepository userRoleRepository,
            MenuRepository menuRepository,
            RoleMenuRepository roleMenuRepository,
            EffectivePermissionResolver effectivePermissionResolver) {
        this.userRepository = userRepository;
        this.userRoleRepository = userRoleRepository;
        this.menuRepository = menuRepository;
        this.roleMenuRepository = roleMenuRepository;
        this.effectivePermissionResolver = effectivePermissionResolver;
    }

    /**
     * 查询当前登录用户的引导信息。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @return 身份、角色、权限与可见菜单
     * @throws NexoraException 账号不存在
     */
    public CurrentUserProfile currentProfile(long tenantId, long userId) {
        User user = userRepository
                .findById(tenantId, userId)
                .orElseThrow(() -> new NexoraException(
                        ErrorCode.UNAUTHORIZED, "登录态对应的账号不存在，userId=" + userId));
        Set<String> permissions =
                effectivePermissionResolver.resolve(tenantId, userId, NO_ORGANIZATION);
        return new CurrentUserProfile(
                user,
                effectiveRoles(tenantId, userId),
                permissions,
                buildVisibleMenus(tenantId, userId, permissions));
    }

    /**
     * 查询用户可见的菜单树。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @return 可见菜单树
     */
    public List<MenuTreeNode> visibleMenus(long tenantId, long userId) {
        Set<String> permissions =
                effectivePermissionResolver.resolve(tenantId, userId, NO_ORGANIZATION);
        return buildVisibleMenus(tenantId, userId, permissions);
    }

    // ------------------------------------------------------------ 内部

    /**
     * 组装「角色 + 分配上下文」列表。
     *
     * <p>作用域标识取自<strong>分配</strong>而不是角色：内置角色的角色行统一挂在
     * {@code tenant_id = 0}，只有分配才知道它落在哪个租户或企业。
     * 继承来的祖先角色没有直接分配，因此不出现在这个列表里（它们只贡献权限点）。
     */
    private List<EffectiveRoleView> effectiveRoles(long tenantId, long userId) {
        List<UserRole> assignments = userRoleRepository.findByUser(tenantId, userId).stream()
                .filter(assignment -> assignment.effectiveIn(tenantId, NO_ORGANIZATION))
                .toList();
        if (assignments.isEmpty()) {
            return List.of();
        }
        Map<Long, Role> roleById =
                effectivePermissionResolver
                        .resolveEffectiveRoles(tenantId, userId, NO_ORGANIZATION)
                        .stream()
                        .collect(Collectors.toMap(Role::getId, Function.identity()));

        List<EffectiveRoleView> views = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (UserRole assignment : assignments) {
            Role role = roleById.get(assignment.roleId());
            if (role == null) {
                continue;
            }
            String code = role.getCode().value();
            if (seen.add(code + "@" + assignment.scopeType() + ":" + assignment.scopeId())) {
                views.add(new EffectiveRoleView(
                        code, assignment.scopeType().name(), assignment.scopeId()));
            }
        }
        return List.copyOf(views);
    }

    /**
     * 组装可见菜单树。
     *
     * <p>可见性判定（{@code 02-domain-model.md} §5.2）：
     * <ul>
     *   <li>菜单挂了权限点 → 该权限点在用户的有效权限集合内即可见；</li>
     *   <li>角色-菜单映射里显式勾选过 → 可见（允许平台方在权限点之外做额外裁剪）；</li>
     *   <li>目录（无权限点）→ 仅当有可见下级时才出现在树里。</li>
     * </ul>
     */
    private List<MenuTreeNode> buildVisibleMenus(
            long tenantId, long userId, Set<String> permissions) {
        List<Role> roles =
                effectivePermissionResolver.resolveEffectiveRoles(
                        tenantId, userId, NO_ORGANIZATION);
        Set<Long> grantedMenuIds = new LinkedHashSet<>(roleMenuRepository.findMenuIdsByRoles(
                tenantId, roles.stream().map(Role::getId).toList()));

        List<Menu> visible = menuRepository.findAll().stream()
                .filter(menu -> isVisible(menu, permissions, grantedMenuIds))
                .toList();
        return MenuTreeAssembler.build(visible);
    }

    private static boolean isVisible(Menu menu, Set<String> permissions, Set<Long> grantedMenuIds) {
        if (grantedMenuIds.contains(menu.id())) {
            return true;
        }
        return menu.permissionCode() != null
                && permissions.contains(menu.permissionCode().value());
    }
}

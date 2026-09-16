package com.nexora.iam.application;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.application.query.RoleDetail;
import com.nexora.iam.application.query.MenuTreeNode;
import com.nexora.iam.domain.IamErrorCode;
import com.nexora.iam.domain.model.Menu;
import com.nexora.iam.domain.model.Permission;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.model.UserRole;
import com.nexora.iam.domain.repository.MenuRepository;
import com.nexora.iam.domain.repository.PermissionRepository;
import com.nexora.iam.domain.repository.RoleInheritanceRepository;
import com.nexora.iam.domain.repository.RoleMenuRepository;
import com.nexora.iam.domain.repository.RolePermissionRepository;
import com.nexora.iam.domain.repository.RoleRepository;
import com.nexora.iam.domain.repository.UserRoleRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 角色与权限点读用例。
 *
 * <p>权限点是<strong>只读</strong>的：它是代码契约，不提供写接口（决策 D28），
 * 因此本服务只暴露查询。
 */
@Service
@Transactional(readOnly = true)
public class RoleQueryService {

    private final RoleRepository roleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final RoleMenuRepository roleMenuRepository;
    private final RoleInheritanceRepository roleInheritanceRepository;
    private final PermissionRepository permissionRepository;
    private final MenuRepository menuRepository;
    private final UserRoleRepository userRoleRepository;

    @SuppressWarnings("checkstyle:ParameterNumber")
    public RoleQueryService(
            RoleRepository roleRepository,
            RolePermissionRepository rolePermissionRepository,
            RoleMenuRepository roleMenuRepository,
            RoleInheritanceRepository roleInheritanceRepository,
            PermissionRepository permissionRepository,
            MenuRepository menuRepository,
            UserRoleRepository userRoleRepository) {
        this.roleRepository = roleRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.roleMenuRepository = roleMenuRepository;
        this.roleInheritanceRepository = roleInheritanceRepository;
        this.permissionRepository = permissionRepository;
        this.menuRepository = menuRepository;
        this.userRoleRepository = userRoleRepository;
    }

    /**
     * 查询租户可见的角色（自定义 + 平台内置）。
     *
     * @param tenantId 租户标识
     * @param scope    作用域筛选，为 {@code null} 表示不筛选
     * @return 角色列表
     */
    public List<Role> listRoles(long tenantId, RoleScope scope) {
        return roleRepository.findAll(tenantId, scope);
    }

    /**
     * 查询角色详情（基本信息 + 权限点 + 菜单 + 父角色）。
     *
     * @param tenantId 租户标识
     * @param roleId   角色标识
     * @return 角色详情
     * @throws NexoraException 角色不存在
     */
    public RoleDetail getRoleDetail(long tenantId, long roleId) {
        Role role = requireRole(tenantId, roleId);
        List<String> permissions =
                rolePermissionRepository.findByRole(tenantId, roleId).stream()
                        .map(PermissionCode::value)
                        .toList();
        List<Long> menuIds = roleMenuRepository.findMenuIdsByRole(tenantId, roleId);
        List<Long> parentIds = roleInheritanceRepository.findParents(tenantId, roleId);
        return new RoleDetail(
                role, permissions, menuIds, roleRepository.findByIds(tenantId, parentIds));
    }

    /**
     * 查询权限点清单。
     *
     * @param resource 资源筛选，为 {@code null} 或空白表示不筛选
     * @return 权限点列表
     */
    public List<Permission> listPermissions(String resource) {
        List<Permission> all = permissionRepository.findAll();
        if (resource == null || resource.isBlank()) {
            return all;
        }
        String expected = resource.trim();
        return all.stream().filter(permission -> expected.equals(permission.resource())).toList();
    }

    /**
     * 查询完整菜单树，供角色配置界面选择。
     *
     * @return 菜单树（根节点列表）
     */
    public List<MenuTreeNode> menuTree() {
        List<Menu> menus = menuRepository.findAll();
        return MenuTreeAssembler.build(menus);
    }

    /**
     * 查询用户的角色分配。
     *
     * @param tenantId 租户标识
     * @param userId   用户标识
     * @return 分配列表
     */
    public List<UserRole> listAssignments(long tenantId, long userId) {
        return userRoleRepository.findByUser(tenantId, userId);
    }

    private Role requireRole(long tenantId, long roleId) {
        return roleRepository
                .findById(tenantId, roleId)
                .orElseThrow(() -> new NexoraException(
                        IamErrorCode.IAM_ROLE_NOT_FOUND, "角色不存在，id=" + roleId));
    }
}

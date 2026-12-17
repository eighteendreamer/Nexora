package com.nexora.iam.domain.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.iam.domain.model.DataScopeType;
import com.nexora.iam.domain.model.PasswordHash;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.RoleName;
import com.nexora.iam.domain.model.OrganizationRoleAssignment;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.UserRole;
import com.nexora.iam.domain.model.Username;
import com.nexora.iam.domain.repository.RoleInheritanceRepository;
import com.nexora.iam.domain.repository.RolePermissionRepository;
import com.nexora.iam.domain.repository.RoleRepository;
import com.nexora.iam.domain.repository.UserRepository;
import com.nexora.iam.domain.repository.UserRoleRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 有效权限展开测试（本模块核心读逻辑）。
 *
 * <p>对应 {@code 09-test-plan.md} §2.3。**企业隔离必须显式测试**：权限展开一旦
 * 把其它企业的角色算进来，表现为「越权」而不是「报错」，属静默错误。
 */
class EffectivePermissionResolverTest {

    private static final long TENANT = 1L;
    private static final long USER_ID = 10L;
    private static final String OPERATOR = "tester";
    private static final String BCRYPT = "$2a$10$" + "a".repeat(53);

    private UserRepositoryStub userRepository;
    private UserRoleRepositoryStub userRoleRepository;
    private RoleRepositoryStub roleRepository;
    private RolePermissionRepositoryStub rolePermissionRepository;
    private RoleInheritanceRepositoryStub inheritanceRepository;
    private EffectivePermissionResolver resolver;

    @BeforeEach
    void setUp() {
        userRepository = new UserRepositoryStub();
        userRoleRepository = new UserRoleRepositoryStub();
        roleRepository = new RoleRepositoryStub();
        rolePermissionRepository = new RolePermissionRepositoryStub();
        inheritanceRepository = new RoleInheritanceRepositoryStub();
        resolver =
                new EffectivePermissionResolver(
                        userRepository,
                        userRoleRepository,
                        roleRepository,
                        rolePermissionRepository,
                        new RoleInheritancePolicy(inheritanceRepository));
    }

    private void givenActiveUser() {
        User user =
                User.create(
                        TENANT,
                        Username.of("zhangsan"),
                        com.nexora.iam.domain.model.DisplayName.of("张三"),
                        PasswordHash.of(BCRYPT),
                        null,
                        null,
                        OPERATOR);
        user.assignId(USER_ID);
        userRepository.stored = user;
    }

    private void givenRole(long id, String code, RoleScope scope) {
        Role role =
                Role.create(
                        TENANT, RoleCode.of(code), RoleName.of("角色" + id), scope, null, OPERATOR);
        role.assignId(id);
        roleRepository.roles.put(id, role);
    }

    private void givenAssignment(long roleId, RoleScope scopeType, long scopeId) {
        userRoleRepository.roles.add(
                new UserRole(
                        1L,
                        TENANT,
                        USER_ID,
                        roleId,
                        scopeType,
                        scopeId,
                        DataScopeType.ALL,
                        null,
                        Instant.now(),
                        OPERATOR));
    }

    @Test
    @DisplayName("无任何角色时返回空集")
    void 无角色返回空集() {
        givenActiveUser();

        assertThat(resolver.resolve(TENANT, USER_ID, 0L)).isEmpty();
    }

    @Test
    @DisplayName("单角色应取到其权限点")
    void 单角色取到权限点() {
        givenActiveUser();
        givenRole(100L, "ORG_ADMIN", RoleScope.ORGANIZATION);
        givenAssignment(100L, RoleScope.ORGANIZATION, 5L);
        rolePermissionRepository.permissions.put(
                100L, List.of(PermissionCode.of("iam:user:view"), PermissionCode.of("iam:role:view")));

        Set<String> effective = resolver.resolve(TENANT, USER_ID, 5L);

        assertThat(effective).containsExactlyInAnyOrder("iam:user:view", "iam:role:view");
    }

    @Test
    @DisplayName("继承链上的权限点应取并集")
    void 继承链取并集() {
        givenActiveUser();
        givenRole(100L, "PROJECT_LEAD", RoleScope.ORGANIZATION);
        givenRole(200L, "ORG_MEMBER", RoleScope.ORGANIZATION);
        givenAssignment(100L, RoleScope.ORGANIZATION, 5L);
        inheritanceRepository.save(TENANT, 100L, 200L);
        rolePermissionRepository.permissions.put(100L, List.of(PermissionCode.of("project:create")));
        rolePermissionRepository.permissions.put(200L, List.of(PermissionCode.of("project:view")));

        Set<String> effective = resolver.resolve(TENANT, USER_ID, 5L);

        assertThat(effective).containsExactlyInAnyOrder("project:create", "project:view");
    }

    @Test
    @DisplayName("企业隔离：其它企业的角色分配不生效")
    void 企业隔离() {
        givenActiveUser();
        givenRole(100L, "ORG_ADMIN", RoleScope.ORGANIZATION);
        givenAssignment(100L, RoleScope.ORGANIZATION, 6L);
        rolePermissionRepository.permissions.put(100L, List.of(PermissionCode.of("iam:user:manage")));

        // 当前企业是 5，分配属于企业 6 —— 不应生效
        assertThat(resolver.resolve(TENANT, USER_ID, 5L)).isEmpty();
        // 切到企业 6 才生效
        assertThat(resolver.resolve(TENANT, USER_ID, 6L)).containsExactly("iam:user:manage");
    }

    @Test
    @DisplayName("无企业上下文（0）时企业级角色不生效")
    void 无企业上下文时企业级角色不生效() {
        givenActiveUser();
        givenRole(100L, "ORG_ADMIN", RoleScope.ORGANIZATION);
        givenAssignment(100L, RoleScope.ORGANIZATION, 5L);
        rolePermissionRepository.permissions.put(100L, List.of(PermissionCode.of("iam:user:manage")));

        assertThat(resolver.resolve(TENANT, USER_ID, 0L)).isEmpty();
    }

    @Test
    @DisplayName("已禁用角色不参与展开")
    void 已禁用角色不参与展开() {
        givenActiveUser();
        givenRole(100L, "ORG_ADMIN", RoleScope.ORGANIZATION);
        givenAssignment(100L, RoleScope.ORGANIZATION, 5L);
        rolePermissionRepository.permissions.put(100L, List.of(PermissionCode.of("iam:user:manage")));
        roleRepository.roles.get(100L).disable(OPERATOR);

        assertThat(resolver.resolve(TENANT, USER_ID, 5L)).isEmpty();
    }

    @Test
    @DisplayName("已禁用用户返回空集")
    void 已禁用用户返回空集() {
        givenActiveUser();
        givenRole(100L, "ORG_ADMIN", RoleScope.ORGANIZATION);
        givenAssignment(100L, RoleScope.ORGANIZATION, 5L);
        rolePermissionRepository.permissions.put(100L, List.of(PermissionCode.of("iam:user:manage")));
        userRepository.stored.disable("离职", OPERATOR);

        assertThat(resolver.resolve(TENANT, USER_ID, 5L)).isEmpty();
    }

    // ------------------------------------------------------------ 桩实现

    private static final class UserRepositoryStub implements UserRepository {

        private User stored;

        @Override
        public Optional<User> findById(long tenantId, long userId) {
            return Optional.ofNullable(stored);
        }

        @Override
        public User save(User user) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<User> findByUsername(long tenantId, Username username) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean existsByUsername(long tenantId, Username username) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long countAll() {
            // 权限判定用不到跨租户计数，与其它未使用的方法一致地不支持
            throw new UnsupportedOperationException();
        }

        @Override
        public com.nexora.core.common.pagination.PageSlice<User> page(
                long tenantId,
                com.nexora.iam.domain.model.UserStatus status,
                String keyword,
                int pageNumber,
                int pageSize) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class UserRoleRepositoryStub implements UserRoleRepository {

        private final List<UserRole> roles = new ArrayList<>();

        @Override
        public List<UserRole> findByRole(long tenantId, long roleId) {
            // ⚠️ 接口新增方法必须同步补桩 —— 否则**编译期**就红（这是好事：
            //    接口加方法时，所有实现都会被提醒「还有一处没跟上」）
            throw new UnsupportedOperationException();
        }

        @Override
        public int updateRoleId(long tenantId, long id, long newRoleId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<UserRole> findByUser(long tenantId, long userId) {
            return List.copyOf(roles);
        }

        @Override
        public UserRole save(UserRole userRole) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<UserRole> findById(long tenantId, long id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<OrganizationRoleAssignment> findByOrganization(long tenantId, long organizationId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<UserRole> findByUserAndScope(
                long tenantId, long userId, RoleScope scope, long scopeId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean existsByUserAndRole(
                long tenantId, long userId, long roleId, long scopeId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long countByRole(long tenantId, long roleId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void delete(long tenantId, long id) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class RoleRepositoryStub implements RoleRepository {

        private final Map<Long, Role> roles = new HashMap<>();

        @Override
        public List<Role> findByIds(long tenantId, Collection<Long> roleIds) {
            return roleIds.stream().map(roles::get).filter(java.util.Objects::nonNull).toList();
        }

        @Override
        public Role save(Role role) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Role> findById(long tenantId, long roleId) {
            return Optional.ofNullable(roles.get(roleId));
        }

        @Override
        public Optional<Role> findOwnedById(long tenantId, long roleId) {
            return findById(tenantId, roleId).filter(role -> role.getTenantId() == tenantId);
        }

        @Override
        public Optional<Role> findByCode(long tenantId, RoleCode code) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Role> findOwnedByCode(long tenantId, RoleCode code) {
            // ⚠️ 新增接口方法必须同步补桩 —— 否则**编译期**就红（这是好事：
            //    接口加方法时，所有桩都会提醒你「还有实现没跟上」）
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean existsByCode(long tenantId, RoleCode code) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Role> findAll(long tenantId, RoleScope scope) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void delete(long tenantId, long roleId) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class RolePermissionRepositoryStub implements RolePermissionRepository {

        private final Map<Long, List<PermissionCode>> permissions = new HashMap<>();

        @Override
        public List<PermissionCode> findByRoles(long tenantId, Collection<Long> roleIds) {
            return roleIds.stream()
                    .flatMap(roleId -> permissions.getOrDefault(roleId, List.of()).stream())
                    .toList();
        }

        @Override
        public void replace(
                long tenantId, long roleId, Collection<PermissionCode> codes) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<PermissionCode> findByRole(long tenantId, long roleId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long countByPermission(String permissionCode) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class RoleInheritanceRepositoryStub implements RoleInheritanceRepository {

        private final Map<Long, List<Long>> parents = new HashMap<>();

        @Override
        public void save(long tenantId, long childRoleId, long parentRoleId) {
            parents.computeIfAbsent(childRoleId, key -> new ArrayList<>()).add(parentRoleId);
        }

        @Override
        public List<Long> findParents(long tenantId, long childRoleId) {
            return List.copyOf(parents.getOrDefault(childRoleId, List.of()));
        }

        @Override
        public List<Long> findChildren(long tenantId, long parentRoleId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void delete(long tenantId, long childRoleId, long parentRoleId) {
            throw new UnsupportedOperationException();
        }
    }
}

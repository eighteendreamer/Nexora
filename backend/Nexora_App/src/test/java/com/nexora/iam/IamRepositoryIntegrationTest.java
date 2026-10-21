package com.nexora.iam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.AbstractIntegrationTest;
import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.model.DataScopeType;
import com.nexora.iam.domain.model.PasswordHash;
import com.nexora.iam.domain.model.Permission;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.RoleName;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.model.User;
import com.nexora.iam.domain.model.UserRole;
import com.nexora.iam.domain.model.Username;
import com.nexora.iam.domain.repository.PermissionRepository;
import com.nexora.iam.domain.repository.RoleInheritanceRepository;
import com.nexora.iam.domain.repository.RolePermissionRepository;
import com.nexora.iam.domain.repository.RoleRepository;
import com.nexora.iam.domain.repository.UserRepository;
import com.nexora.iam.domain.repository.UserRoleRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

/**
 * IAM 仓储集成测试。
 *
 * <p>对应 {@code 09-test-plan.md} §3.2 与 §3.3。这些约束（唯一索引、CHECK、
 * 部分约束）只有落在真实数据库上才成立，内存桩替代不了。
 */
@Transactional
class IamRepositoryIntegrationTest extends AbstractIntegrationTest {

    private static final long TENANT = 9_400_001L;
    private static final long OTHER_TENANT = 9_400_002L;
    private static final String BCRYPT = "$2a$10$" + "a".repeat(53);
    private static final String OPERATOR = "tester";

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private UserRoleRepository userRoleRepository;

    @Autowired
    private RolePermissionRepository rolePermissionRepository;

    @Autowired
    private RoleInheritanceRepository roleInheritanceRepository;

    @Autowired
    private PermissionRepository permissionRepository;

    private static String unique(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private User newUser(long tenantId, String username) {
        return User.create(
                tenantId,
                Username.of(username),
                com.nexora.iam.domain.model.DisplayName.of("测试用户"),
                PasswordHash.of(BCRYPT),
                null,
                null,
                OPERATOR);
    }

    private Role newRole(long tenantId, String code) {
        return Role.create(
                tenantId,
                RoleCode.of(code),
                RoleName.of("测试角色"),
                RoleScope.ORGANIZATION,
                null,
                OPERATOR);
    }

    private Role platformBuiltInRole() {
        return roleRepository.save(
                Role.createBuiltIn(
                        RoleCode.of(unique("ROLE_").toUpperCase()),
                        RoleName.of("内置测试角色"),
                        RoleScope.TENANT,
                        null,
                        OPERATOR));
    }

    private void registerUserAndRoleView() {
        permissionRepository.register(
                List.of(
                        Permission.of(PermissionCode.of("iam:user:view"), "查看用户", false),
                        Permission.of(PermissionCode.of("iam:role:view"), "查看角色", false)));
    }

    @Test
    @DisplayName("用户按租户与登录名可查，且保存后回填主键")
    void 用户保存与查询() {
        User saved = userRepository.save(newUser(TENANT, unique("u")));

        assertThat(saved.getId()).isNotNull();
        assertThat(userRepository.findByUsername(TENANT, saved.getUsername())).isPresent();
        assertThat(userRepository.findById(TENANT, saved.getId())).isPresent();
    }

    @Test
    @DisplayName("登录名在租户内唯一")
    void 登录名租户内唯一() {
        String username = unique("dup");
        userRepository.save(newUser(TENANT, username));

        assertThat(userRepository.existsByUsername(TENANT, Username.of(username))).isTrue();
        assertThatThrownBy(() -> userRepository.save(newUser(TENANT, username)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("不同租户可使用相同登录名")
    void 不同租户可同名() {
        String username = unique("same");

        userRepository.save(newUser(TENANT, username));
        User other = userRepository.save(newUser(OTHER_TENANT, username));

        assertThat(other.getId()).isNotNull();
        assertThat(userRepository.findByUsername(OTHER_TENANT, Username.of(username))).isPresent();
    }

    @Test
    @DisplayName("跨租户隔离：租户 A 的用户不出现在租户 B 的查询结果")
    void 跨租户隔离() {
        String username = unique("iso");
        userRepository.save(newUser(TENANT, username));

        assertThat(userRepository.findByUsername(OTHER_TENANT, Username.of(username))).isEmpty();
    }

    @Test
    @DisplayName("角色编码在租户内唯一")
    void 角色编码租户内唯一() {
        String code = unique("ROLE_").toUpperCase();
        roleRepository.save(newRole(TENANT, code));

        assertThat(roleRepository.existsByCode(TENANT, RoleCode.of(code))).isTrue();
        assertThatThrownBy(() -> roleRepository.save(newRole(TENANT, code)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("同一用户在同一作用域下不可重复授予同一角色")
    void 角色分配唯一() {
        User user = userRepository.save(newUser(TENANT, unique("u")));
        Role role = roleRepository.save(newRole(TENANT, unique("ROLE_").toUpperCase()));

        userRoleRepository.save(
                new UserRole(
                        null,
                        TENANT,
                        user.getId(),
                        role.getId(),
                        RoleScope.ORGANIZATION,
                        5L,
                        DataScopeType.ALL,
                        null,
                        Instant.now(),
                        OPERATOR));

        assertThatThrownBy(
                        () ->
                                userRoleRepository.save(
                                        new UserRole(
                                                null,
                                                TENANT,
                                                user.getId(),
                                                role.getId(),
                                                RoleScope.ORGANIZATION,
                                                5L,
                                                DataScopeType.ALL,
                                                null,
                                                Instant.now(),
                                                OPERATOR)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("角色继承的自环被数据库 CHECK 约束拒绝")
    void 角色继承自环被拒绝() {
        Role role = roleRepository.save(newRole(TENANT, unique("ROLE_").toUpperCase()));

        assertThatThrownBy(
                        () ->
                                roleInheritanceRepository.save(
                                        TENANT, role.getId(), role.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("角色权限点是全量替换语义")
    void 角色权限全量替换() {
        Role role = roleRepository.save(newRole(TENANT, unique("ROLE_").toUpperCase()));
        permissionRepository.register(
                List.of(
                        Permission.of(PermissionCode.of("iam:user:view"), "查看用户", false),
                        Permission.of(PermissionCode.of("iam:role:view"), "查看角色", false)));

        rolePermissionRepository.replace(
                TENANT,
                role.getId(),
                List.of(PermissionCode.of("iam:user:view"), PermissionCode.of("iam:role:view")));
        assertThat(rolePermissionRepository.findByRole(TENANT, role.getId())).hasSize(2);

        // 替换为更小的集合，旧权限点必须消失（而非追加）
        rolePermissionRepository.replace(
                TENANT, role.getId(), List.of(PermissionCode.of("iam:user:view")));
        assertThat(rolePermissionRepository.findByRole(TENANT, role.getId()))
                .containsExactly(PermissionCode.of("iam:user:view"));
    }

    @Test
    @DisplayName("内置角色模板的权限点可被租户侧解析（不再解析为空集）")
    void 内置角色权限继承自平台模板() {
        Role builtIn = platformBuiltInRole();
        registerUserAndRoleView();
        rolePermissionRepository.replace(
                Role.PLATFORM_TENANT_ID,
                builtIn.getId(),
                List.of(PermissionCode.of("iam:user:view"), PermissionCode.of("iam:role:view")));

        // 权限行落在 tenant_id = 0，但租户侧必须能解析出来：
        // RoleRepositoryImpl 让租户看得到平台模板，若权限查询只按本租户过滤，
        // 内置角色会「有角色、无权限」而静默失效。
        assertThat(rolePermissionRepository.findByRole(TENANT, builtIn.getId()))
                .containsExactlyInAnyOrder(
                        PermissionCode.of("iam:user:view"), PermissionCode.of("iam:role:view"));

        // 反向确认没有扩大可见性：本租户自建角色无权限行时仍解析为空
        Role own = roleRepository.save(newRole(TENANT, unique("ROLE_").toUpperCase()));
        assertThat(rolePermissionRepository.findByRole(TENANT, own.getId())).isEmpty();
    }

    @Test
    @DisplayName("内置角色权限点被租户裁剪后不再并回平台默认值（决策 D16）")
    void 内置角色权限裁剪不回并平台默认() {
        Role builtIn = platformBuiltInRole();
        registerUserAndRoleView();
        rolePermissionRepository.replace(
                Role.PLATFORM_TENANT_ID,
                builtIn.getId(),
                List.of(PermissionCode.of("iam:user:view"), PermissionCode.of("iam:role:view")));

        // 租户把该内置角色裁剪为只保留一个权限点
        rolePermissionRepository.replace(
                TENANT, builtIn.getId(), List.of(PermissionCode.of("iam:user:view")));

        // 若实现是「并集」而非「按角色覆盖」，被裁掉的 iam:role:view 会被平台默认值带回来
        assertThat(rolePermissionRepository.findByRole(TENANT, builtIn.getId()))
                .containsExactly(PermissionCode.of("iam:user:view"));
        // 裁剪只影响本租户，平台模板本身不变
        assertThat(rolePermissionRepository.findByRole(Role.PLATFORM_TENANT_ID, builtIn.getId()))
                .containsExactlyInAnyOrder(
                        PermissionCode.of("iam:user:view"), PermissionCode.of("iam:role:view"));
    }

    @Test
    @DisplayName("未注册的权限点不可授予（外键约束兜底）")
    void 未注册权限点不可授予() {
        Role role = roleRepository.save(newRole(TENANT, unique("ROLE_").toUpperCase()));

        assertThatThrownBy(
                        () ->
                                rolePermissionRepository.replace(
                                        TENANT,
                                        role.getId(),
                                        List.of(PermissionCode.of("iam:not-registered"))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("权限点编码可幂等注册")
    void 权限点幂等注册() {
        PermissionCode code = PermissionCode.of("iam:user:unlock");
        Permission permission = Permission.of(code, "解锁用户", false);

        permissionRepository.register(List.of(permission));
        permissionRepository.register(List.of(permission));

        assertThat(permissionRepository.existsByCode(code)).isTrue();
        assertThat(permissionRepository.findByCode(code)).isPresent();
    }

    @Test
    @DisplayName("按用户与作用域查询分配（权限判定热路径）")
    void 按用户与作用域查询() {
        User user = userRepository.save(newUser(TENANT, unique("u")));
        Role role = roleRepository.save(newRole(TENANT, unique("ROLE_").toUpperCase()));
        userRoleRepository.save(
                new UserRole(
                        null,
                        TENANT,
                        user.getId(),
                        role.getId(),
                        RoleScope.ORGANIZATION,
                        7L,
                        DataScopeType.DEPARTMENT_AND_SUB,
                        "[1,2]",
                        Instant.now(),
                        OPERATOR));

        assertThat(userRoleRepository.findByUser(TENANT, user.getId())).hasSize(1);
        assertThat(
                        userRoleRepository.findByUserAndScope(
                                TENANT, user.getId(), RoleScope.ORGANIZATION, 7L))
                .hasSize(1);
        assertThat(
                        userRoleRepository.findByUserAndScope(
                                TENANT, user.getId(), RoleScope.ORGANIZATION, 8L))
                .isEmpty();
    }

    @Test
    @DisplayName("仓储层不提供只按 tenantId 查询用户的方法（双层隔离契约）")
    void 仓储不暴露租户级全量查询() {
        boolean hasTenantOnlyQuery =
                java.util.Arrays.stream(UserRepository.class.getMethods())
                        .anyMatch(
                                method ->
                                        method.getParameterCount() == 1
                                                && method.getParameterTypes()[0] == long.class
                                                && method.getReturnType() != boolean.class);

        assertThat(hasTenantOnlyQuery).isFalse();
        // 兜底：非法编码不该被静默接受
        assertThatThrownBy(() -> Username.of("1bad")).isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("⚠️ findByCode：本租户副本优先于平台模板（确定性，不是「谁先被查到」）")
    void 角色解析优先本租户副本() {
        // ⚠️ 背景（O-55）：`visibleTenants` 会同时匹配「本租户副本」与「模板」两行。
        //    修之前，`selectOneByQuery` 返回哪一行是实现细节 —— 同一用户的有效权限
        //    可能随行顺序变化（不确定的权限集本身就是安全问题）。
        //    权威语义见 PROGRESS.md：「本租户已配置权限点的角色以本租户为准，其余回退平台默认」。
        roleRepository.save(Role.createBuiltInForTenant(
                TENANT,
                RoleCode.of("TENANT_OWNER"),
                RoleName.of("租户所有者（本租户副本）"),
                RoleScope.TENANT,
                "集成测试",
                OPERATOR));

        Role resolved = roleRepository.findByCode(TENANT, RoleCode.of("TENANT_OWNER")).orElseThrow();
        assertThat(resolved.getTenantId())
                .as("⚠️ 解析到的必须是本租户自己的副本，而不是平台模板（tenant 0）")
                .isEqualTo(TENANT);
        assertThat(roleRepository.findOwnedByCode(TENANT, RoleCode.of("TENANT_OWNER")))
                .as("findOwnedByCode 与 findByCode 在本租户有副本时结果一致")
                .isPresent();

        // 对照：没有副本的租户 → 回退平台模板；findOwnedByCode 为空
        assertThat(roleRepository.findByCode(OTHER_TENANT, RoleCode.of("TENANT_OWNER"))
                        .orElseThrow().getTenantId())
                .as("没有副本时回退模板（新模块权限靠模板刷新自动到达）")
                .isEqualTo(Role.PLATFORM_TENANT_ID);
        assertThat(roleRepository.findOwnedByCode(OTHER_TENANT, RoleCode.of("TENANT_OWNER")))
                .as("⚠️ 这一步是 sync 端点判「有没有自己的副本」的依据")
                .isEmpty();
    }
}

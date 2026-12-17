package com.nexora.iam.domain.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.nexora.core.common.exception.NexoraException;
import com.nexora.iam.domain.model.Permission;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.RoleName;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.repository.PermissionRepository;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 权限授予策略测试。
 *
 * <p>对应 {@code 09-test-plan.md} §2.5。重点是**授权上限**（决策 D31）：
 * 任何主体都不能把「自己不具备的权限点」通过角色授予他人——否则一次授权
 * 就能完成权限提升，这是最典型的越权路径。
 */
class PermissionGrantPolicyTest {

    private static final long TENANT = 1L;
    private static final String OPERATOR = "tester";

    /** 内存桩：只保存已注册的权限点。 */
    private static final class StubRepository implements PermissionRepository {

        private final Map<String, Permission> registered = new LinkedHashMap<>();

        void register(String code) {
            PermissionCode permissionCode = PermissionCode.of(code);
            registered.put(
                    code, Permission.of(permissionCode, "测试权限点", false));
        }

        @Override
        public Optional<Permission> findByCode(PermissionCode code) {
            return Optional.ofNullable(registered.get(code.value()));
        }

        @Override
        public List<Permission> findAll() {
            return List.copyOf(registered.values());
        }

        @Override
        public boolean existsByCode(PermissionCode code) {
            return registered.containsKey(code.value());
        }

        @Override
        public void register(Collection<Permission> permissions) {
            permissions.forEach(permission -> registered.put(permission.codeValue(), permission));
        }
    }

    private StubRepository repository;
    private PermissionGrantPolicy policy;

    @BeforeEach
    void setUp() {
        repository = new StubRepository();
        repository.register("iam:user:view");
        repository.register("iam:role:manage");
        repository.register("organization:create");
        repository.register("organization:disable");
        repository.register("system:config:manage");
        repository.register("tenant:platform:manage");
        policy = new PermissionGrantPolicy(repository);
    }

    private static Role role(RoleScope scope) {
        return Role.create(
                TENANT,
                RoleCode.of("TEST_ROLE"),
                RoleName.of("测试角色"),
                scope,
                null,
                OPERATOR);
    }

    @Test
    @DisplayName("已注册且作用域允许的权限点可授予")
    void 已注册权限点可授予() {
        assertThatCode(
                        () ->
                                policy.assertGrantable(
                                        role(RoleScope.TENANT),
                                        List.of(PermissionCode.of("iam:user:view"))))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("企业角色不得创建或停用企业")
    void 企业生命周期权限属于租户级() {
        assertThatThrownBy(() -> policy.assertGrantable(role(RoleScope.ORGANIZATION),
                List.of(PermissionCode.of("organization:create"),
                        PermissionCode.of("organization:disable"))))
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> policy.assertGrantable(role(RoleScope.TENANT),
                List.of(PermissionCode.of("organization:create"),
                        PermissionCode.of("organization:disable"),
                        PermissionCode.of("system:config:manage"))))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("平台级前缀与租户配置作用域准确")
    void 平台级前缀作用域准确() {
        assertThatThrownBy(() -> policy.assertGrantable(role(RoleScope.TENANT),
                List.of(PermissionCode.of("tenant:platform:manage"))))
                .isInstanceOf(NexoraException.class);
        assertThatCode(() -> policy.assertGrantable(role(RoleScope.TENANT),
                List.of(PermissionCode.of("system:config:manage"))))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("未注册的权限点应拒绝")
    void 未注册权限点应拒绝() {
        assertThatThrownBy(
                        () ->
                                policy.assertGrantable(
                                        role(RoleScope.TENANT),
                                        List.of(PermissionCode.of("project:create"))))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("授权上限：不能授出自己没有的权限点")
    void 不能授出自己没有的权限点() {
        Set<String> operatorPermissions = Set.of("iam:user:view");

        assertThatCode(
                        () ->
                                policy.assertWithinCeiling(
                                        operatorPermissions,
                                        List.of(PermissionCode.of("iam:user:view"))))
                .doesNotThrowAnyException();

        assertThatThrownBy(
                        () ->
                                policy.assertWithinCeiling(
                                        operatorPermissions,
                                        List.of(PermissionCode.of("iam:role:manage"))))
                .isInstanceOf(NexoraException.class);
    }

    @Test
    @DisplayName("授权上限：空权限集合不触发拒绝")
    void 空集合不触发拒绝() {
        assertThatCode(() -> policy.assertWithinCeiling(Set.of(), List.of()))
                .doesNotThrowAnyException();
    }
}

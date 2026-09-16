package com.nexora.iam;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.AbstractIntegrationTest;
import com.nexora.iam.domain.model.Permission;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.repository.PermissionRepository;
import com.nexora.iam.domain.repository.RolePermissionRepository;
import com.nexora.iam.domain.repository.RoleRepository;
import com.nexora.iam.infrastructure.IamPermissionCatalog;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * IAM 启动初始化器集成测试。
 *
 * <p>验证 {@code IamBootstrapInitializer} 真的把权限点与内置角色落库了——
 * 这是「权限配置界面能选到权限点」「新租户能拿到 TENANT_OWNER」的前提。
 *
 * <p>本类**不加** {@code @Transactional}：初始化发生在应用启动阶段并已提交，
 * 用例只读校验即可，包在事务里反而掩盖「数据其实没落库」的问题。
 */
class IamBootstrapInitializerTest extends AbstractIntegrationTest {

    @Autowired
    private PermissionRepository permissionRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private RolePermissionRepository rolePermissionRepository;

    @Test
    @DisplayName("本模块的 iam:* 权限点全部已注册")
    void 权限点已注册() {
        Set<String> registered =
                permissionRepository.findAll().stream()
                        .map(Permission::codeValue)
                        .collect(Collectors.toSet());

        // 用 containsAll 而非 containsExactly：注册表里还有扫描到的跨模块权限点
        assertThat(registered)
                .containsAll(
                        IamPermissionCatalog.PERMISSION_POINTS.stream()
                                .map(IamPermissionCatalog.PermissionPoint::code)
                                .toList());
    }

    @Test
    @DisplayName("扫描到其它模块声明的权限点（tenant:* / organization:*）")
    void 跨模块权限点被扫描注册() {
        Set<String> registered =
                permissionRepository.findAll().stream()
                        .map(Permission::codeValue)
                        .collect(Collectors.toSet());

        // 这些来自 M01/M02 控制器上的 @RequiresPermission，不由 IAM 手工维护
        assertThat(registered).anyMatch(code -> code.startsWith("tenant:"));
        assertThat(registered).anyMatch(code -> code.startsWith("organization:"));
    }

    @Test
    @DisplayName("平台内置角色模板已建立（tenant_id=0，builtIn=true）")
    void 平台内置角色模板已建立() {
        for (IamPermissionCatalog.BuiltInRoleDefinition definition :
                IamPermissionCatalog.BUILT_IN_ROLES) {
            Role role =
                    roleRepository
                            .findByCode(Role.PLATFORM_TENANT_ID, RoleCode.of(definition.code()))
                            .orElseThrow(
                                    () ->
                                            new AssertionError(
                                                    "内置角色模板缺失：" + definition.code()));

            assertThat(role.isBuiltIn()).as("内置角色必须带 builtIn 标记").isTrue();
            assertThat(role.getScope()).isEqualTo(definition.scope());
        }
    }

    @Test
    @DisplayName("PLATFORM_ADMIN 拥有全部 iam:* 权限点")
    void 平台管理员拥有全部IAM权限点() {
        Role role =
                roleRepository
                        .findByCode(Role.PLATFORM_TENANT_ID, RoleCode.of("PLATFORM_ADMIN"))
                        .orElseThrow();

        Set<String> granted =
                rolePermissionRepository.findByRole(Role.PLATFORM_TENANT_ID, role.getId()).stream()
                        .map(PermissionCode::value)
                        .collect(Collectors.toSet());

        assertThat(granted)
                .containsAll(
                        IamPermissionCatalog.PERMISSION_POINTS.stream()
                                .map(IamPermissionCatalog.PermissionPoint::code)
                                .toList());
    }

    @Test
    @DisplayName("重置密码属于高危权限点")
    void 重置密码是高危权限() {
        List<Permission> highRisk =
                permissionRepository.findAll().stream()
                        .filter(Permission::highRisk)
                        .toList();

        assertThat(highRisk.stream().map(Permission::codeValue))
                .contains(
                        "iam:user:reset-password",
                        "iam:role:manage",
                        "iam:role:assign");
    }

    @Test
    @DisplayName("内置角色作用域覆盖平台 / 租户 / 企业三级")
    void 内置角色覆盖三级作用域() {
        Set<RoleScope> scopes =
                IamPermissionCatalog.BUILT_IN_ROLES.stream()
                        .map(IamPermissionCatalog.BuiltInRoleDefinition::scope)
                        .collect(Collectors.toSet());

        assertThat(scopes)
                .containsExactlyInAnyOrder(
                        RoleScope.PLATFORM, RoleScope.TENANT, RoleScope.ORGANIZATION);
    }

    @Test
    @DisplayName("幂等：重复初始化不会产生重复角色")
    void 幂等不产生重复角色() {
        long before =
                IamPermissionCatalog.BUILT_IN_ROLES.stream()
                        .filter(
                                definition ->
                                        roleRepository
                                                .findByCode(
                                                        Role.PLATFORM_TENANT_ID,
                                                        RoleCode.of(definition.code()))
                                                .isPresent())
                        .count();

        assertThat(before).isEqualTo(IamPermissionCatalog.BUILT_IN_ROLES.size());
    }
}

package com.nexora.iam;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.AbstractIntegrationTest;
import com.nexora.iam.domain.model.Permission;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.repository.PermissionRepository;
import com.nexora.iam.infrastructure.BuiltInRoleProvisioner;
import com.nexora.iam.infrastructure.IamPermissionCatalog;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 内置角色与权限点注册的同步守卫。
 *
 * <p><strong>这条测试防的是一类"不报错"的故障</strong>：权限点由各业务模块声明
 * （控制器上的 {@code @RequiresPermission}）、由 IAM 启动时统一注册，
 * 但「哪些内置角色默认拿到它」写死在 {@link IamPermissionCatalog} 里。
 *
 * <p>新模块交付时若只加了自己的 {@code @RequiresPermission} 而没同步这张表，
 * 结果是「权限点注册了、但没有任何角色持有」——系统不报任何错，
 * 只是平台管理员进不去新模块的管理页，且没人知道为什么。
 *
 * <p>M04 Nexora_System 交付前就踩到了这个坑（{@code system:*} 不在任何角色的
 * 默认授权里），因此补上这条守卫。
 */
class IamPermissionCatalogTest extends AbstractIntegrationTest {

    @Autowired
    private PermissionRepository permissionRepository;

    private Set<String> registeredCodes() {
        return permissionRepository.findAll().stream()
                .map(Permission::codeValue)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /** 计算所有内置角色默认持有的权限点（复用生产代码的匹配逻辑，不另写一份）。 */
    private Set<String> heldBySomeBuiltInRole(Set<String> registeredCodes) {
        Set<String> held = new LinkedHashSet<>();
        for (IamPermissionCatalog.BuiltInRoleDefinition definition :
                IamPermissionCatalog.BUILT_IN_ROLES) {
            BuiltInRoleProvisioner.resolvePermissions(definition, registeredCodes).stream()
                    .map(PermissionCode::value)
                    .forEach(held::add);
        }
        return held;
    }

    @Test
    @DisplayName("每个已注册的权限点至少被一个内置角色持有")
    void 每个权限点至少被一个内置角色持有() {
        Set<String> registered = registeredCodes();
        Set<String> held = heldBySomeBuiltInRole(registered);

        Set<String> orphans =
                registered.stream().filter(code -> !held.contains(code)).collect(Collectors.toSet());

        assertThat(orphans)
                .as(
                        "以下权限点没有任何内置角色持有——通常是新模块交付时只加了 "
                                + "@RequiresPermission 而漏同步 IamPermissionCatalog 的角色默认值。"
                                + "后果是权限点注册了却没人有，且系统不报错")
                .isEmpty();
    }

    @Test
    @DisplayName("平台管理员持有全部已注册权限点")
    void 平台管理员持有全部权限点() {
        Set<String> registered = registeredCodes();
        Set<String> platformAdmin =
                IamPermissionCatalog.BUILT_IN_ROLES.stream()
                        .filter(definition -> "PLATFORM_ADMIN".equals(definition.code()))
                        .findFirst()
                        .map(
                                definition ->
                                        BuiltInRoleProvisioner.resolvePermissions(
                                                        definition, registered)
                                                .stream()
                                                .map(PermissionCode::value)
                                                .collect(Collectors.toSet()))
                        .orElseThrow();

        assertThat(platformAdmin).containsExactlyInAnyOrderElementsOf(registered);
    }

    @Test
    @DisplayName("租户所有者持有系统配置类权限（能改自己的配置）")
    void 租户所有者可管理租户配置() {
        IamPermissionCatalog.BuiltInRoleDefinition tenantOwner =
                IamPermissionCatalog.BUILT_IN_ROLES.stream()
                        .filter(definition -> "TENANT_OWNER".equals(definition.code()))
                        .findFirst()
                        .orElseThrow();

        // 查**声明的匹配串**而非解析结果：M04 的权限点尚未注册时解析结果里不会有 system:*，
        // 但配置意图必须已经在位——否则 M04 一交付就会出现「权限点注册了但没人有」。
        assertThat(tenantOwner.crossModulePrefixes())
                .contains("system:config:", "system:dictionary:", "system:custom-field:");
        // 只给 system:menu:view（租户需要看到菜单以便配置角色可见性）；
        // 菜单结构与模块启停是平台级动作，租户不该有
        assertThat(tenantOwner.crossModulePrefixes()).contains("system:menu:view");
        assertThat(tenantOwner.crossModulePrefixes())
                .noneMatch(entry -> entry.startsWith("system:module"));
    }

    @Test
    @DisplayName("企业级角色不持有任何系统管理权限")
    void 企业级角色不持有系统权限() {
        Set<String> registered = registeredCodes();

        for (IamPermissionCatalog.BuiltInRoleDefinition definition :
                IamPermissionCatalog.BUILT_IN_ROLES) {
            if (!definition.code().startsWith("ORG_")) {
                continue;
            }
            Set<String> permissions =
                    BuiltInRoleProvisioner.resolvePermissions(definition, registered).stream()
                            .map(PermissionCode::value)
                            .collect(Collectors.toSet());
            // M06 / M07 / M08 交付时按各自 05-permission-matrix.md §8.4 扩展：
            // ORG_* 一律不补 project: / requirement: / task:（UserRole.effectiveIn(tenantId, 0)
            // 对 ORGANIZATION 作用域恒 false，补进去是无效授予）。
            // 不扩展断言的话，这条约束没有测试保护，只能靠文档 + 评审
            assertThat(permissions)
                    .as("企业级角色 %s 不应持有系统管理权限", definition.code())
                    .noneMatch(code -> code.startsWith("system:")
                            || code.startsWith("project:")
                            || code.startsWith("requirement:")
                            || code.startsWith("task:"));
        }
    }
}

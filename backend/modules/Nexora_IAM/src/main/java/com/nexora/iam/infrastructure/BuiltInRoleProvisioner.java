package com.nexora.iam.infrastructure;

import com.nexora.iam.domain.model.Permission;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.RoleName;
import com.nexora.iam.domain.repository.PermissionRepository;
import com.nexora.iam.domain.repository.RolePermissionRepository;
import com.nexora.iam.domain.repository.RoleRepository;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 内置角色供给器。
 *
 * <p>负责两件事（{@code 05-permission-matrix.md} §3.2）：
 * <ol>
 *   <li>启动时在平台保留租户（{@code tenant_id = 0}）建立 7 个内置角色<strong>模板</strong>；</li>
 *   <li>新租户创建时把模板<strong>复制</strong>一份到该租户名下。</li>
 * </ol>
 *
 * <p><strong>幂等且不覆盖</strong>：角色已存在时只跳过，不改动其权限点——
 * 内置角色的权限点允许被租户裁剪（决策 D16），若每次启动都按模板覆盖，
 * 租户的裁剪会在下次重启时被静默抹掉。
 */
@Component
public class BuiltInRoleProvisioner {

    private static final Logger log = LoggerFactory.getLogger(BuiltInRoleProvisioner.class);

    /** 初始化操作人，便于在审计中与人工操作区分。 */
    private static final String SYSTEM_OPERATOR = "system";

    private final RoleRepository roleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final PermissionRepository permissionRepository;

    public BuiltInRoleProvisioner(
            RoleRepository roleRepository,
            RolePermissionRepository rolePermissionRepository,
            PermissionRepository permissionRepository) {
        this.roleRepository = roleRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.permissionRepository = permissionRepository;
    }

    /** 建立平台级内置角色模板（{@code tenant_id = 0}）。 */
    @Transactional
    public void ensurePlatformTemplates() {
        ensure(Role.PLATFORM_TENANT_ID);
    }

    /**
     * 为指定租户建立内置角色副本。
     *
     * @param tenantId 租户标识
     */
    @Transactional
    public void ensureForTenant(long tenantId) {
        ensure(tenantId);
    }

    private void ensure(long tenantId) {
        Set<String> registeredCodes =
                permissionRepository.findAll().stream()
                        .map(Permission::codeValue)
                        .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));

        for (IamPermissionCatalog.BuiltInRoleDefinition definition :
                IamPermissionCatalog.BUILT_IN_ROLES) {
            RoleCode code = RoleCode.of(definition.code());
            if (roleRepository.findByCode(tenantId, code).isPresent()) {
                continue;
            }

            Role role =
                    tenantId == Role.PLATFORM_TENANT_ID
                            ? Role.createBuiltIn(
                                    code,
                                    RoleName.of(definition.name()),
                                    definition.scope(),
                                    definition.description(),
                                    SYSTEM_OPERATOR)
                            : Role.createBuiltInForTenant(
                                    tenantId,
                                    code,
                                    RoleName.of(definition.name()),
                                    definition.scope(),
                                    definition.description(),
                                    SYSTEM_OPERATOR);
            Role saved = roleRepository.save(role);

            List<PermissionCode> permissions = resolvePermissions(definition, registeredCodes);
            if (!permissions.isEmpty()) {
                rolePermissionRepository.replace(tenantId, saved.getId(), permissions);
            }
            log.info(
                    "内置角色已建立：tenantId={} code={} 权限点数={}",
                    tenantId,
                    definition.code(),
                    permissions.size());
        }
    }

    /**
     * 计算某个内置角色的默认权限点集合。
     *
     * <p>= 显式列出的 {@code iam:*} + 命中跨模块前缀的权限点；并只保留**已注册**的权限点，
     * 否则外键约束会拒绝写入。
     *
     * <p>{@code public static} 而非私有实例方法：`IamPermissionCatalogTest` 要用同一套
     * 匹配逻辑校验「每个已注册权限点至少被一个内置角色持有」。测试里另写一份匹配规则
     * 就等于两套实现，而这条测试的意义正是守住「角色默认值与权限点注册同步」，
     * 用错逻辑的测试会给出虚假的安心。
     *
     * @param definition      角色定义
     * @param registeredCodes 已注册的权限点编码
     * @return 权限点列表
     */
    public static List<PermissionCode> resolvePermissions(
            IamPermissionCatalog.BuiltInRoleDefinition definition, Set<String> registeredCodes) {
        Set<String> selected = new LinkedHashSet<>(definition.iamPermissions());
        for (String candidate : registeredCodes) {
            for (String prefix : definition.crossModulePrefixes()) {
                if (candidate.startsWith(prefix)) {
                    selected.add(candidate);
                    break;
                }
            }
        }
        return selected.stream()
                .filter(registeredCodes::contains)
                .map(PermissionCode::of)
                .toList();
    }
}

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
import java.util.Optional;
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
 *
 * <p><strong>唯一的例外是平台模板</strong>（{@code tenant_id = 0}）：它没有「租户裁剪」语义，
 * 若也「已存在则跳过」，新增的权限点将永远进不去 {@code PLATFORM_ADMIN}
 * （{@code docs/OPEN-DECISIONS.md} O-13），表现为「权限点注册了但没人有」且不报错。
 * 因此平台模板由 {@link #refreshPlatformTemplatePermissions()} 在启动时按代码默认值刷新，
 * 租户级裁剪（{@code tenant_id = 租户}）不受影响。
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
     * 按代码默认值刷新平台保留租户（{@code tenant_id = 0}）内置角色模板的权限点。
     *
     * <p><strong>为什么必须有这一步</strong>（{@code docs/OPEN-DECISIONS.md} O-13）：
     * {@link #ensure} 刻意「已存在则跳过」，于是某次发布新增的权限点
     * <strong>永远不会进入已存在的 {@code PLATFORM_ADMIN}</strong>——权限点注册了、
     * 但没有任何角色持有，平台管理员进不去新功能页，且<strong>全程不报错</strong>。
     * O-21 方案 A 新增的平台级权限点正会踩中这一点：接口存在，但除全新部署外
     * 恒为 403。
     *
     * <p><strong>只刷新平台模板</strong>：{@code tenant_id = 租户} 的行是租户对内置角色的
     * 裁剪（决策 D16），必须原样保留——这也是 O-13 建议的边界
     * （「平台模板每次启动按代码默认值刷新、租户级裁剪仍不动」）。
     * 本方法不触碰 {@link #ensureForTenant}，租户侧行为完全不变。
     *
     * <p>幂等：权限点集合已一致时直接跳过，避免每次启动都做无谓的删 + 插。
     * 本方法按 O-13 的<strong>建议</strong>实现，<strong>待项目方确认</strong>。
     *
     * @return 实际发生刷新的角色数量
     */
    @Transactional
    public int refreshPlatformTemplatePermissions() {
        Set<String> registeredCodes = registeredPermissionCodes();
        int refreshed = 0;
        for (IamPermissionCatalog.BuiltInRoleDefinition definition :
                IamPermissionCatalog.BUILT_IN_ROLES) {
            Optional<Role> role = roleRepository.findByCode(
                    Role.PLATFORM_TENANT_ID, RoleCode.of(definition.code()));
            if (role.isEmpty()) {
                continue;
            }
            List<PermissionCode> expected = resolvePermissions(definition, registeredCodes);
            List<PermissionCode> current = rolePermissionRepository.findByRole(
                    Role.PLATFORM_TENANT_ID, role.get().getId());
            if (new LinkedHashSet<>(current).equals(new LinkedHashSet<>(expected))) {
                continue;
            }
            rolePermissionRepository.replace(Role.PLATFORM_TENANT_ID, role.get().getId(), expected);
            refreshed++;
            log.info(
                    "平台内置角色模板权限已按代码默认值刷新：code={} 权限点数={}",
                    definition.code(),
                    expected.size());
        }
        return refreshed;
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
        Set<String> registeredCodes = registeredPermissionCodes();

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

    /** 已注册的权限点编码（权限点注册表是唯一可信来源）。 */
    private Set<String> registeredPermissionCodes() {
        return permissionRepository.findAll().stream()
                .map(Permission::codeValue)
                .collect(java.util.stream.Collectors.toCollection(LinkedHashSet::new));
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

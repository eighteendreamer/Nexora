package com.nexora.iam.infrastructure;

import com.nexora.core.application.CommandSupport;
import com.nexora.core.audit.AuditEventPublisher;
import com.nexora.iam.domain.event.RolePermissionChangedEvent;
import com.nexora.iam.domain.model.Permission;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.RoleName;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.repository.PermissionRepository;
import com.nexora.iam.domain.repository.RolePermissionRepository;
import com.nexora.iam.domain.repository.RoleRepository;
import com.nexora.iam.domain.service.PermissionGrantPolicy;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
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
 * <p><strong>幂等且不覆盖</strong>：<b>本租户自己的副本</b>已存在时只跳过，不改动其权限点——
 * 内置角色的权限点允许被租户裁剪（决策 D16），若每次启动都按模板覆盖，
 * 租户的裁剪会在下次重启时被静默抹掉。
 *
 * <p>⚠️ 「已存在」的判据是 {@code findOwnedByCode}（<b>只查本租户</b>），
 * 不是 {@code findByCode}（本租户 + 平台模板）。用后者时，<b>平台模板的存在</b>
 * 会让每个新租户都判定为「已存在」⇒ 永不复制（{@code OPEN-DECISIONS.md} O-68）。
 * 守卫：{@code BuiltInRoleProvisionerIsolationTest}。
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
    private final ApplicationEventPublisher eventPublisher;
    private final AuditEventPublisher auditPublisher;

    public BuiltInRoleProvisioner(
            RoleRepository roleRepository,
            RolePermissionRepository rolePermissionRepository,
            PermissionRepository permissionRepository) {
        this(roleRepository, rolePermissionRepository, permissionRepository, null, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public BuiltInRoleProvisioner(
            RoleRepository roleRepository,
            RolePermissionRepository rolePermissionRepository,
            PermissionRepository permissionRepository,
            ApplicationEventPublisher eventPublisher,
            AuditEventPublisher auditPublisher) {
        this.roleRepository = roleRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.permissionRepository = permissionRepository;
        this.eventPublisher = eventPublisher;
        this.auditPublisher = auditPublisher;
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

            // ⚠️⚠️ 平台作用域角色**不建租户副本**（2026-11-01，O-68 修复的副作用）。
            //
            //    修好 O-68 之前，本方法因 findByCode 命中模板而**整批跳过**，所以连
            //    PLATFORM_ADMIN 副本都不会建；修好之后它会把 7 个全建出来 —— 而
            //    PLATFORM_ADMIN 的 crossModulePrefixes 覆盖 tenant:/iam:/audit:，
            //    且 `resolvePermissions` 对平台作用域角色**不做**平台级过滤
            //    （它本来就该持有全部点）⇒ 副本带 188 个权限点、其中 4 个是平台级。
            //    而 TENANT_OWNER 持有 `iam:role:assign` —— 租户所有者只要在角色管理页
            //    看到「平台管理员」并绑给自己，就重新拿到跨租户能力。
            //    **那等于把 O-68 换一条路走回来。**
            //
            //    守卫：`BuiltInRoleProvisionerIsolationTest#平台作用域角色不建租户副本`。
            if (tenantId != Role.PLATFORM_TENANT_ID
                    && definition.scope() == RoleScope.PLATFORM) {
                continue;
            }

            // ⚠️⚠️ 必须是 findOwnedByCode（**只查本租户**），不能是 findByCode（O-68）。
            //
            //    findByCode 的语义是「本租户优先，其次平台模板（tenant_id = 0）」——
            //    对「读」没问题（两者对租户都可见），但用它判「本租户是否已有这个角色」，
            //    对**任何**新租户都会命中「模板已存在」⇒ 一个角色都不复制 ⇒
            //    租户永远没有自己的副本，随后建用户时被绑到 tenant_id = 0 的模板角色上
            //    ⇒ 拿到模板里的 tenant:platform:manage ⇒ 每个租户所有者都能跨租户操作。
            //    2026-11-01 实测已越权成功（OPEN-DECISIONS.md O-68）。
            //
            //    「可见的」与「自己拥有的」是两个不同的问题，仓储接口早已把两者分开
            //    （RoleRepository#findOwnedByCode 的注释逐字写过这一点）—— 本处是漏用。
            Optional<Role> existing = roleRepository.findOwnedByCode(tenantId, code);
            if (existing.isPresent()) {
                removeOutOfScopePermissions(tenantId, existing.get(), definition);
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

    private void removeOutOfScopePermissions(
            long tenantId, Role role, IamPermissionCatalog.BuiltInRoleDefinition definition) {
        List<PermissionCode> current = rolePermissionRepository.findByRole(tenantId, role.getId());
        List<PermissionCode> remaining = current.stream()
                .filter(code -> PermissionGrantPolicy.scopeOf(code).level() <= role.getScope().level())
                .toList();
        if (remaining.size() == current.size()) {
            return;
        }
        List<String> removed = current.stream()
                .filter(code -> !remaining.contains(code))
                .map(PermissionCode::value)
                .toList();
        rolePermissionRepository.replace(tenantId, role.getId(), remaining);
        if (eventPublisher != null) {
            eventPublisher.publishEvent(RolePermissionChangedEvent.of(tenantId, role.getId()));
        }
        if (auditPublisher != null) {
            CommandSupport.audit(auditPublisher, "iam", "iam.role.permissions.sanitize",
                    String.valueOf(role.getId()), false,
                    "内置角色 " + definition.code() + " 清理越级权限点 " + removed);
        }
        log.warn("存量内置角色权限已清理越级点：tenantId={} code={} removed={}",
                tenantId, definition.code(), removed);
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
     * <h2>⚠️⚠️ 前缀放大<b>不得</b>带出平台级权限点（O-68）</h2>
     * <p>前缀语义是「该模块的全部权限点」，于是<b>平台级点也会被一起吞进来</b>。
     * 真实事故：{@code TENANT_COMMON_CROSS} 的第一项是 {@code "tenant:"}，它把
     * {@code tenant:platform:manage}（跨租户读/改/启停/归档任意租户）发给了
     * {@code TENANT_OWNER} / {@code TENANT_ADMIN} —— 每个租户所有者都成了平台管理员，
     * 而<b>没有任何测试会红</b>（{@code TenantRolePlatformScopeTest} 当时只认
     * {@code ai:platform:}，恰好覆盖不到这一个）。
     *
     * <p>因此：<b>租户作用域的角色，前缀只能放大出租户级点</b>。
     * 平台级点要发给谁，必须<b>逐字写进</b> {@code iamPermissions}（或给平台作用域角色用前缀）——
     * 这样「谁持有平台级点」在目录里一眼可见，而不是藏在某个前缀的副作用里。
     *
     * <p>⚠️ 只拦「前缀放大」这一条路径，<b>不拦显式编码</b>：若有人把
     * {@code ai:platform:manage} 直接写进 {@code TENANT_OWNER} 的 {@code iamPermissions}，
     * 本方法<b>不</b>悄悄过滤掉它 —— 那会让
     * {@code TenantRolePlatformScopeTest} 变成假绿。显式写错就该红。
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
        boolean platformRole = definition.scope() == RoleScope.PLATFORM;
        for (String candidate : registeredCodes) {
            // ⚠️ 平台级点不走前缀放大（见上方 O-68 说明）。平台作用域角色不受此限：
            //    PLATFORM_ADMIN 本来就该持有全部点，且它的前缀列表里就有 iam:/tenant:/audit:。
            if (!platformRole && IamPermissionCatalog.isPlatformScoped(candidate)) {
                continue;
            }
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

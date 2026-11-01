package com.nexora.iam.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.iam.domain.model.Permission;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.model.Role;
import com.nexora.iam.domain.model.RoleCode;
import com.nexora.iam.domain.model.RoleName;
import com.nexora.iam.domain.model.RoleScope;
import com.nexora.iam.domain.repository.PermissionRepository;
import com.nexora.iam.domain.repository.RolePermissionRepository;
import com.nexora.iam.testsupport.FallbackRoleRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * ⚠️⚠️ 新租户建完必须<strong>自己拥有</strong>一整套内置角色（{@code OPEN-DECISIONS.md} O-68）。
 *
 * <h2>这条守卫防的是什么</h2>
 * <p>{@code BuiltInRoleProvisioner#ensure} 的原实现是
 * {@code if (roleRepository.findByCode(tenantId, code).isPresent()) continue;} ——
 * 而 {@code findByCode} 的语义是「<b>本租户优先，其次平台模板（{@code tenant_id = 0}）</b>」。
 * 于是对<b>任何</b>新租户，它都命中「模板已存在」⇒ <b>一个角色都不复制</b> ⇒
 * 租户永远没有自己的角色副本。
 *
 * <p>后果不是「少建了几行数据」，而是<b>提权</b>：随后
 * {@code TenantProvisioningService#provisionTenantOwner} 同样按 {@code findByCode} 取角色，
 * 命中模板 ⇒ 把用户绑到 {@code tenant_id = 0} 的 {@code TENANT_OWNER} ⇒
 * 该用户拿到模板里的 {@code tenant:platform:manage} ⇒ <b>每个租户所有者都能跨租户读/写/停用</b>。
 * 2026-11-01 实测：租户 2 的所有者 {@code GET /tenants/2/features} 与
 * {@code PUT /tenants/2/settings/...} 均 200，且真的写进了 {@code core.tenant_setting}。
 *
 * <h2>为什么原有测试全绿</h2>
 * <p>{@code TenantRolePlatformScopeTest} 测的是「角色<b>定义</b>里有没有平台级权限点」，
 * 它<b>不碰仓储</b>；而 {@code TenantScopeGuardTest} 用 mock 的 {@code PermissionChecker}
 * （恒 false）测守卫逻辑本身。两层各自都绿，<b>合起来是断的</b> ——
 * 没有任何用例断言「新租户建完就有自己的角色」。
 *
 * <h2>⚠️ 桩必须<b>成对</b>实现两个方法</h2>
 * <p>本用例的桩把 {@code findByCode} 与 {@code findOwnedByCode} 的语义<b>分开</b>实现
 * （前者回退模板、后者只看本租户）—— 这正是生产实现 {@code RoleRepositoryImpl} 的语义。
 * 若桩里让两者同义，本用例会<b>永远绿</b>，缺陷照样存在
 * （{@code MEMORY.md}：桩同时满足两条候选路径 = 假绿）。
 */
@DisplayName("⚠️ 新租户建完必须自己拥有一整套内置角色（O-68）")
class BuiltInRoleProvisionerIsolationTest {

    /** 一个普通租户 —— 刻意不是 0，0 是平台保留租户。 */
    private static final long TENANT = 42L;

    /** 另一个租户，用来钉住「A 的角色不会跑进 B」。 */
    private static final long OTHER_TENANT = 43L;

    private FallbackRoleRepository roleRepository;
    private RecordingRolePermissionRepository rolePermissionRepository;
    private BuiltInRoleProvisioner provisioner;

    /** 全部内置角色的编码 —— 与 {@code BUILT_IN_ROLES} 同源，不另写一份清单。 */
    private static List<String> builtInRoleCodes() {
        return IamPermissionCatalog.BUILT_IN_ROLES.stream()
                .map(IamPermissionCatalog.BuiltInRoleDefinition::code)
                .toList();
    }

    /**
     * <strong>租户侧</strong>应当拥有副本的内置角色编码 —— 即作用域<b>不是</b>
     * {@code PLATFORM} 的那些。
     *
     * <h2>⚠️⚠️ 为什么必须减掉平台作用域角色</h2>
     * <p>{@code PLATFORM_ADMIN} 的 {@code crossModulePrefixes} 覆盖了
     * {@code tenant:} / {@code iam:} / {@code audit:} 等，而
     * {@code resolvePermissions} 对平台作用域角色<b>不做</b>平台级过滤
     * （它本来就该持有全部点）⇒ 它的租户副本会带 <b>188 个权限点，含 4 个平台级</b>。
     *
     * <p>而 {@code TENANT_OWNER} 持有 {@code iam:role:assign} ——
     * 租户所有者只要在角色管理页看到「平台管理员」并绑给自己，就<b>重新拿到跨租户能力</b>。
     * 那等于把 O-68 换了一条路走回来。
     */
    private static List<String> tenantScopedRoleCodes() {
        return IamPermissionCatalog.BUILT_IN_ROLES.stream()
                .filter(definition -> definition.scope() != RoleScope.PLATFORM)
                .map(IamPermissionCatalog.BuiltInRoleDefinition::code)
                .toList();
    }

    /** 取「本租户自己拥有的」某内置角色，不存在即失败（错误信息带上是哪个角色）。 */
    private Role owned(long tenantId, String code) {
        return roleRepository
                .findOwnedByCode(tenantId, RoleCode.of(code))
                .orElseThrow(() -> new AssertionError("租户 " + tenantId + " 没有角色副本：" + code));
    }

    /** 同 {@link #owned}，只取主键。 */
    private long ownedId(long tenantId, String code) {
        return owned(tenantId, code).getId();
    }

    @BeforeEach
    void setUp() {
        roleRepository = new FallbackRoleRepository();
        rolePermissionRepository = new RecordingRolePermissionRepository();
        provisioner =
                new BuiltInRoleProvisioner(
                        roleRepository,
                        rolePermissionRepository,
                        new CatalogPermissionRepository());
        // 前置：平台模板已由启动流程建好（ensurePlatformTemplates）——
        // ⚠️ 这是缺陷的**触发条件**，不是可选项：没有模板时 findByCode 查不到，
        //    旧实现也会照样复制，用例就绿了（假绿）。
        provisioner.ensurePlatformTemplates();
        assertThat(roleRepository.templateCount())
                .as("前置：平台模板必须已建立，否则本用例守不到任何东西")
                .isEqualTo(builtInRoleCodes().size());
    }

    @Test
    @DisplayName("⚠️⚠️ 新租户建完，每个内置角色都能在<本租户>名下查到")
    void 新租户拥有自己的内置角色() {
        provisioner.ensureForTenant(TENANT);

        List<String> missing = new ArrayList<>();
        for (String code : tenantScopedRoleCodes()) {
            if (roleRepository.findOwnedByCode(TENANT, RoleCode.of(code)).isEmpty()) {
                missing.add(code);
            }
        }
        // ⚠️ 报「缺了哪些」而不是一句 boolean：旧实现下**全部**都缺，
        //    而一句 false 无法区分「缺 1 个」与「缺 7 个」。
        assertThat(missing)
                .as("这些内置角色没有复制到租户 %s 名下 —— 旧实现命中平台模板后直接 continue", TENANT)
                .isEmpty();
    }

    @Test
    @DisplayName("⚠️⚠️ 平台作用域角色<b>不</b>建租户副本（否则租户所有者能把自己绑成平台管理员）")
    void 平台作用域角色不建租户副本() {
        provisioner.ensureForTenant(TENANT);

        // ⚠️⚠️ 这条守的是 O-68 修复的**副作用**：修复前 `ensure` 因 `findByCode` 命中模板
        //    而整批跳过，所以连 PLATFORM_ADMIN 副本都不会建；修好之后它会把 7 个全建出来。
        //    而 PLATFORM_ADMIN 的 crossModulePrefixes 覆盖 tenant:/iam:/audit:，且
        //    `resolvePermissions` 对平台作用域角色**不做**平台级过滤（它本来就该持有全部点）
        //    ⇒ 副本带 188 个权限点、含 4 个平台级。
        //    TENANT_OWNER 持有 `iam:role:assign` ⇒ 租户所有者把它绑给自己 = 跨租户。
        //    **那等于把 O-68 换一条路走回来。**
        assertThat(roleRepository.findOwnedByCode(TENANT, RoleCode.of("PLATFORM_ADMIN")))
                .as("租户 %s 出现了 PLATFORM_ADMIN 副本 —— 它带全部平台级权限点，"
                        + "而 TENANT_OWNER 持有 iam:role:assign ⇒ 绑给自己就重新拿到跨租户能力",
                        TENANT)
                .isEmpty();
    }

    @Test
    @DisplayName("⚠️ 复制出来的角色属于本租户，不是平台模板（{@code tenant_id} 必须是 42）")
    void 复制出来的角色归属本租户() {
        provisioner.ensureForTenant(TENANT);

        for (String code : tenantScopedRoleCodes()) {
            Role copy = owned(TENANT, code);
            // ⚠️ 这一条比「存在」更严：即便有人「建了一行」但写成 tenant_id = 0，
            //    用户仍会被绑到模板角色上 —— 越权面一模一样。
            assertThat(copy.getTenantId())
                    .as("%s 的副本必须归属租户 %s，而不是平台保留租户", code, TENANT)
                    .isEqualTo(TENANT);
        }
    }

    @Test
    @DisplayName("⚠️ 成对：平台模板仍在原地、且与租户副本是<两行>（复制 ≠ 迁移）")
    void 平台模板不被租户副本顶替() {
        provisioner.ensureForTenant(TENANT);

        for (String code : tenantScopedRoleCodes()) {
            Role template =
                    roleRepository
                            .findOwnedByCode(Role.PLATFORM_TENANT_ID, RoleCode.of(code))
                            .orElseThrow(() -> new AssertionError("平台模板被弄丢了：" + code));
            Role copy = owned(TENANT, code);
            // ⚠️ 只断言「都存在」是不够的：若实现把模板行**改**成了租户行（而不是新增一行），
            //    平台模板就消失了，下一个新租户复制不到任何东西 —— 且不报错。
            assertThat(copy.getId())
                    .as("%s 的租户副本与平台模板必须是两个不同的聚合（id 相同 ⇒ 模板被就地改写了）",
                            code)
                    .isNotEqualTo(template.getId());
        }
    }

    @Test
    @DisplayName("幂等：重复调用不会重复建（也不会把已建的换掉）")
    void 重复调用幂等() {
        provisioner.ensureForTenant(TENANT);
        Map<String, Long> firstIds = new LinkedHashMap<>();
        for (String code : tenantScopedRoleCodes()) {
            firstIds.put(code, ownedId(TENANT, code));
        }

        provisioner.ensureForTenant(TENANT);

        for (String code : tenantScopedRoleCodes()) {
            assertThat(ownedId(TENANT, code))
                    .as("%s 在第二次调用时被重建了 —— 幂等性靠「已存在则跳过」", code)
                    .isEqualTo(firstIds.get(code));
        }
        assertThat(roleRepository.ownedCount(TENANT))
                .as("租户 %s 的角色行数不该翻倍", TENANT)
                .isEqualTo(tenantScopedRoleCodes().size());
    }

    @Test
    @DisplayName("⚠️ 不覆盖：租户已裁剪过的副本原样保留（D16），只补缺的那几个")
    void 不覆盖租户已有副本() {
        // 租户先自己建了一个（模拟「上一版就存在的租户」或「运维手工补过」）
        Role existing =
                roleRepository.save(
                        Role.createBuiltInForTenant(
                                TENANT,
                                RoleCode.of("TENANT_OWNER"),
                                RoleName.of("租户所有者（已裁剪）"),
                                RoleScope.TENANT,
                                "运维手工裁剪过权限点",
                                "ops"));
        long existingId = existing.getId();

        provisioner.ensureForTenant(TENANT);

        assertThat(roleRepository.findOwnedByCode(TENANT, RoleCode.of("TENANT_OWNER")))
                .as("已存在的副本必须原样保留 —— 按模板重写会静默抹掉租户的裁剪（决策 D16）")
                .get()
                .extracting(Role::getId)
                .isEqualTo(existingId);
        // 成对：其它角色仍要补齐（「不覆盖」不等于「整批跳过」）
        assertThat(roleRepository.ownedCount(TENANT)).isEqualTo(tenantScopedRoleCodes().size());
    }

    @Test
    @DisplayName("租户之间互不干扰：给 42 建角色不会顺带给 43 建")
    void 租户之间互不干扰() {
        provisioner.ensureForTenant(TENANT);

        assertThat(roleRepository.ownedCount(OTHER_TENANT))
                .as("给租户 %s 建角色时把行写到了别的租户名下", TENANT)
                .isZero();
        assertThat(roleRepository.ownedCount(TENANT)).isEqualTo(tenantScopedRoleCodes().size());
    }

    // ── 桩 ──────────────────────────────────────────────────────────────

    /** 记录每次 {@code replace} 的角色权限点仓储桩。 */
    private static final class RecordingRolePermissionRepository implements RolePermissionRepository {

        private final Map<Long, List<PermissionCode>> byRole = new HashMap<>();

        @Override
        public void replace(long tenantId, long roleId, Collection<PermissionCode> permissions) {
            byRole.put(roleId, List.copyOf(permissions));
        }

        @Override
        public List<PermissionCode> findByRole(long tenantId, long roleId) {
            return byRole.getOrDefault(roleId, List.of());
        }

        @Override
        public List<PermissionCode> findByRoles(long tenantId, Collection<Long> roleIds) {
            return roleIds.stream().flatMap(id -> findByRole(tenantId, id).stream()).toList();
        }

        @Override
        public long countByPermission(String permissionCode) {
            return byRole.values().stream()
                    .flatMap(List::stream)
                    .filter(code -> code.value().equals(permissionCode))
                    .count();
        }
    }

    /** 权限点仓储桩：目录即注册表（与运行时 {@code IamBootstrapInitializer} 注册的口径同源）。 */
    private static final class CatalogPermissionRepository implements PermissionRepository {

        private static List<Permission> catalog() {
            return IamPermissionCatalog.PERMISSION_POINTS.stream()
                    .map(
                            point ->
                                    Permission.of(
                                            PermissionCode.of(point.code()),
                                            point.description(),
                                            point.highRisk()))
                    .toList();
        }

        @Override
        public Optional<Permission> findByCode(PermissionCode code) {
            return catalog().stream()
                    .filter(item -> item.codeValue().equals(code.value()))
                    .findFirst();
        }

        @Override
        public List<Permission> findAll() {
            return catalog();
        }

        @Override
        public boolean existsByCode(PermissionCode code) {
            return findByCode(code).isPresent();
        }

        @Override
        public void register(Collection<Permission> permissions) {
            // 目录是唯一来源，桩不需要写路径
        }
    }
}

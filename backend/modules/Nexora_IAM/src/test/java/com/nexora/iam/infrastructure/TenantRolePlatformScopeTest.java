package com.nexora.iam.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.model.RoleScope;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * ⚠️ 平台级权限点不得落进租户角色（{@code OPEN-DECISIONS.md} O-58 / O-68）。
 *
 * <h2>这条守卫防的是什么</h2>
 * <p>2026-10-31 实测：租户 1 的 {@code TENANT_OWNER} 调 {@code POST /api/v1/ai/providers}
 * （带 {@code confirmed}）→ <b>201，真的写进平台级表</b>（{@code tenant_id = 0}）。
 * 根因是 {@code TENANT_COMMON_CROSS} 里加了 <b>{@code "ai:"} 前缀</b>，
 * 而 {@code ai:manage} 的能力是「改 {@code base_url} = 把<b>全部租户</b>的数据导到另一个地址」——
 * 那是平台运营方的动作，不是租户对自己数据的动作。
 *
 * <h2>⚠️⚠️ 判据从 {@code ai:platform:} 扩到 {@code *:platform:}（O-68 的第二半）</h2>
 * <p>第一版把「平台级」写死成 {@code ai:platform:} 前缀 —— <b>只覆盖了 AI 一个模块</b>。
 * 而真实的形状是<b>所有</b> {@code 模块:platform:动作} 段。这个盲区是实打实的：
 * {@code TENANT_COMMON_CROSS} 的第一项是 {@code "tenant:"}，它把
 * {@code tenant:platform:manage} 一并吞给了 {@code TENANT_OWNER} / {@code TENANT_ADMIN} ——
 * 于是每个租户所有者都持有「跨租户读/改/启停/归档任意租户」的能力，
 * 而这条守卫<b>看不见</b>（前缀不匹配）。2026-11-01 实测已越权成功。
 *
 * <h2>⚠️ 判据与实现共用同一个方法</h2>
 * <p>「哪些点算平台级」由 {@link IamPermissionCatalog#isPlatformScoped(String)} 单点定义，
 * 实现（{@code BuiltInRoleProvisioner#resolvePermissions}）与本测试都调它。
 * 若各写一份，守卫就成了「用错逻辑的测试」—— 会给出虚假的安心。
 * 因此另有一条<b>判据自检</b>用例，把该方法的正反两个方向都钉在具体编码上。
 *
 * <h2>⚠️ 成对：收紧的那一半 + 保留的那一半</h2>
 * <p>只断言「租户不许有平台级点」时，把整个 {@code ai:} 从租户角色里删干净也能过 ——
 * 而后果是租户连 AI 页都打不开（全 403 且不报错，与 O-55 同型）。
 * 因此另有用例钉住「租户<b>仍然</b>持有 {@code ai:view}」与
 * 「{@code tenant:} 前缀<b>仍然</b>能把租户级点放进来」。
 */
@DisplayName("⚠️ 平台级权限点不得落进租户角色（O-58 / O-68）")
class TenantRolePlatformScopeTest {

    /** 需要核对「仍然持有 AI 能力」的租户级角色。 */
    private static final List<String> TENANT_ROLE_CODES =
            List.of("TENANT_OWNER", "TENANT_ADMIN");

    /**
     * 全部已注册编码 —— 与 {@code BuiltInRoleProvisioner} 运行时用的口径一致。
     *
     * <p>⚠️ 这里只有<b>目录</b>里的编码：{@code tenant:*} / {@code organization:*} 等
     * 由启动时扫描 {@code @RequiresPermission} 注册，<b>不在本目录里</b>
     * （{@link IamPermissionCatalog} 类注释写明了这个分工）。
     * 因此「前缀仍然生效」那一半<b>不能</b>用本集合来验（会因编码不存在而假红），
     * 见 {@link #前缀仍能放大出租户级点}。
     */
    private static Set<String> registeredCodes() {
        return IamPermissionCatalog.PERMISSION_POINTS.stream()
                .map(IamPermissionCatalog.PermissionPoint::code)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /** 按运行时同一套规则（精确编码 + 前缀展开）解析某内置角色最终持有的权限集。 */
    private static Set<String> resolve(String roleCode) {
        IamPermissionCatalog.BuiltInRoleDefinition definition = definition(roleCode);
        return BuiltInRoleProvisioner.resolvePermissions(definition, registeredCodes()).stream()
                .map(PermissionCode::value)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static IamPermissionCatalog.BuiltInRoleDefinition definition(String roleCode) {
        return IamPermissionCatalog.BUILT_IN_ROLES.stream()
                .filter(item -> roleCode.equals(item.code()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("内置角色不存在：" + roleCode));
    }

    /** 全部租户作用域的内置角色编码（不写死清单：新增租户角色自动纳入）。 */
    private static List<String> tenantScopedRoleCodes() {
        return IamPermissionCatalog.BUILT_IN_ROLES.stream()
                .filter(item -> item.scope() == RoleScope.TENANT)
                .map(IamPermissionCatalog.BuiltInRoleDefinition::code)
                .toList();
    }

    @Test
    @DisplayName("⚠️ 判据自检：platform 必须是<第二段>（不是「含 platform 就算」）")
    void 判据自检() {
        // 正向：三个模块的平台级点
        assertThat(IamPermissionCatalog.isPlatformScoped("ai:platform:manage")).isTrue();
        assertThat(IamPermissionCatalog.isPlatformScoped("tenant:platform:manage")).isTrue();
        assertThat(IamPermissionCatalog.isPlatformScoped("iam:platform:manage")).isTrue();
        // 反向：这些**不是**平台级 —— 判据写宽会把它们一起误伤，
        // 表现为「租户角色因无关原因变红」，破坏「红 = 你刚改的东西」
        assertThat(IamPermissionCatalog.isPlatformScoped("tenant:view")).isFalse();
        assertThat(IamPermissionCatalog.isPlatformScoped("iam:user:view")).isFalse();
        assertThat(IamPermissionCatalog.isPlatformScoped("ai:view")).isFalse();
        assertThat(IamPermissionCatalog.isPlatformScoped("ai:sql:execute")).isFalse();
        // 反向：多段编码的第二段是别的词，不能算平台级
        assertThat(IamPermissionCatalog.isPlatformScoped("database:connection:manage")).isFalse();
        assertThat(IamPermissionCatalog.isPlatformScoped("system:menu:view")).isFalse();
    }

    @Test
    @DisplayName("⚠️ 前提：目录里确实有平台级点，且覆盖的模块不止一个")
    void 平台级权限点非空() {
        List<String> platformOnly = registeredCodes().stream()
                .filter(IamPermissionCatalog::isPlatformScoped)
                .toList();
        // ⚠️ 这条是**防假绿锚点**：若判据写错（例如判成第二段必须是 "platforms"），
        //    下面「租户不许持有」那条对任何租户角色都「通过」，而漏洞照旧存在。
        assertThat(platformOnly)
                .as("没有任何 模块:platform:动作 权限点 —— 判据写错会让「租户不许持有」那条恒真")
                .isNotEmpty();
        // 成对锚点 ①：旧判据认得的那个（M22）—— 扩判据不能把它漏掉
        assertThat(platformOnly).contains("ai:platform:manage");
        // 成对锚点 ②：旧判据**不认得**的那个（M01）—— 扩判据的意义就是它
        assertThat(platformOnly).contains("tenant:platform:manage");
    }

    @Test
    @DisplayName("⚠️⚠️ 全部租户作用域角色<b>不</b>持有任何平台级权限点")
    void 租户角色不持有平台级权限点() {
        List<String> roles = tenantScopedRoleCodes();
        // ⚠️ 扫描范围非空 —— 挡不住「漏了一整类」，但能挡住「一个角色都没扫到」的假绿。
        assertThat(roles).as("没有扫到任何租户作用域角色").isNotEmpty();

        for (String roleCode : roles) {
            List<String> leaked = resolve(roleCode).stream()
                    .filter(IamPermissionCatalog::isPlatformScoped)
                    .toList();
            assertThat(leaked)
                    .as("%s 持有平台级权限点 —— 持有 tenant:platform:manage 等于能读/改/启停/归档"
                            + "任意租户（O-68 实测已越权成功）；持有 ai:platform:manage 等于能改"
                            + " baseUrl，把全部租户的数据导到另一个地址", roleCode)
                    .isEmpty();
        }
    }

    @Test
    @DisplayName("⚠️ 成对：{@code tenant:} 前缀<b>仍然</b>能放大出租户级点，只是不再带出平台级点")
    void 前缀仍能放大出租户级点() {
        // ⚠️ 用**合成**的注册集，不用 registeredCodes()：tenant:view / tenant:setting:update
        //    由启动扫描 @RequiresPermission 注册，不在目录里。若用目录集来验这一半，
        //    会因为「编码不存在」而假红 —— 而真正要验的是**前缀的过滤规则**。
        Set<String> synthetic = new LinkedHashSet<>(
                List.of(
                        "tenant:view",
                        "tenant:setting:update",
                        "tenant:member:manage",
                        "tenant:platform:manage"));

        Set<String> held = BuiltInRoleProvisioner
                .resolvePermissions(definition("TENANT_OWNER"), synthetic).stream()
                .map(PermissionCode::value)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        // 保留的那一半：摘掉平台级点 ≠ 摘掉整个 tenant: 前缀
        assertThat(held)
                .as("TENANT_OWNER 失去 tenant:view ⇒ 租户所有者连自己租户的配置页都进不去"
                        + "（O-68 的修法是「摘掉平台级那一个」，不是「摘掉整个 tenant:」）")
                .contains("tenant:view", "tenant:setting:update", "tenant:member:manage");
        // 收紧的那一半
        assertThat(held)
                .as("前缀把 tenant:platform:manage 一起放大进来了 ⇒ 每个租户所有者都是平台管理员")
                .doesNotContain("tenant:platform:manage");
    }

    @Test
    @DisplayName("⚠️ 平台作用域角色<b>不受</b>该过滤影响（否则 PLATFORM_ADMIN 会静默少权限）")
    void 平台角色仍按前缀拿到平台级点() {
        // ⚠️⚠️ 必须用**目录里没有的**编码。
        //    PLATFORM_ADMIN 的 iamPermissions 是 ALL_IAM = 全部已注册权限点
        //    （名字骗人：它不止 iam:*，还含 tenant:platform:manage / ai:platform:manage），
        //    所以**目录里的任何编码对它都是「显式声明」**，根本走不到前缀那条路径。
        //    用真编码来验「前缀对平台角色仍生效」会**假绿** ——
        //    M4 变异实测：把过滤条件改成「连平台角色也砍」，用真编码的版本仍然全绿，
        //    只有跨模块的 IamPermissionCatalogTest 才红。改用合成编码后本用例才红得起来。
        Set<String> synthetic = new LinkedHashSet<>(
                List.of("tenant:platform:synthetic", "tenant:synthetic:view"));

        Set<String> held = BuiltInRoleProvisioner
                .resolvePermissions(definition("PLATFORM_ADMIN"), synthetic).stream()
                .map(PermissionCode::value)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        assertThat(held)
                .as("PLATFORM_ADMIN 拿不到平台级点 ⇒ 平台运营方反而没有跨租户能力"
                        + "（且 IamPermissionCatalogTest「平台管理员持有全部已注册权限点」会红）")
                .contains("tenant:platform:synthetic", "tenant:synthetic:view");
    }

    @Test
    @DisplayName("⚠️ 显式写进租户角色的平台级点<b>不</b>被静默过滤（该红就得红）")
    void 显式声明不被静默过滤() {
        // ⚠️ 这条守的是「过滤只作用于前缀放大」这一边界：若 resolvePermissions 把整份
        //    结果都过滤一遍，那么有人把 ai:platform:manage 直接写进 TENANT_OWNER 的
        //    iamPermissions 时，本类的「不持有」那条仍然绿 —— 假绿。
        IamPermissionCatalog.BuiltInRoleDefinition poisoned =
                new IamPermissionCatalog.BuiltInRoleDefinition(
                        "TENANT_OWNER",
                        "租户所有者",
                        RoleScope.TENANT,
                        "（测试用）显式声明了平台级点的租户角色",
                        List.of("ai:platform:manage"),
                        List.of("tenant:"));

        Set<String> held = BuiltInRoleProvisioner
                .resolvePermissions(poisoned, new LinkedHashSet<>(List.of("ai:platform:manage")))
                .stream()
                .map(PermissionCode::value)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        assertThat(held)
                .as("显式声明被静默丢弃 ⇒ 「租户角色不持有平台级点」那条永远绿，"
                        + "而目录里明明写着给了它")
                .contains("ai:platform:manage");
    }

    @Test
    @DisplayName("⚠️ 成对：租户角色<b>仍然</b>持有 ai:view（收紧不能顺手把整块摘掉）")
    void 租户角色仍能看AI() {
        for (String roleCode : TENANT_ROLE_CODES) {
            assertThat(resolve(roleCode))
                    .as("%s 失去 ai:view ⇒ 租户连 AI 页都进不去（全 403 且不报错，O-55 同型）",
                            roleCode)
                    .contains("ai:view");
        }
    }

    @Test
    @DisplayName("⚠️ 成对：租户角色<b>仍然</b>能发起调用与执行提案（AI 功能对租户没被砍掉）")
    void 租户角色仍能使用AI() {
        for (String roleCode : TENANT_ROLE_CODES) {
            assertThat(resolve(roleCode))
                    .as("%s 失去 ai:invoke / ai:sql:execute ⇒ AI 页面对租户变成纯只读，"
                            + "而这不是 O-58 要解决的问题（O-58 只针对平台级配置）", roleCode)
                    .contains("ai:invoke", "ai:sql:execute");
        }
    }

    @Test
    @DisplayName("⚠️ 旧编码 ai:manage 已不存在（改名后不能留一个没人持有的死点）")
    void 旧编码已下线() {
        assertThat(registeredCodes())
                .as("ai:manage 还在目录里 ⇒ 它既没有端点要它、也没有角色持有它，"
                        + "下次有人写 @RequiresPermission(\"ai:manage\") 会得到一个永远 403 的端点")
                .doesNotContain("ai:manage");
    }

    @Test
    @DisplayName("⚠️ 租户角色不得越权持有 billing:manage/payment/invoice 或 plugin:manage（仅保留只读）")
    void 租户角色仅持有计费与插件只读() {
        Set<String> synthetic = new LinkedHashSet<>(
                List.of(
                        "billing:view",
                        "billing:manage",
                        "billing:invoice",
                        "billing:payment",
                        "plugin:view",
                        "plugin:manage"));

        for (String roleCode : TENANT_ROLE_CODES) {
            Set<String> held = BuiltInRoleProvisioner
                    .resolvePermissions(definition(roleCode), synthetic).stream()
                    .map(PermissionCode::value)
                    .collect(Collectors.toCollection(LinkedHashSet::new));
            assertThat(held)
                    .as("%s 应保留计费与插件只读入口", roleCode)
                    .contains("billing:view", "plugin:view");
            assertThat(held)
                    .as("%s 不得持有平台级计费写/收款与插件写权限", roleCode)
                    .doesNotContain("billing:manage", "billing:invoice", "billing:payment", "plugin:manage");
        }
    }
}

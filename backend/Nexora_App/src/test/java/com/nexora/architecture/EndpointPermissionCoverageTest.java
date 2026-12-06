package com.nexora.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.core.security.RequiresPermission;
import com.nexora.iam.infrastructure.BuiltInRoleProvisioner;
import com.nexora.iam.infrastructure.IamPermissionCatalog;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * <strong>跨模块</strong>守卫：每一个 HTTP 端点都必须声明权限点。
 *
 * <h2>⚠️⚠️ 为什么需要这个类（它补的是一个<u>覆盖缺口</u>，不是重复）</h2>
 * <p>截至 2026-10-21，只有 **4 个模块**（M18 报表 / M21 计费 / M22 AI / M23 插件）在各自的
 * 架构测试里断言了「每条端点都有 {@code @RequiresPermission}」。
 * 其余 **20 个模块**没有这道静态守卫 —— 也就是说：
 *
 * <blockquote>
 * 谁在某个 {@code *Controller} 上加一个 {@code @PostMapping} 却忘了 {@code @RequiresPermission}，
 * <strong>全仓没有任何一个测试会红</strong>；而后果是<strong>任何登录用户都能调这个端点</strong>。
 * </blockquote>
 *
 * <p>这正是本项目反复栽的那一类：<strong>「声明了」与「声明漏了」看起来一模一样</strong>
 * （{@code MEMORY.md} 1.5 / 2.12：六类守卫里「路由注册」与「权限」两类的交集）。
 * 运行期也测不出来 —— 冒烟脚本用的是 {@code TENANT_OWNER}，它本来就什么都能调。
 *
 * <h2>⚠️ 为什么是「一条覆盖全部模块」而不是每模块各写一份</h2>
 * <p>每模块一份的写法<strong>天然漏模块</strong>（上面 20 个就是证据：写了 4 份就停了）。
 * 一条全局规则 + 一份**显式白名单**，新增模块时<strong>默认被覆盖</strong>，
 * 而不是「记得去加一份测试」。
 *
 * <h2>⚠️ 白名单的纪律</h2>
 * <ul>
 *   <li>每条都必须写<strong>理由</strong>（为什么这个端点不该有业务权限点）；</li>
 *   <li>白名单里的方法必须<strong>真实存在</strong> —— 否则改名后白名单会静默失效，
 *       掩盖掉「新端点没权限点」；</li>
 *   <li>白名单条数<strong>恰好</strong>等于预期 —— 新增例外必须显式改这里（评审可见）。</li>
 * </ul>
 */
class EndpointPermissionCoverageTest {

    /** 所有 HTTP 映射注解（含类级 {@code @RequestMapping} 不计，只算方法级）。 */
    private static final List<Class<? extends java.lang.annotation.Annotation>> MAPPINGS = List.of(
            GetMapping.class, PostMapping.class, PutMapping.class,
            PatchMapping.class, DeleteMapping.class, RequestMapping.class);

    /**
     * 豁免清单：**没有业务权限点**的端点（逐条带理由）。
     *
     * <p>⚠️ 只收「本来就不属于任何租户权限点」的端点。任何「暂时没想好权限点」的端点
     * <strong>不许</strong>进这张表 —— 那等于把它永久开放。
     */
    /**
     * 豁免清单：**本来就不该有业务权限点**的端点 —— 「端点标识 → 理由」。
     *
     * <p>⚠️ 只收「身份/归属由别的东西保证」的端点（会话、令牌、收件人过滤）。
     * 任何「暂时没想好权限点」的端点<strong>不许</strong>进这张表 —— 那等于把它永久开放。
     */
    private static final Map<String, String> EXEMPT = new LinkedHashMap<>();

    static {
        // ── 登录 / 登出 / 自助（身份来自会话本身，谈不上「权限点」）──────────
        EXEMPT.put("AuthController#login", "会话正是在这里建立；此时还没有身份");
        EXEMPT.put("AuthController#logout", "只影响自己的会话");
        EXEMPT.put("AuthController#me", "只返回当前登录用户自己");
        EXEMPT.put("AuthController#changePassword", "只改当前登录用户自己的密码");

        // ── 外部回调（token 即鉴权，无会话）─────────────────────────────
        EXEMPT.put("CiWebhookController#handle",
                "M14 外部 webhook：token 即鉴权，已在 PUBLIC_ENDPOINTS 放行");

        // ── 契约明写「仅需登录」───────────────────────────────────────
        EXEMPT.put("CurrentEmployeeController#me",
                "只返回当前登录用户自己在当前租户下绑定的员工档案（身份取自会话），不含其他员工或企业结构数据");
        EXEMPT.put("InvitationController#accept",
                "契约 §7.4「仅需登录」；✅ O-57 已解决（2026-10-24）—— 绑定账号取自**会话**"
                        + "（`CurrentOperatorResolver.userId()`，未登录即 401），请求体已无 userId，"
                        + "「把员工绑到别人账号」的风险消失");

        // ── 收件箱：归属由「收件人过滤」保证（不是权限点）────────────────
        EXEMPT.put("NotificationInboxController#list", "只返回自己的（recipient_user_id 过滤）");
        EXEMPT.put("NotificationInboxController#detail", "只返回自己的（recipient_user_id 过滤）");
        EXEMPT.put("NotificationInboxController#markRead", "只能标记自己的");
        EXEMPT.put("NotificationInboxController#markAllRead", "只能标记自己的");
        EXEMPT.put("NotificationInboxController#unreadCount", "只数自己的");

        // ── 平台元信息（不含租户数据）──────────────────────────────────
        EXEMPT.put("PlatformInfoController#ping", "存活探针，已在 PUBLIC_ENDPOINTS 放行");
        EXEMPT.put("PlatformInfoController#modules",
                "平台模块目录（artifact / 显示名 / 启停），不含任何租户数据；"
                        + "菜单渲染依赖它，而菜单只按**模块启用**过滤、不按权限（O-52）");

        // ── 会话自身的租户（不是某个租户的业务数据）──────────────────────
        EXEMPT.put("TenantController#current", "当前租户取自会话");
        EXEMPT.put("TenantController#mine", "只列自己所属的租户");
        EXEMPT.put("TenantController#switchTenant",
                "切换自己的会话租户；越权防线在控制器内逐行校验「只能切到自己所属的租户」");
    }

    /**
     * {@code tenant:} 命名空间下<strong>允许</strong>是租户级（非平台级）的编码。
     *
     * <h2>⚠️⚠️ 判据：看<u>宾语</u>，不看「有没有 platform 段」</h2>
     * <p>白名单里每一条的宾语都是「<strong>本租户自己</strong>」：
     * 看/改自己的资料、自己的设置、自己的功能开关、自己的成员。
     *
     * <p>反过来，宾语是「<strong>一个租户整体</strong>」的动作 —— 新建一个租户、
     * 停用某个租户、归档某个租户 —— <strong>租户自己不可能做</strong>。
     * 「我自己停用我自己」是订阅取消（M21），不是租户生命周期。
     *
     * <h2>⚠️ 为什么不能靠 {@code TenantScopeGuard} 兜</h2>
     * <p>守卫在<u>运行期</u>比对「路径里的 tenantId 是不是自己的」，它救不了
     * {@code POST /tenants} —— <strong>创建端点没有 tenantId 可比</strong>。
     * 实测（2026-11-01，O-68）：持有 {@code tenant:create} 的租户所有者
     * 能真的建出新租户，而 {@code TenantController#create} 一次守卫都没调。
     * 判据必须落在<strong>编码归属</strong>上，不能落在「调用时再检查」上。
     */
    private static final Set<String> TENANT_SELF_SCOPED = Set.of(
            "tenant:view",
            "tenant:update",
            "tenant:setting:view",
            "tenant:setting:update",
            "tenant:feature:view",
            "tenant:feature:update",
            "tenant:member:view",
            "tenant:member:invite",
            "tenant:member:manage");

    private static List<JavaMethod> allEndpoints() {
        var classes = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages("com.nexora");
        return classes.stream()
                .filter(JavaClass::isTopLevelClass)
                // ⚠️ 只按**类名**过滤，**不按包名**：`PlatformInfoController` 就在
                //    `com.nexora`（Nexora_App）下，不在任何模块的 `adapter.input.web` 里 ——
                //    按包名过滤会让它静默逃出这道守卫（`MEMORY.md` 2.1 的空匹配）。
                .filter(item -> item.getSimpleName().endsWith("Controller"))
                .flatMap(item -> item.getMethods().stream())
                .filter(method -> MAPPINGS.stream().anyMatch(method::isAnnotatedWith))
                .toList();
    }

    private static String describe(JavaMethod method) {
        return method.getOwner().getSimpleName() + "#" + method.getName();
    }

    @Test
    @Tag("architecture")
    @DisplayName("⚠️⚠️ 每个端点都有 @RequiresPermission（白名单之外一条都不许漏）")
    void 每个端点都有权限点() {
        List<JavaMethod> endpoints = allEndpoints();

        // ⚠️ 先断言「扫到了东西」：包名/过滤器写错时 0 条端点，
        //    而「没有一条缺注解」对空集合**恒真**（`MEMORY.md` 2.1 的空匹配静默通过）
        assertThat(endpoints)
                .as("端点一条都没扫到 —— 过滤器写错了？这道守卫会静默变绿")
                .hasSizeGreaterThan(200);

        List<String> missing = endpoints.stream()
                .filter(method -> !method.isAnnotatedWith(RequiresPermission.class))
                .map(EndpointPermissionCoverageTest::describe)
                .filter(name -> !EXEMPT.containsKey(name))
                .sorted()
                .toList();

        assertThat(missing)
                .as("这些端点没有权限点 —— **任何登录用户都能调**。"
                        + "要么加 @RequiresPermission，要么进 EXEMPT 并写明理由")
                .isEmpty();
    }

    @Test
    @Tag("architecture")
    @DisplayName("⚠️⚠️ 每个端点用的权限点，必须被某个内置角色**实际持有**（防「前缀打错 → 全员 403」）")
    void 端点的权限点必须可达() {
        List<JavaMethod> endpoints = allEndpoints();
        assertThat(endpoints)
                .as("端点一条都没扫到 —— 过滤器写错了？")
                .hasSizeGreaterThan(200);

        // ⚠️⚠️ 为什么需要这条（2026-10-23 实测）：本项目**已 12 次**栽在
        //    「权限点没注册进清单 → 租户所有者/管理员 403 且**不报错**」上
        //    （`IamPermissionCatalog` 的注释逐次记录，MEMORY.md 4.11）。
        //    而既有的三道守卫都**不覆盖它的反方向**：
        //      · `每个端点都有权限点`      → 只查「有没有挂」，不查「挂的对不对」
        //      · `权限点命名有模块前缀`    → 只查前缀是**已注册模块**
        //      · `IamPermissionCatalogTest` → 只查「每个**已注册**权限点至少被一个角色持有」（目录 → 角色）
        //    缺的正是「**端点 → 角色**」这一条。
        //
        //    ⚠️ 红验证（已做）：把某端点的 `project:view` 改成 `typo:never:registered`
        //    （一个谁都不会持有的点）→ **三道守卫全绿、32 条用例通过** ⇒ 这个听起来该被
        //    挡住的事**确实没人挡**。打错一个前缀 = 那个端点对所有角色静默 403。
        //
        // ⚠️ 判据必须用**目录自己的解析逻辑**（`resolvePermissions`），不能自己写前缀匹配 ——
        //    否则「守卫的匹配规则」与「生产的匹配规则」会各自漂移，守卫就成了摆设。
        // ⚠️⚠️ **判据必须是「被某角色的前缀清单覆盖」，与「是否注册」无关**。
        //    我走了两次弯路：
        //      ① 用 `PERMISSION_POINTS`（66 条硬编码）当「已注册」→ 报 266 个假不可达；
        //      ② 用「注解全集」当「已注册」→ 注入 `typo:never:registered` 后
        //         **它自己进了全集**，于是被当成可达，红验证**抓不到**。
        //    真相：注册来源是「扫描注解」（`IamBootstrapInitializer`），
        //    所以「是否注册」对这个端点恒真 —— **它能拦住的事**只有一件：
        //    **该编码是否落在某个内置角色的 `crossModulePrefixes`（或精确码）覆盖范围内**。
        //    `typo:never:registered` 不匹配 `project:` ⇒ 被抓到。
        Set<String> covered = new TreeSet<>();
        for (var definition : IamPermissionCatalog.BUILT_IN_ROLES) {
            covered.addAll(definition.iamPermissions());
            for (String candidate : declaredCodes()) {
                for (String prefix : definition.crossModulePrefixes()) {
                    if (candidate.startsWith(prefix)) {
                        covered.add(candidate);
                        break;
                    }
                }
            }
        }
        assertThat(covered)
                .as("没有任何权限点被角色的前缀清单覆盖 —— 判据写错了，这道守卫会静默变绿")
                .hasSizeGreaterThan(150);
        Set<String> reachable = covered;

        List<String> unreachable = new java.util.ArrayList<>();
        for (JavaMethod method : endpoints) {
            if (!method.isAnnotatedWith(RequiresPermission.class)) {
                continue;
            }
            // ⚠️ `value()` 是 **String[]**（一个端点可挂多个权限点）
            for (String code : method.getAnnotationOfType(RequiresPermission.class).value()) {
                if (!reachable.contains(code)) {
                    unreachable.add(describe(method) + " → " + code);
                }
            }
        }
        unreachable.sort(java.util.Comparator.naturalOrder());

        assertThat(unreachable)
                .as("⚠️ 这些端点的权限点**没有任何角色持有** ⇒ 永远 403（且不报错）。"
                        + "常见原因：前缀打错、或新模块忘了加进 "
                        + "`TENANT_COMMON_CROSS` / 未注册进 PERMISSION_POINTS：%s", unreachable)
                .isEmpty();
    }

    /**
     * **已注册**的权限点编码集合 —— 直接取**端点在注解里声明的全部编码**。
     *
     * <h2>⚠️⚠️ 我第一版取错了数据源（红验证抓到的）</h2>
     * <p>第一版用 `IamPermissionCatalog.PERMISSION_POINTS`（66 条硬编码点）作为
     * 「已注册集合」，结果报出 **266 个端点不可达** —— 而这些都是实测可正常访问的。
     *
     * <p>**真实机制**（读 `IamBootstrapInitializer` 后确认）：权限点的注册来源是
     * 「**扫描所有 `@RequiresPermission` 声明** → 幂等 upsert 进 `iam_permission`」，
     * 类注释原话：「*为什么扫描注解而不是让各模块手写清单：权限点的定义权在业务模块，
     * 迟早不一致——扫描注解让「代码里写了什么权限点」与「注册表里有什么」天然对齐*」。
     * 实测：库里 `iam_permission` **188 条** ⊇ 那 126 个。
     *
     * <p>⇒ 所以「已注册」= **注解声明的全集**。这也让本条守卫的语义变得精确：
     * **每个端点声明的权限点，都在「注解全集」里**（恒真）—— 那它就没意义了。
     * 真正有价值的判据是另一头：**这个点是否被某个角色的前缀清单覆盖**。
     * 见 {@link #端点的权限点必须可达()} 里的 `coveredBySomeRole`。
     */
    private static Set<String> declaredCodes() {
        Set<String> declared = new TreeSet<>();
        for (JavaMethod method : allEndpoints()) {
            if (method.isAnnotatedWith(RequiresPermission.class)) {
                java.util.Collections.addAll(
                        declared, method.getAnnotationOfType(RequiresPermission.class).value());
            }
        }
        return declared;
    }

    @Test
    @Tag("architecture")
    @DisplayName("⚠️ 豁免清单里每一条都真实存在（改名后不许静默失效）")
    void 豁免清单不过期() {
        Set<String> existing = new TreeSet<>(
                allEndpoints().stream().map(EndpointPermissionCoverageTest::describe).toList());

        List<String> stale = EXEMPT.keySet().stream().filter(name -> !existing.contains(name)).toList();

        assertThat(stale)
                .as("白名单里的端点已不存在 —— 它掩盖的那条真实端点可能正缺权限点")
                .isEmpty();
        assertThat(EXEMPT)
                .as("豁免条数必须恰好是这 17 条：新增例外要显式改这里（并写理由），评审才看得见")
                .hasSize(17);
    }

    @Test
    @Tag("architecture")
    @DisplayName("⚠️⚠️ `tenant:` 下凡宾语是「一个租户整体」的动作，必须是平台级")
    void 租户生命周期动作必须是平台级() {
        Set<String> tenantCodes = declaredCodes().stream()
                .filter(code -> code.startsWith("tenant:"))
                .collect(java.util.stream.Collectors.toCollection(TreeSet::new));

        // ⚠️ 先断言「扫到了东西」：过滤写错时 0 条，而「没有一条越权」对空集合**恒真**
        assertThat(tenantCodes)
                .as("一条 tenant: 编码都没扫到 —— 扫描写错了，这道守卫会静默变绿")
                .hasSizeGreaterThan(8);

        // ⚠️ 白名单纪律与 EXEMPT 相同：改名后白名单不得静默失效，
        //    否则它掩盖的那条真实权限点可能正越权。
        List<String> stale = TENANT_SELF_SCOPED.stream()
                .filter(code -> !tenantCodes.contains(code))
                .sorted()
                .toList();
        assertThat(stale)
                .as("白名单里的编码在端点注解里已不存在 —— 它掩盖的那条真实权限点可能正越权")
                .isEmpty();

        List<String> bad = tenantCodes.stream()
                .filter(code -> !TENANT_SELF_SCOPED.contains(code))
                .filter(code -> !IamPermissionCatalog.isPlatformScoped(code))
                .sorted()
                .toList();

        assertThat(bad)
                .as("⚠️ 这些 tenant 权限点的宾语是「一个租户整体」，却写成了租户级编码 ⇒ "
                        + "每个租户所有者都持有它们。修法：改名到 `tenant:platform:<动作>`"
                        + "（并配删除旧编码的迁移，注册是 upsert-only 不会自动清理）")
                .isEmpty();
    }

    @Test
    @Tag("architecture")
    @DisplayName("⚠️ 权限点命名符合「模块:资源:动作」约定（前缀必须是已注册模块）")
    void 权限点命名有模块前缀() {
        // 22 个注册了业务权限点的模块前缀（M00/M03 不在其中：它们不发业务权限点，
        // M03 的 iam:* 也在下表里 —— 见 M03 的 05-permission-matrix）
        Set<String> modulePrefixes = Set.of(
                "ai", "artifact", "audit", "billing", "ci", "database", "deployment", "iam",
                "log", "monitor", "notification", "organization", "plugin", "project",
                "report", "requirement", "resource", "server", "storage", "system",
                "task", "tenant", "testcase");

        List<String> bad = allEndpoints().stream()
                .filter(method -> method.isAnnotatedWith(RequiresPermission.class))
                .flatMap(method -> java.util.Arrays.stream(
                                method.getAnnotationOfType(RequiresPermission.class).value())
                        .map(point -> new String[] {describe(method), point}))
                .filter(pair -> !modulePrefixes.contains(pair[1].split(":")[0]))
                .map(pair -> pair[0] + " → " + pair[1])
                .distinct()
                .sorted()
                .toList();

        assertThat(bad)
                .as("权限点的前缀必须是已注册的模块 —— 写错前缀等于声明了一个**永远不生效**的权限点"
                        + "（拦截器按字符串匹配，没人持有它 → 连管理员也 403）")
                .isEmpty();
    }
}

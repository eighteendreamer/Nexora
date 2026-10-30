package com.nexora.iam;

import static org.assertj.core.api.Assertions.assertThat;

import com.nexora.AbstractIntegrationTest;
import com.nexora.iam.domain.model.Permission;
import com.nexora.iam.domain.model.PermissionCode;
import com.nexora.iam.domain.repository.PermissionRepository;
import com.nexora.iam.infrastructure.BuiltInRoleProvisioner;
import com.nexora.iam.infrastructure.IamPermissionCatalog;
import java.util.LinkedHashSet;
import java.util.List;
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
    @DisplayName("⚠️ 权限点描述里不得有 markdown 标记（前端是<纯文本>渲染，会显示成字面星号）")
    void 权限点描述不得含markdown标记() {
        // ⚠️ 这些描述由**后端下发**、前端**纯文本**渲染 ——
        //    前端那条 JSX 守卫（`frontend/src/jsx-text-hygiene.test.ts`）扫的是**前端源码**，
        //    **结构上扫不到这里**。本用例是它的后端对应物。
        //
        // 实测来源（2026-10-06 的全模块 E2E）：`/system/iam/roles/{id}` 页面上出现了字面的
        // `**不可逆**` 与 `**会中断服务**` —— 而当时**全部单测、Checkstyle 与前端守卫都是绿的**。
        // 危险程度另有**结构化通道**（`PermissionPoint.highRisk`），文案不需要用标记表达。
        List<String> offenders =
                IamPermissionCatalog.PERMISSION_POINTS.stream()
                        .filter(point -> point.description().contains("**")
                                || point.description().contains("`"))
                        .map(point -> point.code() + " = " + point.description())
                        .toList();

        assertThat(offenders)
                .as("这些描述会把标记原样显示给用户（星号/反引号）")
                .isEmpty();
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
    @DisplayName("⚠️ 普通成员对 resource 恰好只持有 resource:view（**不得给前缀**）")
    void 普通成员只持有资源的只读权限() {
        Set<String> registered = registeredCodes();
        IamPermissionCatalog.BuiltInRoleDefinition member =
                IamPermissionCatalog.BUILT_IN_ROLES.stream()
                        .filter(definition -> "TENANT_MEMBER".equals(definition.code()))
                        .findFirst()
                        .orElseThrow();

        Set<String> resourcePermissions =
                BuiltInRoleProvisioner.resolvePermissions(member, registered).stream()
                        .map(PermissionCode::value)
                        .filter(code -> code.startsWith("resource:"))
                        .collect(Collectors.toSet());

        // ⚠️⚠️ 这是 M11 里**后果最重的一处**（05-permission-matrix.md §6.1）：
        //    若这里写成 `"resource:"` **前缀**，普通成员会默认获得
        //    `resource:container:stop` / `remove` / `rebuild` / `clean` ——
        //    也就是「**能停 / 删生产容器 + 能清空镜像卷**」。
        //
        // ⚠️ 而它**不会报错**：菜单显示正常、接口正常返回 ——
        //    只是「谁都能停生产服务」。
        //
        // 判据：断言**集合相等**而不是 `contains` ——
        // 后者放得过「多了一个不该有的」（这正是要守的方向）。
        assertThat(resourcePermissions)
                .as("TENANT_MEMBER 对 resource 只能有 resource:view")
                .containsExactly("resource:view");
    }

    @Test
    @DisplayName("⚠️ 不存在 resource:container:terminal（终端复用 M10 的 server:terminal）")
    void 不存在重复的终端权限点() {
        // ⚠️ M11 的「打开终端」是**跳转到 M10 的终端页**，不是一个新能力 ——
        //    因此它需要的权限点是 M10 的 `server:terminal`。
        //    新造一个 `resource:container:terminal` 会让「打开同一个终端」有两个权限点，
        //    而用户配了一个、另一个没配时表现为「M10 的终端页能开、从容器页跳过去却是 403」，
        //    **且不报错**。
        //
        // ⚠️ 本模块的设计稿**真的多写了这一个**（05-permission-matrix.md §二 记录），
        //    因此这条守卫防的是「下一次又有人加回去」。
        assertThat(registeredCodes())
                .as("resource:container:terminal 不应存在")
                .noneMatch(code -> code.contains("terminal") && code.startsWith("resource:"));
    }

    @Test
    @DisplayName("⚠️ 普通成员对 storage 恰好只持有 storage:view（**不得给前缀**）")
    void 普通成员只持有存储的只读权限() {
        Set<String> registered = registeredCodes();
        IamPermissionCatalog.BuiltInRoleDefinition member =
                IamPermissionCatalog.BUILT_IN_ROLES.stream()
                        .filter(definition -> "TENANT_MEMBER".equals(definition.code()))
                        .findFirst()
                        .orElseThrow();

        Set<String> storagePermissions =
                BuiltInRoleProvisioner.resolvePermissions(member, registered).stream()
                        .map(PermissionCode::value)
                        .filter(code -> code.startsWith("storage:"))
                        .collect(Collectors.toSet());

        // ⚠️⚠️ 与上面 resource: 那一处同级（Nexora_Storage/05-permission-matrix.md §3.1）：
        //    若写成 `"storage:"` 前缀，普通成员会默认获得 `storage:delete`
        //    —— 「**新租户的普通成员默认能删文件**」，而它**不会报错**。
        assertThat(storagePermissions)
                .as("TENANT_MEMBER 对 storage 只能有 storage:view")
                .containsExactly("storage:view");
    }

    @Test
    @DisplayName("⚠️ 不存在 storage:bucket:* / storage:object:*（桶是平台配置，对象无需再分层）")
    void 不存在三段的存储权限点() {
        // ⚠️ Nexora_Storage/05-permission-matrix.md §一：
        //    桶是**平台配置**（租户无权操作），而「对象」是本模块唯一的资源。
        //    加一层 `object:` 只会让权限名变长（storage:object:view vs storage:view），
        //    而**没有任何判定需要区分** —— 那是死配置。
        assertThat(registeredCodes())
                .as("storage 权限点只能是 2 段")
                .noneMatch(code -> code.startsWith("storage:") && code.split(":").length > 2);
    }

    @Test
    @DisplayName("⚠️⚠️ 普通成员对 notification 恰好只持有 notification:preference（**不得给前缀**）")
    void 普通成员只持有通知偏好权限() {
        Set<String> registered = registeredCodes();
        IamPermissionCatalog.BuiltInRoleDefinition member =
                IamPermissionCatalog.BUILT_IN_ROLES.stream()
                        .filter(definition -> "TENANT_MEMBER".equals(definition.code()))
                        .findFirst()
                        .orElseThrow();

        Set<String> notificationPermissions =
                BuiltInRoleProvisioner.resolvePermissions(member, registered).stream()
                        .map(PermissionCode::value)
                        .filter(code -> code.startsWith("notification:"))
                        .collect(Collectors.toSet());

        // ⚠️⚠️ 比 M11 的 resource: 与 M19 的 storage: **更隐蔽**：
        //    若写成 `"notification:"` 前缀，普通成员会默认获得
        //    `notification:provider:manage`（**改投递目标**）——
        //    把 SMTP 指向攻击者的服务器，就能收到本平台发出的**所有邮件**，
        //    而**界面上看起来什么都没变**。
        //
        // 判据：断言**集合相等**而不是 `contains` —— 后者放得过「多了一个不该有的」。
        assertThat(notificationPermissions)
                .as("TENANT_MEMBER 对 notification 只能有 notification:preference")
                .containsExactly("notification:preference");
    }

    @Test
    @DisplayName("⚠️ 不存在四段的 notification:*（PermissionCode 最多三段）")
    void 不存在四段的通知权限点() {
        // ⚠️ Nexora_Notification/05-permission-matrix.md §一：
        //    `PermissionCode` 的正则**最多三段** —— 四段的
        //    `notification:provider:credential:manage` **注册不了**，
        //    而报错位置离原因很远（它会表现成「权限点没生效」）。
        //
        // ⚠️ 因此「凭据管理」不单独设权限点 —— 它并进 `notification:provider:manage`。
        assertThat(registeredCodes())
                .as("notification 权限点最多 3 段")
                .noneMatch(code -> code.startsWith("notification:") && code.split(":").length > 3);
    }

    @Test
    @DisplayName("⚠️ 用例 156：notification:* 的权限点<u>恰好</u>是那 5 个")
    void 通知权限点恰好五个() {
        // ⚠️ 「恰好」而不是「至少」：多一个就是**死配置**（注册了却没人用），
        //    而少一个会让某个端点变成「谁都调不到」—— 两者都不会报错。
        Set<String> notification =
                registeredCodes().stream()
                        .filter(code -> code.startsWith("notification:"))
                        .collect(Collectors.toSet());

        assertThat(notification)
                .containsExactlyInAnyOrder(
                        "notification:view",
                        "notification:send",
                        "notification:template:manage",
                        "notification:provider:manage",
                        "notification:preference");
    }

    @Test
    @DisplayName("⚠️⚠️ 用例 161：TENANT_MEMBER <u>不</u>持有 notification:view（与 M06–M19 惯例不同）")
    void 普通成员不持有通知只读权限() {
        // ⚠️⚠️ 本模块**刻意**与 M06–M19 不同：那里 `TENANT_MEMBER` 通常持有 `xxx:view`，
        //    而这里**不给** —— 05-permission-matrix §二 的理由是
        //    「模板 / 工作流 / Provider 清单是**租户级配置**，普通成员没有看它的业务场景，
        //      而多看一份配置就多一份泄露面（Provider 的 host / config 会暴露内网拓扑）」。
        //
        // ⚠️ 这条断言的作用是**防后人顺手补齐** ——
        //    加 `notification:view` 会让上面那条「恰好只有 preference」变红，
        //    但那条断言的措辞是「不能多给」，而本条把**为什么**写清楚了。
        Set<String> registered = registeredCodes();
        IamPermissionCatalog.BuiltInRoleDefinition member =
                IamPermissionCatalog.BUILT_IN_ROLES.stream()
                        .filter(definition -> "TENANT_MEMBER".equals(definition.code()))
                        .findFirst()
                        .orElseThrow();

        Set<String> memberPermissions =
                BuiltInRoleProvisioner.resolvePermissions(member, registered).stream()
                        .map(PermissionCode::value)
                        .collect(Collectors.toSet());

        assertThat(memberPermissions)
                .as("⚠️ 普通成员不该能读模板 / 工作流 / Provider 清单")
                .doesNotContain("notification:view");
    }

    @Test
    @DisplayName("⚠️ 普通成员对 log <u>恰好</u>只持有 log:view（**不得给前缀**）")
    void 普通成员只持有日志的只读权限() {
        Set<String> registered = registeredCodes();
        IamPermissionCatalog.BuiltInRoleDefinition member =
                IamPermissionCatalog.BUILT_IN_ROLES.stream()
                        .filter(definition -> "TENANT_MEMBER".equals(definition.code()))
                        .findFirst()
                        .orElseThrow();

        Set<String> logPermissions =
                BuiltInRoleProvisioner.resolvePermissions(member, registered).stream()
                        .map(PermissionCode::value)
                        .filter(code -> code.startsWith("log:"))
                        .collect(Collectors.toSet());

        // ⚠️⚠️ Nexora_Log/05-permission-matrix.md §2.2：
        //    若写成 `"log:"` **前缀**，普通成员会默认获得 `log:source:manage`
        //    （**让平台去目标机读任意合法路径** —— `/etc/shadow` 也算）
        //    与 `log:rule:manage`（**静默改掉日志告警行为**），而它**不会报错**。
        // 判据：断言**集合相等**而不是 `contains` —— 后者放得过「多了一个不该有的」。
        assertThat(logPermissions)
                .as("TENANT_MEMBER 对 log 只能有 log:view")
                .containsExactly("log:view");
    }

    @Test
    @DisplayName("⚠️ log:* 的权限点<u>恰好</u>是那 3 个")
    void 日志权限点恰好三个() {
        // ⚠️ 「恰好」而不是「至少」：多一个就是**死配置**（注册了却没人用），
        //    而少一个会让某个端点变成「谁都调不到」—— 两者都不会报错。
        Set<String> log =
                registeredCodes().stream()
                        .filter(code -> code.startsWith("log:"))
                        .collect(Collectors.toSet());

        assertThat(log)
                .containsExactlyInAnyOrder(
                        "log:view",
                        "log:source:manage",
                        "log:rule:manage");
    }

    @Test
    @DisplayName("⚠️ log 的高危点<u>恰好</u>是 source:manage 与 rule:manage 两个")
    void 日志高危点恰好两个() {
        // ⚠️ 高危标记漏了 → **高危不弹二次确认**；多标了 → 骚扰用户。
        //    两者都不会报错（Nexora_Log/05-permission-matrix.md §1.2 / §1.3 的判据）。
        Set<String> highRisk =
                IamPermissionCatalog.PERMISSION_POINTS.stream()
                        .filter(IamPermissionCatalog.PermissionPoint::highRisk)
                        .map(IamPermissionCatalog.PermissionPoint::code)
                        .filter(code -> code.startsWith("log:"))
                        .collect(Collectors.toSet());

        assertThat(highRisk)
                .containsExactlyInAnyOrder("log:source:manage", "log:rule:manage");
    }

    @Test
    @DisplayName("⚠️ 不存在四段的 log:*（PermissionCode 最多三段）")
    void 不存在四段的日志权限点() {
        // ⚠️ `PermissionCode` 的正则**最多三段** —— 四段的
        //    `log:source:cursor:manage` 之类**注册不了**，
        //    而报错位置离原因很远（它会表现成「权限点没生效」）。
        assertThat(registeredCodes())
                .as("log 权限点最多 3 段")
                .noneMatch(code -> code.startsWith("log:") && code.split(":").length > 3);
    }

    @Test
    @DisplayName("⚠️ monitor:* 的权限点<u>恰好</u>是那 4 个（M12 的 475）")
    void 监控权限点恰好四个() {
        // ⚠️ 与 log 同款判据：「恰好」而不是「至少」—— 多一个是**死配置**（注册了却没人用），
        //    少一个会让某类端点变成「谁都调不到」。两者都不会报错。
        // ⚠️⚠️ M12 的 05-permission-matrix.md §四 早就要这条守卫（09 用例 475），
        //    但它**从未落进代码** —— 当时抓到「`monitor:view` 被 `log:view` 顶替」的是
        //    集成测试 `MonitorApiIntegrationTest.普通成员可读`（403），守卫全绿。
        //    ⇒ 这条与下面的高危点断言就是把那个缺口补上。
        Set<String> monitor =
                registeredCodes().stream()
                        .filter(code -> code.startsWith("monitor:"))
                        .collect(Collectors.toSet());

        assertThat(monitor)
                .containsExactlyInAnyOrder(
                        "monitor:view",
                        "monitor:probe:manage",
                        "monitor:rule:manage",
                        "monitor:alert:handle");
    }

    @Test
    @DisplayName("⚠️ monitor 的高危点<u>恰好</u>是 probe:manage 与 rule:manage 两个（M12 的 476）")
    void 监控高危点恰好两个() {
        // ⚠️ 高危标记漏了 → **高危操作不弹二次确认**：
        //    `monitor:probe:manage` 会让平台**出站请求用户给的地址**（内网扫描面），
        //    `monitor:rule:manage` 会**静默改掉告警行为**；多标了 → 骚扰用户。
        //    两者都不会报错。
        // ⚠️ `monitor:alert:handle` **刻意不是**高危（确认/静默只影响这一条告警的展示，
        //    不改变采集与规则）—— 标成高危会让「确认告警」这个高频动作每次都要二次确认。
        Set<String> highRisk =
                IamPermissionCatalog.PERMISSION_POINTS.stream()
                        .filter(IamPermissionCatalog.PermissionPoint::highRisk)
                        .map(IamPermissionCatalog.PermissionPoint::code)
                        .filter(code -> code.startsWith("monitor:"))
                        .collect(Collectors.toSet());

        assertThat(highRisk)
                .containsExactlyInAnyOrder("monitor:probe:manage", "monitor:rule:manage");
    }

    @Test
    @DisplayName("⚠️ 不存在四段的 monitor:*（PermissionCode 最多三段 —— M12 的 472）")
    void 不存在四段的监控权限点() {
        // ⚠️ 与 log/notification/database 同款：`monitor:probe:cursor:manage` 之类的四段点
        //    **注册不了**（`PermissionCode` 的正则最多三段），而报错位置离原因很远
        //    （表现成「权限点没生效」）。
        assertThat(registeredCodes())
                .as("monitor 权限点最多 3 段")
                .noneMatch(code -> code.startsWith("monitor:") && code.split(":").length > 3);
    }

    @Test
    @DisplayName("⚠️ 不存在四段的 database:*（PermissionCode 最多三段 —— M17 的 1023）")
    void 不存在四段的数据库权限点() {
        // ⚠️ 与 log/notification 同款：`database:connection:credential:manage` 之类的四段点
        //    **注册不了**（03 的编码硬约束），报错位置离原因很远。
        assertThat(registeredCodes())
                .as("database 权限点最多 3 段")
                .noneMatch(code -> code.startsWith("database:") && code.split(":").length > 3);
    }

    @Test
    @DisplayName("⚠️ database:* 的权限点<u>恰好</u>是那 3 个（M17 的 1017）")
    void 数据库权限点恰好三个() {
        // ⚠️ M17 的 09 用例 1017 **早就写着落点是本类**，但一直没有对应方法 ——
        //    「文档说覆盖了」与「真的覆盖了」在测试结果上看起来一样（2026-10-30 补齐）。
        // ⚠️ 「恰好 3 个」而不是 4 个：`database:history:view` **刻意不存在**
        //    （Nexora_Database/05-permission-matrix.md §1.4：它是 connection:view 的影子，
        //    没有闭合意义）—— 多一个就是死配置，少一个会让某端点谁都调不到。
        Set<String> database =
                registeredCodes().stream()
                        .filter(code -> code.startsWith("database:"))
                        .collect(Collectors.toSet());

        assertThat(database)
                .containsExactlyInAnyOrder(
                        "database:connection:view",
                        "database:connection:manage",
                        "database:query:execute");
    }

    @Test
    @DisplayName("⚠️ database 的高危点<u>恰好</u>是 connection:manage 与 query:execute（M17 的 1018）")
    void 数据库高危点恰好两个() {
        // ⚠️ 两个理由缺一不可（Nexora_Database/05-permission-matrix.md §1.2 / §1.3）：
        //    ① `connection:manage` 决定**平台拿什么凭据连哪儿**；
        //    ② `query:execute` 能读该连接可达的**任意数据**（§15 直接命中）。
        //    ⚠️ 漏标高危 → 高危操作**不弹二次确认**；多标 → 骚扰用户。两者都不报错。
        Set<String> highRisk =
                IamPermissionCatalog.PERMISSION_POINTS.stream()
                        .filter(IamPermissionCatalog.PermissionPoint::highRisk)
                        .map(IamPermissionCatalog.PermissionPoint::code)
                        .filter(code -> code.startsWith("database:"))
                        .collect(Collectors.toSet());

        assertThat(highRisk)
                .containsExactlyInAnyOrder(
                        "database:connection:manage", "database:query:execute");
    }

    @Test
    @DisplayName("⚠️⚠️ 普通成员持有<u>恰好</u>那 16 个权限（全集守卫 —— 防「改清单时静默丢/换一行」）")
    void 普通成员持有恰好那16个权限() {
        IamPermissionCatalog.BuiltInRoleDefinition member = IamPermissionCatalog.BUILT_IN_ROLES.stream()
                .filter(definition -> "TENANT_MEMBER".equals(definition.code()))
                .findFirst()
                .orElseThrow();

        Set<String> held = BuiltInRoleProvisioner.resolvePermissions(member, registeredCodes()).stream()
                .map(PermissionCode::value)
                .collect(Collectors.toSet());

        // ⚠️⚠️ 为什么需要这条「全集」守卫（2026-10-13 新增）：
        //   逐前缀守卫（resource/storage/notification/log 各一条）只保护**自己那个前缀** ——
        //   而 2026-10-13 的真实事故是「**换行**」：M13 的 `b70931d` 改本清单时把
        //   `"monitor:view"` 顶替成了 `"log:view"`（注释还在、授予项没了）。
        //   丢的是 monitor —— 而 monitor 当时**没有自己的守卫** → 全部守卫全绿，
        //   一直没人发现；抓到它的是集成测试 `MonitorApiIntegrationTest.普通成员可读`（403）。
        //   （前车之鉴：M12 的 `1a7a194` 同样「按过期视图重构清单」，误删了
        //   `notification:preference`。）
        //
        // 断言**集合相等**：多一个（前缀放大）与少一个（静默丢行）都红。
        // ⚠️ 以后新模块给 TENANT_MEMBER 加权限时，这里的清单**也要同一提交里更新** ——
        //   这正是目的：让「改成员默认权限」成为刻意动作，而不是顺手一行。
        // ⚠️ 2026-10-13（M14 交付时）11 → **12**：新增 `ci:pipeline:view`（唯一新增项）。
        // ⚠️ 2026-10-17（M15 设计期注册时）12 → **13**：新增 `deployment:view`（唯一新增项）。
        // ⚠️ 2026-10-19（M16 注册时）13 → **14**：新增 `artifact:view`（唯一新增项）。
        // ⚠️ 2026-10-20（M18 注册时）14 → **15**：新增 `report:view`（唯一新增项）。
        // ⚠️ 2026-10-20（M21 注册时）15 → **16**：新增 `billing:view`（唯一新增项）。
        assertThat(held)
                .as("TENANT_MEMBER 的默认权限集恰好是这 16 个")
                .containsExactlyInAnyOrder(
                        "project:view",
                        "project:member:view",
                        "requirement:view",
                        "task:view",
                        "testcase:view",
                        "server:view",
                        "resource:view",
                        "storage:view",
                        "notification:preference",
                        "monitor:view",
                        "log:view",
                        "ci:pipeline:view",
                        "deployment:view",
                        "artifact:view",
                        "report:view",
                        "billing:view",
                        "ai:view",
                        "plugin:view");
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
            // M06 / M07 / M08 / M09 交付时按各自 05-permission-matrix.md §8.4 扩展：
            // ORG_* 一律不补 project: / requirement: / task: / testcase:
            // （UserRole.effectiveIn(tenantId, 0) 对 ORGANIZATION 作用域恒 false，
            // 补进去是无效授予）。
            // 不扩展断言的话，这条约束没有测试保护，只能靠文档 + 评审
            //
            // ⚠️ 2026-10-04（M11 交付时）补上了 **`server:`** ——
            //    M10 交付时**漏了这一项**：它的 `05-permission-matrix` §6.1 明确写了
            //    「`TENANT_MEMBER` 绝不能给 `server:` 前缀」，却**没有把 `server:`
            //    加进这条 `ORG_*` 的排除清单**。
            //    ⚠️ 这正是本测试存在的意义：**清单类断言必须逐个列全，
            //    而「漏列一个」与「通过」在测试结果上看起来一样**。
            assertThat(permissions)
                    .as("企业级角色 %s 不应持有系统管理权限", definition.code())
                    .noneMatch(code -> code.startsWith("system:")
                            || code.startsWith("project:")
                            || code.startsWith("requirement:")
                            || code.startsWith("task:")
                            || code.startsWith("testcase:")
                            || code.startsWith("server:")
                            || code.startsWith("resource:")
                            // ⚠️ 2026-10-09（M19 交付时）补上 **`storage:`** ——
                            //    M19 的 05-permission-matrix.md §3.2 明确写了
                            //    「企业级角色不碰存储」，此处必须同步。
                            //    又一次印证上面的注释：**漏列一个与通过看起来一样**。
                            || code.startsWith("storage:")
                            // ⚠️ 2026-10-09（M20 交付时）补上 **`notification:`** ——
                            //    M20 的 05-permission-matrix.md §三 明确写了
                            //    「通知是租户级能力，企业级角色一概不给」，此处必须同步。
                            //    ⚠️ 这已是**第三次**踩同一坑（M11 漏 server:、M19 漏 storage:）——
                            //    又一次印证上面的注释：**漏列一个与通过看起来一样**。
                            || code.startsWith("notification:")
                            // ⚠️ 2026-10-12（M13 交付时）补上 **`monitor:`** ——
                            //    ⚠️⚠️ M12 的 05-permission-matrix.md §四 **计划了**这条守卫
                            //    （「`ORG_*` 一条 monitor:* 都没有（清单要加 monitor:）」），
                            //    但**它从未落进代码**——本轮（M13）逐行核对才发现：
                            //    这是**第四次**踩同一坑，而且是**最隐蔽的一种**
                            //    （前三次是「计划了但漏列」，这次是「连计划都没执行」）。
                            || code.startsWith("monitor:")
                            // ⚠️ 2026-10-12（M13 交付时）补上 **`log:`** ——
                            //    M13 的 05-permission-matrix.md §四 第 3 条：
                            //    「企业级角色不持有系统管理权限」——日志是运维域能力，
                            //    企业级角色（HR/行政）一概不给。
                            || code.startsWith("log:")
                            // ⚠️ 2026-10-13（M17 交付时）补上 **`database:`** ——
                            //    M17 的 05-permission-matrix.md §2.2：
                            //    数据库是租户的运维资产，企业级角色一条都不给。
                            //    ⚠️ 这已是**第五次**（M11/M12/M19/M13 之后的同一坑）。
                            || code.startsWith("database:")
                            // ⚠️ 2026-10-13（M14 交付时）补上 **`ci:`** ——
                            //    M14 的 05-permission-matrix.md §2.2：
                            //    CI 是租户的工程资产，企业级角色（研发组织视角）一条都不给。
                            //    ⚠️ 这已是**第六次** —— 见 IamPermissionCatalog 里 M17 的同一行注释：
                            //    「每一次都以为上次是最后一次」。
                            || code.startsWith("ci:")
                            // ⚠️ 2026-10-17（M15 注册时）补上 **`deployment:`** ——
                            //    M15 的 05-permission-matrix.md §2.2：
                            //    部署是租户的运维能力（改生产），企业级角色（HR/行政）一条都不给。
                            //    ⚠️ 这已是**第七次**（M11/M12/M19/M13/M17/M14 之后的同一坑）。
                            || code.startsWith("deployment:")
                            // ⚠️ 2026-10-19（M16 注册时）补上 **`artifact:`** ——
                            //    M16 的 05-permission-matrix.md §2.3：
                            //    制品是租户的工程资产（研发视角），企业级角色（HR/行政）一条都不给。
                            //    ⚠️ 这已是**第八次**（M11/M12/M19/M13/M17/M14/M15 之后的同一坑）。
                            || code.startsWith("artifact:")
                            // ⚠️ 2026-10-20（M18 注册时）补上 **`report:`** ——
                            //    Nexora_Report/05-permission-matrix.md §二 第 4 处：
                            //    报表是数据消费域，企业级角色（HR/行政）一条都不给。
                            //    ⚠️ 这已是**第九次**（且是唯一「漏了不报错、也没有现象」的一处）。
                            || code.startsWith("report:")
                            // ⚠️ 2026-10-20（M21 注册时）补上 **`billing:`** ——
                            //    Nexora_Billing/05-permission-matrix.md §二 第 4 处：
                            //    计费是商业域，企业级角色（HR/行政）一条都不给。
                            //    ⚠️ 这已是**第十次**（唯一「漏了不报错、也没有现象」的一处）。
                            || code.startsWith("billing:")
                            // ⚠️ 2026-10-20（M22 注册时）补上 **`ai:`** ——
                            //    Nexora_AI/05-permission-matrix.md §二 第 4 处：
                            //    AI 是平台能力（数据外发 + 花钱），企业级角色（HR/行政）一条都不给。
                            //    ⚠️ 这已是**第十一次**（唯一「漏了不报错、也没有现象」的一处）。
                            || code.startsWith("ai:")
                            // ⚠️ 2026-10-20（M23 注册时）补上 **`plugin:`** ——
                            //    Nexora_Plugin/05-permission-matrix.md §二 第 4 处：
                            //    插件是平台治理域，企业级角色（HR/行政）一条都不给。
                            //    ⚠️ 这已是**第十二次**（唯一「漏了不报错、也没有现象」的一处）。
                            || code.startsWith("plugin:"));
        }
    }

    @Test
    @DisplayName("⚠️⚠️ 普通成员对 database 恰好 0 个（全平台第一例「全不给」——正向断言空集）")
    void 普通成员不持有任何数据库权限() {
        Set<String> registered = registeredCodes();
        IamPermissionCatalog.BuiltInRoleDefinition member = IamPermissionCatalog.BUILT_IN_ROLES.stream()
                .filter(definition -> "TENANT_MEMBER".equals(definition.code()))
                .findFirst()
                .orElseThrow();

        Set<String> databasePermissions =
                BuiltInRoleProvisioner.resolvePermissions(member, registered).stream()
                        .map(PermissionCode::value)
                        .filter(code -> code.startsWith("database:"))
                        .collect(Collectors.toSet());

        // ⚠️⚠️ 本模块是**全平台第一例「成员默认 0 权限」**（此前每个模块都至少给一个只读点——
        //    M06–M13 的惯例、M20 的「notification:view 刻意不给」是最近的先例）。
        //    论证（Nexora_Database/05-permission-matrix.md §2.1）：
        //    表数据 = **业务事实**（客户名单/订单/金额），是比日志正文更敏感的数据本体；
        //    给 `"database:"` 前缀会让成员默认获得 `query:execute`（**把库全量拖走**）——
        //    本项目权限放大后果最重的一处。
        //
        // ⚠️ 写法：**正向断言空集**（`isEmpty`）——不是「恰好若干」。
        //    「不加任何一条」本身**不会报错**：若没有这条守卫，将来某次清单编辑
        //    顺手加了 `database:view`（哪怕出于好意），全体测试依然全绿。
        assertThat(databasePermissions)
                .as("TENANT_MEMBER 对 database 必须恰好 0 个（第一例「全不给」）")
                .isEmpty();
    }

    @Test
    @DisplayName("⚠️ 普通成员对 ci <u>恰好</u>只持有 ci:pipeline:view（**不得给前缀**）")
    void 普通成员只持有CI的只读权限() {
        Set<String> registered = registeredCodes();
        IamPermissionCatalog.BuiltInRoleDefinition member = IamPermissionCatalog.BUILT_IN_ROLES.stream()
                .filter(definition -> "TENANT_MEMBER".equals(definition.code()))
                .findFirst()
                .orElseThrow();

        Set<String> ciPermissions =
                BuiltInRoleProvisioner.resolvePermissions(member, registered).stream()
                        .map(PermissionCode::value)
                        .filter(code -> code.startsWith("ci:"))
                        .collect(Collectors.toSet());

        // ⚠️⚠️ Nexora_CICD/05-permission-matrix.md §2.1：
        //    若写成 `"ci:"` **前缀**，普通成员会默认获得 `ci:run:trigger`
        //    （**对共享环境放行构建 / 部署** —— 而「写脚本的人」与「放行的人」
        //    在租户侧常常是两个角色）与 `ci:pipeline:manage`（**定义在目标机执行什么**），
        //    而它**不会报错**。
        // 判据：断言**集合相等**而不是 `contains` —— 后者放得过「多了一个不该有的」。
        assertThat(ciPermissions)
                .as("TENANT_MEMBER 对 ci 只能有 ci:pipeline:view")
                .containsExactly("ci:pipeline:view");
    }

    @Test
    @DisplayName("⚠️ ci:* 的权限点<u>恰好</u>是那 5 个 + 高危恰好 4 个（M14 的 1313/1314）")
    void CI权限点恰好五个且高危四个() {
        // ⚠️ 「恰好」而不是「至少」：多一个就是**死配置**（注册了却没人用），
        //    而少一个会让某个端点变成「谁都调不到」—— 两者都不会报错。
        Set<String> ci =
                registeredCodes().stream()
                        .filter(code -> code.startsWith("ci:"))
                        .collect(Collectors.toSet());

        assertThat(ci)
                .containsExactlyInAnyOrder(
                        "ci:pipeline:view",
                        "ci:repository:manage",
                        "ci:pipeline:manage",
                        "ci:run:trigger",
                        "ci:secret:manage");

        // ⚠️ 高危标记漏了 → **高危不弹二次确认**；多标了 → 骚扰用户。
        //    两者都不会报错（Nexora_CICD/05-permission-matrix.md §一 的判据：
        //    view 之外的四个全部高危 —— 写 YAML / 触发 / 管仓库 / 管秘密）。
        Set<String> highRisk =
                IamPermissionCatalog.PERMISSION_POINTS.stream()
                        .filter(IamPermissionCatalog.PermissionPoint::highRisk)
                        .map(IamPermissionCatalog.PermissionPoint::code)
                        .filter(code -> code.startsWith("ci:"))
                        .collect(Collectors.toSet());

        assertThat(highRisk)
                .containsExactlyInAnyOrder(
                        "ci:repository:manage",
                        "ci:pipeline:manage",
                        "ci:run:trigger",
                        "ci:secret:manage");
    }

    @Test
    @DisplayName("⚠️ 不存在四段的 ci:*（PermissionCode 最多三段 —— M14 的 ⑤③）")
    void 不存在四段的CI权限点() {
        // ⚠️ 与 log / notification / database 同款：`ci:secret:rotation:manage` 之类的四段点
        //    **注册不了**（`PermissionCode` 的编码硬约束），报错位置离原因很远
        //    （它会表现成「权限点没生效」）。
        assertThat(registeredCodes())
                .as("ci 权限点最多 3 段")
                .noneMatch(code -> code.startsWith("ci:") && code.split(":").length > 3);
    }

    // ── M15 Nexora_Deployment（第 7 次注册，2026-10-17）────────────────────

    @Test
    @DisplayName("⚠️ 普通成员对 deployment <u>恰好</u>只持有 deployment:view（**不得给前缀**）")
    void 普通成员只持有部署的只读权限() {
        Set<String> registered = registeredCodes();
        IamPermissionCatalog.BuiltInRoleDefinition member = IamPermissionCatalog.BUILT_IN_ROLES.stream()
                .filter(definition -> "TENANT_MEMBER".equals(definition.code()))
                .findFirst()
                .orElseThrow();

        Set<String> deploymentPermissions =
                BuiltInRoleProvisioner.resolvePermissions(member, registered).stream()
                        .map(PermissionCode::value)
                        .filter(code -> code.startsWith("deployment:"))
                        .collect(Collectors.toSet());

        // ⚠️⚠️ Nexora_Deployment/05-permission-matrix.md §2.1：
        //    若写成 `"deployment:"` **前缀**，普通成员会默认获得
        //    `deployment:config:manage`（**改部署脚本 = 在目标机执行任意命令**）、
        //    `deployment:release:create` / `:approve` / `:operate`（**发起 + 审批 + 执行**）——
        //    四眼与审批在权限层面**同时失效**，而且**不会报错**。
        // 判据：断言**集合相等**而不是 `contains` —— 后者放得过「多了一个不该有的」。
        assertThat(deploymentPermissions)
                .as("TENANT_MEMBER 对 deployment 只能有 deployment:view")
                .containsExactly("deployment:view");
    }

    @Test
    @DisplayName("⚠️ deployment:* 的权限点<u>恰好</u>是那 5 个 + 高危恰好 4 个")
    void 部署权限点恰好五个且高危四个() {
        Set<String> deployment =
                registeredCodes().stream()
                        .filter(code -> code.startsWith("deployment:"))
                        .collect(Collectors.toSet());

        assertThat(deployment)
                .containsExactlyInAnyOrder(
                        "deployment:view",
                        "deployment:config:manage",
                        "deployment:release:create",
                        "deployment:release:approve",
                        "deployment:release:operate");

        // ⚠️ 高危标记漏了 → **高危不弹二次确认**；多标了 → 骚扰用户。
        //    判据（05 §一）：view 之外的四个全部高危 —— 改配置 / 发起 / 审批 / 执行。
        Set<String> highRisk =
                IamPermissionCatalog.PERMISSION_POINTS.stream()
                        .filter(IamPermissionCatalog.PermissionPoint::highRisk)
                        .map(IamPermissionCatalog.PermissionPoint::code)
                        .filter(code -> code.startsWith("deployment:"))
                        .collect(Collectors.toSet());

        assertThat(highRisk)
                .containsExactlyInAnyOrder(
                        "deployment:config:manage",
                        "deployment:release:create",
                        "deployment:release:approve",
                        "deployment:release:operate");
    }

    @Test
    @DisplayName("⚠️ 不存在四段的 deployment:*（PermissionCode 最多三段）")
    void 不存在四段的部署权限点() {
        assertThat(registeredCodes())
                .as("deployment 权限点最多 3 段")
                .noneMatch(code -> code.startsWith("deployment:") && code.split(":").length > 3);
    }

    // ── M16 Nexora_Artifact（第 8 次注册，2026-10-19）────────────────────

    @Test
    @DisplayName("⚠️ 普通成员对 artifact <u>恰好</u>只持有 artifact:view（**不得给前缀**）")
    void 普通成员只持有制品的只读权限() {
        Set<String> registered = registeredCodes();
        IamPermissionCatalog.BuiltInRoleDefinition member = IamPermissionCatalog.BUILT_IN_ROLES.stream()
                .filter(definition -> "TENANT_MEMBER".equals(definition.code()))
                .findFirst()
                .orElseThrow();

        Set<String> artifactPermissions =
                BuiltInRoleProvisioner.resolvePermissions(member, registered).stream()
                        .map(PermissionCode::value)
                        .filter(code -> code.startsWith("artifact:"))
                        .collect(Collectors.toSet());

        // ⚠️⚠️ Nexora_Artifact/05-permission-matrix.md §2.1：
        //    若写成 `"artifact:"` **前缀**，普通成员会默认获得
        //    `artifact:manage`（登记 = 让别人下载到「不是我们构建的东西」）、
        //    `artifact:download`（外带字节）、`artifact:purge`（**批量删历史，不可逆**）。
        // 判据：断言**集合相等**而不是 `contains` —— 后者放得过「多了一个不该有的」。
        assertThat(artifactPermissions)
                .as("TENANT_MEMBER 对 artifact 只能有 artifact:view")
                .containsExactly("artifact:view");
    }

    @Test
    @DisplayName("⚠️ artifact:* 的权限点<u>恰好</u>是那 4 个 + 高危恰好 3 个")
    void 制品权限点恰好四个且高危三个() {
        Set<String> artifact =
                registeredCodes().stream()
                        .filter(code -> code.startsWith("artifact:"))
                        .collect(Collectors.toSet());

        assertThat(artifact)
                .containsExactlyInAnyOrder(
                        "artifact:view",
                        "artifact:manage",
                        "artifact:download",
                        "artifact:purge");

        // ⚠️ 高危标记漏了 → **高危不弹二次确认**；多标了 → 骚扰用户。
        //    判据（05 §一）：view 之外的三个全部高危。
        Set<String> highRisk =
                IamPermissionCatalog.PERMISSION_POINTS.stream()
                        .filter(IamPermissionCatalog.PermissionPoint::highRisk)
                        .map(IamPermissionCatalog.PermissionPoint::code)
                        .filter(code -> code.startsWith("artifact:"))
                        .collect(Collectors.toSet());

        assertThat(highRisk)
                .containsExactlyInAnyOrder(
                        "artifact:manage", "artifact:download", "artifact:purge");
    }

    @Test
    @DisplayName("⚠️ 不存在四段的 artifact:*（PermissionCode 最多三段）")
    void 不存在四段的制品权限点() {
        assertThat(registeredCodes())
                .as("artifact 权限点最多 3 段")
                .noneMatch(code -> code.startsWith("artifact:") && code.split(":").length > 3);
    }
}

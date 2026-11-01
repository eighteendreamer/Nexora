package com.nexora.iam.infrastructure;

import com.nexora.iam.domain.model.RoleScope;
import java.util.List;
import java.util.stream.Stream;

/**
 * IAM 权限点与内置角色目录。
 *
 * <p>对应 {@code 05-permission-matrix.md} §2、§3.2、§4。
 *
 * <p><strong>为什么权限点是代码常量而不是数据库配置</strong>：权限点由各业务模块
 * 声明、随发布更新（{@code 01-module-design.md} §3.3）。若让租户在库里自定义，
 * 会出现「同码不同义」——同一个 {@code project:create} 在不同租户下含义不同，
 * 审计与排障将无法对齐。因此这里是唯一可信来源，启动时幂等同步进
 * {@code iam_permission} 表供角色配置界面选择。
 *
 * <p>其它模块的权限点（{@code tenant:*} / {@code organization:*} 等）不在此列，
 * 由启动初始化器扫描 {@code @RequiresPermission} 注解自动收集。
 */
public final class IamPermissionCatalog {

    /**
     * 权限点定义。
     *
     * @param code        权限编码
     * @param description 说明
     * @param highRisk    是否高危（授予与使用均需二次确认）
     */
    public record PermissionPoint(String code, String description, boolean highRisk) {
    }

    /**
     * 内置角色定义。
     *
     * @param code               角色编码
     * @param name               角色名称
     * @param scope              作用域
     * @param description        描述
     * @param iamPermissions     默认获得的 {@code iam:*} 权限点
     * @param crossModulePrefixes 默认获得的跨模块权限点匹配串。按 {@code code.startsWith(entry)}
     *                            匹配，因此既可以写前缀（{@code tenant:} 表示该模块全部权限点），
     *                            也可以写完整编码（{@code system:menu:view} 表示只给这一个）
     */
    public record BuiltInRoleDefinition(
            String code,
            String name,
            RoleScope scope,
            String description,
            List<String> iamPermissions,
            List<String> crossModulePrefixes) {
    }

    /**
     * 权限编码里「平台级」的那一段。
     *
     * <p>命名契约是 {@code 模块:platform:动作}（{@code audit:platform:view} 起，
     * {@code iam:platform:manage} / {@code tenant:platform:manage} /
     * {@code ai:platform:manage} 沿用）—— 因此判据是「<b>第二段</b>等于 {@code platform}」，
     * 而不是「编码里含 platform」。
     */
    private static final String PLATFORM_SEGMENT = "platform";

    /**
     * 该权限点是否平台级（只有平台运营方该持有）。
     *
     * <h2>⚠️ 为什么这是一个共享方法而不是各处的私有判断</h2>
     * <p>「哪些点算平台级」在两处要用：① {@link BuiltInRoleProvisioner#resolvePermissions}
     * 拒绝把平台级点通过<b>前缀放大</b>发给租户角色；②
     * {@code TenantRolePlatformScopeTest} 断言租户角色一个都没有。
     * 若两边各写一份匹配规则，守卫就变成了「用错逻辑的测试」—— 给出虚假的安心
     * （与 {@code resolvePermissions} 公开为 {@code static} 的理由完全相同）。
     *
     * <h2>⚠️ 为什么判「第二段」而不是 {@code contains(":platform:")}</h2>
     * <p>后者会连 {@code foo:bar:platform:baz} 一起算进来；而命名契约里
     * {@code platform} 恰好是<b>第二段</b>。多段编码（{@code database:connection:manage}）
     * 的第二段是 {@code connection}，不该被算成平台级。
     *
     * @param code 权限编码
     * @return 平台级返回 {@code true}
     */
    public static boolean isPlatformScoped(String code) {
        if (code == null) {
            return false;
        }
        String[] segments = code.split(":");
        return segments.length >= 3 && PLATFORM_SEGMENT.equals(segments[1]);
    }

    /** 本模块的权限点（{@code 05-permission-matrix.md} §2）。 */
    public static final List<PermissionPoint> PERMISSION_POINTS =
            List.of(
                    new PermissionPoint("iam:user:view", "查看用户列表与详情", false),
                    new PermissionPoint("iam:user:manage", "创建 / 修改 / 禁用 / 启用 / 解锁用户", false),
                    new PermissionPoint("iam:user:reset-password", "重置他人密码", true),
                    new PermissionPoint("iam:role:view", "查看角色、权限点与菜单", false),
                    new PermissionPoint(
                            "iam:role:manage",
                            "创建 / 修改 / 删除角色，配置权限点与菜单，变更角色继承",
                            true),
                    new PermissionPoint("iam:role:assign", "为用户授予 / 撤销角色（含数据范围）", true),
                    // 平台级权限点（docs/OPEN-DECISIONS.md O-21 方案 A）：
                    // 「在指定租户内建账号」。它是平台运营方打通「租户开通 → 可被使用」
                    // 这条链路的唯一入口，属跨租户高危操作。
                    //
                    // 为什么必须是独立的权限点而不是复用 iam:user:manage：后者是
                    // **租户内**的账号管理能力，租户所有者天然持有；若复用，任何一个
                    // 租户所有者都会因此获得「在别的租户建账号」的能力（提权）。
                    // 这里只有 PLATFORM_ADMIN 持有（它按 iam: 前缀拿到全部 iam:*）。
                    //
                    // 命名沿用 M05 的 audit:platform:view（模块:platform:动作）。
                    // 之所以不是 iam:platform:user:manage：权限点编码受控为最多三段
                    // （PermissionCode 的正则与 core.iam_permission 的
                    // ck_iam_permission_code_format 一致），四段无法注册。
                    new PermissionPoint(
                            "iam:platform:manage",
                            "平台级：在指定租户内创建账号（跨租户高危操作）",
                            true),
                    // ── M01 Nexora_Tenant：**跨租户**的租户管理 ──────────────
                    //
                    // ⚠️⚠️ 为什么必须有这一条（2026-10-23 回归修复）：
                    //   M01 的 `TenantScopeGuard` 要判「当前会话是不是平台级」。
                    //   原先只认「会话租户 = 0」，但会话里**只存了租户、没存角色**
                    //   （`TenantSession` 只写 `nexora.iam.tenantId`）——
                    //   于是「持有 PLATFORM_ADMIN 且归属非 0 租户」的会话被误判为租户级，
                    //   平台管理员读不到自己租户的详情（`TenantApiIntegrationTest` 报 404）。
                    //
                    //   判据改为「会话租户 = 0 **或** 持有本权限点」。
                    //   ⚠️ 与 `iam:platform:manage` 同款：**只有 PLATFORM_ADMIN 持有**
                    //   （它按 `tenant:` 前缀拿到全部 tenant:*），
                    //   而租户所有者不会拿到 —— 否则等于把跨租户能力发给了每个租户。
                    new PermissionPoint(
                            "tenant:platform:manage",
                            "平台级：跨租户管理租户（读/改/启停/归档任意租户）",
                            true),

                    // ── M11 Nexora_Resource（资源发现）─────────────────────
                    //
                    // ⚠️⚠️ 为什么**必须**在这里列一遍（而不是靠自动扫描）：
                    //   `IamBootstrapInitializer.registerPermissionPoints()` 会**扫描
                    //   各模块的 `@RequiresPermission`** 并自动注册 —— 但它给的是
                    //   `highRisk = false` 与「由 resource 模块声明」的占位描述。
                    //   而 `high_risk` 是**库层的一列**且会出现在权限管理页上 ——
                    //   因此「哪些操作是高危」只有在这里声明才准。
                    //
                    // ⚠️ 已知的平台级缺口：M06–M10 的高危权限点**都没有在这里声明**，
                    //   因此它们在库里的 `high_risk` 恒为 `false`。**本模块不复制这个缺口。**
                    // ⚠️ 文案里**不得出现 markdown 标记**（`**加粗**` 之类）：
                    //   这些描述会**原样下发到前端**并作为纯文本渲染，
                    //   用户看到的是「删除容器（**不可逆**）」——带星号。
                    //   ⚠️ 前端有一条守卫扫 JSX 文本，但它**扫不到这里**（这是后端字符串）。
                    //   危险程度另有**结构化通道**：`PermissionPoint.highRisk`。
                    new PermissionPoint("resource:view", "查看资源清单与详情", false),
                    new PermissionPoint("resource:discover", "触发一次资源发现", false),
                    new PermissionPoint("resource:link", "确认 / 取消「应用 → 项目」的关联", false),
                    new PermissionPoint("resource:container:start", "启动容器", false),
                    new PermissionPoint("resource:container:stop", "停止容器（会中断服务）", true),
                    new PermissionPoint("resource:container:restart", "重启容器（会中断服务）", true),
                    new PermissionPoint("resource:container:remove", "删除容器（不可逆）", true),
                    new PermissionPoint("resource:container:rebuild", "重建容器（销毁并新建）", true),
                    new PermissionPoint("resource:container:logs", "查看容器日志", false),
                    new PermissionPoint("resource:container:inspect", "查看容器详情（含环境变量）", false),
                    new PermissionPoint("resource:clean", "清理未使用的镜像 / 容器 / 网络（不可逆）", true),
                    // ── M19 Nexora_Storage（对象存储）─────────────────────
                    //
                    // ⚠️ 只有 2 段（`storage:<动作>`）—— 见 Nexora_Storage/05-permission-matrix.md §一：
                    //   桶是平台配置（租户无权操作），而「对象」是本模块唯一的资源，
                    //   再加一层 `object:` 不会让任何判定更准确。
                    // ⚠️ 与 M11 同一坑：这里列一遍是为了让 `high_risk` 准确 ——
                    //   自动扫描只会给 false 与占位描述。
                    new PermissionPoint("storage:view", "查看对象清单与详情", false),
                    new PermissionPoint("storage:upload", "预分配 / 上传 / 核实对象", false),
                    new PermissionPoint("storage:download", "签发对象下载地址", false),
                    new PermissionPoint("storage:delete", "删除对象（不可逆）", true),
                    // M20 Nexora_Notification 交付时新增（Nexora_Notification/05-permission-matrix.md §三）：
                    // ⚠️ 与 M11/M19 同一坑：这里列一遍是为了让 `high_risk` 准确 ——
                    //   自动扫描只会给 false 与占位描述。
                    // ⚠️ **只有 notification:provider:manage 是 highRisk** ——
                    //   改 Provider 等于**改投递目标**（把 SMTP 指向攻击者的服务器，
                    //   就能收到本平台发出的所有邮件）。
                    new PermissionPoint("notification:view", "查看模板 / 工作流 / Provider 清单", false),
                    new PermissionPoint("notification:send", "手动发一条通知（运维/调试）", false),
                    new PermissionPoint("notification:template:manage", "模板与工作流的增删改", false),
                    new PermissionPoint("notification:provider:manage", "配置投递 Provider（等于改投递目标）", true),
                    new PermissionPoint("notification:preference", "修改自己的通知偏好", false),
                    // ── M12 Nexora_Monitor（监控）─────────────────────────
                    //
                    // ⚠️ 与 M11/M19/M20 同一坑：这里列一遍是为了让 `high_risk` 准确 ——
                    //   自动扫描只会给 false 与占位描述。
                    // ⚠️ **两个 highRisk**：
                    //   ① `monitor:probe:manage` —— 它让平台**出站请求用户给的地址**
                    //      （SSRF 面：`OutboundAddressPolicy` 拦的是**地址**，
                    //       而「谁能发起出站请求」本身也要收紧；且探测是对目标的一次访问，
                    //       可能被目标方视为扫描）；
                    //   ② `monitor:rule:manage` —— 改一条规则会**静默改变告警行为**，
                    //      「以为它在盯着」而实际没有，是**最坏的一类错误**。
                    // ⚠️ `monitor:alert:handle` **不是** highRisk，但它**要做成权限点**
                    //    （不是固有能力）—— 见 Nexora_Monitor/05-permission-matrix.md §1.4。
                    new PermissionPoint("monitor:view", "查看总览 / 指标 / 探测项 / 告警 / 规则", false),
                    new PermissionPoint(
                            "monitor:probe:manage", "探测项的增改 + 立即探测一次（会让平台出站请求）", true),
                    new PermissionPoint("monitor:rule:manage", "告警规则的增改（会静默改变告警行为）", true),
                    new PermissionPoint("monitor:alert:handle", "确认 / 静默告警", false),
                    // ── M13 Nexora_Log（日志）─────────────────────────────
                    //
                    // ⚠️ 与 M11/M12/M19/M20 同一坑：这里列一遍是为了让 `high_risk` 准确 ——
                    //   自动扫描只会给 false 与占位描述。
                    // ⚠️ **两个 highRisk**（Nexora_Log/05-permission-matrix.md §1.2 / §1.3）：
                    //   ① `log:source:manage` —— 它决定**平台去目标机读什么**：
                    //      新的读取面（`/etc/shadow` 也是「合法路径」——路径白名单管形状，
                    //      不管「这个文件该不该被读」）；
                    //   ② `log:rule:manage` —— 改日志告警规则会**静默改变告警行为**
                    //      （与 M12 的 monitor:rule:manage 同一判据）。
                    // ⚠️ 与 monitor: **刻意分成两个域**：「谁能看指标」与「谁能看日志正文」
                    //   是两个能力 —— 日志正文的敏感面更大（可能含业务数据），
                    //   租户可能只想给其一（Nexora_Log/05-permission-matrix.md §3.1）。
                    new PermissionPoint("log:view", "查看日志（检索）与源 / 规则列表", false),
                    new PermissionPoint(
                            "log:source:manage", "日志源的增改 + 立即采集（决定平台去目标机读什么）", true),
                    new PermissionPoint("log:rule:manage", "日志规则的增改（会静默改变告警行为）", true),
                    // ── M17 Nexora_Database（数据库连接与只读查询）─────────────────
                    //
                    // ⚠️ 与 monitor:/log: **刻意不同**：多一张「执行」牌 ——
                    //   看连接（view）≠ 配连接（manage）≠ **对目标库执行只读查询**（execute）。
                    // ⚠️ 两个 highRisk（Nexora_Database/05-permission-matrix.md §1.2/§1.3）：
                    //   ① `database:connection:manage` —— 决定**平台拿什么凭据连哪儿**
                    //      （新出站面 + 凭据的托管者）；
                    //   ② `database:query:execute` —— §15 直接命中：能读该连接可达的**任意数据**
                    //      （表数据=业务事实，本平台敏感度最高的只读能力）。
                    // ⚠️ 与 monitor:/log: 不重叠：看指标 ≠ 看日志正文 ≠ **读数据本体**。
                    new PermissionPoint(
                            "database:connection:view", "查看数据库连接、结构（Schema）与查询历史", false),
                    new PermissionPoint(
                            "database:connection:manage",
                            "数据库连接与凭据的增改删（决定平台拿什么凭据连哪儿）",
                            true),
                    new PermissionPoint(
                            "database:query:execute", "对目标库执行只读查询（能读该连接可达的任意数据）", true),
                    // ── M14 Nexora_CICD（CI/CD）─────────────────────────────
                    //
                    // ⚠️ 与 M11/M12/M13/M17 同一坑：这里列一遍是为了让 `high_risk` 准确 ——
                    //   自动扫描只会给 false 与占位描述。
                    // ⚠️ **四个 highRisk**（Nexora_CICD/05-permission-matrix.md §一）：
                    //   ① `ci:pipeline:manage` —— 它定义**在目标机执行的脚本全文**
                    //      （与「SSH 命令」同一族危险面，§15；本模块最重的配置权限）；
                    //   ② `ci:run:trigger` —— 触发 = **放出去**（对共享环境的构建 / 部署动作），
                    //      且取消 / 重试也在本点（重试 = 重放一次执行）；
                    //   ③ `ci:repository:manage` —— 管「连哪个外部 Git + webhook token」
                    //      （轮换 = 旧 token 立即失效）；
                    //   ④ `ci:secret:manage` —— 秘密是给脚本的凭据（§57）。
                    // ⚠️ `ci:pipeline:view` **不是**高危：读（含已脱敏日志）不改变世界 ——
                    //   但日志可能含业务输出，成员默认面的论证见 05 §2.1（给只读）。
                    // ⚠️ 与 monitor: / log: / database: **不重叠**：CI 是**研发过程数据**
                    //   （构建状态与输出），不是指标、不是日志正文、不是数据本体。
                    new PermissionPoint(
                            "ci:pipeline:view",
                            "查看仓库 / 流水线 / 运行 / 日志（已脱敏）/ 变量与秘密的键名",
                            false),
                    new PermissionPoint(
                            "ci:repository:manage", "仓库的增改删 + webhook token 轮换（决定连哪个外部 Git）", true),
                    new PermissionPoint(
                            "ci:pipeline:manage", "流水线的增改删（写 YAML = 定义在目标机执行什么）", true),
                    new PermissionPoint("ci:run:trigger", "手动触发 / 取消 / 重试一次运行", true),
                    new PermissionPoint("ci:secret:manage", "变量与秘密的写入（秘密是给脚本的凭据）", true),
                    // ── M15 Nexora_Deployment（**第 7 次**注册，2026-10-17）─────────────
                    // ⚠️ 5 个点 / 4 个高危。论证见
                    //   `Nexora_Deployment/05-permission-matrix.md` §一。
                    new PermissionPoint(
                            "deployment:view",
                            "查看环境 / 部署目标 / 发布单 / 部署历史（含命令原文与输出）",
                            false),
                    new PermissionPoint(
                            "deployment:config:manage",
                            "环境与部署目标的增改删（改环境 = 改审批策略；改目标 = 改在目标机跑什么命令）",
                            true),
                    new PermissionPoint(
                            "deployment:release:create", "发起发布 / 发起回滚（回滚也是一次新发布）", true),
                    new PermissionPoint(
                            "deployment:release:approve", "审批 / 拒绝发布（受保护环境必需，且不能自批）", true),
                    new PermissionPoint(
                            "deployment:release:operate", "开始执行 / 取消发布（取消只在执行前）", true),
                    // ── M16 Nexora_Artifact（**第 8 次**注册，2026-10-19）─────────────
                    // ⚠️ 4 个点 / 3 个高危。论证见
                    //   `Nexora_Artifact/05-permission-matrix.md` §一。
                    new PermissionPoint(
                            "artifact:view",
                            "查看制品仓库 / 制品元数据 / 校验和 / 限额",
                            false),
                    new PermissionPoint(
                            "artifact:manage",
                            "建改仓库、登记与删除制品（登记 = 让别人下载到「不是我们构建的东西」）",
                            true),
                    new PermissionPoint(
                            "artifact:download", "签发制品下载跳转（外带字节，与「看清单」是两个危险面）", true),
                    new PermissionPoint(
                            "artifact:purge", "批量清理过期制品（不可逆 —— 字节真的没了）", true),
                    // ── M18 Nexora_Report（**第 9 次**注册，2026-10-20）─────────────────
                    // ⚠️ 4 个点 / 3 个高危。论证见 Nexora_Report/05-permission-matrix.md §一。
                    // ⚠️ run 与 view 分开：能看 SQL 正文 ≠ 能把数据搬出来（合规场景要「能审不能取」）。
                    // ⚠️ export 与 run 分开：run 的结果留在页面里，export 的结果是一个**文件**。
                    new PermissionPoint(
                            "report:view", "查看数据集（含 SQL 正文）/ 图表 / 看板定义与限额", false),
                    new PermissionPoint(
                            "report:manage",
                            "建改删数据集、图表、看板（改 SQL = 改取什么数；改图表 = 改口径）",
                            true),
                    new PermissionPoint(
                            "report:run", "执行取数（渲染 / 校验）—— 把库里的数据搬出来", true),
                    new PermissionPoint("report:export", "导出 CSV（数据外带，可转发）", true),
                    // ── M21 Nexora_Billing（**第 10 次**注册，2026-10-20）─────────────────
                    // ⚠️ 4 个点 / 3 个高危。论证见 Nexora_Billing/05-permission-matrix.md §一。
                    // ⚠️⚠️ invoice 与 payment **必须分开**（岗位分离）：合并 = 同一个人可以
                    //   「开一张 1 块钱的账单，然后自己确认已付」—— 四眼原则在这一层直接失效。
                    new PermissionPoint(
                            "billing:view", "查看商品 / 套餐 / 订阅 / 账单 / 支付 / 用量 / 优惠券", false),
                    new PermissionPoint(
                            "billing:manage",
                            "建改商品与套餐、建订阅、改订、取消（改套餐 = 改卖什么价）",
                            true),
                    new PermissionPoint(
                            "billing:invoice", "出账 / 开单 / 作废账单 / 用券（动钱的第一步）", true),
                    new PermissionPoint(
                            "billing:payment",
                            "确认支付 / 发起退款（⚠️ MANUAL 渠道的确认 = 纯声明「钱已到账」）",
                            true),
                    // ── M22 Nexora_AI（**第 11 次**注册，2026-10-20）────────────────────
                    // ⚠️ 4 个点 / 3 个高危。论证见 Nexora_AI/05-permission-matrix.md §一。
                    // ⚠️⚠️ invoke 与 sql:execute **必须分开**（岗位分离）：合并 = 同一个人可以
                    //   「让 AI 生成一条 select * from 员工表，然后自己点执行」——
                    //   只读白名单挡得住写操作，挡不住 PII 被读出来。
                    new PermissionPoint(
                            "ai:view", "查看模型配置 / 分析历史 / SQL 提案 / 调用记录 / 用量", false),
                    // ⚠️⚠️ 2026-10-31（O-58）：本点原名 `ai:manage`，改名并**只给平台管理员**。
                    //   实测事故：租户 1 的 TENANT_OWNER 调 POST /ai/providers → **201**，
                    //   真的写进平台级表（tenant_id = 0）。根因是 TENANT_COMMON_CROSS 里
                    //   加了 `"ai:"` 前缀，它同时吞掉了 manage / invoke / sql:execute。
                    //   `base_url` 决定**数据发给谁** —— 改它 = 把**全部租户**的数据
                    //   持续导到另一个地址，且调用记录里看不出来（只存 provider_code）。
                    //   ⇒ 「建改 provider」不是租户对自己数据的动作，是平台运营方的动作。
                    //   守卫：`TenantRolePlatformScopeTest`（租户角色 ∩ `ai:platform:*` = ∅）。
                    new PermissionPoint(
                            "ai:platform:manage",
                            "建改平台级模型配置（含密钥）—— 仅平台管理员；"
                                    + "改 baseUrl = 把全部租户的数据导到另一个地址",
                            true),
                    new PermissionPoint(
                            "ai:invoke", "发起 AI 调用（分析 / 生成 SQL / 起草报表）—— 数据外发 + 按次花钱",
                            true),
                    new PermissionPoint(
                            "ai:sql:execute", "执行 AI 生成的 SQL（真的读库，可能拉出敏感数据）", true),
                    // ── M23 Nexora_Plugin_API（**第 12 次**注册，2026-10-20）────────────────
                    // ⚠️ 2 个点 / 1 个高危。论证见 Nexora_Plugin/05-permission-matrix.md §一。
                    // ⚠️ 只 2 个点：v1 的「启用」不影响运行时（01 D2308），
                    //   拆 validate/enable 出来只是让权限表变长而没有对应的危险面差异。
                    //    ⚠️ 将来做运行时装载时，必须把「启用」拆成独立高危点（05 §1.1）。
                    new PermissionPoint(
                            "plugin:view", "查看扩展点目录 / 插件登记 / 校验结果", false),
                    new PermissionPoint(
                            "plugin:manage",
                            "登记/改/校验/启停/删除插件（⚠️ 登记 = 声明平台有一个能力来自这个实现）",
                            true));

    private static final List<String> ALL_IAM =
            PERMISSION_POINTS.stream().map(PermissionPoint::code).toList();

    /**
     * 租户级角色共有的跨模块授权。
     *
     * <p>抽出来是为了让「共有什么」只有一处定义：OWNER 与 ADMIN 的差异只有
     * {@code audit:log:export}（数据外带能力）。若把共有部分各写一遍，
     * 下次调整共有项时极易只改一处——那正是 AGENTS.md 禁止的「同一规则两套实现」。
     *
     * <p>{@code audit:log:view} 给租户是刻意的：租户需要自查「谁改了我的配置」
     * 「谁停用了这个账号」。不给的话租户只能找平台方，而双方看到的是同一份数据，
     * 徒增沟通成本（{@code Nexora_Audit/05-permission-matrix.md} §3.1）。
     */
    private static final List<String> TENANT_COMMON_CROSS =
            List.of("tenant:", "organization:", "system:config:", "system:dictionary:",
                    "system:custom-field:", "system:menu:view", "audit:log:view",
                    // M06 Nexora_Project 交付时新增（05-permission-matrix.md §8.2）：
                    // 不加这一项，TENANT_OWNER / TENANT_ADMIN 进不去项目页且**不报错**（菜单不显示、接口 403）
                    "project:",
                    // M07 Nexora_Requirement 交付时新增（Nexora_Requirement/05-permission-matrix.md §8.2）：
                    // 同一坑，漏掉的后果同样是静默的
                    "requirement:",
                    // M08 Nexora_Task 交付时新增（Nexora_Task/05-permission-matrix.md §4.1）：
                    // TENANT_OWNER / TENANT_ADMIN 共用本清单，故追加一次即两者都生效。
                    // 不加这一项，租户所有者/管理员进不去任务页、所有写接口恒为 403 且**不报错**
                    "task:",
                    // M09 Nexora_TestCase 交付时新增（Nexora_TestCase/01-module-design.md §12.1）：
                    // 同一坑。⚠️ 这一处**不会被守卫测试发现**——
                    // 漏掉它只表现为「租户所有者/管理员进不去测试用例页」，且无从排查（O-13 的形态）
                    "testcase:",
                    // M10 Nexora_Server 交付时新增（Nexora_Server/05-permission-matrix.md §八）：
                    // 同一坑，同样的静默失败。⚠️ 服务器是**运维域**，
                    // 与研发域的 project:/requirement:/task:/testcase: 并列而不重叠。
                    "server:",
                    // M11 Nexora_Resource 交付时新增（Nexora_Resource/05-permission-matrix.md §6）：
                    // 同一坑。⚠️ 资源是**运维域**，与研发域并列而不重叠。
                    "resource:",
                    // M19 Nexora_Storage 交付时新增（Nexora_Storage/05-permission-matrix.md §四 第 2 处）：
                    // ⚠️⚠️ 这一处是**最容易漏、且漏了没有任何守卫测试盯着**的一处 ——
                    //    漏掉只表现为「租户所有者/管理员进不去存储页、所有接口 403」，
                    //    且**无从排查**（M09 交付时的注释逐字记录过同一现象）。
                    "storage:",
                    // M20 Nexora_Notification 交付时新增：
                    // ⚠️ 与上面 storage: 同一坑 —— 这一处漏掉**不报错**，
                    //   只表现为「租户所有者/管理员进不去通知管理页、所有管理接口 403」。
                    "notification:",
                    // M12 Nexora_Monitor 交付时新增（Nexora_Monitor/05-permission-matrix.md §2.1）：
                    // ⚠️ 与 storage:/notification: 同一坑 —— 漏掉这一处**不报错**，
                    //   只表现为「租户所有者/管理员进不去监控页、所有接口 403」，且无从排查。
                    // ⚠️ 监控是**运维域**，与研发域（project:/requirement:/task:/testcase:）
                    //   并列而不重叠。
                    "monitor:",
                    // M13 Nexora_Log 交付时新增（Nexora_Log/05-permission-matrix.md §三 第 2 处）：
                    // ⚠️ 与 storage:/notification:/monitor: 同一坑 —— 漏掉这一处**不报错**，
                    //   只表现为「租户所有者/管理员进不去日志页、所有接口 403」，且无从排查。
                    // ⚠️ 日志是**运维域**，与监控（monitor:）并列而**不重叠** ——
                    //   两者是独立权限点（看指标 ≠ 看日志正文）。
                    "log:",
                    // M17 Nexora_Database 交付时新增（Nexora_Database/05-permission-matrix.md §三 第 2 处）：
                    // ⚠️ 与 storage:/notification:/monitor:/log: 同一坑 —— 漏掉这一处**不报错**，
                    //   只表现为「租户所有者/管理员进不去数据库页、所有接口 403」，且无从排查。
                    // ⚠️ 这是**第五次**（清单类改动逐行核对差集——`b70931d` 顶替 monitor:view 的事故是同型）。
                    "database:",
                    // M14 Nexora_CICD 交付时新增（Nexora_CICD/05-permission-matrix.md §三 第 2 处）：
                    // ⚠️ 与上面全族同一坑 —— 漏掉这一处**不报错**，
                    //   只表现为「租户所有者/管理员进不去 CI 页、所有接口 403」，且无从排查。
                    // ⚠️ 这是**第六次**（M17 的注释刚记过「第五次」——这就是这个坑的常态：
                    //   每一次都以为上次是最后一次）。
                    "ci:",
                    // M15 Nexora_Deployment 交付时新增（Nexora_Deployment/05-permission-matrix.md §三 第 2 处）：
                    // ⚠️ 与上面全族同一坑 —— 漏掉这一处**不报错**，
                    //   只表现为「租户所有者/管理员进不去部署页、所有接口 403」，且无从排查。
                    // ⚠️ 这是**第七次**。部署是**运维域**（发布变更），与 ci:（研发过程）并列而不重叠。
                    "deployment:",
                    // M16 Nexora_Artifact 交付时新增（Nexora_Artifact/05-permission-matrix.md §三 第 2 处）：
                    // ⚠️ 与上面全族同一坑 —— 漏掉这一处**不报错**，
                    //   只表现为「租户所有者/管理员进不去制品页、所有接口 403」，且无从排查。
                    // ⚠️ 这是**第八次**。
                    "artifact:",
                    // M18 Nexora_Report 交付时新增（Nexora_Report/05-permission-matrix.md §二 第 2 处）：
                    // ⚠️ 与上面全族同一坑 —— 漏掉这一处**不报错**，
                    //   只表现为「租户所有者/管理员进不去报表页、所有接口 403」，且无从排查。
                    // ⚠️ 这是**第九次**。报表是**数据消费域**，与 database:（取数能力）并列而不重叠。
                    "report:",
                    // M21 Nexora_Billing 交付时新增（Nexora_Billing/05-permission-matrix.md §二 第 2 处）：
                    // ⚠️ 与上面全族同一坑 —— 漏掉这一处**不报错**，
                    //   只表现为「租户所有者/管理员进不去计费页、所有接口 403」，且无从排查。
                    // ⚠️ 这是**第十次**。计费是**商业域**，与 report:（数据消费）并列而不重叠。
                    "billing:",
                    // M22 Nexora_AI 交付时新增（Nexora_AI/05-permission-matrix.md §二 第 2 处）：
                    // ⚠️ 与上面全族同一坑 —— 漏掉这一处**不报错**，
                    //   只表现为「租户所有者/管理员进不去 AI 页、所有接口 403」，且无从排查。
                    // ⚠️ 这是**第十一次**。
                    // ⚠️⚠️ **2026-10-31 更正（O-58）：本处原为前缀 `"ai:"`，已改为三个精确编码。**
                    //   给前缀的后果不是「进不去」，而是**反过来**——租户所有者静默获得
                    //   `ai:manage`，能改平台级 provider 的 baseUrl（= 全部租户的数据外发）。
                    //   `ai:view` / `ai:invoke` / `ai:sql:execute` 仍归租户：它们是
                    //   「用平台配好的模型处理**自己的**数据」，与「配置发给谁」是两回事。
                    //   平台级的那一个（`ai:platform:manage`）**故意不出现在本清单里**。
                    //   守卫：`TenantRolePlatformScopeTest`（成对：不许有平台级 + 仍要有这三个）。
                    "ai:view",
                    "ai:invoke",
                    "ai:sql:execute",
                    // M23 Nexora_Plugin_API 交付时新增（Nexora_Plugin/05-permission-matrix.md §二 第 2 处）：
                    // ⚠️ 与上面全族同一坑 —— 漏掉这一处**不报错**，
                    //   只表现为「租户所有者/管理员进不去插件页、所有接口 403」，且无从排查。
                    // ⚠️ 这是**第十二次**。插件是**平台治理域**，与 billing:/ai:（商业与智能）并列而不重叠。
                    "plugin:");

    /**
     * 租户所有者额外获得的数据外带能力。
     *
     * <p>只给 Owner 不给 Admin：Admin 是「日常管理者」，Owner 是「对租户负最终责任的人」，
     * 数据外带能力与责任层级对齐（{@code Nexora_Audit/05-permission-matrix.md} §3.1）。
     */
    private static final List<String> TENANT_OWNER_CROSS =
            Stream.concat(TENANT_COMMON_CROSS.stream(), Stream.of("audit:log:export")).toList();
    private static final List<String> ORG_LEVEL_CROSS = List.of("organization:");

    /**
     * 内置角色（{@code 05-permission-matrix.md} §3.2 与 §4）。
     *
     * <p>跨模块匹配是**第一阶段的默认授权**：新租户的所有者若拿不到
     * {@code tenant:*} / {@code organization:*} / {@code system:config:*}，
     * 装好系统后什么都做不了。
     *
     * <p><strong>新增模块时必须同步这里</strong>：权限点由各模块声明、由本模块统一注册，
     * 但「哪些角色默认拿到它」是本模块的事。只加 {@code @RequiresPermission}
     * 而没同步本表，会出现「权限点注册了但没人有」——**不报错**，
     * 只是平台管理员进不去新模块的管理页。`IamPermissionCatalogTest` 会守住这条。
     * 平台模板（{@code tenant_id = 0}）在启动时建立，新租户创建时复制一份到自己名下。
     */
    public static final List<BuiltInRoleDefinition> BUILT_IN_ROLES =
            List.of(
                    new BuiltInRoleDefinition(
                            "PLATFORM_ADMIN",
                            "平台管理员",
                            RoleScope.PLATFORM,
                            "平台运营方，拥有全部权限",
                            ALL_IAM,
                            List.of(
                                    "tenant:",
                                    "organization:",
                                    "iam:",
                                    "system:",
                                    "audit:",
                                    // M06：平台管理员必须持有全部已注册权限点，漏一个守卫测试直接红
                                    "project:",
                                    // M07：同上，这是三处改动里**唯一会主动报错**的一处
                                    "requirement:",
                                    // M08：同上。平台管理员必须持有全部已注册权限点，
                                    // 漏一个 IamPermissionCatalogTest 直接红
                                    "task:",
                                    // M09：同上。这是三处改动里**唯一会主动报错**的一处——
                                    // 本轮实测：漏掉它时 IamPermissionCatalogTest 的两条用例直接红
                                    "testcase:",
                                    // M10：同上。平台管理员必须持有全部已注册权限点，
                                    // 漏一个 IamPermissionCatalogTest 直接红
                                    "server:",
                                    // M11 Nexora_Resource 交付时新增：平台管理员持有全部 resource:*
                                    "resource:",
                                    // M19 Nexora_Storage 交付时新增：平台管理员持有全部 storage:*
                                    // ⚠️ 漏掉这一处**会主动报错** —— IamPermissionCatalogTest
                                    //    的「平台管理员持有全部已注册权限点」直接红
                                    "storage:",
                                    // M20 Nexora_Notification 交付时新增：
                                    // ⚠️ 漏掉这一处**会主动报错** —— IamPermissionCatalogTest
                                    //    的「平台管理员持有全部已注册权限点」直接红
                                    // M12 Nexora_Monitor 交付时新增：
                                    // ⚠️ 漏掉这一处**会主动报错** —— IamPermissionCatalogTest
                                    //    的「平台管理员持有全部已注册权限点」直接红
                                    // M13 Nexora_Log 交付时新增：
                                    // ⚠️ 漏掉这一处**会主动报错**（同上——这是四处里唯一会主动报错的一处）
                                    "log:",
                                    // M17 Nexora_Database 交付时新增：
                                    // ⚠️ 漏掉这一处**会主动报错**（同上——唯一会主动报错的一处）
                                    "database:",
                                    // M14 Nexora_CICD 交付时新增：
                                    // ⚠️ 漏掉这一处**会主动报错**（同上——唯一会主动报错的一处）
                                    "ci:")),
                    new BuiltInRoleDefinition(
                            "TENANT_OWNER",
                            "租户所有者",
                            RoleScope.TENANT,
                            "租户所有者，可管理租户内全部资源与授权",
                            List.of(
                                    "iam:user:view",
                                    "iam:user:manage",
                                    "iam:user:reset-password",
                                    "iam:role:view",
                                    "iam:role:manage",
                                    "iam:role:assign"),
                            TENANT_OWNER_CROSS),
                    new BuiltInRoleDefinition(
                            "TENANT_ADMIN",
                            "租户管理员",
                            RoleScope.TENANT,
                            "租户管理员，可管理用户与授权，不可管理角色定义",
                            List.of(
                                    "iam:user:view",
                                    "iam:user:manage",
                                    "iam:role:view",
                                    "iam:role:assign"),
                            TENANT_COMMON_CROSS),
                    new BuiltInRoleDefinition(
                            "TENANT_MEMBER",
                            "租户成员",
                            RoleScope.TENANT,
                            "租户普通成员，仅只读",
                            // ⚠️⚠️ 2026-10-13 修复（槽位放错的真实事故）：
                            //   本槽是 **iamPermissions（精确编码）**；下面的 11 个编码原先放在
                            //   **crossModulePrefixes（前缀语义）**槽位 —— 而 M06 起的十份设计都写
                            //   「只给 `xxx:view` **完整编码**（不是前缀）」。
                            //   `resolvePermissions` 对前缀槽做 `startsWith` —— 于是
                            //   `"project:view"` 前缀**吞掉了** `project:view-config:manage`
                            //   （M06 矩阵 §4.2 明确 TENANT_MEMBER ❌）→ 普通成员静默获得
                            //   「项目视图（筛选配置）的增删改」；而没有任何守卫会红。
                            //   修法：编码移入本槽（精确编码），前缀槽清空。
                            //   防回归：`IamPermissionCatalogTest`《普通成员持有恰好那 11 个权限》。
                            //
                            // M06：默认值方向指向更严——只给两个只读点（决策 D73）。
                            // 放宽是租户可以自己做的（自定义角色），收紧会让已用起来的租户突然失去能力。
                            // M07：普通成员默认能看到需求（只读），
                            // 放宽是租户可以自己做的，收紧会让已用起来的租户突然失去能力
                            // M08：只给 task:view 这一个（不是 "task:" 前缀）。
                            // 「普通成员默认能改任务」是不可接受的默认值，而放宽是租户可以自己做的
                            // （Nexora_Task/05-permission-matrix.md §8.1 ③）
                            // M09：只给 testcase:view 这一个（决策 D9「默认授权指向更严」）。
                            // ⚠️ 写成 "testcase:" 前缀会让普通成员默认能建/改/删用例——
                            // 那是**权限放大**，且不会报错
                            // M10：只给 server:view 这一个，理由同上。
                            // ⚠️ **尤其不能给 "server:" 前缀** —— 那会让普通成员默认获得
                            // server:command:execute / server:terminal / server:restart，
                            // 即「能对生产机执行任意命令」。这是本项目里权限放大后果最重的一处
                            List.of("project:view", "project:member:view", "requirement:view",
                                    "task:view", "testcase:view", "server:view",
                                    // M11 Nexora_Resource 交付时新增：
                                    // ⚠️⚠️ **只给 resource:view** —— **绝不能给 "resource:" 前缀**。
                                    // 给前缀会让普通成员默认获得「停 / 删生产容器 + 清空镜像卷」，
                                    // 后果与 M10 的「对生产机执行任意命令」同级或更重。
                                    // `IamPermissionCatalogTest` 有一条守卫测试断言这一处。
                                    "resource:view",
                                    // M19 Nexora_Storage 交付时新增：
                                    // ⚠️⚠️ **只给 storage:view** —— **绝不能给 "storage:" 前缀**。
                                    // 给前缀会让普通成员默认获得 storage:delete（删对象，不可逆），
                                    // 与上面 resource: 那一处同级。
                                    // `IamPermissionCatalogTest` 有一条守卫测试断言这一处。
                                    "storage:view",
                                    // M20 Nexora_Notification 交付时新增：
                                    // ⚠️⚠️ **只给 notification:preference** ——
                                    //   **绝不能给 "notification:" 前缀**：给前缀会让普通成员默认获得
                                    //   notification:provider:manage（**改投递目标**）与
                                    //   notification:send（给任意人发任意内容）。
                                    //   它比 M19 的 storage:delete 更隐蔽 ——
                                    //   改了投递目标之后，**平台上所有邮件都会流到攻击者那里**，
                                    //   而界面上看起来什么都没变。
                                    // `IamPermissionCatalogTest` 有一条守卫测试断言这一处。
                                    // ⚠️⚠️ **2026-10-12 修复（M13 交付时发现）**：本项在
                                    //   M12 的提交 `1a7a194` 里被**误删**（改本清单时按过期视图
                                    //   重构，丢了一行——注释还在、授予项没了）。后果：
                                    //   **普通成员改不了自己的通知偏好**（403），
                                    //   而默认构建**跑不到**这条断言（它在集成测试里，
                                    //   `mvn install` 默认不跑 `@Tag("integration")`）→
                                    //   从 M12 起一直静默。⚠️ 教训：**改清单类代码要逐行核对
                                    //   前后两份的差集**，不要凭记忆重建。
                                    "notification:preference",
                                    // M12 Nexora_Monitor 交付时新增（Nexora_Monitor/05-permission-matrix.md §2.2）：
                                    // ⚠️⚠️ **只给 monitor:view** —— **绝不能给 "monitor:" 前缀**：
                                    //   给前缀会让普通成员默认获得 monitor:probe:manage
                                    //   （**让平台出站请求任意地址** —— 等于把普通成员变成一个扫描器）
                                    //   与 monitor:rule:manage（**静默改掉告警行为**）。
                                    //   ⚠️ 与 M20 **刻意不同**：M20 的 view 不给普通成员
                                    //   （通知管理是管理面），而**监控数据是「租户的服务器状态」**，
                                    //   普通成员看得见是合理的（`server:view` 也给了他们）。
                                    // ⚠️⚠️ 原注释写「`IamPermissionCatalogTest` 有一条守卫测试断言这一处」——
                                    //   **该守卫当时并不存在**（成员级「恰好」守卫到 M11 才成惯例，
                                    //   M06–M10、M12 的老前缀都没补）。后果：2026-10-13 M13 的提交
                                    //   `b70931d` 改本清单时把本行**顶替**成了 `log:view`
                                    //   （注释还在、授予项没了）而全部守卫全绿；
                                    //   抓到它的是集成测试 `MonitorApiIntegrationTest.普通成员可读`（403）。
                                    // ⚠️ 修复的同时已补守卫：`IamPermissionCatalogTest`
                                    //   《普通成员持有恰好那 11 个权限（全集守卫）》——
                                    //   以后改清单丢 / 换任何一行都会红。
                                    "monitor:view",
                                    // M13 Nexora_Log 交付时新增（Nexora_Log/05-permission-matrix.md §2.2）：
                                    // ⚠️⚠️ **只给 log:view** —— **绝不能给 "log:" 前缀**：
                                    //   给前缀会让普通成员默认获得 log:source:manage
                                    //   （**让平台去目标机读任意合法路径** —— `/etc/shadow` 也算）
                                    //   与 log:rule:manage（**静默改掉日志告警行为**）。
                                    //   ⚠️ 有一处**必须写明的敏感面**：日志正文可能包含业务数据 ——
                                    //   租户若要收紧，自定义角色去掉 log:view 即可（权限点已就位，
                                    //   这是「按用户角色能否被区分」的判据，见 `05` §2.2）。
                                    // `IamPermissionCatalogTest` 有一条守卫测试断言这一处。
                                    // ⚠️⚠️ 下一模块（M17 Nexora_Database，2026-10-13）**刻意打破本清单的
                                    //   「均给只读」模式**：一个都不加（**第一例「全不给」**）——
                                    //   表数据 = 业务事实（客户名单/订单/金额），比日志正文更敏感；
                                    //   给 "database:" 前缀 = 成员默认能把库**全量拖走**。
                                    //   论证见 Nexora_Database/05-permission-matrix.md §2.1；
                                    //   守卫：《普通成员对 database 恰好 0 个》（正向断言空集）。
                                    "log:view",
                                    // M14 Nexora_CICD 交付时新增（Nexora_CICD/05-permission-matrix.md §2.1）：
                                    // ⚠️⚠️ **只给 ci:pipeline:view** —— **绝不能给 "ci:" 前缀**：
                                    //   给前缀会让普通成员默认获得 ci:run:trigger
                                    //   （**对共享环境放行构建 / 部署** —— 「写脚本的人」与「放行的人」
                                    //   在租户侧常常是两个角色，这是四眼原则的粗糙版）
                                    //   与 ci:pipeline:manage（**定义在目标机执行什么**）。
                                    //   ⚠️ 与 M17 **刻意不同**：M17 全不给（表数据 = 业务事实），
                                    //   而 CI 是**研发过程数据** —— 「我的构建过没过」是研发的常态需求，
                                    //   且**执行权一个都不给**（成员只能看，不能放）。论证见 05 §2.1。
                                    "ci:pipeline:view",
                                    // M15 Nexora_Deployment 交付时新增：
                                    // ⚠️⚠️ **只给 deployment:view** —— **绝不能给 "deployment:" 前缀**。
                                    // 给前缀会让普通成员默认获得「改部署脚本 + 发起发布 + 审批 + 执行」，
                                    // 后果与 M10 的「对生产机执行任意命令」同级（部署脚本就是任意命令）。
                                    // 论证见 Nexora_Deployment/05-permission-matrix.md §2.1。
                                    "deployment:view",
                                    // M16 Nexora_Artifact 交付时新增：
                                    // ⚠️⚠️ **只给 artifact:view** —— **绝不能给 "artifact:" 前缀**
                                    //   （给前缀 = 成员默认获得「登记 + 下载 + 批量清理」）。
                                    // ⚠️ **刻意不给 artifact:download**：下载是**两道门**
                                    //   （本模块 + M19 的 storage:download），而成员**没有**后者
                                    //   → 给了只会得到一个「点了就 403」的按钮。
                                    //   论证见 Nexora_Artifact/05-permission-matrix.md §2.1。
                                    "artifact:view",
                                    // M18 Nexora_Report 交付时新增：
                                    // ⚠️⚠️ **只给 report:view** —— **绝不能给 "report:" 前缀**
                                    //   （给前缀 = 成员默认能改 SQL + 拉数据 + 导出）。
                                    // ⚠️ **刻意不给 report:run**：它会真的连库取数，而成员**没有**
                                    //   M17 的 database:query:execute → 给了只会得到「点了就 403」的按钮
                                    //   （MEMORY.md 4.9：不给会 403 的按钮）。
                                    //   论证见 Nexora_Report/05-permission-matrix.md §五。
                                    "report:view",
                                    // M21 Nexora_Billing 交付时新增：
                                    // ⚠️⚠️ **只给 billing:view** —— **绝不能给 "billing:" 前缀**
                                    //   （给前缀 = 成员默认能改价 + 出账 + 确认收款）。
                                    // ⚠️ 给 view 是**账单透明**：成员要知道「我们的套餐是什么、欠多少钱」。
                                    //   论证见 Nexora_Billing/05-permission-matrix.md §四。
                                    "billing:view",
                                    // M22 Nexora_AI 交付时新增：
                                    // ⚠️⚠️ **只给 ai:view** —— **绝不能给 "ai:" 前缀**
                                    //   （给前缀 = 成员默认能发数据给第三方 + 花钱 + 执行 SQL）。
                                    // ⚠️ 给 view 是**成本透明**：成员要能看「平台配了哪些模型、我们花了多少」。
                                    //   论证见 Nexora_AI/05-permission-matrix.md §四。
                                    "ai:view",
                                    // M23 Nexora_Plugin_API 交付时新增：
                                    // ⚠️⚠️ **只给 plugin:view** —— **绝不能给 "plugin:" 前缀**
                                    //   （给前缀 = 成员默认能登记插件）。
                                    // ⚠️ 给 view 是**能力透明**：成员要能看「平台支持哪些扩展点」。
                                    //   论证见 Nexora_Plugin/05-permission-matrix.md §四。
                                    "plugin:view"),
                            List.of()),
                    new BuiltInRoleDefinition(
                            "ORG_OWNER",
                            "企业所有者",
                            RoleScope.ORGANIZATION,
                            "企业所有者，可管理本企业人员与授权",
                            List.of(
                                    "iam:user:view",
                                    "iam:user:manage",
                                    "iam:role:view",
                                    "iam:role:assign"),
                            ORG_LEVEL_CROSS),
                    new BuiltInRoleDefinition(
                            "ORG_ADMIN",
                            "企业管理员",
                            RoleScope.ORGANIZATION,
                            "企业管理员（HR / 行政），可管理本企业人员",
                            List.of("iam:user:view", "iam:user:manage", "iam:role:view"),
                            ORG_LEVEL_CROSS),
                    new BuiltInRoleDefinition(
                            "ORG_MEMBER",
                            "企业成员",
                            RoleScope.ORGANIZATION,
                            "企业普通成员，仅只读",
                            List.of(),
                            List.of()));

    private IamPermissionCatalog() {
    }
}

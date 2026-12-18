# Nexora 开发进度

> 本文件是项目的进度记录事实来源。
> 依据：AGENTS.md「模块开发交付物」——模块或功能完成后必须同步更新进度。
> 模块命名遵循 AGENTS.md：对外名称统一为 `Nexora_<模块名称>`。

**最后更新**：2026-12-18

### 2026-12-18：直属上级、部门负责人、项目负责人边界对账

- 对账确认当前代码中的四种关系保持独立：`Employee.managerEmployeeId` 表示直属上级，`Department.leaderEmployeeId` 表示部门负责人，`Project.leadEmployeeId` / 项目 `OWNER` 表示项目治理负责人，`Task.assigneeEmployeeId` 表示任务执行负责人。
- 依据 Jira 的 Project Lead/Project Role/Permission Scheme 与 Microsoft Entra 的 Manager/管理角色作用域模型，明确直属上级和部门负责人不自动继承项目或任务写权限，任务负责人不自动获得项目治理权限。
- 已将该口径登记为 `docs/OPEN-DECISIONS.md` 的 O-31；本次只固化契约语义，不改变现有权限行为。后续若需部门管理项目，必须新增显式部门-项目授权关系和审计。

### 2026-12-18：测试执行结果聚合与测试项目报告页

- `Nexora_TestCase` 新增 `GET /api/v1/test-projects/{testProjectId}/report`，在模块内部完成租户隔离、测试项目可见性校验和全部执行轮次明细聚合。
- 报告明确按轮次明细计数，重复执行同一用例不去重；返回轮次数、通过/失败/阻塞/跳过/待执行分布、通过率、最新轮次及按最新在前排列的 `runs`。报告页新增跨轮次趋势，展示每轮通过率、结果分布、状态、创建时间和详情链接。需求维度结果汇总暂不提供，需求溯源面板不展示通过率。
- 前端新增测试项目报告页及入口，并同步支持 QUEUED/RUNNING/FAILED/CANCELLED/TIMED_OUT 状态显示；报告数据不由分页列表推算。
- 后端 TestCase 报告测试及依赖模块测试通过；前端全量门禁通过。Runner/Agent 独立服务真实联调仍未执行。

### 2026-12-18：需求详情关联溯源汇总口径

- `Nexora_Task` 新增按需求、租户和当前任务可见性过滤的全量任务汇总接口，面板展示任务总数及 DONE/VERIFIED 完成数，避免用分页当前页计算完成数。
- `Nexora_Requirement` 关联溯源面板保留关联用例总数与用例自身状态；由于 `Nexora_TestCase` 尚无按需求聚合 TestRun 结果公开查询，不显示通过率。
- Task 模块及依赖测试 **235 项通过**，Checkstyle 和编译通过；前端 typecheck、format:check 通过。真实 TestRun 按需求聚合查询仍未实现，因此不展示通过率。

### 2026-12-18：Task 项目任务概览聚合

- 新增 `GET /api/v1/projects/{projectId}/tasks/overview`，使用 `task:view`、租户上下文和 `TaskAccessGuard.requireProjectReadable`。
- 数据库侧聚合任务总数、DONE/VERIFIED 完成数、逾期数及负责人汇总；项目概览页按权限展示完成率、逾期和负责人数据。
- 前后端联调代码已完成；Task 模块及依赖测试 234 项通过，前端全量测试、typecheck、lint、format:check、build 均通过。负责人暂无批量姓名快照，界面使用 `员工 #ID` 兜底。

### 2026-12-18：测试执行控制面与独立 Provider Webhook

- **控制面**：`Nexora_TestCase` 的 `TestProvider` 从零实现字符串接口调整为结构化 Provider 端口；主应用唯一实现为配置化 `HttpTestProvider`，只调用独立执行服务，不执行脚本、不加载外部代码。
- **执行状态与存储**：TestRun 支持 `QUEUED/RUNNING/FAILED/CANCELLED/TIMED_OUT` 等外部执行状态；V906 新增外部运行映射、外部明细标识和 Webhook event 幂等表；保留现有人工结果记录兼容性。
- **Webhook**：新增签名回调控制面，具备 HMAC 验签、时间戳重放窗口、租户/Provider/外部运行绑定、eventId 幂等、明细归一化与未知明细拒绝；外部 Runner/Agent 服务本身不在主应用仓库实现。
- **权限与守卫**：新增高危权限 `testcase:run:execute`；架构守卫改为要求唯一 `HttpTestProvider` 实现和调用方；测试计划同步 HMAC、重放、幂等、跨租户与结果映射验收项。
- **验证**：TestCase 及依赖模块测试 **207 项通过**；TestCase 架构测试实际执行 **8 项通过**；Checkstyle 和 `git diff --check` 通过。外部执行服务真实联调未执行，报告聚合查询尚未实现。

### 2026-12-18：Organization / Project 历史 P0 对账

- **Q8**：Organization 没有同名 `searchEmployees` Facade；Project 前端成员选择器已使用组织模块 HTTP 员工列表按企业、部门和关键字查询，不新增重复跨模块 API。
- **Q16**：Organization 没有同名 `findEmployees(Collection<Long>)`；现有公开 Facade 已提供 `findEmployeeNamesByIds` 批量解析，当前 Project 场景无需完整员工批量快照。
- **E1**：`CUSTOM` 数据范围已由 IAM 按 fail-closed 处理为 `SELF`，Project 文档保留的 `PROJECT_DATA_SCOPE_UNSUPPORTED` 是防御性不可达分支，历史 P0 已解决。
- **E4**：`EmployeeSnapshot` 已提供 `primaryDepartmentId` 与 `primaryDepartmentPath`；Project 成员写入和组织事件已使用快照字段，部门列表接口用于名称映射，历史 P0 已解决。
- **结论**：Organization / Project 不新增上述历史假设 API；已同步 `Nexora_Project/10-open-questions.md`，后续改动以当前公开 Facade/HTTP 契约为准。

### 2026-12-18：测试用例管理 P0 执行范围与筛选补齐

- **闭环补充**：用例详情的已关联需求、已关联任务改为可点击跳转，分别回到 `/requirements/:id` 与 `/tasks/:id`；关联/解除关联接口和候选集逻辑保持不变。
- **剩余 P0 盘点**：测试用例筛选/选择、执行范围、缺陷回链三项已完成；项目模块开放问题文档中仍标为 P0 的员工搜索/批量查询、权限矩阵历史修正、部门路径映射属于历史文档状态，与当前路线图/代码存在时态不一致，本轮不重复开发。真实测试执行结果采集/报告仍是模块文档明确暂不实现的后续能力，需要先确定执行引擎契约。

- **用例池筛选**：补充测试项目 ID、测试套件 ID、关联需求 ID筛选；优先级筛选暂不添加，因为当前后端池查询契约没有 `priority` 参数，避免前端伪造无效查询。
- **当前页选择**：用例池支持当前页全选/单选并显示数量；筛选变化会清空选择，不声称跨页全量选择，也没有新增后端未支持的批量删除。
- **执行轮次**：测试项目工作区支持从当前查询结果选择用例并提交已有 `testCaseIds` 契约；仅提交属于当前测试项目的 ID，最多 200 条。未选择时明确显示后端默认范围「最多 100 条生效用例」，避免把默认行为误解为全部执行。
- **现有联动复核**：需求详情已有关联任务/用例的「关联溯源」Tab；用例详情已有需求/任务关联编辑；测试轮次失败用例已有一键提 Bug 与缺陷回链。当前未重复建设这些能力。
- **验证**：前端全量 **147 文件 / 1,081 项全绿**；typecheck、lint、format:check、build 均通过。真实后端联调未执行。

### 2026-12-17：IAM 角色权限与企业组织闭环第一批调整

- **角色层级**：保留平台管理员（PLATFORM）> 租户所有者（TENANT）> 企业负责人（ORGANIZATION）> 企业自定义角色；修正 `ORG_OWNER` / `ORG_ADMIN` 混入租户级 IAM 权限的问题，企业负责人不再承担租户账号治理。
- **授权边界**：角色写入改为只允许操作本租户拥有的角色，平台模板对业务租户只读；创建/授予角色增加作用域上限；企业创建/停用按租户级权限判定；存量内置角色只清理明确越级权限，不恢复租户主动裁剪。
- **建号授权**：`POST /iam/users` 支持可选 `assignments`，在同一事务内完成建号与租户/企业角色授权；企业级角色校验企业归属；前端只显示后端返回的可授角色。
- **企业组织**：企业列表补「部门」入口；企业详情增加角色 Tab，展示成员、角色、数据范围与授权时间，并提供企业角色管理入口；新增企业角色分配查询接口并校验租户隔离。
- **验证**：IAM 及依赖模块 `mvnw ... -pl modules/Nexora_IAM -am test` 通过（102 项）；前端 `test` 通过、`typecheck` 通过、`lint --quiet` 通过、`format:check` 通过、`build` 通过。真实 HTTP 联调与浏览器 UI 观感尚未验证。

### 2026-12-17：全站提示统一走 toast，页面不再内联错误红块

- **口径**：面向用户的提示一律用消息提示组件（`sonner` toast），页面上不再出现 `<Alert variant="destructive">` 红条与 `role="alert"` 错误段落。页面只保留：数据本身、表单字段级校验、空态/加载态，以及代表**页面状态**的中性横幅（归档/只读、降级通知、权限态、无订阅、命令输出与安全拦截、一次性令牌展示）。这条口径覆盖页面级加载失败 —— 此前建议的「加载失败内联 + 操作失败 toast」分工不再成立。
- **共享层**：`src/lib/use-error-toast.ts` 新增 `useQueryErrorToast`（常驻 `duration: Infinity`、按文案生成稳定 `id` 去重、错误消失时 `toast.dismiss`），并为 `useErrorToast` 补 `description / action / duration / id` 选项；`src/components/data-state.tsx` 的错误态不再渲染红块，改为常驻 toast + 「重试」操作 + 错误码/traceId，错误期间渲染 `null`（画空态会说成「没有数据」，画骨架会说成「还在加载」，两者都是假话）。
- **范围**：126 个文件、12 个模块的页面与组件。典型处理：页面级查询失败 → `useQueryErrorToast`；写操作失败 → `useErrorToast`；页内「成功结果条」→ `toast.success`；**重复提示合并** —— 同一失败原先既在页面红条、又被弹窗 toast 报一次（`TargetsPage` / `EnvironmentsPage` / `ProvidersTab` / `ArtifactsPage` / `ArtifactRepositoriesPage`），保留弹窗那条；表驱动页面的红条（`ReleasesPage` / `ExtensionPointsPage` / `AiOverviewPage`）删除后由 `DataTable → DataState` 的常驻 toast 承载，不叠加第二条。
- **不丢线索**：详情页的「返回列表」「重试」「去测试连接」等出口改成 toast 的 `action`；错误码、traceId、「去找谁」（管理员 / 项目负责人）与「列表不受影响」这类信息迁到 toast 的 `description`。
- **守卫**：新增 `src/lib/use-error-toast.test.tsx` 5 例（查询失败常驻、同一错误不叠加、错误消失即撤销、写操作不常驻、无文本不弹）；`data-state.test.tsx` 改为断言 toast 且页面无内联错误块；`form-dialog.test.tsx`、`BillingOverviewPage.test.tsx`、`SourcesPage.test.tsx`、`ProjectCyclePage.test.tsx`、`DiscoveryPanel.test.tsx`、`TaskAttachmentList.test.tsx` 的 DOM 断言全部换成等价的 toast 断言。
- **验证**：前端全量 **147 文件 / 1,080 项全绿**；`typecheck` 0 错误；`lint` 0 error（3 条既有 Fast Refresh 警告）；`build`、`format:check` 通过。
- **未验证**：未启动后端做真实 HTTP 联调，toast 的视觉表现（长文案换行、多条堆叠）未在浏览器逐页确认。

### 2026-12-17：引入 toast（shadcn / sonner），开通结果不再占用页面空间

- **为什么是 sonner 而不是 Base UI toast**：`components.json` 的 style 是 `radix-nova`，`shadcn add toast` 直接拒绝——`The toast component is only available for Base UI and UI SDK projects`，官方指向 sonner。装 Base UI 版等于为一个提示框再引入第二套 UI 原语库。
- **CLI 生成物做了两处修正**：① 删掉 `next-themes` 依赖（本项目是 Vite + `applyThemeVariables` 自管 CSS 变量，没有 ThemeProvider，`useTheme()` 恒空、主题被固定成 light）→ 改用 `theme="system"`，颜色仍由 `--normal-*` 映射项目 token；② 显式 `import type { CSSProperties }`（生成物写了 `React.CSSProperties` 却没导入 React）。
- **接入**：`<Toaster />` 挂在 `App.tsx` 的路由之外（页面切换时提示不被卸载）；`TenantListPage` 的开通结果由页内 Alert 改为 `toast.success` / `toast.error`。失败那条 `duration: Infinity` + `action: 前往补齐` —— 它带着「去哪儿补账号」的唯一线索，自动消失等于线索丢了。
- **验证**：前端全量 **145 文件 / 1,070 项全绿**；`typecheck`、`lint`（0 error，3 条既有 Fast Refresh 警告）、`build`、`format:check` 全部通过。新增依赖仅 `sonner`（`next-themes` 已卸载）。
- **弹窗内的失败提示一并改为 toast**：`FormDialog` / `ConfirmDialog` 原本在底部内联一块红字（例：`密码不能为纯数字（IAM_PASSWORD_POLICY_VIOLATION）`），会撑高弹窗、与字段级校验混在一起。现在统一由 `src/lib/use-error-toast.ts` 发 `toast.error`，调用方 API 不变（仍传 `error={mutation.error}`）。⚠️ 去重按 **error 对象身份**而非文本 —— 只按文本去重时，「改完再提交又踩同一条规则」会完全没有反馈。守卫：`form-dialog.test.tsx` 3 例（调用 toast 且不内联、无错误不弹、同文本的新错误仍要弹）。

### 2026-12-17：排查「单对象查询可能整体缺席 data」的同类风险

- **口径**：后端 `Result` 对 `data` 用了 `@JsonInclude(NON_NULL)`，「正常但没有内容」会返回 200 且 `data` 字段**整体缺席**；`api.get` 直接取 `payload.data` ⇒ 前端拿到 `undefined`，而 TanStack Query 不接受它。
- **排查**：全仓 `api.get<… | undefined>` 声明 **0 处**（计费那处已在上一轮改掉）；后端 `Result.success(null)` / `.orElse(null)` 的**查询类**端点逐一比对前端调用点 —— 只有 3 个，且三处都已在调用点归一：M02 `myEmployee`（`9c773767`）、M12 `latest`（`use-monitor.ts` 有 2026-11-02 的同类修复注释）、M21 `currentSubscription`（本轮）。其余 `Result.success(null)` 都是删除/登出/重置这类**写操作**，前端按 `void` 消费，不进入查询数据。
- **结论：没有新的同类缺陷。**
- **落地**：把这条约定写进 `api-client.ts` 的 `request()` 注释 —— 它是所有接口的唯一通道，「缺席的 data」在这里发生，说明也该放在这里，而不是只散落在三个调用点的注释里。
- **验证**：本次仅新增注释，无行为变更；`format:check`、`typecheck` 通过。

### 2026-12-17：全仓排查「用 data 有无值推断查询状态」

- **排查范围**：`frontend/src/**/*.tsx` 中全部 `.data === undefined` / `.data !== undefined` / `.data === null`（13 处）。
- **结论：11 处本来就是对的**，不需要改 —— `RunDetailPage` / `PipelineDetailPage` 先判 `isError`；`ServerMetricsPage` 是完整的 `isPending / isError / null` 三态；`ProjectOverviewPage` 外层 `DataState` 已接管错误；`TaskParentSelect` / `RequirementParentPicker` 只在「有数据」时才提示「无匹配」；`DashboardsPage` 的失败走 `message` 告警条；`BillingInvoicesPage` 已在上一条修正。
- **修掉 1 处真问题（`AiOverviewPage`）**：「今日调用」「上下文上限」两张卡片在查询**失败**时与**加载中**一样显示 `—`，静默降级（`providers` 的错误是有告警的，这两个没有）。现在失败显示「读取失败」并在副标题给出 `describeAiError` 的具体原因。
- **验证**：前端全量 **145 文件 / 1,070 项全绿**；`typecheck`、`lint`（0 error）、`build`、`format:check` 全部通过。

### 2026-12-17：密码长度下限统一为 8 位（前后端同一口径）

- **改动**：后端 `PasswordPolicy.DEFAULT_MIN_LENGTH` 12 → 8，装配默认值 `nexora.iam.password.min-length` 的缺省同步为 8（仍可配置，未硬编码）；前端新增 `src/lib/password.ts` 作为**唯一可信来源**（`PASSWORD_MIN_LENGTH` / `PASSWORD_MAX_LENGTH`），替换 5 处重复字面量：开通租户、租户详情开通账号、用户新建/重置密码、个人改密。
- **为什么建常量**：此前 5 个 schema 各写 `min(12)`，改口径要改 5 处且漏一处就是「前端放行、后端拒绝」；现在改一处即可，且注释写明「必须与后端 `nexora.iam.password.min-length` 保持一致」。
- **契约同步**：`Nexora_IAM/02-domain-model.md` §2.5 的「长度 ≥ 12」改为「≥ 8」，并标注变更日期。
- **验证**：后端 `mvnw -pl modules/Nexora_IAM test` **98 项全绿**（JDK 21 + 指定 settings，含 Checkstyle）；前端全量 **145 文件 / 1,070 项全绿**，`typecheck`、`lint`（0 error）、`build`、`format:check` 全部通过。

### 2026-12-17：计费概览报 `["billing","subscription","current"] data is undefined`

- **现象**：`/billing` 概览页顶部一条红色报错 `["billing","subscription","current"] data is undefined`，但接口其实是 **200**、页面也正常显示「还没有订阅」。
- **根因**：「没有订阅」是新租户的正常状态，后端按契约返回 `200 + data: null`（`BillingSubscriptionController#current`）；而统一响应体对 `data` 用了 `@JsonInclude(NON_NULL)`，null 时**字段直接缺席** ⇒ `api.get` 返回 `undefined`。TanStack Query **不接受 `undefined` 作为查询数据**，于是抛错。与 M02 `myEmployee` 那次是同一类问题（后端省略 data ≠ 前端可以拿到 undefined）。
- **修复（本质是三态互斥，不是补空值）**：「没有订阅」原先用 `data === undefined` 判定 —— 而它在**加载中**与**加载失败**时同样成立，于是页面上**同时**出现「加载失败」红条与「还没有订阅」空态，一句话里既说错了又说没错。判据收敛为 `isSuccess && data === null`，加载中 / 失败 / 无订阅三者互斥；`BillingInvoicesPage` 同款改动。
- **边界仍归一到 `null`**：`billingApi.currentSubscription` 把缺席的 `data` 归一为 `null`（TanStack Query 不接受 `undefined` 作为查询数据）。这是「让客户端看到契约里的 `data: null`」，不是绕过状态判定。
- **守卫**：新增 `billing/api.test.ts` 3 例（省略 data 返回 `null` / 有订阅原样返回 / 只写裸路径）+ `BillingOverviewPage.test.tsx` **3 例三态互斥**（失败只报错且不显示空态、加载中两者都不显示、成功且 null 只显示空态）。
- **验证**：前端全量 **145 文件 / 1,070 项全绿**；`typecheck`、`lint`（0 error，3 条既有 Fast Refresh 警告）、`build`、`format:check` 全部通过。

### 2026-12-17：侧栏补回「工作台」入口

- **缺陷**：`/` 与 `/dashboard` 都渲染工作台（登录默认落点也是它），但 `navItems` 里**没有任何一项**指向它 —— 用户在任意业务页都回不到首页，只能手改地址栏。
- **为什么不在 `navItems` 里补**：`navItems` 是各模块自注册的贡献项，且每一项都必须被 18 个业务分类的前缀规则命中；工作台是**跨模块聚合页**（项目/待办/告警/动态），不属于任何分类，硬塞会落进「其他」兜底组并把分组守卫打红。因此在 `AppLayout` 里以固定项 `HOME_ITEM` 渲染在分类之上，并纳入 ⌘K 搜索（否则搜索框里搜不到首页）。
- **守卫**：新增 3 例 —— ① 侧栏存在指向 `/` 的工作台入口（缺了它业务页无法回首页）；② 停留在 `/` 时标记 `aria-current=page`；③ 离开首页后不再标记。
- **验证**：前端全量 **143 文件 / 1,064 项全绿**；`typecheck`、`lint`（0 error，3 条既有 Fast Refresh 警告）、`build`、`format:check` 全部通过。
- **顺带修掉一条随机红的守卫（与侧栏改动无关）**：`degradation-impact-parity.test.ts` 的「后端 impact 解析有效」会逐个遍历 8 个后端模块的 Java 目录树；全量套件同时起 143 个 jsdom 环境、磁盘被打满时实测 10s+，超过默认 5s 超时并报 `Test timed out in 5000ms`（**断言一条都没失败**）。单独跑约 200ms。已为该用例显式放宽到 30s 并写明判据：卡的是 I/O 争用，不是逻辑。

### 2026-12-16：平台管理员「一键开通业务租户」（租户 0 无法写业务数据的落地解法）

- **问题定位（先否掉一个误判）**：平台管理员（租户 ID = 0）在项目/服务器/CI-CD 等业务页只能读空集、无法创建。根因**不是权限点不够** —— `PLATFORM_ADMIN` 已按前缀持有全部 `project:` / `ci:` / `task:` 等权限点，`@RequiresPermission` 全部放行；真正拦住的是租户模型：业务行恒带真实 `tenant_id`，`TenantContext.requireBusinessId` 在 12 个模块 **21 处**写入口拒绝 `<= 0`，库层另有 **20+ 条** `ck_*_tenant_positive`，且 O-19 的既定语义就是「租户 0 允许读、返回空集」。放开租户 0 需删守卫 + 放宽库约束 + 给租户 0 复制整套企业/成员体系，且产生的数据对任何真实租户都不可见（孤儿数据），故**不采用**。
- **落地：新建租户即开通所有者账号**（`TenantListPage` 的「新建租户」→「开通租户」）。新增 `useCreateTenantWithAdmin`，复用 O-21 既有链路：`POST /tenants`（`ownerUserId` 传占位值 `pending-owner`，后端按非数值标识跳过自动分配并记 WARN）→ `POST /iam/platform/tenants/{id}/users`（`roleCodes: ["TENANT_OWNER"]`、`confirmed: true`）→ 尽力同步 `POST /tenants/{id}/members`。**未新增后端契约、未改库约束、未触碰 O-68「平台作用域角色不建租户副本」的隔离边界**（因此该账号拿到的是租户内的业务全权，平台级跨租户能力仍属租户 0 的平台账号）。
- **中间态显式化**：第二步失败时**不抛异常**，返回 `{ status: "tenant-only", tenant }`，页面提示「租户 #N 已建成、所有者账号未开通」并给出补齐入口 —— 抛异常会丢掉租户 ID，用户可能重复点一次建出第二个租户。
- **提示文案**：业务页横幅由「创建与写入操作需使用业务租户账号登录」改为说明「平台账号不承载业务数据」，链接直达租户管理的开通入口。⚠️ 该链接同时修掉一个**自 `a6c5287e` 起就存在**的死链：写的是 `/tenants`，而租户模块真实路由是 `/system/tenants`，点进去整页 404（文案对、路径不存在，所以没有任何测试会红）。已补守卫：断言兜底链接指向 `/system/tenants` 且该路径必须是真实登记的侧栏入口。
- **验证**：新增 `use-create-tenant-with-admin.test.tsx` **3 例**（占位 owner 与 `TENANT_OWNER` 授予 / 建号失败返回中间态且不抛 / 成员同步失败只降级 `memberSynced`）；前端全量 **143 文件、1,059 项全绿**，`typecheck`、`lint`（0 error，3 条既有 Fast Refresh 警告）、`build`、`format:check` 全部通过。⚠️ **未启动后端做真实 HTTP 联调**，该链路依据的是 O-21 已有的集成测试（`PlatformTenantUserProvisioningIntegrationTest`）。

### 2026-12-16：侧栏导航按 18 个业务分类重排

- **顶层分类由 4 组改为 18 类（`frontend/src/app/nav-groups.ts`）**：按项目方口径重排为项目管理 / 企业组织与人员 / 权限与租户 / 服务器管理 / 服务器资源发现与可视化管理 / 服务器流量-性能监控 / 日志与告警 / AI 运维分析 / CI/CD / 制品与安装包分发 / 对象存储 / 数据库连接与只读查询 / 自定义数据报表 / 企业内部需求发布 / 测试用例管理 / 邮件、短信、支付 / 系统自定义 / 审计与安全。归并口径：`/tasks` 归「项目管理」，`/artifacts` + `/deploy` 合并为「制品与安装包分发」，`/system/notifications` + `/billing` 合并为「邮件、短信、支付」，`/plugins` 归「系统自定义」，`/profile` 归「权限与租户」。
- **导航树由三级降为两级（`buildNavTree`）**：分类粒度已足够细（每组 1–9 个页面），删除原 `SUBGROUP_RULES` / `matchSubGroup` 二级目录机制，避免「点开文件夹只有一项」的冗余层级；`findNavTrail` 随之输出「分类 → 页面」两级面包屑。
- **同组内顺序显式化（`groupNavItems`）**：新增 `prefixRankOf`，组内顺序改由 `GROUP_RULES.prefixes` 的声明顺序决定，不再依赖 `REGISTERED_MODULES` 的模块登记顺序 —— 原顺序会让「制品与安装包分发」里部署排在制品之前，且调整模块登记顺序会静默改变侧栏。
- **默认展开项调整（`frontend/src/layouts/AppLayout.tsx`）**：`localStorage` 不可用时降级为展开「项目管理」（原 `work` 键已不存在），并同步更新外壳注释。
- **验证**：`npm run test` **142/142 文件、1,056/1,056 项全绿**（含 `nav-groups.test.ts` 新增的 18 类精确清单、`/system/*` 三归属互不吞噬、组内平铺与两级面包屑断言）；`npm run typecheck`、`npm run lint`（0 errors，3 条既有 Fast Refresh 警告）、`npm run build`、`npm run format:check` 全部通过。
- **顺带修掉 37 个文件的 Prettier 漂移**：`format:check` 此前长期为红（`git show HEAD:` 证实与本次导航改动无关）。用 `prettier --write .` 统一重排，共 39 个文件、479/464 行；抽查最大改动文件（`TestProjectDetailPage.tsx`，206 行）确认全部是缩进/换行修正，**未改动任何字符串、JSX 文本语义与逻辑**，改后全量测试仍 1,056 项全绿。⚠️ 该格式化与导航重排是两个独立变更，提交时应分成两个 commit。

### 2026-12-07：全系统 CRUD 缺陷、表单缺失与平台/租户上下文体验专项修复

- **共享弹窗、平台租户指引与 `Nexora_Server` 远程连接体验补齐（`a6c5287e`）**：修复 `FormDialog` / `ConfirmDialog` 打开未重置残留输入与报错、长表单无法滚动及非 `ApiError` 错误被静默吞掉的问题；在 `AppLayout` 顶栏为平台管理上下文（`tenantId = 0`）访问业务租户路由增加醒目提示条并直达 `/tenants`，在 `LoginPage` 补充数字租户 ID 说明（`0` = 平台管理，`1+` = 业务租户）；升级 `Nexora_Server` `ServerFormDialog` 直接内置 SSH 认证模式（复用已有凭据 / 新建密码凭据 / 新建 SSH 私钥凭据，提交时自动加密入库并绑定）、支持清空分组、补齐 `ServerCredentialDialog` 独立轮换面板与 `SSH_KEY` 公钥必填校验、在 `ServerDetailPage` 补齐测试连接/绑定凭据/确认指纹错误展示及直达凭据管理入口，并修复 `ServerFilesPage` SFTP 上传目标路径缺少文件名导致上传失败的问题。
- **研发协作域 CRUD 与状态流转修复（`098587fb`）**：修复 `Nexora_Task` 缓存写入把 `ApiEnvelope<TaskDetail>` 错写成裸对象导致的编辑白屏与流转状态卡死问题，修复 `TaskActionButtons` / `RequirementActionBar` 弹窗成功不关闭与吞错；修复 `Nexora_Requirement` 普通审批误传 `asGovernor: true` 导致治理者审批一律报 428 的缺陷；清理 `TaskFormDialog` / `RequirementFormDialog` 编辑态无效父级选择器与未捕获 `mutateAsync`；修复 `Nexora_Project` 标签清空色值、关闭迭代吞错与编辑弹窗缺 `key`；修复 `Nexora_TestCase` 移动目录/删除确认弹窗提前关闭与吞错、编辑态未检查更新权限、归档项目未隐藏新建入口、附件 `contentType` 与失败一键提 Bug 标题超长问题。
- **平台核心域 CRUD 与表单校验修复（`355fb1ac`）**：修复 `Nexora_System` 平台管理员（`tenantId = 0`）在功能开关页被禁用且错误展示租户值导致无法控制平台级总开关的缺陷（登记 `system -> iam` 前端边界），并对齐系统参数键正则；修复 `Nexora_Organization` 离职员工编辑基本信息时误触发调岗校验报错（后端 `EmployeeCommandService` 未改岗位时跳过）及待入职员工误显「办理离职」；修复 `Nexora_IAM` 角色删除后停留在已删除详情页；修复 `Nexora_Tenant` 列表/详情显式展示登录所需的数字「租户 ID」、修复到期时间时区偏移与后端支持清空到期日（`clearExpiredAt`）、对齐初始管理员密码 12–64 位长度校验并补充开通后登录指引。
- **运维与数据域 CRUD 缺陷修复（`47c9da05`）**：后端 `Nexora_Monitor`（`ProbeCommandService` / `AlertRuleCommandService`）与 `Nexora_Log`（`LogRuleCommandService`）修复创建时传入 `enabled: false` 被忽略的问题；修复 `Nexora_Report` CSV 导出读取不存在 `localStorage` 键导致恒 401 的缺陷并改走统一会话请求头、修复看板包含已删除图表时无法移除导致编辑死锁及数据集无法清空描述；修复 `Nexora_Database` 编辑连接修改密码未校验成对必填、误丢非 SSL 连接参数及测试连接吞错；修复 `Nexora_Monitor` 探测项/告警规则高危二次确认提前关闭表单丢失输入、TCP/PORT 未校验服务器必填及编辑态误改不可变数据源；修复 `Nexora_Log` 立即采集吞错与未查询前误开实时跟随；修复 `Nexora_Resource` 容器启停重启吞错及统一服务器筛选「全部」占位值。
- **交付与扩展域 CRUD 缺陷修复（`26f7bc1b`）**：`Nexora_CICD` 补齐 YAML/定义/运行冲突错误详情展示，仓库表单支持引用租户秘钥列表并修复空白默认分支保存；`Nexora_Deployment` 允许编辑环境清空描述、锁定目标编辑不可变服务器、修复环境匹配与回滚成功后自动跳转至新发布详情；`Nexora_Artifact` 登记制品按仓库同步并锁定类型且禁用停用仓库，仓库页修复永久保留期（`0`）缩短判断反转与编辑弹窗内开关立即提交引发的 409 冲突，详情页删除后跳回列表；`Nexora_Notification` 修复渠道/模板/工作流弹窗关闭不重置、`ConfirmDialog` 报错与保留额外 SMTP 配置项；`Nexora_AI` 对齐超时（1–120s）与最大输出（1–32768）校验并去除重复错误横幅；`Nexora_Storage` 上传中禁用拖拽区并保护剪贴板不可用环境。
- **验证**：前端全量 `npm run lint`（0 errors）、`npm run typecheck`（0 errors）、`npm run test`（142/142 文件、1,053/1,053 项测试全绿，含全部 `guard/` 守卫）与 `npm run build` 全部通过；JDK 21 Maven 后端变更模块（`Nexora_Tenant`、`Nexora_Organization`、`Nexora_Monitor`、`Nexora_Log`）及 `Nexora_App` 重新安装打包与 Checkstyle 0 违规通过，`Nexora_App` 262/262 项架构/Spring Modulith/契约/端点冻结（519）/密钥卫生守卫全绿；本地实机后端（`--spring.profiles.active=local`，端口 `8086`）已用最新构建包完成重启验证。

### 2026-12-07：第六阶段 平台租户写防线全覆盖、研发与 CI 路由体验补齐及监控多维指标告警闭环

- **全业务模块平台租户写防线收口（`42aea316`）**：为 12 个业务模块、21 个写命令服务入口统一补齐 `TenantContext.requireBusinessId(...)` 前置校验，涵盖 `Nexora_CICD`（变量/密钥）、`Nexora_Deployment`（环境/目标）、`Nexora_Artifact`（仓库/制品）、`Nexora_Log`（日志源/规则）、`Nexora_Monitor`（探测项/告警规则）、`Nexora_Report`（数据集/图表/看板）、`Nexora_Storage`（上传预签名）、`Nexora_Notification`（模板/工作流/Provider/偏好）、`Nexora_Server`（服务器/凭据/分组/标签）、`Nexora_Requirement`（需求）、`Nexora_Task`（任务）与 `Nexora_TestCase`（测试项目），确保平台管理上下文（`tenantId = 0`）调用业务写接口时稳定返回 `400 TENANT_REQUIRED`，彻底杜绝落库触发 PostgreSQL `CHECK (tenant_id > 0)` 500 报错。
- **CI 流水线路由重定向与任务详情真实名称展示（`0af86dd3`）**：`Nexora_CICD` 前端路由新增 `/ci/pipelines` 自动重定向至 `/ci`（修复列表入口直访 404）；`Nexora_Task` `TaskDetailPage` 通过 `useProjectDetail(..., true)` 与 `useCycleList` 将页头项目、负责人/报告人/验证人（含历史成员）及元信息迭代由原始 `#ID` 升级为真实名称展示，保持降级回退与模块边界合规，补充 `cicd/routes.test.tsx` 与 `TaskDetailPage.test.tsx` 单测。
- **监控多维指标按维度告警求值与规则开放（`31da0709`）**：补齐 `Nexora_Monitor` 既登记缺口——在 `Alert` 新增安全截断 64 字符的 `serverSubject(serverId, dimension)`，在 `MetricRollupRepository` / `MetricRollupRepositoryImpl` 新增 `findLatestByDimension(...)` 按维度读取最新 5 分钟非空聚合桶，升级 `AlertEvaluationService` 对磁盘/网络/IO 等 7 项多维指标按维度独立推进状态机与通知，解除 `AlertRule` 领域层与前端 `RulesPage` 下拉对多维指标的创建限制并标注「按维度」，补充 `AlertEvaluationServiceTest` 多维挂载点独立触发与超长维度键截断单测。
- **验证**：前端 `npm run lint`（0 errors）、`npm run typecheck`（0 errors）、`npm run test`（142/142 文件、1,053/1,053 项测试全绿，含全部 `guard/` 守卫）与 `npm run build` 全部通过；JDK 21 Maven 12 个变更业务模块 Checkstyle 0 违规且全部单测通过（含 `Nexora_Monitor` 195/195），`Nexora_App` 重新打包安装并通过 262/262 项架构/Spring Modulith/契约/端点冻结（519）/密钥卫生守卫，且已完成本地实机后端（`--spring.profiles.active=local`，端口 `8086`）重启验证。

### 2026-12-07：第五阶段 研发交互深化、DevOps/数据层增强与运维可观测深化

- **任务看板状态机安全拖拽与共享 Markdown 编辑器（`b6a8f687`）**：新建零第三方依赖且无 `dangerouslySetInnerHTML` 的共享 `MarkdownEditor` / `MarkdownPreview` 组件（支持编辑/预览切换与标题/粗体/列表/清单/代码块快捷工具栏），接入 `Nexora_Task`（描述/复现步骤）与 `Nexora_Requirement`（描述/验收标准）；升级 `ProjectTaskBoardPage` 与 `TaskBoard` 支持对齐后端状态机的拖拽流转（含 `REVIEW → IN_PROGRESS` 打回理由弹窗、乐观锁实时读取 `version` 与真实成员姓名映射）；新增 `markdown-editor.test.tsx` 与 `TaskBoard.test.tsx`。
- **CI 分支/提交元数据与数据层挂接所属项目（`702a273f`）**：`Nexora_CICD` 新增 `V1403` 迁移为 `devops.ci_run` 增加 `git_branch` / `commit_sha`（手动触发支持选填、Webhook 自动解析 `ref` / `after` / `checkout_sha`、默认回落仓库默认分支、重试保留原分支与提交，并注入 `GIT_BRANCH` / `GIT_COMMIT_SHA` 运行变量），前端在触发弹窗、运行列表与运行详情页完整展示；`Nexora_Database`（`V1701` `infra.database_connection`）与 `Nexora_Report`（`V1801` `data.dataset`）新增可选 `project_id` 软引用与部分索引，前端补齐项目下拉选择与项目名链接，并在 `module-boundaries.test.ts` 登记 `database -> project` 与 `report -> project`。
- **日志源多行堆栈合并与监控告警历史轨迹（`49591a40`）**：`Nexora_Log` 新增 `V1301` 迁移为 `observability.log_source` 增加 `multiline_pattern`（保存前校验正则语法），在 `LogReadAssembler` 落地有界多行堆栈续行合并（定时采集与立即采集统一走单一路径）并新增 `LogReadAssemblerMultilineTest`，前端 `SourcesPage` 支持配置与展示；`Nexora_Monitor` 新增 `V1203` 迁移建立 append-only `observability.alert_event` 历史轨迹表，在 `AlertEvaluationService` 与 `AlertCommandService` 自动记录 `FIRED` / `RESOLVED` / `ACKNOWLEDGED` / `SILENCED` 事件，新增 `GET /api/v1/monitor/alerts/{id}/events`（更新 `RouteRegistrationTest` `16 → 17` 与 `EndpointCountFrozenGuardTest` 冻结总数 `518 → 519`），前端 `AlertsPage` 新增「轨迹」时间线弹窗。
- **侧边栏动态菜单融合与关闭迭代未完成任务顺延（`6162a81c`）**：在 `nav-groups.ts` 新增 `applyDynamicMenus` 并在 `AppLayout` 融合 `/auth/me` 返回的后端动态菜单树（自定义名称与排序即时生效、未登记路由无损保留）；升级 `Nexora_Project` `ProjectCyclePage` 关闭迭代弹窗，实时查询本迭代未完成任务并支持选择「保留当前迭代 / 移回待办池（`clearCycle: true`）/ 顺延至计划迭代」，新增 `ProjectCyclePage.test.tsx` 与 `nav-groups.test.ts` 单测。
- **验证**：前端 `npm run lint`（0 errors）、`npm run typecheck`（0 errors）、`npm run test`（142/142 文件、1,051/1,051 项测试全绿，含全部 `guard/` 与 `jsx-text-hygiene`）与 `npm run build` 全部通过；JDK 21 Maven 后端 5 个变更模块（`Nexora_CICD`、`Nexora_Database`、`Nexora_Report`、`Nexora_Log`、`Nexora_Monitor`）全部 Checkstyle 0 违规与单测通过，`Nexora_App` 262/262 项架构/Spring Modulith/契约/端点冻结（519）/密钥卫生守卫全绿。
- **实机 Flyway 与浏览器端到端联调（`9c773767`、`52b2e544`）**：启动真实后端（`Nexora_App` + PostgreSQL 19.0 `nexora` 库）成功校验 78 条迁移并应用全部 18 条新增 Flyway 迁移（含第五阶段 `V1203`、`V1301`、`V1403`、`V1701`、`V1801`，耗时 `0.407s`）；启动前端 Vite 并在真实浏览器中以平台管理租户（租户 0）完成工作台 `/`、需求池 Markdown 编辑器编辑与预览、报表数据集/日志源新字段表单、项目/任务/CI/数据库/告警页面实机巡检（0 网络 4xx/5xx 报错）；联调期间定位并修复两项真实运行时缺陷：① `organizationApi.myEmployee` 在后端 `@JsonInclude(NON_NULL)` 省略 `data` 时归一为 `null`，消除 `/tasks` 的 React Query `Query data cannot be undefined` 报错（`9c773767`）；② `Nexora_CICD` `RepositoryCommandService.create` / `PipelineCommandService.create` 补齐 `TenantContext.requireBusinessId` 守卫，避免平台上下文（tenantId=0）落库触发 `ck_ci_repository_tenant_positive` 500 报错。因本次登录为平台租户 0（无业务项目与告警样本数据），项目详情看板拖拽、关闭迭代任务顺延及告警轨迹弹窗仍需切换业务租户有数据环境后进一步实测。

### 2026-12-06：第四阶段 企业级工作台、研发双向溯源、实体深化与 DevOps 项目闭环

- **全站工作台首页与待办/告警/动态聚合（`84b320b3`）**：升级 `/`（并兼容 `/dashboard` 路由）全站工作台首页，落地实施文档 §34「工作台 / Dashboard + Todo + Recent Activity」，聚合展示当前活跃项目、我的待办任务（按在职员工解析）、触发中告警与近期审计动态；登录默认落点调整为 `/`；清零 `ui-page-inventory.test.ts` 的未实现页面清单（87/87 全落地）；新增 `WorkbenchPage.test.tsx`。
- **项目跨模块研发统计与需求双向溯源（`d21d7cb1`）**：`Nexora_Task`（`GET /api/v1/tasks`）与 `Nexora_TestCase`（`GET /api/v1/testcases`）新增可选 `requirementId` 筛选；`Nexora_Project` 概览页新增跨模块「研发交付统计」卡片（需求/任务/缺陷/测试用例总数与直达链接）；`Nexora_Requirement` 详情页新增「关联溯源」Tab（`RequirementTraceabilityPanel.tsx`），双向展示需求关联的研发任务与测试用例。
- **企业 / 项目 / 测试用例企业级实体字段扩充（`aaddeed1`）**：`Nexora_Organization`（`V202`）扩充企业 `legal_name`、`credit_code`、`website`、`address`、`contact_name`；`Nexora_Project`（`V603`）扩充 `project_type`（`SCRUM`/`KANBAN`/`WATERFALL`）、`health_status`（`ON_TRACK`/`AT_RISK`/`OFF_TRACK`）、`repo_url`；`Nexora_TestCase`（`V905`）扩充 `case_type`（`FUNCTIONAL`/`API`/`PERFORMANCE`/`SMOKE`）、`automation_status`（`MANUAL`/`AUTOMATED`）；三模块全栈契约与前端读写表单/详情展示同步贯通。
- **DevOps 资源归属项目与员工直绑登录账号（`7a32c2a0`）**：`Nexora_CICD`（`V1402` 流水线）、`Nexora_Deployment`（`V1501` 部署目标）、`Nexora_Artifact`（`V1601` 制品仓库）新增 `project_id` 软引用与索引，前端补齐所属项目下拉选择器与列表项目名称直达链接；`Nexora_Organization` 员工更新接口与详情页支持管理员直接绑定/更换/解绑登录账号（校验租户内唯一占用并写入审计）。
- **验证**：前端 `npm run lint`（0 errors）、`npm run typecheck`（0 errors）、`npm run test`（139/139 文件、1,046 项测试全绿，含全部 `guard/` 守卫）与 `npm run build` 全部通过；JDK 21 Maven 后端 7 个变更模块（`Nexora_Organization`、`Nexora_Project`、`Nexora_Task`、`Nexora_TestCase`、`Nexora_CICD`、`Nexora_Deployment`、`Nexora_Artifact`）全部 Checkstyle 0 违规与单测通过，`Nexora_App` 262/262 项架构/Spring Modulith/契约/端点冻结/密钥卫生守卫全绿。未执行真实浏览器端到端手工联调。

### 2026-12-06：第三阶段 P2 企业级深度能力与实体字段扩展

- **AI 真实表结构上下文与模型编辑（`da5a9e41`）**：`Nexora_Database` 在 `DatabaseQueryFacade` 新增 `describeSchema(tenantId, connectionId)` 只读表结构摘要接口（白名单查询 `information_schema.columns`，隔离系统 schema 与连接超时控制）；`Nexora_AI` 将真实 schema 上下文注入 AI SQL 与报表起草提示词，并在 AI 概览页补齐模型配置编辑弹窗。
- **对象存储独立管理页与制品清理直达（`42deae44`）**：新建 `Nexora_Storage` 独立前端模块与 `/storage` 页面（支持状态筛选、拖拽上传、预签名下载、对象核验与二次确认删除），接入侧栏导航与权限守卫，并在 `Nexora_Artifact` 制品详情与仓库页打通对象存储清理直达链接。
- **缺陷与需求企业级字段扩充及任务字段清空（`3c47cdb9`）**：`Nexora_Task` 新增 `V804` 迁移扩充 `severity`、`resolution`、`environment`、`reproductionSteps`、`storyPoints` 并补齐 `PATCH /tasks/{id}` 的 `clear*` 显式清空标志；`Nexora_Requirement` 新增 `V704` 迁移扩充 `acceptanceCriteria`、`storyPoints` 及对应 `clear*` 清空标志；前后端表单与详情页同步贯通。
- **平台/运维实体字段扩充与监控按机告警范围（`50ed9ef0`）**：`Nexora_Tenant`（`V101`）扩充联系人/邮箱/电话/行业/备注；`Nexora_Organization`（`V201`）员工扩充雇佣类型、工作地与直属上级（校验同租户同企业且不可自指，支持清空）；`Nexora_Server`（`V1005`）扩充内网 IP、云厂商/机房、地域/可用区与资产负责人；`Nexora_Monitor`（`V1202`）为告警规则新增 `serverId` 按单机生效范围（`AlertEvaluationService` 指定机器时不扫全租户）与 `runbookUrl` 应急处置手册链接。
- **测试用例执行轮次与失败一键提 Bug 闭环（`00bb7a9c`）**：`Nexora_TestCase` 新增 `V904` 迁移（`project.test_run` 与 `project.test_run_item`）及 `TestRunController` 5 条端点（创建/列表/详情/记录执行结果与缺陷关联/完结轮次），更新 `EndpointCountFrozenGuardTest` 冻结总数 `513 → 518`；前端在测试项目详情页挂载「执行轮次」Tab 与 `/test-runs/:runId` 详情页，支持通过/失败/阻塞/跳过标记、实际结果记录及失败用例「一键提 Bug」（自动创建 `Nexora_Task` 缺陷并回填 `defectTaskId`）。
- **验证**：前端 `npm run lint`（0 errors）、`npm run typecheck`（0 errors）、`npm run test`（138/138 文件、1,044 项测试全绿，含全部 `guard/` 守卫与 `jsx-text-hygiene`）与 `npm run build` 全部通过；JDK 21 Maven 后端 9 个变更模块（`Nexora_Tenant`、`Nexora_Organization`、`Nexora_Requirement`、`Nexora_Task`、`Nexora_TestCase`、`Nexora_Server`、`Nexora_Monitor`、`Nexora_Database`、`Nexora_AI`）全部 Checkstyle 0 违规与单测通过，`Nexora_App` 262/262 项架构/Spring Modulith/契约/端点冻结/密钥卫生守卫全绿。未执行真实浏览器端到端手工联调。

### 2026-12-06：第二阶段 P1 可用性跃升（消灭手填 ID / 手写 JSON 与主流程闭环）

- **运维 / 报表 / AI / 制品选择器与编辑删除闭环（`c20440e9`）**：`Nexora_Deployment` 部署目标、`Nexora_Monitor` 探测项改为下拉选择服务器并解析真实名称；`Nexora_Report` 数据集/图表/看板全部消灭手填 `connectionId`、`datasetId` 与逗号分隔 `chartIds`（改交互式多选 + 上下排序），并补齐数据集编辑、图表编辑/删除与看板编辑/删除闭环；`Nexora_AI` 智能 SQL 提案改下拉选库连接并解析名称；`Nexora_Artifact` 制品登记来源构建改为下拉选 CI 运行记录。
- **平台基础组织 / IAM / 租户 / 主题闭环（`036810c2`）**：`Nexora_Organization` 员工岗位、部门负责人、企业邀请员工全部改为下拉选择器并解析姓名；`Nexora_IAM` 用户详情补齐「编辑信息」弹窗，角色授予改为自动推导 `scopeId` + 组织/部门多选复选框自动序列化 JSON；`Nexora_Tenant` 租户详情概览补齐名称与到期日编辑；`Nexora_System` 实现运行时主题 CSS 变量全局注入（保存立即生效、登录同步、退出重置）。
- **研发协作主流程闭环（`9f4a4e1c`）**：`Nexora_Task` 端到端打通标题关键字搜索（任务池 / 项目任务 / 缺陷列表）与表格真实项目名/负责人姓名解析；`Nexora_Organization` 新增 `GET /api/v1/organizations/employees/me` 自查接口，任务池「我负责的 / 我提的」跨项目直接可用；`Nexora_Project` 视图「打开」改为按布局与筛选条件直达看板或任务池；`Nexora_Requirement` 支持未关联项目的 `DRAFT` 草稿绑定所属项目，并在需求详情页新增「拆分为任务」一键建任务并自动关联。
- **服务器分组标签、系统参数新建与代码编辑器（`3068754a`）**：`Nexora_Server` 列表页新增分组与标签全套 CRUD 管理弹窗；`Nexora_System` 系统参数页新增「新建参数」弹窗；共享 `CodeEditor` 支持 `Tab / Shift+Tab` 两空格缩进。
- **通知渠道透传与 DevOps 核心闭环（`1bb2fb56`、`e1ce926b`）**：`Nexora_Notification` 扩展 `NotificationFacade.sendByEvent(..., channelsOverride)`，打通 `Nexora_Monitor` 与 `Nexora_Log` 告警规则渠道透传；`Nexora_CICD` 修复 YAML 预检正则对 `a&&b` 与 URL `?a=1&b=2` 的误拒，并在运行编排中自动注入绑定 Git 仓库 URL/分支与运行元变量；`Nexora_Deployment` 新建发布单支持从 `Nexora_Artifact` 制品库下拉选择已登记制品引用并联动填充版本号。
- **验证**：前端 `npm run lint`（0 errors）、`npm run typecheck`（0 errors）、`npm run test`（136/136 文件、1,041 项测试全绿，含所有 `guard/` 守卫）与 `npm run build` 全部通过；JDK 21 Maven 后端 `Nexora_Organization`、`Nexora_Requirement`、`Nexora_Task`、`Nexora_Notification`、`Nexora_Monitor`、`Nexora_Log`、`Nexora_CICD` 全部 Checkstyle 0 违规与单测通过，`Nexora_App` 262/262 项架构/契约/Spring Modulith/密钥卫生测试全绿。未执行真实浏览器端到端手工联调。

### 2026-12-06：第一阶段 P0 止血修复（安全隔离、核心逻辑缺陷与前端闭环）

- **安全隔离与高危操作防护（`f2804da2`、`7b2b864f`）**：`Nexora_Tenant` 成员接口补齐 `TenantScopeGuard` 跨租户防越权与写审计；`Nexora_IAM` 收紧 `TENANT_COMMON_CROSS` 避免租户角色越权获得 `billing:manage` / `plugin:manage` 并校验角色撤销路径 `userId`；`Nexora_Organization` 接受邀请强制校验租户一致；`Nexora_Database` 修复 R7/R5 只读 SQL 校验在 `UNION` / 派生表 / 子查询下的系统表绕过；`Nexora_Server` 重启按钮加二次确认框、SSH 私钥改为多行文本域。
- **后端核心逻辑与稳定性修复（`2ada52e6`、`5aa4db74`）**：`Nexora_Log` 绑定独立调度线程池并按 `intervalSeconds` 限频拉取；`Nexora_Notification` 补齐 `log.alert.fired/resolved` 预置模板与工作流、SMTP 认证/TLS-SSL 自动推导及前端收件人/用户名表单；`Nexora_Report` 修复 SQL 参数词法扫描（跳过字符串与 `::type` 转换）、去除末尾分号、修复 KPI 标签及多维折线/柱状图；`Nexora_Billing` 修复优惠券核销计数未落库；`Nexora_Project` 修复 `status=ALL` 筛选项失效与视图编辑表单重置清空筛选条件；`Nexora_CICD` / `Nexora_Deployment` 补齐重启孤儿活跃任务恢复、手动回滚取上一成功版本、待审批取消与回滚权限对齐及 Webhook 分支输入防截断。
- **核心阻断前端闭环（`5548da35`、`99a739ee`）**：`Nexora_TestCase` 补齐新建测试项目弹窗、统一翻页 `ListPagination` 及附件直传 M19 `FileDropzone` + `PATCH confirm` 闭环；`Nexora_Server` 详情页挂载编辑弹窗并接通标签实时替换；`Nexora_Billing` 打通套餐订阅/切换、已支付账单退款面板（修复行内退款已退额硬编码为 0）及账单状态筛选前后端透传；`Nexora_Tenant` / `Nexora_IAM` 在租户详情成员页接入平台级 `POST /iam/platform/tenants/{tenantId}/users` 开通租户账号并同步成员列表。
- **验证**：JDK 21 Maven 25 个子模块全量单测与 Checkstyle 0 违规通过，`Nexora_App` 262 项架构/契约/密钥卫生测试（含 `SecretHygieneGuardTest`）通过；前端 `npm run lint`（0 errors）、`npm run typecheck`、`npm run test`（135/135 文件、1,039 项测试全绿）与 `npm run build` 全部通过。未执行真实浏览器端到端手工联调。

### 2026-12-06：Nexora_Frontend 面包屑交互精简

- 按用户反馈移除父级分组下拉菜单、展开箭头及其候选页面收集逻辑，保留基础 Breadcrumb 文字路径与分隔符，不再重复侧栏导航。
- 没有独立路由的分组只显示文字，不虚构页面链接；详情页保留普通链接返回对应列表，列表当前项仍使用 BreadcrumbPage。
- 验证：面包屑、导航树、权限及模块边界 25 条测试通过；修改文件 ESLint / Prettier、TypeScript 编译及生产构建通过，仅有既有 chunk 大小提示。未执行真实浏览器视觉联调或全量前端测试；不涉及后端、接口、数据库或依赖变更。

### 2026-12-05：Nexora_Frontend 顶栏 Breadcrumb 组件替换

- 顶栏面包屑改用 shadcn/ui 官方 Radix Breadcrumb，遵循已有 radix-nova 风格，复用现有 cn、radix-ui 与 Lucide 依赖，不改导航树数据源。
- 父级分组可点击打开菜单，并从当前已授权、已启用的导航页面中跳转；在详情页点击末级可返回模块列表。菜单候选按导航树层级收窄，避免跳出当前模块组。
- 当前页使用 BreadcrumbPage 的 aria-current 标记，分隔符对辅助技术隐藏，顶栏保持单行截断。
- 验证：面包屑导航、导航树及前端模块边界回归通过；修改文件 ESLint、TypeScript 编译和生产构建通过，仅有既有 chunk 大小提示。未执行真实浏览器视觉联调及全量前端测试；本次不涉及后端、接口或数据库变更。

### 2026-12-05：Nexora_Project 创建项目企业选择修复

- 归属企业由手输内部 ID 改为按名称 / 编码搜索并选择「名称（编码）」，复用当前租户企业列表 HTTP 接口；候选不替代后端企业归属、状态及数据范围校验。
- 更换企业时清空负责人并重新加载员工候选；负责人纳入表单关闭重置。正常企业为空、加载失败及重试均有明确呈现。
- 平台上下文隐藏项目创建入口并说明业务租户账号要求；后端在企业查询、查重、审计及写入前拒绝非正业务租户，返回 `400 TENANT_REQUIRED`。未迁移或改变现有企业的数据归属。
- 验证：后端项目租户守卫、访问守卫及领域规则 21 条通过，Checkstyle 通过；前端项目全组与模块边界 67 条通过，类型检查、生产构建及修改文件 ESLint 通过。生产构建仍有既有 chunk 大小提示。未做真实浏览器提交或后端 HTTP 集成，本次未更改 API 字段及数据库 schema。

### 2026-12-05：Nexora_Tenant / Nexora_IAM / Nexora_Database 平台会话与业务租户修复

- `/iam/auth/me` 返回真实会话 `tenantId`。顶栏区分「平台管理」与当前业务租户，不再取成员列表首项；退出原认证会话时清理旧查询缓存。
- `/tenants/switch` 保留同租户确认，跨租户返回 `403 TENANT_NOT_ACCESSIBLE`，不改会话。访问其他租户使用目标租户账号登录，已有平台接口继续按各自权限工作。
- 平台会话新建数据库连接，在查重、分配 ID、加密及写库前返回 `400 TENANT_REQUIRED`；数据库约束和平台空列表读取不变。前端禁用创建入口并提示业务租户账号要求。
- 验证：JDK 21 Maven 定向回归 65 条通过（30 单元、11 HTTP 集成、24 架构），Checkstyle 通过。前端定向 19 条通过，类型检查、生产构建及变更文件的 ESLint / Prettier 通过。HTTP 集成使用隔离 PostgreSQL 和 Redis；前端组件验证通过，未做真实浏览器联调。
- 更广范围验证：前端全量 1024 通过、1 条 `ProjectLeadPicker` 旧文案断言失败；数据库 API 全组 28 通过、9 条依赖演示数据库的认证或连接结果不符，未配置专用演示库。未调整这些既有用例或业务流程。

> **需要项目方拍板的事项集中在 [`OPEN-DECISIONS.md`](OPEN-DECISIONS.md)**：
> 含阻塞性的租户解析契约、Flyway 乱序迁移，以及各模块的功能缺口。
> （权限拦截启用时机原为 O-3，已于 2026-09-18 决策并落地，见 D-5。）

> **待项目方拍板的事项：一页版 [`DECISIONS-NEEDED.md`](DECISIONS-NEEDED.md)**；
> 完整背景见 [`OPEN-DECISIONS.md`](OPEN-DECISIONS.md)。
> 📌 **2026-10-31 新增**：**可照着拍的逐条建议单 [`DECISION-RECOMMENDATIONS.md`](DECISION-RECOMMENDATIONS.md)**
> —— 12 条待决（O-5 / O-7 / O-47 / O-49 / O-50 / O-58~O-62 / O-66 / O-67 + e2e 归属），
> 每条给「推荐方案 + 理由 + 代价 + 拍板后做什么」，并按风险分成三批。



---

## 一、总体进度

| 阶段 | 模块 | 状态 |
|---|---|---|
| 1 | M00 基础工程 | ✅ 已完成 |
| 2 | M01 Nexora_Tenant | ✅ 前后端完成，联通已实测 |
| 3 | M02 Nexora_Organization | ✅ 前后端完成，联调**中**（`HANDOFF` §二；部门移动/事件订阅后来补了 e2e 脚本） |
| 4 | M03 Nexora_IAM | ✅ 前后端完成，联调**中**（`HANDOFF` §二） |
| 5 | M04 Nexora_System | ✅ 前后端完成，契约缺口已收口，联调**浅**（`HANDOFF` §二） |
| 6 | M05 Nexora_Audit | ✅ 前后端完成（后端 62 个类 / 前端 29 个文件） |
| 7 | M06 Nexora_Project | ✅ 前后端完成（后端 165 个类 / 前端 53 个文件） |
| 8 | M07 Nexora_Requirement | ✅ 前后端完成（后端 168 个类 / 前端 62 个文件） |
| 9 | M08 Nexora_Task | ✅ 前后端完成（后端 207 个类 / 前端 70 个文件） |
| 10 | M09 Nexora_TestCase | ✅ 前后端完成（后端 175 个类 / 前端 33 个文件） |
| 11 | M10 Nexora_Server | ✅ 前后端完成（后端 173 个类 / 前端 34 个文件） |
| 12 | M11 Nexora_Resource | ✅ 前后端完成（后端 95 个类 / 前端 30 个文件） |
| 13 | M12 Nexora_Monitor | ✅ 前后端完成（后端 100 个类 / 前端 27 个文件） |
| 14 | M13 Nexora_Log | ✅ 前后端完成（后端 89 个类 / 前端 18 个文件） |
| 15 | M14 Nexora_CICD | ✅ 前后端完成（后端 134 个类 / 前端 26 个文件） |
| 16 | M15 Nexora_Deployment | ✅ 前后端完成（后端 78 个类 / 前端 20 个文件） |
| 17 | M16 Nexora_Artifact | ✅ 前后端完成（后端 52 个类 / 前端 17 个文件） |
| 18 | M17 Nexora_Database | ✅ 前后端完成（后端 76 个类 / 前端 15 个文件） |
| 19 | M18 Nexora_Report | ✅ 前后端完成（后端 48 个类 / 前端 17 个文件） |
| 20 | M19 Nexora_Storage | ✅ 前后端完成（后端 45 个类 / 前端 10 个文件） |
| 21 | M20 Nexora_Notification | ✅ 前后端完成（后端 94 个类 / 前端 21 个文件） |
| 22 | M21 Nexora_Billing | ✅ 前后端完成（后端 79 个类 / 前端 16 个文件） |
| 23 | M22 Nexora_AI | ✅ 前后端完成（后端 70 个类 / 前端 18 个文件） |
| 24 | M23 Nexora_Plugin_API | ✅ 前后端完成（后端 30 个类 / 前端 15 个文件；后端在 `backend/plugins/` 下） |

**24 / 24 模块全部交付**（M00 + M01–M23）。后续顺序见 AGENTS.md「开发顺序」。

> ⚠️ **「完成」指的是「设计 9 份 + 后端 + 前端 + 三层测试」**，不等于「可上线」。
> 未闭合的两类见 `OPEN-DECISIONS.md` / `PENDING-DECISIONS-COST.md` / `HANDOFF.md`：
> ① ~~**待拍板**（O-58~O-63 等）~~ → **2026-11-01 已全部结案**：12 条待决（O-5 / O-7 / O-47 / O-49 /
>    O-50 / O-58~O-62 / O-66 / O-67 + e2e 资产归属）按 `DECISION-RECOMMENDATIONS.md` 的推荐全部落地，
>    每条都记录了「与原建议的偏差」；
> ② **联调深度**（`HANDOFF.md` §二 的深度表只到 M08，M09–M18 **不在表里**；
>    真实链路脚本见 `scripts/e2e/`，覆盖 M02/M03/M05/M08/M09/M12/M14/M15/M16/M18/M20/M21/M22/M23，
>    但**脚本存在 ≠ 结果已回写** —— 例如 M02 的「部门移动 / 事件订阅」缺口后来补了
>    `organization_deep_smoke.py` / `organization_event_smoke.py`，`HANDOFF` 里仍标「未走」）；
> ③ **核心能力未证明**（M15 真机 SSH、M21 真实支付渠道、M23 运行时装载插件、M12 §42 两项采集）。

> ⚠️ **2026-10-31 补齐本表 M10–M23 共 14 行**（此前本表停在 M09）。
> 行数同样**逐个 `find` 实测**：`backend/modules/<X>/src/main/java/**/*.java`
> 与 `frontend/src/modules/<X>/**`（M23 后端路径是 `backend/plugins/Nexora_Plugin_API`）。
> ⚠️ 补齐过程中**又发现两处事实性错误，一并改正**：
> ① `ROADMAP.md` §二 末尾当时仍写「进度：**12 / 24** 模块（P0 + P1 全部完成 12/12）」，
>    而同页 P3 行已写明 M21/M22/M23 交付 —— 已同步改为 24 / 24；
> ② 本表 M02 / M03 / M04 三行原写「**未联调实测**」，而 `HANDOFF.md` §二 的深度表
>    记录的是**中 / 中 / 浅**（M02 建员工入职、M03 登录建号授权、M04 读过参数列表）——
>    「未联调」是 2026-10-01 的快照，早已不成立，已改为指向 `HANDOFF` 的深度口径。
>    ⚠️ **「中」不等于「够」**：M02 的部门移动与事件订阅当时确实没走（后来补了脚本，结果未回写）；
>    M03 的角色与菜单当时只读了列表。
>
> **本文件的历史遗留（状态更新）**：
> - **M05 / M06 / M07 的章节只记录了「设计阶段」**（章节开头写着
>   「本轮为设计阶段：未写任何 Java / TS 代码」），而代码早已交付 ——
>   **章节内容与该模块的实际状态脱节**；⚠️ **仍未补**。
> - **M08 完全没有章节**（进度只存在于 `INTEGRATION-CHECK-M08.md`，从未回写）；⚠️ **仍未补**。
> - **M10–M23 没有章节**（进度只在 `ROADMAP` 的对应块与本文后续轮次记录里）；本次只补了上表。
> - 章节编号有两处历史错位（`## 五` 出现两次、缺 M08 的空号）——
>   重排会让所有「见 PROGRESS §X」的交叉引用失效，**仍建议单开一条待办**。
>
> **历史注记（保留原文，勿当待办）**：
> - 2026-10-01：原表停在 M06，且把 M05 / M06 标成「设计文档完成，待评审后编码」——
>   而它们（以及 M07 / M08）都早已交付。
> - 2026-10-17 / 10-19 / 10-20：M15 设计完成、M15 实现交付、M16 实现交付时各补记一次
>   「本表仍未补（待办不变）」—— **该待办已于 2026-10-31 结清**。

---

## 二、M00 基础工程

### 已实现的功能点

| 能力 | 说明 |
|---|---|
| 多模块工程 | 父 POM 聚合 27 个 Maven 模块，统一 JDK 21 与依赖版本管理 |
| 统一响应体 | `Result` / `PageResult`，严格四字段 `code/message/data/traceId`（§45） |
| 统一异常 | `ErrorCode`（平台级）、`NexoraError`（模块级端口）、`NexoraException`、`GlobalExceptionHandler` |
| 链路追踪 | `TraceContext` + `TraceIdFilter`，响应头回传 `X-Trace-Id`（§44） |
| 租户上下文 | `TenantContext`，含 `require()` / `requireId()` |
| 模块注册中心 | `ModuleRegistry`，支持按配置启停模块（§4.3） |
| Feature Flag | `FeatureFlagService` 端口 + 配置实现，从第一天即支持租户维度（§11） |
| 审计基础 | `AuditEvent` / `AuditEventPublisher` / `@Auditable`（实现归 M05） |
| 权限基础 | `PermissionChecker` / `@RequiresPermission`（实现归 M03） |
| 启动 Banner | 应用就绪后打印字符画与运行信息（端口、模块数、耗时） |
| 数据库迁移 | Flyway 接入，按 §36 建立 8 个逻辑 Schema |

### 测试与验证结果

- `mvn -B clean install`：**27 个模块 BUILD SUCCESS**
- 测试：17 个（统一响应、模块注册、Feature Flag、Banner）
- Spring Modulith `verify()` 通过
- ArchUnit 全仓库规则 5 条通过
- 实测启动成功，接口与 TraceId 透传正常
- Flyway 实测兼容 PostgreSQL 18.6

### 工程化基座（收口）

M00 原验收标准「CI 可执行 test/build」在编码阶段并未真正满足：仓库无 CI、
无任何代码规范工具、无 Testcontainers、前端基座缺 5 项。本轮统一收口：

| 项 | 内容 |
|---|---|
| EditorConfig | 统一 UTF-8 / LF；Java 4 空格、前端 2 空格 |
| 后端代码规范 | Checkstyle 10.21 + 最小规则集；Controller ≤ 300 行、Service ≤ 500 行门禁 |
| Testcontainers | 集成测试默认走容器（`postgres:18`）；`-Dnexora.test.datasource=local` 回退本地库 |
| 测试分组 | `@Tag` 分离 `integration` / `architecture`，支撑 §50 分段门禁 |
| CI 流水线 | `.github/workflows/ci.yml`，8 个 job 按 §50 顺序 `needs` 串联（E2E 留占位） |
| Maven Wrapper | 固定 4.0.0-rc-5，本地与 CI 使用同一构建工具 |
| 前端规范 | ESLint 9（flat config）+ Prettier 3；修正 `typecheck` 空操作 |
| 前端测试 | Vitest 5 + Testing Library；`api-client` / `data-state` 共 13 个用例 |
| 前端基座 | 权限路由、Module Registry、DataTable、统一 Form、统一 Dialog |

---

## 三、M01 Nexora_Tenant

### 设计文档

`docs/modules/Nexora_Tenant/` 下 9 份（AGENTS.md 要求的模块交付物）：

`01-module-design` / `02-domain-model` / `03-database-design` / `04-api-contract` /
`05-permission-matrix` / `06-event-contract` / `07-ui-pages` / `08-reference-projects` /
`09-test-plan`

### 已实现的功能点

| 分层 | 内容 |
|---|---|
| 领域模型 | 值对象 `TenantCode`/`TenantName`/`SettingKey`/`SettingValue`/`FeatureKey`；聚合 `Tenant`（状态机）、`TenantMember`、`TenantSetting`、`TenantFeature` |
| 领域服务 | `TenantCodeUniquenessPolicy`、`TenantOwnershipPolicy` |
| 领域事件 | 9 个（创建/启用/禁用/归档/改名/配置变更/开关变更/成员增删） |
| 持久化 | 4 个 MyBatis-Flex 实体 + Mapper + 仓储实现；注解处理器生成类型安全 TableDef |
| 数据库 | `V100__tenant_core_tables.sql`，`core` schema 下 4 张表 + 索引 + 检查约束 + 外键 |
| 应用层 | `TenantCommandService`（10 个写用例）、`TenantQueryService`（读用例）、`TenantDefaults` |
| API | 3 个 Controller，共 21 个接口；请求/响应 DTO 15 个 |
| 权限 | 12 个权限点声明在接口上（`tenant:*`），命名见 05-permission-matrix |
| 对外契约 | `TenantQueryFacade` + `TenantSnapshot`（其它模块唯一可依赖的入口） |
| 模块启停 | `TenantModuleGuardInterceptor`：模块禁用后写操作返回 `MODULE_DISABLED`，读操作放行（§4.3） |
| 审计 | 租户创建/状态变更/开关变更均发审计事件，高危操作标记 `highRisk` |

### 关键设计决策

- **隔离模型**：共享库 + `tenant_id` 行级，不采用 schema-per-tenant
- **状态机**：`ACTIVE ⇄ DISABLED → ARCHIVED`（终态）；`expiredAt` 与状态正交
- **跨模块引用**：`tenant_member` 只存 `user_id` 标识，不建到 IAM 的外键（§4.2）
- **错误码归属**：模块自定义 `TenantErrorCode`，不污染 `Nexora_Core.ErrorCode`
- **迁移号段**：每模块占 100 个版本号，Tenant 用 V100–V199
- **幂等**：创建租户以 `code` 保证幂等，重复创建返回既有租户

### 测试与验证结果

| 类型 | 结果 |
|---|---|
| 单元测试 | `TenantTest` 19 个用例，状态机 9 种组合穷举 + 归档终态 + 过期正交 + 改名 |
| 仓储集成测试 | `TenantRepositoryIntegrationTest` 11 个用例，跑在独立 `nexora_test` 库 |
| 接口集成测试 | `TenantApiIntegrationTest` 11 个用例，覆盖 HTTP 全链路与 §44/§45 契约 |
| 架构测试 | `TenantArchitectureTest` 5 条规则（api 边界、领域层纯净、依赖倒置、Controller 不触达持久化） |
| 全量构建 | `mvn -B clean install` 全绿，**76 个测试通过** |
| 前端单元测试 | Vitest **13 个用例**（`api-client` 8 + `data-state` 5） |
| 数据库迁移 | 实测在 PostgreSQL 18.6 上执行成功，4 张表与约束正确建立 |

集成测试重点覆盖**多租户隔离**：不同租户可用同名配置键、开关互不影响、
成员软删除后仍可追溯、查询用户所属租户。

接口集成测试覆盖错误码映射（校验失败 / 租户不存在 / 需二次确认 / 最后所有者 / 已归档）
与模块启停守卫。

### 编码阶段修正的设计

`03-database-design.md` 第 6 节已同步更新：

**默认值不落库，改为读取时动态解析。** 原设计「创建租户时写入默认配置」与
本模块的 API 契约（`source` 区分 TENANT/PLATFORM/CODE）和 UI 设计
（标注「未覆盖」）自相矛盾，且会导致平台默认值变更无法传导到未覆盖的租户——
对 `database-readonly` 这类安全默认值不可接受。

现 `tenant_setting` / `tenant_feature` 只存租户显式覆盖，默认值由 `TenantDefaults`
在读取时合并。原计划的 `V101__tenant_default_settings.sql` 不再需要。

### 前后端联调

**已实测联通**（2026-09-12）：

| 验证项 | 结果 |
|---|---|
| 前端页面可访问 | HTTP 200 |
| 经 Vite 代理调用后端接口 | 成功（`/api/v1/tenants/mine` 返回统一响应体） |
| 经代理创建租户 | 成功，返回 `id=1` |
| 经代理查询列表 | 成功，返回分页结构 |

> 注：`/tenants/mine` 返回空数组属预期——尚无登录流程（IAM 未实现），
> 操作人解析为 `anonymous`，匹配不到成员关系。

### 前端实现

工程基座：Vite 8 + React 19 + TypeScript 5.9 + Tailwind CSS 4，
路由 React Router 7、数据层 TanStack Query 5、状态 Zustand 5、表单 React Hook Form + Zod，
组件库按 §35 使用 shadcn/ui（15 个组件）。

| 文件 | 职责 |
|---|---|
| `src/lib/api-client.ts` | 统一 API 客户端，吸收 §45 响应体差异；`ApiError` 保留 code 与 traceId |
| `src/components/data-state.tsx` | 四态封装（loading/error/empty/success），落实 §52 |
| `src/components/data-table.tsx` | 统一数据表格，内部复用 data-state 四态 + 可选分页 |
| `src/components/form/form-dialog.tsx` | 统一表单对话框（useForm + zodResolver），关闭重置、成功关闭 |
| `src/components/dialog/confirm-dialog.tsx` | 统一确认对话框，支持破坏性样式与「必填原因」（§58） |
| `src/app/permissions/` | 权限上下文 + `usePermission` / `Can` / `RequirePermission`（默认 permissive） |
| `src/app/module-registry.ts` + `use-modules.ts` | 前端模块注册中心，侧栏菜单对接后端模块启停接口 |
| `src/modules/tenant/module.ts` | 租户模块自注册描述符 |
| `src/modules/tenant/types.ts` | 与后端 DTO 一一对应的类型 |
| `src/modules/tenant/api.ts` | 接口调用映射 |
| `src/modules/tenant/hooks/use-tenants.ts` | TanStack Query 封装，集中管理 queryKey |
| `src/modules/tenant/permissions.ts` | 12 个权限点常量，对齐 05-permission-matrix |
| `src/modules/tenant/pages/TenantListPage.tsx` | 列表页（筛选、分页、新建） |
| `src/modules/tenant/pages/TenantDetailPage.tsx` | 详情页（概览/配置/开关/成员 四 Tab） |
| `src/modules/tenant/components/TenantSwitcher.tsx` | 顶栏租户切换器 |
| `src/layouts/AppLayout.tsx` | 应用外壳（侧栏菜单来自模块注册中心 + 顶栏 + 内容区） |

**技术栈对齐说明**：shadcn CLI 当前默认已从 Radix UI 切换为 Base UI。
本项目显式使用 `--base radix`，以对齐 §2.2 记载的 Radix UI 技术栈。

---

## 四、M02 Nexora_Organization

### 设计文档

`docs/modules/Nexora_Organization/` 下 9 份，共 2203 行，标注 47 项待评审决策。

### 核心设计决策

**一租户多企业。** `tenant` 是 SaaS 的隔离与计费单位，`organization` 是租户内部的
组织实体。分离的理由：`tenant` 表不应被企业名称、行业、规模、Logo 这类业务属性塞满，
且两者的管理方（平台运营方 vs 客户自己）与变更频率完全不同。
为兼顾简单场景，创建租户时自动创建同名企业，使单实体客户在体验上仍是一对一。

**双层隔离。** 本模块所有表同时带 `tenant_id` 与 `organization_id`。
只做 `tenant_id` 隔离会让同一租户下 A 企业的部门出现在 B 企业的部门树里，
而这类越权不会报错，只会静默串数据。

**部门树用物化路径。** 邻接表（`parent_id`）+ 物化路径（`path`）冗余存储。
查子树是高频操作（人员选择器、权限数据范围），移动部门是低频操作，
把递归成本转移到写路径更划算。`path` 与 `parent_id` 的一致性由聚合不变式强制——
两者不一致会导致查子树静默少数据，极难发现。

**员工与用户账号分离。** `employee.user_id` 弱关联且可空：档案可先于账号存在
（邀请流程），且离职与停用的生命周期不同——档案要留档，账号要立即失效。

**补充了 `organization_invitation` 表。** §12 业务列表含「邀请加入企业」，
但核心表清单未列出。邀请有状态、有效期、防重放要求，无持久化无法实现。

### 后端实现（已完成）

| 分层 | 内容 |
|---|---|
| 领域模型 | 13 个值对象（构造即校验）+ 6 个状态枚举 + 8 个聚合（充血模型）+ 23 个领域事件 |
| 领域服务 | `DepartmentTreeService`（物化路径重建）、`DepartmentCyclePolicy`、`EmployeeNoUniquenessPolicy`、`PrimaryDepartmentPolicy`、`EmployeeStatusGuard` |
| 持久化 | 8 个 MyBatis-Flex 实体 + Mapper + 仓储实现；`V200__organization_core_tables.sql`（8 张表） |
| 应用层 | 命令/查询服务 + `OrganizationQueryFacade`（api 包只读快照） |
| API | 6 个 Controller；权限点见 05-permission-matrix |
| 隔离 | **双层隔离**：仓储层强制 `tenant_id` + `organization_id`（禁止只按 tenantId 查询企业内数据） |
| 事件订阅 | 订阅 M01 `TenantCreatedEvent`，租户创建后自动建同名企业（设计 §8.1 / D33） |
| 模块启停 | 守卫覆盖 `/api/v1/organizations/**` 与 `/api/v1/invitations/**` |

### 测试与验证结果

| 类型 | 结果 |
|---|---|
| 领域单测 | 145 个用例（聚合状态机、部门树算法含成环、值对象、领域服务） |
| 仓储集成测试 | 31 个用例（`path` 前缀查子树、主部门部分唯一索引、同租户跨企业隔离） |
| 接口集成测试 | 27 个用例（树组装、高危二次确认、必填校验、模块启停守卫） |
| 架构测试 | 7 条规则（api 边界、领域层纯净、依赖倒置、不依赖 M01 内部实现） |
| 订阅链路 | `TenantCreatedSubscriptionIntegrationTest` 端到端验证「建租户 → 自动建企业」 |
| 全量构建 | `mvn -B clean install` 全绿，**287 个测试通过** |

### 跨模块契约（本轮补充）

M01 通过 Spring Modulith 命名接口暴露对外契约，M02 才得以合法依赖：

- `com.nexora.tenant.api`（`@NamedInterface("api")`）：`TenantQueryFacade` 等
- `com.nexora.tenant.domain.event`（`@NamedInterface("events")`）：集成事件契约

父 pom 新增共享依赖 `spring-modulith-events-api`（BOM 托管），此前只引入
`starter-core`、不含事件模块，`@ApplicationModuleListener` 不可用。

### 前端实现（已完成）

| 文件 / 目录 | 职责 |
|---|---|
| `modules/organization/types.ts` | 与后端 DTO 一一对应的类型（含请求/响应布尔字段命名差异） |
| `modules/organization/api.ts` | 接口映射，路径与 method 对齐 6 个 Controller |
| `modules/organization/permissions.ts` | 14 个权限点，对齐 05-permission-matrix |
| `modules/organization/lib/tree.ts` | 部门树纯函数（组树、展平、后代集合、防成环候选父节点） |
| `modules/organization/hooks/*` | 6 个 TanStack Query 封装，queryKey 集中定义 |
| `modules/organization/components/*` | 状态徽标、部门树、部门/员工表单、移动对话框、归属面板、团队/岗位/邀请面板 |
| `modules/organization/pages/*` | 企业列表 / 企业详情（5 Tab）/ 部门树 / 员工列表 / 员工详情 / 接受邀请 |
| `app/module-registry.ts` + `App.tsx` | 注册组织模块与路由；`/invitations/:token` 置于 AppLayout 之外 |

复用 M00/M01 建立的基座：`DataState` 四态、`DataTable`、`FormDialog`、`ConfirmDialog`、
`Can` / `RequirePermission`（默认 permissive）。

### 前端测试与验证

| 项 | 结果 |
|---|---|
| 契约层测试 | 11 个用例（路径 / method / 请求体 / 无请求体端点） |
| 部门树纯函数测试 | 7 个用例（组树、排序、孤儿节点、展平、后代、防成环） |
| 前端全量测试 | `npm run test` **31 通过**（M01 基线 13 + M02 新增 18） |
| 静态检查 | `lint` 0 error（3 条既有 shadcn 警告）、`typecheck` 通过、`format:check` 通过、`build` 成功 |

### 前端与设计稿的偏差（后端契约暂缺）

| 设计期望 | 实际处理 | 原因 |
|---|---|---|
| 部门树节点显示员工数徽标 | 不显示 | `DepartmentTreeResponse` 无 `employeeCount` |
| 企业列表显示部门数 / 在职人数 | 不显示 | `OrganizationResponse` 无统计字段（仅详情接口有） |
| 接受邀请页展示企业名称 / 邀请人 / 过期时间 | 仅展示令牌并要求填写账号标识 | 后端无按 token 查询邀请详情的接口（决策 D27） |
| 企业详情 4 个 Tab | 增加「邀请」为第 5 个 Tab | 后端已有 invitations 子资源 |

### 未完成事项

**前后端未联调实测**：本轮只跑了前端单测与静态检查，未启动后端做端到端联调。

---

## 五、未完成事项

### M01 待补

| 项 | 说明 |
|---|---|
| 权限判定 | `PermissionChecker` 的实现归 M03 IAM，当前接口已声明但无判定逻辑；前端按钮显隐只是体验优化，不是安全边界 |
| 审计落库 | `AuditEventPublisher` 当前为日志兜底实现，落库归 M05 Audit |
| 用户存在性校验 | 添加成员时暂未校验用户是否存在于 IAM（M03 交付后接入 Facade） |
| 租户上下文缓存 | 设计文档规划的 Redis 缓存与失效策略尚未实现。**刻意推迟**：当前无调用方（M02/M03 未建），且该缓存会承载访问控制判定，在无真实调用方时引入会平添陈旧风险 |
| 登录与操作人 | 当前无登录流程，操作人统一解析为 `anonymous`，待 M03 IAM |
| 前端权限判定 | 权限路由默认 `permissive`（`can()` 恒为 true），待 M03 IAM 落地后注入真实权限并切 `strict` |

### 全局

- `deploy/` 目录为空：docker-compose 暂未产出（用户决策，本地已有环境）
- E2E 主流程未实现：§49 的 E2E 从「登录」开始，依赖 M03 IAM，CI 中留 `workflow_dispatch` 占位
- CI 流水线已在 `.github/workflows/ci.yml` 落地（§50 顺序），实际运行需推送至 GitHub 触发

---

## 六、环境事实（本地开发）

| 服务 | 地址 | 说明 |
|---|---|---|
| PostgreSQL | 127.0.0.1:5432 | `postgres/postgres`；开发库 `nexora`，测试库 `nexora_test` |
| Redis | 127.0.0.1:6379 | 无密码 |
| Nacos 3 | 127.0.0.1:8848 | 控制台在 18080；默认关闭，用 `--spring.profiles.active=nacos` 开启 |
| 应用端口 | 8086 | 8080/8081 已被本地容器占用 |

来源：本机 `bigdata-major` 容器统一提供，**不需要另起 docker-compose**。

### 常用命令

```bash
# 后端：构建与测试（须显式指定 JDK 21）
cd backend && JAVA_HOME="E:/Jdk/jdk21" mvn -B clean install

# 后端：代码规范门禁（Checkstyle）
cd backend && JAVA_HOME="E:/Jdk/jdk21" mvn -B validate

# 后端：按分组跑测试（集成测试默认走 Testcontainers；本地无 Docker 时回退本地库）
cd backend && JAVA_HOME="E:/Jdk/jdk21" mvn -B test -Dgroups=integration
cd backend && JAVA_HOME="E:/Jdk/jdk21" mvn -B test -Dgroups=architecture
cd backend && JAVA_HOME="E:/Jdk/jdk21" mvn -B test -Dgroups=integration -Dnexora.test.datasource=local

# 后端：启动（本机环境存在外来的 SERVER__PORT 变量会覆盖端口，需屏蔽）
env -u SERVER__PORT -u SERVER__HOST java -jar backend/Nexora_App/target/Nexora_App-0.0.1-SNAPSHOT.jar

# ⚠️⚠️ 上面这条**跑不起来** —— 必须先给主密钥（2026-10-06 实测补正）。
#    M10 的 SecretCipher 在主密钥缺失时 **fail-fast**（刻意的：「不会降级为明文存储」），
#    报「缺少主密钥：请设置环境变量 NEXORA_SECRET_MASTER_KEY（Base64 编码的 32 字节）」，
#    而它**发生在 bean 装配阶段** —— 堆栈很长，看不出「只是少一个环境变量」。
#    下面这条才是能跑起来的版本：
KEY=$(node -e "console.log(require('crypto').randomBytes(32).toString('base64'))")
env -u SERVER__PORT -u SERVER__HOST NEXORA_SECRET_MASTER_KEY="$KEY" \
  java -jar backend/Nexora_App/target/Nexora_App-0.0.1-SNAPSHOT.jar
#    ⚠️ 它不是秘密、也不保护任何真实数据（与 application-integration.yml 的测试密钥同理）；
#       生产的主密钥由运维注入，**绝不入仓库**。
#    ⚠️ 数据库也可用环境变量换：NEXORA_DB_NAME（默认 nexora）。
#       做端到端验证时**建议另开一个库**（如 nexora_e2e），既不动开发库也不动测试库；
#       空库时 NEXORA_IAM_BOOTSTRAP_ADMIN_PASSWORD 能让引导出的 admin 有一个**已知**密码。

# 前端：安装依赖、开发、构建
cd frontend && npm install
cd frontend && npm run dev      # http://localhost:5173，/api 自动代理到 8086
cd frontend && npm run build

# 前端：规范与测试
cd frontend && npm run lint && npm run format:check && npm run typecheck
cd frontend && npm run test
```

### 已知环境陷阱

1. **`SERVER__PORT` 环境变量会劫持后端端口**。本机 shell 中存在该变量（疑似 IDE 所设），
   Spring Boot 的宽松绑定会把它映射为 `server.port`，覆盖配置文件里的 8086。
   启动前需 `env -u SERVER__PORT`，或命令行加 `--server.port=8086`（参数优先级更高）。
2. **沙箱内存在 `http_proxy`**，本地端口会被代理拦截导致 502。
   本地联调时 curl 需加 `--noproxy '*'`。
3. **本地测试库 `nexora_test` 会跨运行保留状态**。容器模式（默认）每次都是全新的空库，
   本地模式（`-Dnexora.test.datasource=local`）不是。**一旦权限点目录发生变化
   （新增模块、新增 `@RequiresPermission`），旧库里的内置角色模板不会补上新权限点**，
   启用权限拦截后表现为集成测试大面积 403 `缺少权限 …`（见 O-13）。
   处理办法：清空 `nexora_test` 的 8 个逻辑 Schema（`public` / `core` / `audit` /
   `organization` 归属 `core`，完整清单见各模块迁移脚本的 `CREATE SCHEMA`）后重跑，
   下次启动会从零迁移并重新建立内置角色。

---

## 五、M03 Nexora_IAM

> 依据：实施文档 §13（M03 IAM）。设计文档：`docs/modules/Nexora_IAM/01-09`（2254 行）。

### 后端实现（已完成）

| 分层 | 内容 |
|---|---|
| 领域模型 | 7 个聚合（User / Role / Permission + 4 张关系表）、值对象、`IamErrorCode`（29 个错误码）、17 个领域事件。**菜单聚合已迁出**：菜单目录归 M04，本模块只保留 `MenuCode` 值对象作为关联键 |
| 领域服务 | `EffectivePermissionResolver`（有效权限展开，含继承）、`RoleInheritancePolicy`（防成环）、`PermissionGrantPolicy`（授权上限）、`DataScopeResolver`、`PasswordPolicy`、`LoginAttemptPolicy` |
| 持久化 | 7 实体 + Mapper + 仓储实现；`V300__iam_core_tables.sql`（原 8 张表）+ `V301__iam_role_menu_by_code.sql`（`iam_role_menu` 改按 `menu_code` 关联、删除 `iam_menu`） |
| 应用层 | 9 个命令/查询服务 + `IamQueryFacade` |
| API | 5 个 Controller（Auth / User / Role / Permission / UserRole）+ 21 个 DTO。菜单树接口已删除，改由 M04 的 `GET /api/v1/system/menus/tree` 提供 |
| 权限判定 | `PermissionCheckerImpl`（全平台唯一实现，拒绝时发 `PermissionDeniedEvent`）、`RequiresPermissionInterceptor` |
| 认证 | Sa-Token 1.46.0 会话 + Redis；BCrypt 密码散列 |
| 初始化 | `IamBootstrapInitializer`：扫描 `@RequiresPermission` + 本模块目录，幂等注册权限点；`BuiltInRoleProvisioner`：平台模板 + 新租户复制 |
| 事件订阅 | M01 `TenantCreatedEvent` → 建内置角色 + 分配 `TENANT_OWNER`；M02 `EmployeeResignedEvent` → 停用账号 |

### 关键设计决策

| 决策 | 选择 | 理由 |
|---|---|---|
| 是否引入 Casbin | 不引入 | 其 policy 模型表达不了「部门子树」数据范围；且会形成两套权限真相 |
| 权限点/菜单是否带 `tenant_id` | 不带 | 它们是代码契约的一部分，随发布更新；带租户会出现「同码不同义」 |
| 菜单目录归属（决策 D1） | 迁到 M04 System | 菜单是**平台元数据**而不是权限数据。原先 `iam_menu` 既存结构又存权限绑定，「图标/展示配置归 M04」这条边界无法落地——两处都存结构就是两个菜单真相 |
| 角色-菜单关联键 | `menu_code`（原 `menu_id`） | 菜单重建或换 id 不会打断已有角色配置。代价是失去外键保护，一致性改由写入时经 `MenuCatalogFacade` 校验编码存在来保证 |
| 数据范围挂在哪 | 挂在「角色分配」上 | 同一 `ORG_ADMIN`，A 企业只看本部门、B 企业能看全企业 |
| 数据范围是否由 IAM 生成 SQL | 否，只给快照 | 否则 IAM 要知道所有业务表结构，模块边界破裂 |
| 权限点如何注册 | 扫描 `@RequiresPermission` | 权限点定义权在业务模块，注解已是唯一声明位置 |

### 测试与验证

| 类型 | 数量 | 结果 |
|---|---|---|
| 领域单测（模块内） | 42 | 全绿 |
| 架构测试 | 10 条规则 | 全绿 |
| API 集成测试 | 11 | 全绿（含菜单编码替换 2 条） |
| 仓储集成测试 | 12 | 全绿 |
| 初始化器集成测试 | 7 | 全绿 |
| **全量** | **385** | **BUILD SUCCESS**（Core 17 / Tenant 19 / Organization 145 / IAM 42 / System 12 / App 150） |

覆盖重点：角色继承成环、有效权限展开（含企业隔离）、数据范围解析、授权上限、
登录失败锁定与到期自动解除、**响应不含密码散列**、权限拒绝发事件、跨租户隔离、
**角色菜单按编码全量替换（含不存在编码被拒）**。

### 编码阶段发现并修复的缺陷

1. **企业级权限过度授权**（由测试发现）：`UserRole.effectiveIn` 原把
   `organizationId == 0` 当通配，导致不带企业路径的接口把所有企业级权限算进来，
   `ORG_ADMIN` 能管理全租户用户。已收紧为「必须有企业上下文且匹配」。
2. **`TenantProvisioningService` 无人调用**：写好了却没有任何事件订阅者，
   租户创建后不会建立所有者分配。已由 `TenantCreatedListener` 接线。
3. **设计文档与 schema 冲突**：`06-event-contract.md` §3.1 原写「允许 userId 不存在时先建分配」，
   但 `iam_user_role.user_id` 的外键使其无法写入。已改为「查不到账号则跳过并记日志」。
4. **内置角色解析出的权限恒为空集**（启用权限拦截时才暴露）：`RoleRepositoryImpl`
   按 `tenant_id IN (tenantId, 0)` 让租户看得到平台内置角色，因此
   `BuiltInRoleProvisioner.ensureForTenant` 常被「已存在」短路，租户侧拿到的其实是
   **平台模板的角色 id**；而 `RolePermissionRepositoryImpl` 只按调用方 `tenant_id`
   查权限行（内置角色的权限行在 `tenant_id = 0`），于是任何内置角色都解析出空权限集。
   权限拦截关闭时完全不可见，一旦启用就表现为「所有用户全 403」。已改为
   「本租户已配置权限点的角色以本租户为准（保住 D16 裁剪语义），其余回退平台默认」。

### 权限拦截启用（2026-09-18）

原为待决事项 O-3，现已决策（见 `OPEN-DECISIONS.md` D-5）。按「先登录态、后权限点」两步落地：

| 步骤 | 改动 | 验证 |
|---|---|---|
| ① 登录态校验 | 新增 `AuthenticationInterceptor`（只认会话，不看请求头/请求体）；`IamWebConfiguration` 注册顺序为「模块守卫 → 企业上下文 → 登录态 → 权限点」；开关 `nexora.iam.authentication-required` 默认 `true`；白名单仅 `POST /api/v1/iam/auth/login` 与 `GET /api/v1/platform/ping` | 未登录访问任意 `/api/v1/**` 返回 401 `UNAUTHORIZED`；白名单接口可达（登录接口对不存在的账号返回 `IAM_INVALID_CREDENTIALS` 而非 `UNAUTHORIZED`） |
| ② 权限点校验 | `nexora.iam.permission-enforcement-enabled` 默认 `true`，`@RequiresPermission` 未通过返回 403 `FORBIDDEN` | 以 `TENANT_MEMBER`（无任何权限点）访问用户列表 → 403；以 `TENANT_ADMIN` 访问用户列表 → 200，但重置密码接口 → 403（粒度真实生效） |

配套改动：

- **测试夹具**：新增 `AuthenticatedApiIntegrationTest`（继承 `AbstractIntegrationTest`），
  经**真实登录接口**取会话令牌并自动附加到 `perform(...)`。授权走仓储直接落 `UserRole`，
  绕开 `RoleAssignmentCommandService` 的「先有权限才能授权」死循环。
- **补登录态的既有集成测试**：M01 `TenantApiIntegrationTest`（`PLATFORM_ADMIN`）、
  M02 `OrganizationApiIntegrationTest`（`TENANT_OWNER`）、M03 `IamApiIntegrationTest`
  （`TENANT_OWNER`，跨租户用例改为双会话）、M04 `SystemThemeApiIntegrationTest`
  （`TENANT_OWNER`）。角色按各模块的真实职责选取，**没有给测试用户配全权限**。
- **前端**：`resolvePermissionMode` 默认改为 `strict`；新增 `RequireAuth` 会话守卫，
  `idle/loading` 显示加载态、`anonymous` 跳登录页，避免会话恢复期误判为无权限而闪 403。
- **未改动**：租户来源仍由 `TenantContext` / `X-Tenant-Id` 承载（O-1 未决），
  本次只做「登录态存在性校验」；健康检查与 OpenAPI 文档不在 `/api/v1/**` 前缀下，不受影响。

启用过程中暴露的两个问题（都不是拦截本身的问题，但只有开启拦截才看得见）：

1. **Sa-Token 的 `SaManager` 是 JVM 级全局，与多上下文测试不兼容**。
   Spring 测试会在同一 JVM 里为不同配置（是否 `@AutoConfigureMockMvc`、是否
   `webEnvironment = NONE`）建立并先后停止多个 `ApplicationContext`；上下文停止后
   它的 `LettuceConnectionFactory` 进入 STOPPED 状态，而 `SaManager` 仍可能指向那个
   上下文的 `SaTokenDao`。表现是登录/鉴权抛
   `IllegalStateException: LettuceConnectionFactory has been STOPPED` → 接口 500，
   而不是断言失败，定位成本高。已在 `AuthenticatedApiIntegrationTest` 的
   `@BeforeEach` 里把会话存储重新绑定到当前上下文（生产只有一个上下文，不受影响；
   会话仍真实写入 Redis）。
2. **持久化的本地测试库（`nexora_test`）里内置角色模板的权限点是陈旧的**。
   平台模板在早期开发轮次建立，当时 `organization:*` / `system:config:*` 等跨模块
   权限点还不存在；`BuiltInRoleProvisioner` 刻意「已存在则跳过」，于是模板永久缺少
   这些权限点。拦截关闭时完全不可见，一启用就表现为 M01/M02/M04 的集成测试大面积
   403 `缺少权限 …`。**清空测试库重新迁移后 48 条相关用例全部通过**，确认是库状态
   而非代码问题。这也印证了 O-13：升级到含新权限点的版本后，已有内置角色不会自动获得
   新权限点。

### 未完成事项

| 项 | 说明 |
|---|---|
| 前后端联调 | 按用户要求暂不做 |
| M03 前端 | ✅ 已完成（登录 / 用户列表与详情 / 角色列表与详情 / 我的资料） |
| ~~权限拦截默认关闭~~ | ✅ **已启用**（2026-09-18，见 `OPEN-DECISIONS.md` D-5）。`nexora.iam.authentication-required` 与 `nexora.iam.permission-enforcement-enabled` 默认均为 `true`：未登录一律 401（白名单仅登录接口与存活探针），`@RequiresPermission` 未通过一律 403。M01/M02/M03/M04 的集成测试已补登录态（新增 `AuthenticatedApiIntegrationTest` 夹具）。**遗留**：租户来源仍由 `X-Tenant-Id` / `TenantContext` 承载，本次只做登录态存在性校验，待 O-1 拍板 |
| 部门移动/停用事件订阅 | 设计稿要求它们失效部门级数据范围缓存，但当前 `EffectivePermissionResolver` 每次直接查库、**尚未引入缓存**，订阅了也是空转。待引入缓存时一并补上 |
| `CurrentOperatorResolver` 三份副本 | D49 只完成了 Core 侧上提，M01/M02 模块内的旧副本尚未清理 |
| 登录期租户解析 | 设计稿的登录请求体只有 `username/password`，但登录名租户内唯一，故实现用 `X-Tenant-Id` 请求头承载租户——**需评审确认** |
| **角色配置页读菜单目录的权限** | 菜单树改从 M04 的 `GET /api/v1/system/menus/tree` 读取，该接口要 `system:menu:view`。目前只有 `PLATFORM_ADMIN` 与 `TENANT_OWNER` 持有它——而这两者正好是仅有的持有 `iam:role:manage`（能改菜单配置）的角色，因此**保存路径不受影响**；但只读角色（如 `TENANT_ADMIN` 持有 `iam:role:view`）打开该 Tab 会看到「菜单目录加载失败」。需要人工确认：是给只读角色补 `system:menu:view`，还是在该 Tab 上按 `iam:role:manage` 控制显隐 |
| 前后端联调 | 按用户要求暂不做 |

---

## 七、M04 Nexora_System

> 依据：实施文档 §14（M04 System）。设计文档：`docs/modules/Nexora_System/01-09`（2230 行）。
> 本轮是 M04 交付后的**契约收口**：修掉三处「契约与实现不一致」，并补齐主题的整条链路。

### 后端实现

| 分层 | 内容 |
|---|---|
| 领域模型 | 值对象 `MenuCode` / `ConfigKey` / `FlagCode` / `DictionaryCode` / `CustomFieldCode` / `ThemeCode` / `ThemeVariables`；聚合 `Menu` / `ModuleRegistration` / `SystemConfig` / `FeatureFlag` / `DictionaryType` / `DictionaryItem` / `CustomFieldDefinition` / `CustomFieldValue` / `CustomStatus` / `CustomTag` / `Theme` |
| 领域服务 | `ConfigResolver`：**全模块唯一的回落实现**，平台默认（`tenant_id = 0`）+ 租户覆盖 |
| 持久化 | 13 个实体 + Mapper + 仓储实现；迁移 `V400`–`V404`（V404 放宽配置键字符集以支持 kebab-case） |
| 应用层 | 12 个用例服务 + 本轮新增 `ThemeQueryService` / `ThemeCommandService` |
| API | 9 个 Controller（本轮新增 `ThemeController`）；权限点见 `05-permission-matrix.md` |
| 对外契约 | `SystemConfigFacade` / `FeatureFlagFacade` / `DictionaryFacade` / `CustomFieldFacade` / `MenuCatalogFacade` |
| 缓存 | 3 个 Cached 仓储装饰器 + `SysCacheInvalidationListener`（事件 → 缓存键的完整映射表） |
| 初始化 | `SystemBootstrapInitializer`：平台默认参数/开关、内置字典、默认主题、模块注册、菜单初始数据；幂等且**不覆盖已有值** |
| 模块启停 | `SystemModuleGuardInterceptor` 覆盖 `/api/v1/system/**`：停用后写操作 `MODULE_DISABLED`、读操作放行 |

### 本轮收口：三处契约与实现不一致

**1. 主题页没有后端 Controller —— 已补齐整条链路**

契约 §9 定义了 `GET /system/themes` 与 `PUT /system/themes/{themeCode}`，但后端此前只有
`ThemeEntity`、`core.sys_theme` 与启动时写入默认主题。本轮补齐：

| 层 | 新增 |
|---|---|
| 领域 | `ThemeCode`（编码值对象）、`ThemeVariables`（**白名单不变式**）、`Theme`（两级聚合）、`ThemeRepository`、`ThemeChangedEvent` |
| 应用 | `ThemeQueryService`（平台默认 ∪ 租户覆盖，同码租户优先）、`ThemeCommandService`（只覆盖已有主题，未知编码 `SYS_THEME_NOT_FOUND`） |
| API | `ThemeController` + `ThemeResponse` / `UpdateThemeRequest`；权限 `system:config:view` / `system:config:manage` |
| 持久化 | `ThemeRepositoryImpl` + `JsonbStringTypeHandler`（见下） |
| 初始化 | `ensureDefaultTheme()` 由裸 SQL 改回走仓储；菜单初始数据补 `system:themes` |

白名单是**主色 / 正文色 / 次要文字色 / 边框色 / 圆角**五个键，定义在
`ThemeVariables.ALLOWED_KEYS`，越界抛 `SYS_THEME_VARIABLE_NOT_ALLOWED`。
校验放在**值对象构造器**里而不是应用服务里：只要拿得到 `ThemeVariables` 就一定是白名单内的键，
不存在「某条写入路径忘了校验」的可能；读取侧同样过一遍，手工改库塞进去的越界键也不会被放行给前端
（那些值会被前端直接写进内联样式，放开等于任意 CSS 注入）。

**2. 契约文档与实现不一致（改文档）—— 已修正**

后端 `GET/DELETE /configs` 与 `PUT /feature-flags/{code}` 刻意不接受 `tenantId`
（防止跨租户越权），而契约 §4/§5 的示例仍带 `?tenantId=`。已修正为与实现一致，
并在 §1.2 写明原则、新增决策 D30：

> **租户一律取自服务端上下文（`TenantContext`），任何接口都不接受客户端指定 `tenantId`**
> ——查询参数、请求体、请求头都不行。

顺带修正的同类问题：

| 位置 | 问题 | 处理 |
|---|---|---|
| §4.1 / §4.3 / §5 | 示例带 `tenantId` 查询参数 / 请求体字段 | 去掉，并说明租户来源 |
| §1.2 | 交叉引用写成「见 §3.2」，实际内容在 §4.2 | 改为 §4.2 |
| §1.2 | 「写入显式指定 `tenantId`」与实现相反 | 改为「写入落到服务端上下文给出的租户」 |
| §5 | 响应示例缺 `description` | 补上并说明取值规则 |
| §6 | `PATCH/DELETE /dictionary-items/{itemId}` 未写必填的 `typeId` | 补上并说明理由 |
| §9 | 未标注 i18n / file-configs 接口尚未交付 | 明确标注「尚未交付」 |
| §9 | 主题一节只有一句白名单说明 | 重写为 §9.1：请求/响应形状、只覆盖不新建、白名单键表 |
| `07-ui-pages.md` §7 | 「恢复默认」按钮写成 `DELETE /configs/{key}?tenantId=x` | 去掉 `tenantId` |
| §12 | 新增 D30（租户来源）、D31（主题不支持任意 CSS） | — |

**3. `FeatureFlagResponse` 缺 `description` —— 已补齐**

领域模型 `FeatureFlag` 本来就有 `description`，但响应 DTO 没带出来，导致前端开关页
渲染不出设计稿（`07-ui-pages.md` §4.4）里的「说明」列。链路：`FlagResolution` 增加
`description` → `ConfigResolver` 填充 → `FeatureFlagResponse` 透出。
**取值规则与 `enabled` 同源**（租户级优先，未配置或说明为空时回落平台级）：
两者若各取一处，界面会出现「开关值来自租户、说明来自平台」这种自相矛盾的展示。

前端同步：`types.ts` 的 `FeatureFlag` 加 `description`；开关页恢复设计稿的列集合
（编码 / 说明 / 平台值 / 租户值 / 最终生效 / 操作），并**移除此前用来代替「说明」的「来源」列**
——它的信息已由「租户值」列的「未配置（继承平台）」与「最终生效」列表达。

### 顺手修掉的其它不一致

| 项 | 说明 |
|---|---|
| **自定义字段的 `jsonb` 写入实际是坏的** | `sys_custom_field_definition.options/validation` 是 `jsonb`，而 MyBatis 默认按 `varchar` 绑定 `String` 参数，PostgreSQL 拒绝隐式转换。**实测复现**：创建带选项的单选字段报 `column "options" is of type jsonb but expression is of type character varying`。已用同一个 `JsonbStringTypeHandler` 修复并补集成测试 |
| `ThemeChangedEvent` 有契约无实现 | `06-event-contract.md` §2 已定义，代码里没有。已补 |
| 前端导航有 `/system/themes`，后端菜单初始数据没有 | 已补 `system:themes` 菜单项（`system:config:view`） |
| `07-ui-pages.md` §4.4 的「说明」列渲染不出 | 见上（第 3 处） |

### 测试与验证结果

| 类型 | 数量 | 结果 |
|---|---|---|
| 领域单测（模块内） | 16 | 全绿（`ConfigResolverTest` 10 + `ThemeVariablesTest` 6） |
| 路由契约测试 | 2 | 全绿（期望路由表已含 §9 的两条） |
| 集成测试（新增） | 7 | 全绿（主题 HTTP 全链路 6 + 自定义字段 jsonb 往返 1） |
| 前端契约测试（新增） | 6 | 全绿（含「所有调用都不传 `tenantId`」） |
| **全量后端** | **398** | **BUILD SUCCESS**（Core 17 / Tenant 19 / Organization 145 / IAM 42 / **System 18** / **App 157**） |
| 前端全量 | **41** | `npm run test` 通过（原 35 + 新增 6） |
| 静态检查 | — | Checkstyle 0 error；lint 0 error（3 条既有 shadcn 警告）；typecheck / format:check / build 通过 |

主题的集成测试**必须跑真实数据库**：`sys_theme.variables` 是 `jsonb`，
`varchar` → `jsonb` 的绑定失败在单元测试与内存桩里永远看不见（M01 就是因此把同类列
从 `jsonb` 降成了 `text`）。因此新增 `JsonbStringTypeHandler`
（`setObject(..., Types.OTHER)`，不引用驱动私有类 `PGobject`）并写往返用例锁定。

### 未完成事项

| 项 | 说明 |
|---|---|
| 前后端联调 | 按用户要求暂不做；本轮只跑单测与静态检查 |
| 国际化 / 文件配置接口 | 契约 §9 已定义但**无 Controller**（契约中已标注「尚未交付」）。前端 `api.ts` 刻意不实现这两个调用 |
| 主题读缓存 | `06-event-contract.md` §5 给出映射 `ThemeChangedEvent → nexora:sys:theme:{tenantId}`，但主题读路径**尚未引入缓存**，因此 `SysCacheKeys` 与 `SysCacheInvalidationListener` 里刻意没加对应行（加了就是一行永不生效的死代码）。待主题读缓存落地时一并补 |
| `ThemeChangedEvent` 暂无订阅者 | 事件已按契约发布，但既无本模块缓存可失效、前端 SSE 推送也未实现（决策 D38 规划中） |
| 主题白名单未含「字号档位」 | `07-ui-pages.md` §4.7 提到「字号档位」，但设计基线（§7）只定了颜色与圆角，前端也没有对应渲染。开放一个没有渲染实现的变量，管理员改了看不到效果，比不提供更糟，故暂不开放 |
| 平台默认主题的 `created_by` | 默认主题改走仓储后不再写 `created_by`（原裸 SQL 写 `system`），与菜单/字典/参数等其它启动数据的处理一致（均为 `null`）。如需区分「系统写入」与「人工写入」，应统一在仓储层支持操作人，而不是只在主题一处特殊处理 |

---

## 八、M05 Nexora_Audit

> 依据：实施文档 §15（M05 Audit）、§4（模块化原则）、§36（数据库总体分区）、§38（ES 边界）、
> §57（Secrets）、§60（日志生命周期）。参考项目：1Panel / Harbor（§9 模块总表）。
> 本轮为**设计阶段**：产出 9 份设计文档，**未写任何 Java / TS 代码**，未改动已有文件（除本进度文档）。

### 设计文档

`docs/modules/Nexora_Audit/` 下 9 份，共 **3765 行**，标注 **116 项**待评审决策（D1–D116）：

| 文档 | 行数 | 重点内容 |
|---|---|---|
| `01-module-design.md` | 682 | 写入路径与可靠性、只增不改、租户与平台级隔离、敏感值二次防护、分区与索引特征 |
| `02-domain-model.md` | 464 | `AuditLog` / `AuditArchiveBatch` 两个聚合、脱敏与归一领域服务、只 append 的仓储 |
| `03-database-design.md` | 585 | `core.audit_log` 按月 RANGE 分区、3 个索引、敏感值库层 CHECK、归档批次表 |
| `04-api-contract.md` | 460 | 查询 / 详情 / 视角 / 统计 / 导出 / 归档接口；**明确声明不提供修改与删除接口** |
| `05-permission-matrix.md` | 249 | `audit:*` 四个权限点、平台级权限边界、M03 `IamPermissionCatalog` 必做改动 |
| `06-event-contract.md` | 344 | 端口 vs 领域事件的机制澄清、只订阅 `PermissionDeniedEvent`、防重复落库 |
| `07-ui-pages.md` | 331 | 6 个页面（审计/登录/高危/拒绝/平台级/归档）、详情抽屉、导出确认 |
| `08-reference-projects.md` | 215 | Harbor 领域模型 + 1Panel 信息架构（GPL-3.0，仅借鉴不复制）、一致性检查 |
| `09-test-plan.md` | 435 | 「不丢」的两条对立用例、分区裁剪 `EXPLAIN` 断言、不可变性的架构测试 |

### §15 业务范围（原文）

```text
登录日志 / 登录失败 / 操作日志 / 权限拒绝 / API 调用
高危操作 / SSH 命令 / 部署操作 / 文件操作 / 数据库查询
```

高危操作必须二次确认：删除服务器、重启服务器、删除容器、停止项目、回滚部署、删除制品、执行数据库查询。

### 与已有代码的对齐（设计基线来自实际代码，不是记忆）

| 事实 | 位置 | 对设计的影响 |
|---|---|---|
| 审计载体是 **Core 的端口**（同步方法调用），不是领域事件 | `Nexora_Core` `AuditEventPublisher` | 决定了写入路径的事务语义（D1） |
| 14 个命令服务已在调用 `CommandSupport.audit(...)` | M01–M04 | M05 **不改任何调用点**，只提供端口实现 |
| 端口用 `@ConditionalOnMissingBean` 注册兜底 | `NexoraCoreConfiguration` | M05 只需声明自己的 Bean，**Core 一行不用改** |
| `AuditEvent.tenantId` 是 `String` 且**可为 null** | `AuditEvent` | 需归一为 `bigint`（无法解析 → `0` 平台级） |
| `AuditEvent` **没有 IP / traceId / operatorId** | `AuditEvent` | M05 侧补全（不改 Core 契约，决策 D3） |
| `success` 在 `CommandSupport.audit` 里**硬编码为 true** | `CommandSupport` | 落库映射为三态 `result`，`DENIED` 只来自事件订阅 |
| 权限拒绝**只发事件、不调审计端口** | `PermissionCheckerImpl.publishDenied` | M05 必须订阅 `PermissionDeniedEvent`（唯一订阅） |
| 仓库无任何分区表先例 | 全部迁移脚本 | M05 是第一个使用 `PARTITION BY RANGE` 的模块 |

### 最关键的设计决策

**D1｜审计写入用独立事务（`REQUIRES_NEW`），不是与业务共事务。**

`AuditEventPublisher` 是同步端口，调用点在业务 `@Transactional` 内。
真实代码里 `AuthCommandService.login()` 在记录「登录失败」后**抛异常回滚**——
若审计与业务共事务，**登录失败审计会随回滚一起消失**，而它恰恰是 §15 的第一类需求。
因此偏差方向被定为「**宁可多记，不可漏记**」：业务回滚不影响审计，审计失败降级到
`NEXORA_AUDIT` 结构化日志 + 指标 + 进程内事件（不依赖 DB，因为 DB 可能正是故障源）。

**D2｜只增不改靠「没有方法 + 没有列 + 架构测试」三层，不靠约定。**

仓储只有 `append` 一个写方法；表**没有 `updated_at` / `updated_by`**
（与 M01–M04 的通用约定刻意不同）；架构测试断言「仓储不得有 update/delete 方法」。
归档是唯一的删除手段，且走**分区 `DETACH`**（不是行级 `DELETE`），
由状态机强制「先校验再删」，并**自身产生审计记录**。

**D3｜M05 只订阅 `PermissionDeniedEvent` 一个事件，其余一律不订阅。**

M03/M04 的事件契约写着「M05 订阅本模块全部事件」——这与代码事实不符：
登录、改密、角色变更**已经**走了端口。若再订阅 `UserLoggedInEvent`，
同一次登录会落**两条**审计（`iam.auth.login` + `USER_LOGGED_IN`），
且「审计条数」指标永久翻倍。权限拒绝是唯一例外，因为它发生在**拦截器**里，
那里没有命令服务、拿不到 `AuditEventPublisher`。
**需要同步修正 M03/M04 的事件契约文档**（详见 `06-event-contract.md` §6.2）。

### 其它关键决策（摘要）

| 决策 | 选择 |
|---|---|
| Schema | `core`（与 M01–M04 一致；`core` 的 schema 注释已含「审计（M01-M05）」） |
| 迁移号段 | **V500–V599**，目录 `db/migration/audit/`（与 M03=V3xx、M04=V4xx 的分段约定一致） |
| 错误码 | `AuditErrorCode` 定义在本模块 `com.nexora.audit.domain`，不堆进 Core |
| 分区 | 按月 RANGE，**建 DEFAULT 分区兜底 + 非空告警**（不丢 > 整齐） |
| 索引 | **只建 3 个**（写入是常态、查询是例外，每个索引都是写放大） |
| 查询纪律 | **必须带时间范围，上限 90 天**，用错误码把分区纪律变成契约 |
| 敏感值防护 | 四层：应用脱敏（锚定键值形态）+ 截断 + **库层 CHECK** + 架构测试 |
| 脱敏边界 | 裸关键词「密码」与 `vault://` 引用**不脱敏**（过度脱敏会让 detail 信息量归零） |
| 租户隔离 | 接口**一律不接受客户端传 `tenantId`**（沿用 M04 决策 D30）；平台级查询另开受控接口 |
| 平台级审计 | `tenant_id = 0`；租户管理员不可见；平台方跨租户查询**自身留痕且标 `highRisk`** |
| 保留期 | Hot 180 天 / Archive ≥ 3 年（**需查证**，实施文档未规定审计保留期）；走 M04 两级配置 |
| ES | 第一阶段**不引入**；PG 为唯一权威，ES 第二阶段做只读副本（§38） |
| 数据范围 | **不接入**（`audit_log` 无 `organization_id`，且历史记录的部门归属无法正确反推） |
| 缓存 | **刻意不缓存**（冷路径 + 强一致：「刚发生的事查不到」是审计最常见的用法） |

### 需要同步修改的其它模块（编码时必做）

| 模块 | 改动 | 原因 |
|---|---|---|
| M03 `IamPermissionCatalog` | `PLATFORM_ADMIN` 补 `audit:`；`TENANT_LEVEL_CROSS` 补 `audit:log:view`；`TENANT_OWNER` 单独补 `audit:log:export` | 否则「权限点注册了但没人有」——管理员进不去审计页且**不报错**（M04 已踩过） |
| M03 `06-event-contract.md` §4 | 「M05 订阅本模块全部事件」→ 仅 `PermissionDeniedEvent` | 避免同一次登录落两条审计 |
| M04 `06-event-contract.md` §4 | 「M05 订阅本模块全部事件」→ **不订阅** | 同上 |
| M00 Core | **无需改动** | `@ConditionalOnMissingBean` 已支持替换兜底实现 |

### 未完成事项

| 项 | 说明 |
|---|---|
| 编码 | 本轮为设计阶段，**未写任何代码**，`backend/modules/Nexora_Audit/` 仍只有 `pom.xml` 与 `package-info.java` |
| 设计评审 | 116 项决策待评审；其中 D1（事务边界）、D2（Schema 归属）、D3（补全 `AuditEvent` 缺口的方式）为**阻塞项** |
| 前后端联调 | 未开始（无实现） |
| `STREAM` 通道 | API 调用 / SSH / 部署 / 文件 / 数据库查询审计**只定接口不实现**（无真实量级数据，不凭空造批量参数） |
| ES 检索副本 | 第二阶段（§38） |
| 对象存储归档 | 依赖 M19 Storage（P2，未交付）；第一阶段导出到本地/挂载路径 |
| 自动归档调度 | 只提供幂等运维脚本，未引入调度器（定时任务选型**需查证**） |

### 需查证事项（未编造，已标注）

| # | 事项 |
|---|---|
| 1 | **审计保留期数字**：§59 给的是监控数据、§60 给的是日志，**均非审计**。本稿按 §60 的 180 天上取为 Hot、按行业惯例取 Archive 3 年 |
| 2 | **§36 的 `audit` schema** 是否意味着「审计必须物理隔离」（独立备份/权限）？本稿选了 `core`（决策 D2） |
| 3 | **「API 调用」审计的范围**：§15 列了但未说明是全量还是采样。本稿默认关闭，由 Feature Flag 控制 |
| 4 | **定时任务选型**：§46 是否规划 Quartz / Spring Scheduling？影响归档调度 |
| 5 | **实际审计量级**：影响分区粒度（月 vs 天）与是否上 ES |
| 6 | **导出上限 100,000 行** 是否合理 |
| 7 | **`AuditContextFilter` 的顺序**：必须在租户/登录态解析之后，否则操作人与租户兜底解析取不到值 |
| 8 | **DB 账号是否可授予「无 DELETE 权限」**（不可变性的库层防线之一） |
| 9 | **`ck_audit_log_time_order` 的 5 分钟** 是否足以吸收集群时钟偏差 |
| 10 | **M12/M13 是否能在不写库的前提下处理 `AuditWriteFailedEvent`**（该事件的订阅方不得写库） |
| 11 | **`AuditEvent` 是否应改由 Core 扩展**（加 IP/traceId/operatorId）：本稿选 M05 侧补全，代价是 14 个调用点不动、收益是 Core 保持纯领域契约 |
| 12 | **§15 高危操作未二次确认时是否发事件**：若不发，`DENIED` 的这条来源第一阶段会缺 |

**查证结论（2026-09-17）**：上述 12 项已逐项查实，结论与依据见 `docs/modules/Nexora_Audit/10-open-questions.md`（另含 M05 正文另外 4 项标注）；其中 1 项为项目已规定、12 项为项目未规定需建议、2 项为代码现状、2 项查不到，并发现 3 处设计基于错误前提（含 1 处跨模块动作清单遗漏 M01/M02）。M05 各文档的「需查证」标注已改为指向该文档。

---

## 九、M06 Nexora_Project

> 依据：实施文档 §16（M06 Project）、§4（模块化原则）、§13（权限命名）、§44（URL 约定）、
> §49/§50（测试与门禁）、§52（DoD）、§57（Secrets）、§36（数据库总体分区）。参考项目：Plane（§9 模块总表）。
> 本轮为**设计阶段**：产出 9 份设计文档，**未写任何 Java / TS 代码**，未改动已有文件（除本进度文档）。

### 设计文档

`docs/modules/Nexora_Project/` 下 9 份，共 **6769 行**，标注 **155 项**待评审决策（D1–D152，含 D80a/D80b、D105a/b/c 三处子编号）：

| 文档 | 行数 | 重点内容 |
|---|---|---|
| `01-module-design.md` | 859 | 项目与组织的关系（数据范围判定依据）、模块边界与降级矩阵、审计清单与高危判定、需同步修改的其它模块 |
| `02-domain-model.md` | 844 | 7 个聚合、`ProjectMembershipPolicy`（项目角色唯一实现）、`ProjectVisibilityResolver`、12 个发布事件 / 4 个订阅事件 |
| `03-database-design.md` | 815 | **Schema 归属冲突的显式标注（D42，阻塞项）**、7 张表 DDL、部门快照列与 `varchar_pattern_ops` 索引、三种数据范围的执行计划 |
| `04-api-contract.md` | 817 | 27 个接口、`ProjectErrorCode` 全量错误码、降级响应形状、**明确声明不提供的接口**、接口与权限对照 |
| `05-permission-matrix.md` | 1007 | 11 个 `project:*` 权限点、**企业级角色在项目接口上恒不生效的代码级论证**、`DataScopeSnapshot` → 查询条件逐值映射、**治理者规则**、M03 必做改动 |
| `06-event-contract.md` | 632 | **审计走端口不走事件**的逐动作论证、M02 四个事件的订阅细节、**订阅方审计租户归属缺陷路径**、防环 |
| `07-ui-pages.md` | 711 | 8 个路由（含 §16 未列的 milestones/views）、`projectTabs` 贡献机制、空态与错误态、权限路由 |
| `08-reference-projects.md` | 340 | Plane（AGPL-3.0）**仅借鉴概念不复制代码**、**Plane 结论未经源码核对的显式声明**、与 M01–M05 的五处刻意差异 |
| `09-test-plan.md` | 744 | 数据范围六取值端到端、**部门路径前缀越权回归**、**并发「最后一个负责人」**、注解完整性架构测试、需补的其它模块测试 |

### §16 业务范围（原文）

```text
创建项目 / 项目归档 / 项目成员 / 项目角色 / 项目状态 / 项目标签 / 项目视图
项目看板 / Sprint-Cycle / Milestone / 项目时间线 / 项目文档入口 / 项目统计
```

核心实体：`project` / `project_member` / `project_role` / `project_label` / `project_cycle` / `project_milestone` / `project_view`。
前端页面：`/projects`、`/projects/:id/{overview,board,issues,cycles,members,settings}`。参考 Plane。

### 与已有代码的对齐（设计基线来自实际代码，不是记忆）

| 事实 | 位置 | 对设计的影响 |
|---|---|---|
| **`OrganizationContextInterceptor` 只匹配 `^/api/v1/organizations/(\d+)(/|$)`** | M03 `infrastructure` | 项目接口上 `OrganizationContext.get()` **恒为 0** → 企业级角色（`ORG_*`）**不参与** `project:*` 判定（D2） |
| **`UserRole.effectiveIn` 对 `ORGANIZATION` 作用域要求 `organizationId > 0`** | M03 `domain.model` | 给 `ORG_*` 授予 `project:*` 是**无效授予且不报错**（D74） |
| **`DataScopeResolver` 对租户级分配的 `DEPARTMENT_AND_SUB` 不做子树展开** | M03 `domain.service` | M06 必须落 `department_path` 快照列并做前缀匹配（D11） |
| **`DataScopeResolver` 把 `CUSTOM` 折叠为 `ALL`** | M03 `domain.service` | **权限放大风险**；`04-api-contract.md` 的 `PROJECT_DATA_SCOPE_UNSUPPORTED` 实际不可达（已记为需反馈 M03） |
| **`DataScopeSnapshot.selfUserId` 是 `Long`，`EmployeeSnapshot.userId` 是 `String`** | M03 / M02 `api` | `SELF` 数据范围的三个分支需归一为字符串比较（**需查证 Q2**） |
| **`IamPermissionCatalog` 已含 `audit:`（M05 改动已落地），无 `project:`** | M03 `infrastructure` | M06 的必做改动是补 `"project:"`（三处，见 `05-permission-matrix.md` §8.2） |
| **`IamPermissionCatalogTest` 的第四个测试只断言 `system:`，不检查 `project:`** | M00 `Nexora_App` 测试 | 「企业级角色不持有 `project:*`」这条约束**没有测试保护**（需补，见 `09-test-plan.md` §8 #1） |
| **`CommandSupport.audit` 内部取 `TenantContext.get()`（ThreadLocal），不提供显式 `tenantId` 参数** | Core `application` | 事件订阅方若调命令服务，审计会落到 `tenant_id = 0`（平台级）→ M06 的订阅方**只操作仓储**（D89） |
| **`AuditTenant.normalize(null)` → `(0, resolved = false)`** | M05 `domain.model` | 上一条的后果不会报错，只会「租户在审计页看不到」 |
| **仓库中未找到 `@EnableAsync`，也未引入 `spring-modulith-starter-core`** | 全局 | `@ApplicationModuleListener` 的 `@Async` 是否生效**需查证**（Q5）；M06 的设计**不依赖**该结论 |
| **迁移脚本在各模块自己的 `resources/db/migration/<模块>/` 下** | M01–M05 | M06 的迁移放 `Nexora_Project/src/main/resources/db/migration/project/`（V600–V602） |
| **`V1__init_schemas.sql` 已建 `project` schema，注释为「项目、需求、任务、缺陷、测试用例（M06-M09）」** | `Nexora_App` | 与任务说明「schema 用 `core`」**冲突**，见下「最关键的设计决策」 |
| **`application.yml` 已注册 `nexora.modules.project`（artifact / display-name / order = 60）** | `Nexora_App` | 前端 `projectModule.order` 必须取 60（与后端一致） |
| **`frontend` 的 `REGISTERED_MODULES` 是编译期数组** | `frontend/src/app` | 项目内 Tab 用 `FrontendModule.projectTabs` 贡献（与 `navItems` 同构） |
| **`EmployeeResignedListener`（M03）订阅 `EmployeeResignedEvent` 并调用自己的命令服务** | M03 `infrastructure` | M06 **不沿用**这个模式（会带出审计租户归属问题），差异理由见 `06-event-contract.md` §7.2 |

### 最关键的设计决策

**D2/D1｜项目可见性由「两个维度各管一段」决定，且企业级隔离不靠企业级角色。**

M03 的企业上下文来自 URL 正则匹配，`/api/v1/projects/**` 不匹配 → `OrganizationContext` 恒为 0 →
`UserRole.effectiveIn(tenantId, 0)` 对 `ORGANIZATION` 作用域返回 `false`。
因此**给 `ORG_*` 授予 `project:*` 是无效授予，而且不报错**。
本稿的落地是：**企业级靠 `project.organization_id`（数据范围过滤），部门/个人级靠成员关系快照**；
想表达「某企业管理员管本企业项目」，正确做法是**租户级自定义角色 + `ORGANIZATION` 数据范围**。
代价是「企业级角色直管本企业项目」第一阶段不支持——**这条必须在评审时被看见**（备选方案 B/C 见 `01-module-design.md` §4.1.2）。

**D78｜`ALL` 数据范围等同项目 `OWNER`（「治理者」规则）——本模块唯一的权限例外。**

不加这条会有**两处死锁**：① 租户管理员能看见项目、有全部权限点，但不是成员 → 改不了，也加不进自己
（加成员要求 `≥ OWNER`）；② 唯一负责人离职后（外部事件不可拒绝）项目变成 0 个 `ACTIVE OWNER` → 永久冻结。
规则只有一处实现（`ProjectMembershipPolicy`），且**治理者身份必须写进审计**（`detail.asRole = "GOVERNOR"`）+ `WARN` 日志 + 指标。

**D42｜Schema 归属：本稿用 `project`，与任务说明的「用 `core`」冲突（阻塞项）。**

事实来源优先：`V1__init_schemas.sql` 明确为 M06–M09 预留了 `project` schema
（`core` 的注释止于 M05），§36 的 schema 建议示例也是 `project.project` / `project.task` / `project.issue`，
M05 也遵循了「按注释归属」的先例。**因此本稿选 `project`**，并在 `03-database-design.md` §0 给出 A/B 两方案与代价。
**若评审坚持 `core`，改动范围仅限 schema 前缀与 V600–V602 的建表语句**（表名/列/索引/约束全部不变）。

### 其它关键决策（摘要）

| 决策 | 选择 |
|---|---|
| Schema | **`project`**（依据 §36 + V1 注释；与任务说明冲突，见 D42 阻塞项） |
| 迁移号段 | **V600–V699**，目录 `Nexora_Project/src/main/resources/db/migration/project/` |
| 错误码 | `ProjectErrorCode` 定义在本模块 `com.nexora.project.domain`，不堆进 Core |
| 对外契约 | `com.nexora.project.api`（标 `@NamedInterface("api")`）+ `com.nexora.project.domain.event`（标 `@NamedInterface("events")`） |
| 权限点 | **11 个**（读写分离 + 子资源分离，含独立的 `project:member:view`）；**不定义 `project:delete`**（无物理删除） |
| 项目角色 | **固定枚举 `OWNER`/`MEMBER`/`VIEWER`，不建表**（对 §16 实体清单的**有意偏离**，D9） |
| 权限判定 | 两级 AND：权限点（拦截器，403 `FORBIDDEN`）→ 可见性（404）→ 归档（409）→ 项目角色（403 `PROJECT_ROLE_INSUFFICIENT`）→ 乐观锁（409） |
| 数据范围 | **接入**（第一个真正接入的业务模块）；`department_path` 前缀匹配**必须带尾斜杠**（`/5/` vs `/50/` 越权） |
| 物理删除 | **不提供**，只提供归档（可逆） |
| 乐观锁 | **仅 `project` 表引入 `version`**（M01–M05 无先例；成员变更**不影响**该版本号） |
| 自定义字段 | 读走 M04 的 `CustomFieldFacade`（只读），**写需 M04 新增写入 Facade**（D5）；`entityType = "project"` |
| 审计 | 全部走 `CommandSupport.audit`（**16 个调用点**），**不订阅任何事件来落审计**（D90） |
| 高危动作 | 归档、转移负责人、移除成员、变更成员角色（4 个）；**「权限点风险等级」与「动作风险等级」分开**（转移负责人复用 `project:update`） |
| 菜单 | 走 Core 新增的 `MenuCatalogContributor`（D10），不往 M04 的 `INITIAL_MENUS` 里加 |
| 缓存 | **只缓存企业快照**（key `nexora:project:org:{tenantId}:{orgId}`）；列表/详情/数据范围**不缓存** |
| 跨模块统计 | **不做**（M06 不得依赖 M07/M08）；第二阶段由下游反向推计数 |
| 项目看板 / 项目时间线 | **不做**（属 M08 展示层）；`/projects/:id/board` 与 `/issues` 由 M08 通过 `projectTabs` 贡献 |
| 项目文档 | 只存**外部链接**（`project_doc_link`），不做文档存储（D6，**需查证**） |
| 自定义项目状态 | **不做**（M04 的 `sys_custom_status` 无 Facade、无取值存储，D7） |
| 前端侧栏项 | **只 1 项**（`/projects`）；项目内二级导航用顶部 Tabs（与 M05 的 6 项形成对比，理由见 `08-reference-projects.md` §5.1 #5） |

### 需要同步修改的其它模块（编码时必做）

| 模块 | 改动 | 原因 |
|---|---|---|
| M03 `IamPermissionCatalog` | ① `PLATFORM_ADMIN` 补 `"project:"`；② `TENANT_COMMON_CROSS` 补 `"project:"`；③ `TENANT_MEMBER` 由 `List.of()` 改为 `List.of("project:view","project:member:view")`。**`ORG_*` 一律不补** | 否则「权限点注册了但没人有」——管理员进不去项目页且**不报错**（M04/M05 已连续踩过）。① 会被 `IamPermissionCatalogTest` 拦住，②③ 是静默的 |
| M03 `05-permission-matrix.md` §4/§5 | 补「项目接口上企业上下文为 0，企业级角色不参与 `project:*` 判定」+「企业级隔离请用『租户级角色 + `ORGANIZATION` 数据范围』」 | 否则使用者会反复踩「配了 `ORG_ADMIN` 却不生效」且无从排查 |
| M03 `IamPermissionCatalogTest` | 第四个测试扩展为「企业级角色不持有 `system:*` **与 `project:*`**」 | 现有断言只查 `system:`，§4.4 的约束**没有测试保护** |
| M03 `DataScopeResolver` | 修 `CUSTOM` 折叠为 `ALL` 的**权限放大**问题（实现取值语义或在授予时拒绝）+ 修正 `DataScopeSnapshot` 的 Javadoc（「已展开」与实现不符） | 已确认的两处「文档/实现不一致」，前者是**放大**（危险） |
| M00 `Nexora_Core` | ① 新增 `com.nexora.core.module.MenuCatalogContributor`；② 上提 `JsonbStringTypeHandler` 到 `com.nexora.core.persistence`；③ **建议**给 `CommandSupport.audit` 增加显式 `tenantId` 重载 | ① 菜单动态注册；② `project_view.filter_json` 需要 `jsonb` 绑定；③ 非 HTTP 线程的审计无法落到正确租户 |
| M04 `SystemBootstrapInitializer` | 注入 `List<MenuCatalogContributor>`，合并各模块贡献的菜单 | 避免 M04 成为全平台菜单清单的中心 |
| M04 `com.nexora.system.api` | 新增**自定义字段写入** Facade | M06 需要一条合规的取值写入路径（否则前端直连会绕过项目角色） |
| M04 `JsonbStringTypeHandler` | 迁移到 Core 后删除 M04 侧副本，改为引用 Core 版本 | 避免两份实现 |
| M04 / M03 / M02 的 `06-event-contract.md` §4（§3） | 「`Nexora_Audit` (M05) 订阅本模块全部事件」→ **不订阅** | 避免后续模块照抄「发事件就算审计」（M05 已提出，尚未落地） |
| M02 `06-event-contract.md` §2.2/§2.5 | `DepartmentMovedEvent` / `EmployeeDepartmentChangedEvent` 的订阅方**追加 M06 Project** | M02 的契约漏登记 M06（`DepartmentMovedEvent` 漏了会导致 `department_path` 前缀失效 → 可见性错位） |
| M02 `06-event-contract.md` §2.1 | `OrganizationDisabledEvent` 的 M06 用途由「该企业下项目标记不可用」改为「**失效企业名缓存**」 | M06 的实际处理**不改项目状态**（已有项目保持可读） |
| M02（改进项，非阻塞） | ① `DepartmentMovedEvent` 载荷增加 `oldPath`/`newPath`；② 新增批量员工查询接口；③ 明确 `EmployeeSnapshot` 是否含部门 id 与 `path` | ① 让 M06 不必用 `LIKE '%/<id>/%'`（无法走索引）；② 快照刷新与对账避免 N+1；③ **M06 编码阻塞项** |
| M05 | **无需改动** | M06 的审计走端口，M05 不需要认识项目 |
| M07 / M08 / M09 | 交付时通过 `com.nexora.project.api` 引用项目；前端通过 `FrontendModule.projectTabs` 贡献项目内 Tab | 依赖方向正确 |

### 未完成事项

| 项 | 说明 |
|---|---|
| 编码 | 本轮为设计阶段，**未写任何代码**，`backend/modules/Nexora_Project/` 仍只有 `pom.xml` 与 `package-info.java` |
| 设计评审 | **155 项**决策待评审；其中 **D42（Schema 归属）为阻塞项**，D2（企业级角色不可用）、D78（治理者规则）、D89（订阅方不调命令服务）为**需重点确认项** |
| 前后端联调 | 未开始（无实现） |
| 项目看板 / 项目时间线 | 属 M08 展示层，本阶段不做 |
| 跨模块项目统计 | 依赖方向禁止，本阶段不做（由 M07/M08 第二阶段反向推） |
| 项目文档存储 | 只存外部链接；实施文档是否规划文档/知识库模块**需查证** |
| 自定义项目状态 | 依赖 M04 补 Facade 与取值约定 |
| 模块禁用期间的快照对账 | **不做自动对账**（依赖 M02 的批量接口 + 自动修复会掩盖「事件投递失败」），改为启用时 `WARN` + 运维手册手工对账 |
| 自定义字段写入 | 依赖 M04 新增写入 Facade（`09-test-plan.md` 用例 176 会因它未实现而红——这是刻意的） |

### 需查证事项（未编造，已标注）

| # | 事项 | 影响 |
|---|---|---|
| Q1 | `CurrentOperatorResolver` 在 M06 接口上返回的是**数字字符串**还是登录名？ | `SELF` 数据范围用 `p.created_by = String.valueOf(userId)` 比较。若是登录名则**永不匹配**（创建者看不见自己刚建的项目） |
| Q2 | `EmployeeSnapshot.userId`（`String`）与 `DataScopeSnapshot.selfUserId`（`Long`）是否同一标识空间？ | 假设错误会让 `SELF` 数据范围**静默失效** |
| Q3 | M03 的权限点选择界面是否按作用域过滤（`ORGANIZATION` 作用域是否隐藏 `project:*`）？ | 决定「无效授予」是否有可见提示 |
| Q4 | `EmployeeSnapshot` 是否含部门 id 与 `department.path`？ | **M06 编码阻塞项**——部门快照刷新依赖它 |
| Q5 | `@ApplicationModuleListener` 的 `@Async` 是否生效（仓库无 `@EnableAsync`，也未引入 `spring-modulith-starter-core`）？ | 决定「订阅方审计落到平台级」这个缺陷是否存在；也影响 M03 的 `EmployeeResignedListener` |
| Q6 | M02 的 `EmployeeResignedEvent` / `DepartmentMovedEvent` 是否在**事务内**发布？ | `fallbackExecution = false` 时，事务外发布 → M06 的订阅**静默不生效** |
| Q7 | `OrganizationQueryFacade.findOrganization` 是否返回企业的**可用状态**？ | 「新建项目时校验企业未停用」依赖它 |
| Q8 | M02 是否已提供**员工列表 / 搜索**接口？ | 成员选择器无法实现 → 成员页不可用（当前 Facade 方法清单中**无**「按关键字搜员工」） |
| Q9 | M02 是否提供「当前用户可见的企业列表」接口？ | 列表页的企业筛选做不了（降级为「先不做」） |
| Q10 | `GET /projects/{id}` 的响应是否包含 `limits`（成员/视图/文档链接上限）？ | 前端的「上限」提示值来源（避免硬编码失真） |
| Q11 | 前端是否已有可复用的「表格 + 筛选栏 + 分页」组件？ | 若无，M06 需要先抽公共组件（会扩大工作量） |
| Q12 | M05 的 `SensitiveValueRedactor` 在哪个包？是否可跨模块复用？ | 决定 M06 的敏感值检测是复用还是自己实现（若在 `domain.service` 则架构测试会拦） |
| Q13 | 前端 E2E 的现有选型（Playwright / Cypress？） | 决定 `09-test-plan.md` §5 的 E2E 怎么写 |
| Q14 | 现有覆盖率门禁的具体数值与配置位置 | `09-test-plan.md` D143 |
| Q15 | `EmployeeDepartmentChangedEvent` 的 `SET_PRIMARY` 语义（一个员工能否属于多个部门？） | 决定「成员有多个部门时按哪个判定」 |
| Q16 | M02 是否提供批量员工查询接口？ | 决定快照刷新是逐行调还是批量；也决定禁用期对账能否实现 |
| P1–P6 | Plane 的 Module/Roadmap 职责划分、View 的 layout 取值与 filters 结构、Cycle 状态机、Label 是否跨项目、ProjectMember 角色枚举、项目内导航形态 | `08-reference-projects.md` §3.2 —— **本稿的 Plane 结论未经源码核对**（本地无 Plane 源码），编码阶段第一步必须克隆核对 |

**查证结论（2026-09-18）**：上述 Q1–Q16 ＋ P1–P6 ＋ M06 正文另外 9 处标注（共 **31 项**）已逐项查实，结论、依据（仓库路径+行号 / 官方文档 URL）与建议见 `docs/modules/Nexora_Project/10-open-questions.md`；其中 3 项为项目已规定、9 项为代码现状、7 项为项目未规定需建议、1 项查不到（P6，未核对 Plane 前端），并发现 **6 处设计基于错误前提**（**E1 最严重**：`05-permission-matrix.md` §14.2 的 F1 称 `CUSTOM` 折叠为 `ALL` 属权限放大，但 M03 已在核对当日 22:37 提交 `7091bbe` 改为 fail-closed 折叠为 `SELF`，该结论已失效；另有 E2 `spring-modulith-starter-core` 事实相反、E3 Plane 角色枚举来自二手资料且错误、E4 `EmployeeSnapshot` 无 `path`、E5 M03 无账号删除场景、E6 Plane 核对路径失效）。M06 各文档的「需查证」标注已改为指向该文档。

### 三处主动收缩（已明确标注，不是遗漏）

| # | 收缩项 | 理由 | 何时可恢复 |
|---|---|---|---|
| 1 | 自定义项目状态 | M04 的 `sys_custom_status` 只有定义、无 Facade、无取值存储 | M04 补 Facade 与取值约定后 |
| 2 | 项目文档存储 | 实施文档未规划文档/知识库模块（**需查证**） | 有文档模块规划后 |
| 3 | 跨模块项目统计 | M06 不得依赖 M07/M08（依赖方向） | M07/M08 交付后由它们反向推计数 |

> 第 4 处收缩见 `06-event-contract.md` §6.2：**模块禁用期间的数据一致性不做自动修复**
> （依赖未交付的 M02 批量接口，且自动修复会掩盖「事件投递失败」这个需要被看见的问题）。

---

## 十、M07 Nexora_Requirement

> 依据：实施文档 §17（M07 Requirement）、§9（模块总表：参考项目 Plane）、§4（模块化原则）、
> §13（权限命名）、§30/§36（数据库分区）、§44/§45（URL 与响应约定）、§49/§50（测试与门禁）、
> §52（DoD）、§53/§54（开源项目参考规则与参考项目）、§56/§57（数据隔离与 Secrets）。
> 本轮为**设计阶段**：产出 9 份设计文档，**未写任何 Java / TS 代码**，未改动已有文件（除本进度文档）。
> 开发顺序依据 AGENTS.md：**M06 之后是 M07**。

### 设计文档

`docs/modules/Nexora_Requirement/` 下 9 份，共 **9421 行**，标注 **140 项**待评审决策（D1–D140）：

| 文档 | 行数 | 重点内容 |
|---|---|---|
| `01-module-design.md` | 1291 | **需求可见性完全复用 M06 的代码级论证（D2）**、层级结构（3 层 + 物化路径）、状态机与「先校验后副作用」、**Schema 归属冲突（D43，阻塞项）**、19 个审计动作与 7 个高危判定 |
| `02-domain-model.md` | 1519 | 5 个聚合、**`RequirementPath`（尾斜杠环检测）**、**8 态状态机（16 条合法边 / 48 种非法组合）**、四眼原则、15 条不变式、7 个领域服务、12 个发布事件 / **0 个订阅** |
| `03-database-design.md` | 1134 | **§0 Schema 归属冲突的显式标注**、V700–V702、6 张表 DDL、**不建 `organization_id` 的论证**、`requirement_seq` 编码序列（`ON CONFLICT DO UPDATE ... RETURNING`）、**自检发现缺失的 `idx_requirement_tenant_status`** |
| `04-api-contract.md` | 1529 | **31 个接口**、41 条 `RequirementErrorCode`、**「一个动作一个端点」的 9 个流转接口**、降级响应形状（含 M06 自身不可用的降级方向）、`RequirementQueryFacade` + `RequirementSnapshot` |
| `05-permission-matrix.md` | 1142 | **15 个 `requirement:*` 权限点**、**§2 需求接口上企业上下文恒为 0 的代码级论证**、**五层判定（能力→可见性→状态→身份→内控）**、**§7 M07 不解析 `DataScopeSnapshot`（含架构测试约束）**、M03 三处必做改动 |
| `06-event-contract.md` | 661 | **审计走端口不走事件**的逐动作论证、**§3.3 诚实说明「当前几乎没有订阅方」**、12 个事件载荷的四条禁令、**订阅 0 个（逐个分析为什么不订阅）** |
| `07-ui-pages.md` | 912 | 6 个页面、`projectTabs` 贡献（**`order: 20` 是 M06 已预留的**）、**D103 阻塞项：项目内路由无法贡献**、四个二次确认、五个特有错误态 |
| `08-reference-projects.md` | 458 | **Plane 没有「需求」实体（§0.2）**、**不重复 M06 已完成的 Plane 源码核对**、**P7–P11（Issue 侧未核对）**、**§3.3 兑现并推翻 `01-module-design.md:301` 的一处引用** |
| `09-test-plan.md` | 775 | **状态机 64 种组合穷举（合法 16 / 非法 48）**、**§2.9「先校验后副作用」的顺序测试**、path 前缀与环检测最小完备集、编码序列并发、**索引元数据断言**、E2E 收缩为「登记在案」 |

### §17 业务范围（原文）

```text
新建需求 / 需求模板 / 需求提交 / 需求评审 / 需求驳回 / 需求确认 / 需求拆解
需求优先级 / 需求负责人 / 需求截止时间 / 需求关联项目 / 需求关联任务
需求关联测试用例 / 需求变更记录 / 需求评论 / 附件
```

原文开篇一句：**「这是『企业内部需求发布』模块。」**
核心实体（本稿）：`requirement` / `requirement_comment` / `requirement_attachment` / `requirement_change_log` / `requirement_template`（+ `requirement_seq` 编码序列）。
状态（§17 原文）：`DRAFT / SUBMITTED / REVIEWING / REJECTED / APPROVED / IN_PROGRESS / DONE / CANCELLED`。
核心关系（§17 原文）：`Requirement ├── Project / Task / Issue / TestCase`。参考 Plane。

### 与已有代码的对齐（设计基线来自实际代码，不是记忆）

| 事实 | 位置 | 对设计的影响 |
|---|---|---|
| **`V1__init_schemas.sql` 里根本没有 `requirement` schema**；其 `project` 注释明确写「项目、**需求**、任务、缺陷、测试用例（M06-M09）」，`core` 注释止于 M05；§36 的 schema 建议示例也无 `requirement` | `Nexora_App` | 与任务说明「schema 用 `requirement`」**冲突** → 本稿按事实写 `project`，记为**阻塞决策 D43**（与 M06 的 D42 同源） |
| **`application.yml` 已注册 `nexora.modules.requirement`（artifact / display-name / order = 70）** | `Nexora_App` | **无需改配置**；前端 `requirementModule.order` 必须取 70 |
| **`ProjectQueryFacade` 的 Javadoc 明确「本门面刻意不做可见性（数据范围）过滤」** | M06 `api` | M07 **无法自己实现可见性**（拿不到 `project_member` 表）→ 要求 M06 **新增 `ProjectVisibilityFacade`**（这是 M07 对 M06 的唯一硬依赖） |
| **`ProjectVisibilityResolver` 的注释指出「M06 的部门列是 `project_member.department_id`，而 M07 的会是别的列」** | M06 `domain.service` | M07 **不解析 `DataScopeSnapshot`**（D2）；架构测试断言 `com.nexora.requirement` 包下不引用它 |
| **`ProjectAccessGuard` 的五步顺序（权限点 403 → 可见性 404 → 归档 409 → 项目角色 403 → 乐观锁 409）不可调换** | M06 `application` | M07 **沿用同一骨架**，并在其中插入两层：**④ 需求状态**（409，在项目角色之前——M05 的教训）与 **⑥ 四眼原则**（403，在项目角色之后——内控是最后一层）。M07 的写操作因此是 **7 步**，且「④ 在 ⑤ 之前」「⑥ 在 ⑤ 之后」各有一条回归测试 |
| **`IamPermissionCatalog` 已含 `audit:`（M05）与 `project:`（M06），无 `requirement:`** | M03 `infrastructure` | M03 的必做改动是补 `"requirement:"`（**三处**，见 `05-permission-matrix.md` §8.2）；`ORG_*` 一律**不补** |
| **`CustomFieldWriteFacade.replaceValues(...)` 已交付（M06 当时争取的）** | M04 `api` | **M07 无需再要求 M04 改动**（与 M06 交付时不同）——这是「先做 M06 再做 M07」的收益 |
| **`project-tabs.ts` 的注释原文：「`order` 留了间隔（10/30/40/60/70/90），给 M07 的 `requirements`(20) 与 M08 的 `board`(5) / `issues`(25) 留位——它们交付时不需要改本文件。」** | 前端 M06 | M07 的 `order: 20` **不是本稿自选的**，而是 M06 已预留的（`07-ui-pages.md`） |
| **`frontend/src/modules/project/routes.tsx` 的 `projects/:id` 子路由硬编码 6 条** | 前端 M06 | **Tab 能贡献、路由不能贡献**的不对称 → **D103 阻塞项**（「点了会 404」） |
| **`ModuleConfiguration` 必须显式指定 bean 名（否则 `ConflictingBeanDefinitionException`）** | M06 | M07 用 `requirementModuleConfiguration`，`proxyBeanMethods = false` |
| **`ModuleGuardInterceptor("project", ...)` 注册在 `/api/v1/projects/**`** | M06 `adapter.input.web` | M07 的项目内需求接口**先经过 project 守卫**：停用 M06 时该路径的写方法返回「项目模块已禁用」而不是「需求模块已禁用」 |
| **`Result` / `Degradation` / `PageResult`（上线分页类型，字段名是 `records`）** | Core `common` | M07 的**接口响应**用 `PageResult`（`records` / `page` / `pageSize` / `total`），与实施文档 §45 一致。⚠️ **2026-09-26 更正**：原文写「`PageSlice` 的字段名是 `items` 而非 §45 的 `records`」，**判反了**——`PageSlice` 是应用层内部类型、不是线上形状；真实是**两种形状并存**（列表 `records` / 嵌套集合 `items`）。见 `Nexora_Requirement/04-api-contract.md` §1.1 与 §14 的 D60 |
| **`ModuleArchitectureTest` 的平台核心反向依赖清单已含 `com.nexora.requirement..`** | M00 测试 | M07 只需新增 `RequirementArchitectureTest`，不必改 M00 的测试 |
| **`.github/workflows/ci.yml` 的 `e2e-smoke` 是占位 job**（`if: workflow_dispatch`，**不在 `needs` 链上**） | CI | §50 的门禁链**当前缺最后一环** → M07 的 E2E 收缩为「登记在案」（`09-test-plan.md` §5.2） |
| **项目未配置任何覆盖率门禁**（`backend/pom.xml` 无 JaCoCo；`frontend/package.json` 无 coverage） | 全局 | `09-test-plan.md` 的 `domain ≥ 90%` 是**建议值**，不是 CI 断言；M07 **不引入** JaCoCo |
| **CI 用 `-Dgroups=architecture` / `-Dgroups=integration` / `-DexcludedGroups=integration` 分三档跑** | CI | M07 的测试类**必须打对标签**，否则会被 CI 静默跳过 |

### 最关键的设计决策

**D2｜需求可见性「完全复用 M06」，M07 只消费、不实现——这是本模块最重要的决策。**

M07 的技术前提是：**它拿不到 `project_member` 表**（跨模块），因此**技术上无法**自己实现可见性。
而 AGENTS.md 的「同一规则只能有一个可信实现」在这里是硬约束：
若 M07 自己写一份可见性解析，就会出现**两份实现**，而两份实现分歧时
用户会看到「项目列表里有这个项目，但它的需求列表是空的」——**且两份实现各自都是「正确」的，
没有任何测试能发现分歧**。
本稿的落地是：M06 **新增 `ProjectVisibilityFacade`**（`visibleProjects` / `isProjectVisible`
+ `VisibleProjects(unrestricted, projectIds, truncated)`），M07 只调它；
并加**架构测试**断言 `com.nexora.requirement` 包下不引用 `DataScopeSnapshot`、
不存在类名匹配 `.*Visibility.*Resolver` 的类型（**防止「绕过 289 却重复实现」**）。
**代价**：M06 必须为此改代码（这是 M07 对其它模块的唯一硬依赖）。

**D5/D8｜状态机「不允许跳步」，但「先校验状态再产生副作用」必须被测试锁住——M05 踩过的坑。**

M07 的 8 态状态机共 **64 种有序组合**，其中**合法 16 条、非法 48 条**。
「不允许跳步」的精确表述是「**不允许绕过 `APPROVED` 直接进入执行态**」——
`SUBMITTED → APPROVED` 是**合法**的（跳过的只是过程状态 `REVIEWING`，**没有绕过任何校验**）。
与 M05 的分界线是：**跳步后是否还有未执行的校验**。
更关键的是**顺序**：M05 的问题是「先执行副作用再过状态机」，导致「跳步也能生效」。
本稿的落地是**双重保险**：① 应用层命令服务的 8 步顺序固定（校验在副作用之前）；
② 领域层对象自校验；③ **测试断言「失败后聚合未变 + 无事件 + 无变更集 + 无审计」**——
**只有断言「失败后状态未变」才能真正防住它**（`09-test-plan.md` §2.9 单列一节）。

**D43｜Schema 归属：本稿用 `project`，与任务说明的「用 `requirement`」冲突（阻塞项）。**

事实来源优先：`V1__init_schemas.sql` **根本没有 `requirement` schema**，
且其 `project` 注释明确写「项目、**需求**、任务、缺陷、测试用例（**M06-M09**）」，
`core` 的注释止于 M05，§36 的 schema 建议示例也无 `requirement`，
M06 也遵循了「按注释归属」的先例。**因此本稿选 `project`**，
并在 `03-database-design.md` §0 给出 A/B 两方案与代价。
**若评审坚持 `requirement`，改动范围仅限 schema 前缀与 V700–V702 的建表语句**
（表名/列/索引/约束全部不变）。

### 其它关键决策（摘要）

| 决策 | 选择 |
|---|---|
| Schema | **`project`**（依据 §36 + V1 注释；与任务说明冲突，见 D43 阻塞项） |
| 迁移号段 | **V700–V799**（V700 主表 + 编码序列 / V701 评论+附件+变更记录 / V702 模板） |
| 表数量 | **6 张**（`requirement` / `requirement_seq` / `requirement_comment` / `requirement_attachment` / `requirement_change_log` / `requirement_template`） |
| 错误码 | `RequirementErrorCode` 定义在本模块 `com.nexora.requirement.domain`（41 条），不堆进 Core |
| 对外契约 | `com.nexora.requirement.api`（标 `@NamedInterface("api")`）+ `com.nexora.requirement.domain.event`（标 `@NamedInterface("events")`） |
| 权限点 | **15 个**（读写分离 + 子资源分离）；**不定义 `requirement:delete`**（无删除接口）、**不定义 `requirement:transfer-owner`**（复用 `requirement:update`）、**不定义 `requirement:statistics:view`**（无统计接口） |
| 层级结构 | **3 层**（`EPIC`/`STORY`/`SUBTASK`，`depth` 0–2）+ **物化路径**（`/12/45/`，首尾斜杠）+ **禁止跨项目父子**；移动时同事务批量前缀替换 |
| 环检测 | `RequirementPath.isAncestorOf`（**带尾斜杠**，`/12/45/` 不是 `/12/450/` 的祖先）。与 M06 的 `department_path` 是**同一个坑、失败方向相反**（M06 误判→越权；M07 误判→拒绝合法移动） |
| 状态机 | 8 态固定枚举，**不允许跳步**（但 `SUBMITTED → APPROVED/REJECTED` 合法）；**先校验状态再产生副作用**（应用层 + 领域层双重保险） |
| 四眼原则 | **创建者不能批准自己的需求**；**治理者不豁免**（M07 独有的第五层）；唯一例外是「创建者已离职 + 二次确认 + 高危审计」 |
| 权限判定 | **五层判定**（能力 → 可见性 → 需求状态 → 身份 → **内控**），写操作展开为 **7 步**：① 权限点 403 → ② 可见性 404 → ③ 项目归档 409 → ④ 需求状态 409 → ⑤ 项目角色 403 → ⑥ 四眼原则 403 → ⑦ 乐观锁 409；**顺序不可调换**（每条顺序都有具体理由） |
| 数据范围 | **只消费、不实现**（与 M06 相反）；M07 不解析 `DataScopeSnapshot`（含架构测试约束） |
| 物理删除 | **不提供**，只提供取消（`CANCELLED`）——避免 M08/M09 的孤儿数据 |
| 乐观锁 | `requirement` 表引入 `version`；**乐观锁保护整行**（改不同字段也会冲突，已在文档中说明） |
| 编码 | 后端生成 `REQ` + 6 位序号（`requirement_seq` 计数表 + `ON CONFLICT DO UPDATE ... RETURNING`）；**前端无法指定** |
| 自定义字段 | 读走 `CustomFieldFacade`，写走 **`CustomFieldWriteFacade.replaceValues`（整体替换语义，已交付）**；`entityType = "requirement"` |
| 审计 | 全部走 `CommandSupport.audit`（**19 个动作，其中 7 个高危、4 个需二次确认**），**不订阅任何事件来落审计**；`detail` 含 `asRole`，**驳回理由不进审计** |
| 事件 | **发布 12 个、订阅 0 个**（M07 不存任何跨模块快照，所有跨模块信息都是查询时实时取） |
| 缓存 | **不缓存**（读路径带用户维度，缓存键会退化成按用户） |
| 菜单 | 侧栏 **1 项**（`/requirements`，需求池）+ 项目内 **1 个 Tab**（`order: 20`，M06 已预留） |
| 需求池 vs 项目内列表 | **同一份数据的两个视角**（不是两份数据） |
| 附件 | **只存 `storage_key`，不存 URL**（URL 会过期、事实分散） |
| 变更记录 | **结构化 `ChangeSet`**（字段级 before/after），不是 HTML 活动流；**与审计是两件事，都要做** |
| 需求 → 任务 | **不做自动转换**（跨模块写入违反边界）；§17 只要求「关联任务」 |
| 自定义状态 / 类型 | **不做**（§17 给了 8 态与固定类型；M04 的 `sys_custom_status` 无 Facade，M06 已确立同一判断） |

### 需要同步修改的其它模块（编码时必做）

| 模块 | 改动 | 原因 |
|---|---|---|
| **M06 `com.nexora.project.api`** | **新增 `ProjectVisibilityFacade`**（`visibleProjects` / `isProjectVisible` + `VisibleProjects(unrestricted, projectIds, truncated)`）+ 对应实现与测试 | **M07 对 M06 的唯一硬依赖**。M07 拿不到 `project_member` 表，技术上无法自己实现可见性；且 `ProjectQueryFacade` 的 Javadoc 明确「刻意不做可见性过滤」。**未提供则 M07 的集成测试全红** |
| **M06 `frontend/src/modules/project/routes.tsx`** | 为 M07 的项目内需求页提供挂载点（**引入「路由贡献」机制**，或加占位路由） | **D103 阻塞项**：`projectTabs` 已预留但子路由硬编码 → 「Tab 能贡献，点了会 404」。两种方案都需评审（`07-ui-pages.md` D103） |
| M03 `IamPermissionCatalog` | ① `TENANT_COMMON_CROSS` 追加 `"requirement:"`；② `PLATFORM_ADMIN.crossModulePrefixes` 追加 `"requirement:"`；③ `TENANT_MEMBER.crossModulePrefixes` 追加 `"requirement:view"`。**`ORG_*` 一律不补** | 否则「权限点注册了但没人有」——管理员进不去需求页且**不报错**（M04/M05/M06 已连续踩过） |
| M03 `IamPermissionCatalogTest` | 新增三条断言：① `TENANT_MEMBER` 持有 `requirement:view`；② `TENANT_ADMIN` 持有全部 15 个；③ **企业级角色（`ORG_*`）不持有任何 `requirement:*`** | 现有测试只断言 `system:`，不检查 `requirement:` → `05-permission-matrix.md` §4.4 的约束**没有测试保护** |
| M03 `DataScopeResolver` / `DataScopeSnapshot` | **M07 不需要改**（M07 只消费 M06 的门面）；但 M06 的核对发现 `CUSTOM` 已改为 fail-closed 折叠为 `SELF`，**M07 的文档按 `SELF` 写** | 避免沿用 M06 文档里已失效的表述 |
| M03 `05-permission-matrix.md` | 补「需求接口上企业上下文恒为 0，企业级角色不参与 `requirement:*` 判定」+「企业级隔离请用『租户级角色 + `ORGANIZATION` 数据范围』」 | 与 M06 同一处补充（两处必须一致，否则会出现两套说法） |
| M04 | **无需改动**（`CustomFieldWriteFacade` 已交付） | M06 已争取到该 Facade |
| M04 `SystemBootstrapInitializer` | 收集 `MenuCatalogContributor`（M06 已提出） | M07 的侧栏项通过贡献机制注册；若收集逻辑未实现，菜单不出现且**不报错** |
| M02 `OrganizationQueryFacade` | 需返回**员工离职状态**（M07 的四眼原则例外通道依赖它） | 若拿不到离职状态，「创建者已离职 + 治理者代批」这条唯一例外通道**无法实现** |
| M05 | **无需改动** | M07 的审计走端口，M05 不需要认识需求 |
| M08 / M09 | 交付时通过 `com.nexora.requirement.api` 引用需求；**不得反向** | 依赖方向正确（M07 不依赖 M08/M09） |

### 未完成事项

| 项 | 说明 |
|---|---|
| 编码 | 本轮为设计阶段，**未写任何代码**，`backend/modules/Nexora_Requirement/` 仍只有 `pom.xml` 与 `package-info.java` |
| 设计评审 | **140 项**决策待评审；其中 **D43（Schema 归属）为阻塞项**，**D103（项目内路由无法贡献）为阻塞项**；D2（可见性委托）、D5/D8（状态机顺序）、D9（四眼原则不豁免治理者）为**需重点确认项** |
| M06 的前置改动 | **`ProjectVisibilityFacade` 未交付** → M07 无法编码（这是刻意的顺序依赖） |
| 前后端联调 | 未开始（无实现） |
| E2E | **本阶段不做**（项目无 E2E 框架，CI 的 `e2e-smoke` 是占位）；3 条用例已登记在案（`09-test-plan.md` §5.2） |
| 覆盖率门禁 | 项目未配置 JaCoCo；`domain ≥ 90%` 是建议值，需作为**平台级基建**统一引入 |
| 需求 → 任务 | 不做自动转换（依赖 M08 提供 Facade） |
| 需求视图 / 需求标签 / 需求关联（同表） | 均**不做**（§17 未要求；M06 的标签是项目内私有的，需求若要标签需重新设计唯一性与权限） |

### 需查证事项（未编造，已标注）

> **编号规则**：本表按**来源文档**分组（各文档自己的 Q 编号），不做全局重编号——
> 避免出现「同一件事在三个文档里三个编号」。
> 各文档的「需查证」小节是**唯一可信来源**，本表只是索引。

| 来源 | # | 事项 | 影响 |
|---|---|---|---|
| `03-database-design.md` §12 | Q1 | M06 的 `JsonbStringTypeHandler` **是否已上提到 Core**（`com.nexora.core.persistence`）？ | 模板表的 `default_custom_fields jsonb` 需要它；若未上提，M07 **不能**引用 M04/M06 的 `adapter` 包内版本 |
| `03-database-design.md` §12 | Q3 | 附件上传的实际流程（前端直传对象存储 vs 后端中转）是否已确定？ | 决定附件表的 `upload_status` 状态机形状 |
| `03-database-design.md` §12 | Q4 | `requirement.tree.max-depth` 是否有业务上界？ | 库层 CHECK 写死了 `depth BETWEEN 0 AND 2`；**本稿的 3 层是设计选择**，需评审确认（D3） |
| `03-database-design.md` §10 | — | 实施文档**未规定租户规模** | 容量估算的依据（本稿按「单租户 10 万需求」估算） |
| `04-api-contract.md` §15 | Q1 | Core 的 `Result.failure(NexoraError, String)` **是否支持携带 `data`**？ | `REQUIREMENT_CHILDREN_NOT_DONE` 希望返回「哪几个子需求没完成」 |
| `04-api-contract.md` §15 | Q2 | `ModuleGuardInterceptor` 对 `PUT` / `PATCH` 的「是否安全方法」判定 | 决定项目内需求接口的写方法是否被守卫拦住 |
| `04-api-contract.md` §15 | Q3 | 前端 `Can` 组件是否支持「项目角色」维度？ | 若只支持权限点，M07 需另建 `RequirementRoleGuard`（与 M06 的 `ProjectRoleGuard` 同构） |
| `04-api-contract.md` §15 | Q4 | **M06 是否接受新增 `ProjectVisibilityFacade`**？ | **M07 的整个可见性方案的硬前置**——不接受则方案要重做 |
| `04-api-contract.md` §15 | Q5 | 附件上传流程（同 `03` Q3） | 同 `03` Q3 |
| `09-test-plan.md` §10 | Q2 | M06 的测试用 `@MockitoBean`（Spring Boot 4）还是 `@MockBean`？ | M07 集成测试里 stub `ProjectVisibilityFacade` 的写法（**同一问题不能有两套写法**） |
| `09-test-plan.md` §10 | Q3 | M06 的 `RouteRegistrationTest` 怎么写的？ | M07 沿用同一形态（用例 246） |
| `09-test-plan.md` §10 | Q4 | M02 的 `OrganizationQueryFacade.findEmployee` 是否返回**离职状态**？ | 四眼原则的例外通道能否实现（用例 35/38） |
| `09-test-plan.md` §10 | Q5 | `ProjectVisibilityFacade` 的形状与 `truncated` 的确切语义 | M07 的 10 条可见性用例全部依赖它（**当前不存在**） |
| `09-test-plan.md` §10 | Q6 | 审计 `highRisk` 参数在 M06 的实际调用里为 `true` 的动作数量与名称 | M07 的 7 个高危动作断言的参照（用例 299） |
| `09-test-plan.md` §10 | Q7 | M06 的集成测试里 `TenantContext` / `CurrentOperator` 是怎么设置的？ | M07 集成测试的租户上下文做法（**同一问题不能有两套写法**） |
| `01-module-design.md` | — | 项目归档后能否给需求加评论 / 附件？ | **本稿未明确**（`06-event-contract.md` D89 记录该缺口） |
| `01-module-design.md` | — | `requirement_seq` 的序号超过 999999 时的行为（扩展位数 / 抛错） | **本稿未定义该边界**（`09-test-plan.md` 用例 81 允许「调查型测试」） |
| `08-reference-projects.md` §3.2 | **P7** | Plane 是否有**独立的 Epic 实体**，还是只有 `Issue.parent` 自引用 + 可配置 `IssueType`？ | **直接决定 `01-module-design.md:301` 那句「与 Plane 的 Epic/Issue 两级 + 子 Issue 一致」是否成立**——若不成立，必须把「3 层」的理由从「与 Plane 一致」改为「本项目的主动收缩」 |
| `08-reference-projects.md` §3.2 | **P8** | Plane 的 `Issue.parent` 是否有深度限制、是否做环检测？ | 决定 M07 的 3 层上限与 `path.isAncestorOf` 环检测是「跟随」还是「收缩」 |
| `08-reference-projects.md` §3.2 | **P9** | Plane 的 `State` 的 `group` 取值集合、是否允许跨 group 直接跳转？ | 决定「不允许跳步但允许 `SUBMITTED → APPROVED`」这一判断是否有先例 |
| `08-reference-projects.md` §3.2 | **P10** | Plane 的 `IssueComment` 是否支持多级嵌套？ | 决定 M07 的「一级回复」是收缩还是跟随 |
| `08-reference-projects.md` §3.2 | **P11** | Plane 的 `IssueAttachment` 是存文件还是存链接？ | 决定 M07「只存 `storage_key`」的表述方式 |

**查证状态（本轮）**：**P7–P11 全部为【未核对】**——
M06 已于 2026-09-18 用一手源码核对了 **Project 侧**（P1–P6，路径 `apps/api/plane/db/models/`，分支 `preview`），
**Issue 侧未核对**。本稿**不重复 M06 已完成的核对**（同一份源码核对两次会产生两份可能不一致的结论），
只登记 M07 需要的 **P7–P11**，并在 `08-reference-projects.md` §3.2 给出「边界声明」：
**本文档中出现、但 P7–P11 未覆盖的 Plane 陈述，必须能被删掉而不影响任何决策**。
另：`08-reference-projects.md` §3.3 **显式承认 `01-module-design.md:301` 的那处引用是在未核对的情况下写的**，
并给出两种结论下各自需要改什么——**这是本稿主动暴露的一处「理由可能写错」的风险**（与 M06 的 E3/E6 同类）。
`03` / `04` 的 Q2 / Q5 与 M06 的核对结论一致（`ProjectSnapshot` 含 `organizationId`；M04 的配置支持 `NUMBER`）。

### 三处主动收缩（已明确标注，不是遗漏）

> 原文见 `01-module-design.md` §15。**三处都不是「做不完」，而是「现在做会做歪」。**

| # | 收缩项 | §17 原文 | 收缩理由 | 何时可恢复 |
|---|---|---|---|---|
| 1 | **需求关联任务 / 测试用例** | 「需求关联任务」「需求关联测试用例」 | 数据所有权在 M08 / M09；M07 依赖它们会让交付被未交付模块阻塞（§1、§3） | M08 / M09 交付后，由它们反向写入 `requirement_id` |
| 2 | **附件的文件存储** | 「附件」 | M19 Storage 未交付；只存元数据 + 外部对象键（`storage_key`，§4.4.2） | M19 交付后接入上传 / 下载 |
| 3 | **需求模板的正文结构** | 「需求模板」 | 正文结构属知识库范畴，实施文档未规划文档模块（M06 已查证） | 有文档模块规划后 |

> **第 4 处收缩见 `09-test-plan.md` §5.2**：**E2E 本阶段不做**（项目无 E2E 框架，
> CI 的 `e2e-smoke` 是占位 job 且不在 `needs` 链上）——3 条用例已登记在案，待平台引入 Playwright 后实现。
>
> **第 5 处收缩见 `09-test-plan.md` §6**：**覆盖率门禁不引入**（项目未配置 JaCoCo；
> 若引入应作为平台级基建统一引入，否则 M07 一套、其它模块一套）。

### 待查证项查证完成（2026-09-21，产出 `10-open-questions.md`）

**M07 的 P7–P11 与各文档「需查证」标注已全部查实**（Plane 用**一手源码**核对：分支 `preview`，commit `02c19e1`，未用二手资料）；**发现 4 处设计文档基于错误前提**（E1 Plane 无独立 Epic 实体，`01-module-design.md:301` 的「与 Plane 的 Epic/Issue 两级一致」不成立、P8 证实 Plane 的 `parent` 无深度限制即无限层 → 决策不变但理由须改为「主动收缩」；E2 `EmployeeSnapshot` **无 `INACTIVE` 取值、无 `resigned` 字段**（枚举为 `PENDING/ACTIVE/RESIGNED/DISABLED`，判定应写 `status == "RESIGNED"` 或 `!active`）——**`status` 是 `String`，写错编译通过、例外通道静默永不触发**；E3 **M06 无「项目改归属」能力**、`ProjectUpdatedEvent.changedFields` 不含 `organizationId` → 方案 B 的快照刷新无触发源；E4 `Result.failure` **硬编码 `data = null`** → D68 的「错误响应带 `data`」无法实现，建议改独立读接口）；**两个当时的硬阻塞项已由 M06 修复**（`07d3404` 交付 `ProjectVisibilityFacade`，签名与 M07 假设**逐字一致**；`599ab1c` 实现路由贡献机制解 D103，**M07 只需在自己的 `module.ts` 加 `projectRoutes`，不改 M06 文件**）；**D43 的 `project` schema 判断成立**（`V1__init_schemas.sql:11-12` 的注释逐字覆盖 M06–M09，且无 `requirement` schema）；**另注**：本文件上文「`routes.tsx` 子路由硬编码 6 条」与「M06 文档未补 `ProjectVisibilityFacade` 契约」两条状态已变化（前者已修复，后者代码已交付而 M06 文档仍待补）。结论与逐条来源见 `docs/modules/Nexora_Requirement/10-open-questions.md`。

---

## 十一、M09 Nexora_TestCase

> ⚠️ **本文件的章节编号有两处历史遗留错位**（2026-09-27 发现，**未擅自重排** ——
> 重排会让所有「见 PROGRESS §X」的交叉引用失效）：
>
> | 现象 | 说明 |
> |---|---|
> | **`## 五` 出现两次** | 第 293 行「五、未完成事项」与第 369 行「五、M03 Nexora_IAM」。**后者应为「六」，而其后的「六、环境事实」应为「七」** —— 但**环境事实被插在 M02 与 M03 之间**，重排会连带移动大段内容 |
> | **没有 M08 章节** | 模块章节从「九、M06」直接跳到「十、M07」。**M08 的进度只存在于 `INTEGRATION-CHECK-M08.md`，从未回写进本文件** |
>
> **本次新增的 M09 用「十一」**（接在 M07 的「十」之后），**不为 M08 预留空号** ——
> **凭空跳号会比暂时错位更难查**。M08 章节是否补写、整份编号是否重排，**建议单开一条待办**。

> 依据：实施文档 §19（M09 TestCase）、§4（模块化原则）、§13（权限命名）、§44（URL 约定）、
> §49/§50（测试与门禁）、§52（DoD）、§56（数据隔离）、§57（Secrets）、§36（数据库总体分区）。
> **参考项目：QA Studio**（§54 条目；**与 M06/M07/M08 的 Plane 不同**）。
> 本轮为**设计阶段**：产出 9 份设计文档（**10112 行**），**未写任何 Java / TS 代码**，
> **未改动任何上游模块的文件**（硬约束），只在本模块目录内新增文件。

### 设计文档

`docs/modules/Nexora_TestCase/` 下 9 份，共 **10112 行**：

| 文档 | 行数 | 重点内容 |
|---|---|---|
| `00-scope.md` | 501 | 模块边界（§19 的 15 项逐项归位）、**核心表是 8 张不是 9 张**、订阅数先定为 0、**从 M01–M08 继承的 15 条「必须避免」清单** |
| `01-module-design.md` | 1001 | 7 个聚合、模块边界与降级矩阵、审计清单、**§12.5 `JsonbStringTypeHandler` 上提 Core 的完整取舍分析**、需同步修改的其它模块 |
| `02-domain-model.md` | 937 | 7 个聚合、`TestCaseStatusPolicy`（4 态 / 16 组合 / 合法 6 非法 10）、`SuiteTreePolicy`（**M09 新增**）、`TestCaseVersionPolicy`（**M09 特有**）、10 个发布事件 |
| `03-database-design.md` | 1255 | 8 张表 DDL、迁移号段 **V900–V903**、**`test_case_version.snapshot` 的 jsonb 列**（本模块与 M07/M08 的关键差异）、`current_version_no` 与 `MAX(version_no)` 的一致性约束 |
| `04-api-contract.md` | 1912 | **34 个端点**、18 个权限点全量对照表、`allowedActions` 的 **13 个动作**、`TestCaseErrorCode` 全量错误码、降级响应形状 |
| `05-permission-matrix.md` | 1072 | **18 个 `testcase:*` 权限点**（三段命名）、§12.1 的 28 条权限自动化测试、§8 的 M03 必做改动清单 |
| `06-event-contract.md` | 811 | **发布 10 个、订阅 0 个**、**关闭两处上游承诺**（M07 §8.2 / M06 §3.2）、两处更正回写 |
| `07-ui-pages.md` | 889 | **4 个页面**（比 M07 的 6 / M08 的 5 都少）、20 个组件、**`ACTION_META` 的第 4 条硬规则**（13 个动作必须全部有条目）、**无项目内 Tab** |
| `08-reference-projects.md` | 503 | QA Studio（**AGPL-3.0，2026-09-27 一手核对**）、**P-REF-1～P-REF-10**、**§4.4 / §5.1 的平台级技术债分析** |
| `09-test-plan.md` | 1231 | 单元 ~78 / 集成 ~112 / 架构 ~26 / 前端 ~24；**§7 把 `00-scope` §5 的 15 条坑逐条落点**；**D165–D180** |

> ⚠️ **「共 10112 行」不是「9 份文档」的重复计数**：`ls` 与 `wc -l` 各核一次，两者一致。

### §19 业务范围（原文）

```text
测试项目 / 测试套件 / 测试目录树 / 测试用例 / 前置条件 / 测试步骤 / 预期结果
优先级 / 标签 / 用例状态 / 用例版本 / 附件 / 需求关联 / Issue 关联 / 项目关联
```

§19「核心表」是 **8 张**：`test_project` / `test_suite` / `test_case` / `test_case_step` /
`test_case_tag` / `test_case_version` / `test_case_link` / `test_case_attachment`。
（**不是 9 张** —— 编码时会多建一张表，故在此写明。）

**§19 明列「不实现」六项**：Test Runner / 自动化测试执行 / 测试环境 / 性能测试 / E2E 执行 / 结果采集。

### 与已有代码的对齐（**设计基线来自实际代码，不是记忆**）

| 事实 | 核对结果 |
|---|---|
| 模块是否已存在 | **骨架已建**：`backend/modules/Nexora_TestCase/`（`pom.xml` + `package-info.java`） |
| 是否已注册 | ✅ 三处全注册：`backend/pom.xml:53` 与 `:186`、`application.yml:149-151`（**order 100**） |
| Schema 归属 | **既有的 `project` schema**（**不新建 schema**）—— `V1__init_schemas.sql:11-12` 的注释逐字覆盖 M06–M09 |
| 迁移号段 | **V900–V903**（四个脚本），目录 `db/migration/testcase/` |
| `JsonbStringTypeHandler` | **Core 里没有**（`com.nexora.core.persistence` 无此类）；M04 / M06 / M07 / M08 **各一份** → M09 需要**第 5 份** |

### 最关键的设计决策

| 决策 | 选择 | 理由 |
|---|---|---|
| **订阅事件数** | **0 个** | M09 的跨模块数据**全部是「读时实时查询 + 写时校验」**，没有任何「需要被通知才知道」的状态。**这是判断，不是遗漏**（D7） |
| **`.jsonb` 列的处理** | `test_case_version.snapshot` **必须用 `JsonbStringTypeHandler`** | M04 已踩过「jsonb 列用 varchar 写 → PostgreSQL 静默拒绝 → 功能从交付起就是坏的」。**M09 是本项目第一个「有 jsonb 列且必须专门测它」的模块** |
| **套件删除是否级联删用例** | **不级联** —— 用例回到「未分组」 | 套件是**分类**不是**容器**。**登记 P-REF-1** |
| **池页的加载方式** | **两步加载（N+1 个 HTTP 请求）**，并发上限 5 | **明知的取舍**：① 调 M06 拿可见项目集合；② 对每个项目调 M09 拿测试项目。**不提供跨项目端点**（否则等于第二套可见性实现） |
| **套件树做拖拽（M08 看板不做）** | 做 | 判据：**「拖拽是否让用户能物理上做出后端会拒绝的操作」** —— M08 是「能」（状态机），M09 是「不能」（套件无状态机）。**不矛盾** |
| **`allowedActions` 与 `ACTION_META`** | **13 个动作必须全部有条目** | **M09 新增的第 4 条硬规则**（M08 只有 9 个且全是流转）。**漏配 = 该动作永远不显示，且不报错** |
| **页面数** | **4 个**（三种视图合并进「测试项目工作区」一个页面） | 理由是「套件的选择有状态」——树在左、表在右 |
| **P1 定位** | **M09 是 P1 里第一个「交付后立刻没有调用方」的模块** | 因此**契约测试是主要的替代质量保证手段**（`TestCaseQueryFacade` 形状守卫 + 前端契约测试） |

### 其它关键决策（摘要）

| 决策 | 选择 |
|---|---|
| Schema | **`project`**（既有 schema，不新建） |
| 迁移号段 | **V900–V903**，目录 `db/migration/testcase/` |
| 表数量 | **8 张** |
| 状态机 | **4 态**（`DRAFT` / `ACTIVE` / `DEPRECATED` / `ARCHIVED`），16 种有序组合，**合法 6 / 非法 10**；**两条拒绝规则有优先级**（终态先于无变化） |
| 权限点 | **18 个**（三段命名 `module:xxx:yyy`），含 `project:` / `suite:` / `tag:` / `link:` / `attachment:` 等子资源 |
| 端点 | **34 个** |
| 对外契约 | `com.nexora.testcase.api`（`TestCaseQueryFacade`，**无写方法**）+ `com.nexora.testcase.domain.event` |
| 事件 | **发布 10 个、订阅 0 个** |
| 审计 | 走端口，不走事件（与 M07/M08 同一判断） |
| 跨模块校验 | **双向 fail-closed**：关联需求时调 M07、关联任务时调 M08；**M09 是第一个同时向两个上游写入的模块** |
| 版本 | `test_case_version` **只追加、不可变**；`current_version_no` 与 `MAX(version_no)` 必须一致 |
| 「内容不变不发事件」 | **有三个落点**（04 §4.6 / 06 §5.1 / 版本策略），**含「不产生版本」** |
| 需求关联 / Issue 关联 | **单值外键**（`requirement_id` / `task_id`），由项目方拍板 |
| 附件的文件存储 | **只登记元数据**（与 M07/M08 同，M19 Storage 未交付） |
| 物理删除 | **不提供**，只提供归档 |
| 前端侧栏项 | **1 项**；**无项目内 Tab**（与 M07/M08 不同） |

### 需要同步修改的其它模块（编码时必做）

| 模块 | 改动 | 原因 |
|---|---|---|
| M03 `IamPermissionCatalog` | 追加 `"testcase:"` 前缀（`TENANT_COMMON_CROSS` / `PLATFORM_ADMIN.crossModulePrefixes` / `TENANT_MEMBER`）；**`ORG_*` 一律不补** | 否则「权限点注册了但没人有」—— 管理员进不去用例页且**不报错**（M04/M05/M06/M07 已连续踩过四次） |
| M03 `IamPermissionCatalogTest` | 新增断言：`TENANT_MEMBER` 持有 `testcase:view`、`TENANT_ADMIN` 持有全部 18 个、**企业级角色不持有任何 `testcase:*`** | 现有测试只断言 `system:` / `project:`，`testcase:` 的约束**没有测试保护** |
| M00 `Nexora_Core` | ① **建议上提 `JsonbStringTypeHandler`** 到 `com.nexora.core.persistence`（解 TD-2）；② 上提物化路径工具（解 TD-1）；③ 上提前端角色等级比较（解 TD-3） | 见 `ROADMAP.md` §5.5 的 TD-1～TD-5。**M09 交付设计时把「散落在注释里的技术债」提成了显式条目** |
| M07 `06-event-contract.md` §8.2 | 「建议 M09 订阅 `RequirementCompletedEvent`」→ **改为「M09 已明确不订阅」** | **M09 没有「回归测试」这个对象**（§19 明列不实现执行）；该能力**归 M13 或独立规则引擎** |
| M06 `06-event-contract.md` §3.2 | 「→ M09 测试用例：同上」→ **M09 不订阅（读时判定，非事件驱动）** | M09 的「容器归档 ⇒ 内容只读」是**写前查 `isProjectWritable` + 本地测试项目状态**，**通知方向反了**（M06 设计错误，不是 M09 的实现选择） |
| 实施文档 §54 | `QA Studio` 条目**补 `License`**（**AGPL-3.0**，2026-09-27 一手核对） | 条目缺 License 字段，后续模块无法判断可否参考 |
| M07 / M08 | **无需改动** | M09 通过 `RequirementQueryFacade` / `TaskQueryFacade` 只读引用，**不反向** |

> ⚠️ **M09 不改上游文件**（硬约束）。上表 M07/M06/§54 三项**已登记在 `CHECKLIST.md` 第二章之二**，
> 待评审后处理；**这不是 M09 的待办**。

### 未完成事项

| 项 | 说明 |
|---|---|
| 编码 | 本轮为设计阶段，**未写任何代码**，`backend/modules/Nexora_TestCase/` 仍只有 `pom.xml` 与 `package-info.java` |
| 迁移脚本 | `V900–V903` **未创建**（设计已定，见 `03-database-design.md`） |
| 前端模块 | `frontend/src/modules/testcase/` **未创建** |
| 权限点登记 | `IamPermissionCatalog` 的四处改动**未做** |
| 设计评审 | 决策待评审；**D165–D180 为本轮新增**；`05-permission-matrix.md` §12.2 的 9 条手工验证未做 |
| 前后端联调 | 未开始（无实现） |
| E2E | **本阶段不做**（项目无 E2E 框架，CI 的 `e2e-smoke` 是占位 job 且不在 `needs` 链上）—— 决策 **D165** |
| 覆盖率门禁 | 项目未配置 JaCoCo（与 M07/M08 同） |

### 需查证事项（未编造，已标注）

> 各文档的「需查证」小节是**唯一可信来源**，此处不重复转述；
> **M09 的 `10-open-questions.md` 未产出** —— 本轮为设计阶段，待查证项散在各文档的 Q 小节里。
> 与 M07/M08 的关键区别：**M09 的参考项目（QA Studio）已在 2026-09-27 用一手核对确认 License**，
> 但**功能细节未做逐条源码核对**（与 M06 的 Plane 核对深度不同，已在 `08-reference-projects.md` §1.3 声明）。

### 本轮发现并更正的两处「前文文档事实错误」

| # | 文档 | 原文 | 事实 | 根因 |
|---|---|---|---|---|
| 1 | `Nexora_TestCase/04-api-contract.md` §6 | 「**15 个权限点**」（§12 又引用了这个数字） | **18 个** | 那张表按**端点**列，而 `testcase:view` **一个权限点覆盖了 10 个端点** —— **「表的行数感」被当成了「权限点数感」**；且 **§12 引用了 §6 的数字，两处互相「确认」了一个错误值** —— **两处写同样的内容不构成交叉验证**（同一次抽取） |
| 2 | `Nexora_TestCase/02-domain-model.md` §12.2 | 「**已核实**：M07 / M08 都没有承诺 M09 订阅事件」 | **M07 承诺了三次**（第 71 / 227 / 597 行，最明确在 615 行）、**M06 也承诺了** | **只查了 M08（它确实没承诺），就认为另一份（M07）也是空的**。更正成本是**一条 `grep`** |

> **第 2 条的教训写进了 `09-test-plan.md` §7 坑 #15**：
> **更正一个判断时，要按「依赖的事实」去搜，而不是按「编号或原句」去搜** ——
> 因为漏掉的句式**既没提编号也没提原句**。
>
> 两处**均已在 `Nexora_TestCase/` 内更正完毕**（本轮的差异是「**性质**」：
> 这两处是**本模块文档内部**的错，已直接改；而上表的 M07/M06/§54 三项是**上游文件**，只能登记）。

---

### M09 设计文档交付（2026-09-27）

> ⚠️ **本节的位置说明**：`PROGRESS.md` 里**没有 M08 的章节**（历史上 M08 的设计与实现
> 分在多轮完成，其记录散在 `HANDOFF.md` 与 `OPEN-DECISIONS.md` 里）。
> **M09 的章节按时间顺序追加在本文件末尾**，而不是插在 M07 与 M08 之间
> —— **因为 M08 的章节不存在，插进去会造成「M07 → M09 → M08」的错乱顺序**。
> **M08 章节的缺失登记为文档待办**（见下方「未完成事项」第 4 条）。

> 依据：实施文档 §19（M09 TestCase）、§9（模块总表，参考项目 QA Studio）、
> §4（模块化原则）、§45（分页与响应形状）、§49/§50/§52（测试与门禁）。
> **本轮为设计阶段**：产出 **9 份设计文档**，**未写任何 Java / TS 代码**，
> 未改动其它模块的任何文件（除本进度文档 + `ROADMAP.md` + `CHECKLIST.md` 的同步）。

#### 设计文档

`docs/modules/Nexora_TestCase/` 下 9 份，共 **10112 行**：

| 文档 | 行数 | 重点内容 |
|---|---|---|
| `00-scope.md` | 501 | 模块边界（§19 的 6 项「不实现」逐条登记）、三项已拍板决策（D1–D3）、15 条继承的「必须避免」清单 |
| `01-module-design.md` | 1001 | 三层容器（M06 项目 → 测试项目 → 套件 → 用例）、与 M03/M06/M07/M08 的边界、**交付后无调用方**的处置（Facade 形状守卫） |
| `02-domain-model.md` | 937 | 4 个聚合（`TestProject` / `TestSuite` / `TestCase` / `TestCaseVersion`）、**4 态状态机（合法 6 / 非法 10）**、两层可写性判定（④a/④b） |
| `03-database-design.md` | 1255 | **10 张表**、V900–V903 四个迁移、**`snapshot` 是 jsonb**（与 M07/M08 的关键差异）、套件删除的「应用层两步走」 |
| `04-api-contract.md` | 1912 | **34 个端点 / 18 个权限点**、13 个 `allowedActions`、单值外键的两个关联端点、`TestProvider` 空接口 |
| `05-permission-matrix.md` | 1072 | **18 个权限点**（三段命名）、7 角色 × 18 权限点矩阵、`@RequiresPermission` 34 行全量对照、**M03 的四处必做改动** |
| `06-event-contract.md` | 811 | **10 个发布事件 / 0 个订阅**、**关闭 M07 与 M06 对 M09 的订阅承诺**、审计走端口不走事件（17 个审计动作） |
| `07-ui-pages.md` | 889 | **4 个页面**（比 M07/M08 都少）、**不贡献项目 Tab**、两步加载（池页的 N+1）、套件树做拖拽（与 M08 看板不做拖拽不矛盾） |
| `08-reference-projects.md` | 503 | **参考项目是 QA Studio**（不是 Plane）、License **AGPL-3.0**（一手核对）、`JsonbStringTypeHandler` 上提的取舍 |
| `09-test-plan.md` | 1231 | 单元 78 / 集成 112 / 架构 26 / 前端 24 个用例、**jsonb 往返必测**、15 条坑逐条落点 |

#### §19 业务范围（原文）

```text
测试项目 / 测试套件 / 测试目录树 / 测试用例 / 前置条件 / 测试步骤 / 预期结果
优先级 / 标签 / 用例状态 / 用例版本 / 附件 / 需求关联 / Issue 关联 / 项目关联
```

**核心表（§19 原文，8 张）**：`test_project` / `test_suite` / `test_case` / `test_case_step` /
`test_case_version` / `test_case_tag` / `test_case_link` / `test_case_attachment`。

**不实现（§19 原文，6 项）**：Test Runner / 自动化测试执行 / 测试环境管理 /
性能测试 / E2E 执行 / 测试结果采集。

> **本模块实际建了 10 张表**（比 §19 多 2 张）：`testcase_seq`（编码序列，M07/M08 同款）
> 与 `test_case_change_log`（变更记录，§19 未列但与 M07/M08 一致 —— 平台级约定）。
> **两张多出来的表都在 `03-database-design.md` §1 里写明理由。**

#### 与已有代码的对齐（设计基线来自实际代码，不是记忆）

| 事实 | 位置 | 对设计的影响 |
|---|---|---|
| **M09 的骨架只有 `pom.xml` + `package-info.java`** | `backend/modules/Nexora_TestCase/` | 与 M08 交付前同一形态（**骨架早就决定了它是独立模块**） |
| **模块已完全预注册** | `backend/pom.xml:53`（`<modules>`）、`:186`（dependencyManagement）、`application.yml:149-151`（`order = 100`） | **M09 不改 pom / application.yml**（§11.2 的「不需要改的」） |
| **`project` schema 的注释已覆盖 M09** | `V1__init_schemas.sql`（已应用的迁移） | M09 的表落在 `project` schema，**不新建 schema**，**不改 V1** |
| **`IamPermissionCatalog` 三处都没有 `"testcase:"`** | `IamPermissionCatalog.java` 的第 98–110 / 143–155 / 193–194 行 | **M09 必改三处**（`05-permission-matrix.md` §8.1） |
| **`IamPermissionCatalogTest` 有 4 条测试**，第 4 条（第 112–137 行）用 `noneMatch` 断言企业级角色不持有四个前缀 | `Nexora_App/src/test/java/com/nexora/iam/` | **M09 必扩展第 4 条**（加 `testcase:`）—— 否则「`ORG_*` 持有 0 个」无保护（§8.2） |
| **`JsonbStringTypeHandler` 已有 4 份副本** | M04 / M06 / M07 / M08 的 `infrastructure` 包 | M09 需要它（`snapshot`）→ **第 5 份**；`08-reference-projects.md` §5.1 给出上提 vs 复制的取舍 |
| **`CommandSupport` 在 `Nexora_Core`**（不在 `common/support/`） | `backend/Nexora_Core/.../application/CommandSupport.java` | M09 直接复用（二次确认 + 审计） |
| **`ModuleGuardInterceptor` 在 `Nexora_Core`** | `backend/Nexora_Core/.../module/ModuleGuardInterceptor.java` 第 79 行 | `isWriteRequest` 只放行 `GET`/`HEAD`/`OPTIONS`/`TRACE` → M09 的 `PUT`/`PATCH` 都会被守卫 |
| **M06 的 `project-tabs.ts` 没有给 M09 预留 `order`** | `frontend/src/modules/project/project-tabs.ts:11-12` | **M09 不加项目详情页 Tab**（若加则必须改 M06 的文件，违反硬约束） |
| **M07 承诺了「M09 订阅 `RequirementCompletedEvent`」；M06 承诺了「M09 订阅 `ProjectArchivedEvent`」** | M07 的 `06-event-contract.md` 第 71/227/597/**615** 行；M06 的 §3.2 | **M09 两处都拒绝**，并**指出 M06 那条的方向反了**（读时判定 vs 事件驱动） |

#### 最关键的设计决策

**D5｜状态机只有 4 个状态（本模块的一处主动收缩）。**

`DRAFT` / `ACTIVE` / `DEPRECATED` / `ARCHIVED`。**§19 的「用例状态」没有列具体取值**，
因此取值集合由本稿决定。**收缩的理由**：

- `DRAFT → DEPRECATED` **是非法流转**（不是遗漏）—— 理由：`DEPRECATED` 的语义是
  「**曾经生效过，现在过时了**」，一条从未生效的草稿**不能被称为「过时」**，
  它只能是「弃稿」（`DRAFT → ARCHIVED`）
- **没有 `REVIEWING`** —— 用例评审流是 §19 未列的能力（`00-scope.md` §1.2）
- **`ARCHIVED` 是唯一终态**，且**不可逆** —— 与 M07 的「不做物理删除」同一取舍

**D3｜用例 ↔ 需求 / 任务 的关联是单值外键（不是多对多关联表）。**

`test_case.requirement_id` / `test_case.task_id`。**理由**：多对多的唯一价值是
**覆盖率分析**，而 §19 不做执行与报表 → **多对多只会让「这条用例的主需求是谁」变含糊**。
**代价如实登记**：若将来 M13 要做覆盖率，`06-event-contract.md` §7.3 已给 M13 提了警告
—— **覆盖率不能实现成「给用例打标签」**（那会倒退成隐式的多对多）。

**`TestProvider` 是空接口（无实现）。**

按实施文档原样定义（**用户已拍板**）。处置方式（`00-scope.md` §3.6 D6）：
① Javadoc 显式写明「本阶段无实现，由 M19/M14 交付时实现」；
② **用测试断言它**（架构测试断言「没有实现类」+「没有调用方」）
—— **这样它的「空」是「被声明的、被检查的空」，而不是「被遗忘的空」**（O-37 的形态）。

#### 三处「与上游文档冲突」的判断（本轮的核心产出）

| 判断 | 结论 | 依据强度 |
|---|---|---|
| **M07 建议 M09 订阅 `RequirementCompletedEvent`** | **拒绝**。§19 明列不实现测试执行 → M09 **没有「回归测试」这个对象可以触发**；订阅后什么都不做「比不订阅更糟」。**转交 M13 或规则引擎** | 高 |
| **M06 把 M09 列为 `ProjectArchivedEvent` 的订阅方** | **拒绝，且指出这是 M06 的设计错误** —— M09 的「容器归档 ⇒ 内容只读」是**读时判定**（不是事件驱动的批量更新）；**通知方向反了**（不是 M06 推、M09 收，而是 M09 拉、M06 答）。M07 与 M08 也都不订阅（**M09 是第三方拒绝**） | 高 |
| **M09 订阅 0 个事件** | 与 M08 §4.3 逐字相同，且 M09 有**更强的理由**（本模块主动放弃执行能力） | 高 |

> **两处上游文档的更正已登记在 `CHECKLIST.md` 的「二之二」章节**
> —— M09 **不改上游文件**（硬约束），登记待评审。

#### 一处「与前后模块都不同」的事实：参考项目是 QA Studio

| 模块 | 参考项目 |
|---|---|
| M06 / M07 / M08 | **Plane**（§54 登记） |
| **M09** | **QA Studio**（§54 有独立条目、§19 的参考段也写它） |

**已一手核对**（2026-09-27，有网络）：QA Studio 的 License 是 **AGPL-3.0**
（与 Plane 相同 → **禁区没有新增**），核心特性含
`Hierarchical test suites and cases with full traceability`（与 M09 的套件树 + 追溯同构）。

> ⚠️ **顺带发现一处文档缺口**：**§54 的 `QA Studio` 条目没有列 `License`**
> （同页的 Plane / Spug / ToolJet 都列了）。**登记为文档待办**（见下方「未完成事项」第 5 条）。

#### 主动收缩（已明确标注，不是遗漏）

| # | 收缩项 | 收缩理由 | 何时可恢复 |
|---|---|---|---|
| 1 | **测试执行 / 结果 / 报告**（§19 的 6 项） | **§19 明列「不实现」**，且核心表清单里**没有任何 `*_run` / `*_result` 表**（两处一致） | 不在本项目范围（M19/M13/M14 各自的领域） |
| 2 | **附件的文件存储** | M19 Storage 未交付；只登记元数据（M07/M08 同） | M19 交付后 |
| 3 | **项目详情页 Tab** | M06 未预留 `order`（加则必须改 M06 的文件）；且语义上用例挂在「测试项目」而不是「项目」下 | 若评审要求，需 M06 预留 `order` |
| 4 | **用例的拖拽排序 / 看板** | §19 未列 | 无规划 |
| 5 | **用例评审流** | §19 未列（`TestCaseStatus` 不放 `REVIEWING`） | 无规划 |
| 6 | **E2E 自动化** | 平台无框架（CI 的 `e2e-smoke` 是占位 job，不在 `needs` 链上） | 平台引入 Playwright 后 |
| 7 | **覆盖率门禁（JaCoCo）** | 平台未配置；应作为平台级基建统一引入 | 平台统一引入后 |

#### 需要同步修改的其它模块（编码时必做）

| 文件 | 改什么 | 是否本轮已做 |
|---|---|---|
| `IamPermissionCatalog.java`（**三处**） | `TENANT_COMMON_CROSS` + `PLATFORM_ADMIN.crossModulePrefixes` 加 `"testcase:"`；`TENANT_MEMBER.crossModulePrefixes` 加 `"testcase:view"` | ❌ **编码时** |
| `IamPermissionCatalogTest.java`（**一处**） | 第 4 条断言的 `noneMatch` 加 `\|\| code.startsWith("testcase:")` | ❌ **编码时** |
| `frontend/src/app/module-registry.ts` | `REGISTERED_MODULES` 加 `testcaseModule` | ❌ **编码时** |
| `backend/pom.xml` / `application.yml` | **不需要改**（早就预注册了） | ✅ **确认无需改** |
| `V1__init_schemas.sql` | **绝不修改**（已应用的迁移；且 `project` 的注释本就覆盖 M09） | ✅ **确认不改** |
| `frontend/src/modules/project/project-tabs.ts` | **不改**（M09 不贡献 Tab） | ✅ **确认不改** |

#### 未完成事项

| # | 事项 | 归属 |
|---|---|---|
| 1 | **M09 的编码阶段**（后端全分层 + V900–V903 迁移 + 前端模块 + 权限点登记） | M09 编码任务 |
| 2 | **M09 的 34 项待评审**（P-PERM-1～12 / P-EVT-1～12 / P-UI-1～13 / P-REF-1～10 等） | 评审时确认 |
| 3 | **编码前检查项 11 条**（`09-test-plan.md` §10） | 编码前必做 |
| 4 | ⚠️ **`PROGRESS.md` 缺 M08 章节** —— 本节因此追加在末尾而非插在 M07 之后 | 文档待办 |
| 5 | ⚠️ **实施文档 §54 的 `QA Studio` 条目缺 `License`**（本稿已核对为 AGPL-3.0） | 文档待办 |
| 6 | ⚠️ **`CHECKLIST.md` 「二之二」的两处上游事件契约更正**（M07 / M06） | 评审后处理 |

#### 需查证事项（未编造，已标注）

**M09 的三份文档共有 42 项「需查证」，其中大部分已在设计阶段核对完成**（有网络访问）。
**编码前仍需核实的 11 项**见 `09-test-plan.md` §10，其中最关键的三项：

| # | 需查证 | 影响 |
|---|---|---|
| 1 | **QA Studio 的 P1（套件删除是否级联删用例）与 P3（用例版本的生成时机）** | `08-reference-projects.md` §7.1：**这两项若结论不同可能改设计** |
| 2 | **`IamPermissionCatalogTest` 第 4 条的当前行号与断言** | 行号会随改动漂移，编码前必须重新确认（`05-permission-matrix.md` §8.2 的落点） |
| 3 | **`JsonbStringTypeHandler` 的 4 份副本的实际位置** | `08-reference-projects.md` §5.1 的「上提 vs 复制」决策需要它 |

> **★ 本轮的证据基础比 M06/M07/M08 更强**：M06/M07/M08 的设计文档在撰写时**无网络访问**，
> 因此它们的 `08-reference-projects.md` 全部标注「未做一手核对」；
> **M09 本轮有网络** → **QA Studio 的 License 与功能清单是一手核对的**。
> **但数据模型与交互仍未核对**（仍按【中】/【需查证】标注）——
> **不能因为「查了 License」就把其余各项也标成已核对**
> （这正是本会话学到的「`grep` 命中后要回到原文确认它出现在什么位置」的同一纪律）。

---

### 交付记录（2026-10-01）

> 承接上文的设计阶段。**本轮为编码交付**：后端全层 + 前端模块 + 三层测试。
> 所有数字**实测**得到，不是转述。

#### 后端实现（175 个类）

| 分层 | 数量 | 内容 |
|---|---|---|
| `api` | 5 | `TestCaseQueryFacade` 等对外契约 |
| `domain/model` | 19 | 7 个聚合 + 值对象（`SuitePath` / `TestCaseCode` / `StepNo` / `ChangeSet` …） |
| `domain/service` | 6 | `TestCaseStatusPolicy`（4 态 / 6 合法边）、`TestSuiteHierarchyPolicy`（六项校验）、`TestCaseVersionPolicy`、`TestCaseCodePolicy`、`TestCaseLinkPolicy` |
| `domain/repository` | 10 | 9 个仓储接口 + `TestCaseSequencePort` |
| `domain/event` | 11 | 10 个事件 record + `package-info` |
| `application` | 17 | 守卫 / 写支撑 / 分页 + 7 个命令服务 + 6 个查询服务 |
| `application/command` | 18 | 18 个命令对象 |
| `application/query` | 15 | 15 个读模型 |
| `infrastructure` | 8 | 4 个跨模块适配器 + `TestCaseQueryFacadeImpl` + 配置 |
| `adapter/output/persistence` | 30 | 10 实体 + 10 Mapper + 10（9 仓储实现 + 序号端口） |
| `adapter/input/web` | 33 | 6 控制器（34 端点）+ `TestCaseWebSupport` + 26 DTO |

**迁移脚本**：`V900`–`V903`（`db/migration/testcase/`），8 张表 + 序列表，
含 `test_case_version.snapshot` 的 **jsonb 列**与全部 CHECK 约束。

#### M03 权限点登记（**四处**）

| # | 位置 | 改什么 | 漏掉的后果 |
|---|---|---|---|
| 1 | `TENANT_COMMON_CROSS` | `"testcase:"` | 租户所有者/管理员进不去用例页，**不报错** |
| 2 | `PLATFORM_ADMIN.crossModulePrefixes` | `"testcase:"` | **守卫测试直接红**（唯一会主动报错的一处） |
| 3 | `TENANT_MEMBER.crossModulePrefixes` | `"testcase:view"`（**只给 view**） | 普通成员看不到用例，**不报错** |
| 4 | `IamPermissionCatalogTest` 的 ORG_* 断言 | 加 `testcase:` | 企业级角色可能被无效授予，无测试保护 |

> 第 2 处**确实被守卫测试抓到**：Web 层交付后全量构建红了 2 条，
> 报出「以下权限点没有任何内置角色持有」。

#### 测试与验证结果

| 层 | 用例数 | 结果 |
|---|---|---|
| 单元（模块内） | 79 | ✅ |
| 集成（`Nexora_App`） | 16 | ✅ |
| 架构（`TestCaseArchitectureTest`） | 6 | ✅ |
| **全量 `mvn install`** | **925** | ✅ **0 失败 0 错误** |
| Checkstyle（项目规则集） | — | ✅ **0 违规** |

前端：**225 个测试全绿**（25 个文件）· `tsc --noEmit` 0 错误 ·
`eslint .` 0 错误 · `npm run build` ✓。

#### 前后端联调

**未做真实联调实测**（与 M02–M08 同一状态）。后端契约由三层测试守住，
前端由 `module.test.ts` / `api` 契约测试 / `testcase-payload.test.ts` 守住。

#### 本轮修正的 3 个真实缺陷（**都由「写测试 / 写前端」逼出来**）

| # | 缺陷 | 用户可见症状 | 怎么发现的 |
|---|---|---|---|
| 1 | **3 个仓储的 `insert` 没回填主键**（附件 / 外部链接 / 变更记录） | `POST /attachments` 返回 `null`，前端拿不到标识也就无法上传 | 集成测试断言 `saved.id()` |
| 2 | **套件树响应缺 `version`** | 前端**无法完成任何一次合法的套件更新**（只能瞎传，后端 409 且提示「已被他人修改」） | 写套件树前端时发现「写操作的前置条件在任何读接口里都读不到」 |
| 3 | **`TestCase.updateBasicInfo` 无法清空字段** | 用户删掉描述后保存，描述**又回来了** | 写 `clearXxx` 前端逻辑时发现契约要求清空而后端表达不了 |

#### 跨模块改动（**仅两处，均为加法**）

1. `Nexora_Project/api/ProjectRole.java`（**新增**）—— 项目角色的共享版本
   （M06/M07/M08 各有一份副本；本处不改动它们的任何现有代码）
2. `IamPermissionCatalog` 的三处 + 一处测试断言（见上表）

#### 未覆盖事项（如实登记）

- 套件树**拖拽**排序 / 移动（当前用「移动到…」对话框）
- 用例池页的「跨项目新建」（当前在项目内新建——用例必须归属一个测试项目）
- 标签的**新建**入口（标签在 M06 的项目设置里维护，M09 只做选择）
- 附件**真实上传**（依赖 M19 Storage，未交付）
- **前后端真实联调**（未做）
- `TestCaseQueryFacadeImpl` 的**调用方当前为零**（M13 / M19 未交付）——
  由契约测试与架构测试替代质量保证（设计阶段的判断，未变）

---

### M10 交付记录（2026-10-03）

> **M10 = Nexora_Server**（服务器与 SSH 凭据），§47 开发顺序的第 10 个模块。
> 依据：实施文档 §20（服务器管理）/ §40（Agent API）/ §41 / §57（Secrets）/ §58（高危命令）。

#### 交付物

**设计文档 9 份**（`docs/modules/Nexora_Server/`，2026-10-01～10-02 交付）：

| 文件 | 要点 |
|---|---|
| `00-scope.md` | §20 的 22 项业务逐条归位；D1 `SecretCipher` 落 Core；D2 schema 用**已有的 `infra`**；D9 SSH 直连为基线、Agent 为可选 |
| `01-module-design.md` | D1 Apache MINA SSHD（**不是 JSch** —— 后者不支持 `rsa-sha2-*`，OpenSSH 8.8 起默认禁用 `ssh-rsa`）；D4 `CommandPolicy` 策略是数据、判定是纯函数；**D8 可见性删掉第 ③ 层**（三份文档里两份不支持） |
| `02-domain-model.md` | 4 个聚合；D3 主机密钥 TOFU（`accept-new`，**变更即拒绝**）；**不做 DNS 解析** |
| `03-database-design.md` | V1000–V1002，8 张表，复合外键 `(tenant_id, x)` |
| `04-api-contract.md` | **32 个** REST + 1 个 WS；不用 `@xterm/addon-attach`（附源码依据） |
| `05-permission-matrix.md` | 23 个 `server:*` 权限点（**全部在 2–3 段内**） |
| `06-event-contract.md` | **7 个**发布事件 / **2 个**订阅（与 M09 的 0 个相反） |
| `07-ui-pages.md` | **4 个**页面（Docker/Nginx/Processes/Applications/Resources 归 M11） |
| `08-reference-projects.md` | 4 个参考项目，License 全部一手核对 |
| `09-test-plan.md` | 272 个用例 |

**后端**（`backend/modules/Nexora_Server/`）：

- 领域层：15 个值对象/聚合 + `CommandPolicy`（§58 九条逐条枚举）+ `ServerFilePathPolicy`
- 持久化层：8 套 entity / mapper / repository impl + V1000–V1003
- 应用层：`ServerAccessGuard` / `ServerWriteSupport` / `ServerConnectionService`（D5 五项约束同一条路径）/ `ServerFileService` / `ServerTerminalService` / `ServerHeartbeatTask`
- 适配层：6 个控制器（32 端点）+ WS 终端处理器 + `SshTransport`
- 基础设施：`RedisTerminalTicketStore`（`GETDEL` 原子「取用即删」）+ `ServerSecretAdapter`
- **Core 新增**：`security/secret/`（`SecretCipher` 等 5 个类，19 测试）

**前端**（`frontend/src/modules/server/`，34 个文件）：

- `permissions.ts`（23 权限点）/ `types.ts` / `api.ts`（32 端点）
- `lib/`：`server-paths` / `server-format`（**`null` → 「—」**）/ `server-payload`（`clearXxx` 规则）
- `hooks/`：keys / servers / mutations / groups-tags / credentials / **terminal**（WS 协议）
- `components/`（**11 个**）：含 `ServerMetricChart`（ECharts）/ `ServerTerminal`（xterm）/ `ServerCredentialDialog` / `ServerCommandPanel`
- `pages/`（4 个）+ `routes.tsx` + `module.ts`

新增前端依赖：`echarts@6` / `@xterm/xterm@6` / `@xterm/addon-fit@0.11`（§2.2 的技术栈里本来就有）。

#### 测试

| 层 | 数量 | 说明 |
|---|---|---|
| M10 后端单元 / 守卫 | **139** | `CommandPolicyTest`(27) / `RouteRegistrationTest`(9) / `ServerPermissionAnnotationTest`(3) / 值对象与聚合等 |
| M10 后端集成 | **37** | `ServerPersistenceIntegrationTest`(17) + `ServerApiIntegrationTest`(20，真实登录 + 真实权限拦截) |
| M10 前端 | **69** | `api.test.ts`(16) / `module.test.ts`(15) / `server-format`(15) / `server-payload`(15) / **`use-terminal`(8，WS 协议)** |
| **全仓后端** | **1116** | 全绿 · Checkstyle 0 违规 |
| **全仓前端** | **294** | 全绿 · `tsc --noEmit` 0 错误 · `eslint` 0 错误 · `npm run build` ✓ |

#### 本轮修掉的 8 个既有缺陷（**都由「写测试 / 写前端」逼出来**）

| # | 缺陷 | 用户可见症状 | 怎么发现的 |
|---|---|---|---|
| 1 | **`ck_server_credential_secret_prefix` 写成 `LIKE 'v%:'`** —— PostgreSQL 的 `LIKE` 是**整串匹配**，`'v%:'` 的语义是「以 v 开头**且以冒号结尾**」，而真实密文是 `v1:<base64>` | **任何凭据都插不进去** → M10 的凭据功能**从交付起就是坏的** | 集成测试真插一条凭据 |
| 2 | **`softDelete` 用了 `updateByQuery(patch, false, …)`** —— `ignoreNulls=false` 会把 patch 上所有 null 字段写进 SET | `DELETE /servers/{id}` **恒 500**，而报错指向 `tenant_id`（看起来像「租户没传」） | 集成测试断言「软删除后行仍在」 |
| 3 | **`SshTransport.probe()` 回显 `spec.expectedHostKey()`** 而不是观察真实密钥 | 首次连接 `observedHostKey` 为 null → `observeHostKey` 抛错 → **TOFU 的「首次接受」永远走不通**，报错却像「策略太严」 | 写 `testConnection` 时发现拿不到指纹 |
| 4 | **`SERVER_CONFIRMATION_REQUIRED` 是我自己新造的重复错误码** —— 平台早有 `ErrorCode.CONFIRMATION_REQUIRED` | 同一个 428 出现两个 `code`，前端要为同一件事写两套分支 | 集成测试断言 428 的 `code` |
| 5 | **未匹配到控制器的路径返回 500 而不是 404** —— `NoResourceFoundException` 被兜底 handler 接住 | 前端把「URL 拼错」提示成「服务器错误」；爬虫持续刷出假 5xx 告警 | 断言「没有读凭据的端点」时期望 404、实得 500 |
| 6 | **指纹归一化有两份实现**（校验器 + 构造器） | 任何一处改错都会让「每次连接都报主机密钥变更」 | 写 `probe` 时发现要第三份 |
| 7 | **`SftpSession` / `ShellSession` 没有 `extends AutoCloseable`** | 调用方只能写 `try/finally`，漏写就**泄漏 SSH 通道**（只在长时间运行后表现为 Too many channels） | 用 `try-with-resources` 时被编译器拦住 |
| 8 | **`assignCredential` / `assignGroup` / 三个删除命令 / 两个凭据命令的 `version` 是 `long`** | 不传版本时在**拆箱处 NPE**（500），而不是 `requireVersion` 给的 409 | 写控制器时发现无法传 null |

#### 回写的文档错误（**照它写会出错**的那类）

| # | 位置 | 原文 | 事实 | 依据 |
|---|---|---|---|---|
| 1 | `04-api-contract.md` §2.6 | 403 示例用 `RM_RECURSIVE_ROOT` + `DENY` | **内置策略里没有任何 `DENY` 规则**（九条全 `CONFIRM`）；`DENY` 只在策略被收紧后可达 | `09-test-plan.md` §2.1 的**逐条枚举** > §2.4 的一句概述 |
| 2 | `04-api-contract.md` §2.6 / §三 | 428 的 `code` = `SERVER_CONFIRMATION_REQUIRED` | **`CONFIRMATION_REQUIRED`**（取自 `Nexora_Core.ErrorCode`） | ① Core 常量 ② 其它模块契约逐字写「取自 `Nexora_Core.ErrorCode`」 ③ M09 契约 §188 ④ 前端 `ERROR_CODE` 里就有它 |
| 3 | `04-api-contract.md` §2.3 | `hostKey.changed` 字段 | **不存在** —— 本模块不持久化「有待确认的变更」，该字段会恒为 false | `Server` 聚合没有该状态 |
| 4 | `04-api-contract.md` §1.2 | 端点编号从 **14** 重复起（§1.1 的最后一个也是 14） | 最高号 31 而实际 **32** 行 —— 这正是 `09-test-plan` 写「31 个端点」的根因 | 按行数重数；已重排为 1–32 连续唯一 |
| 5 | `07-ui-pages.md` §2.3.2 ⑥ | `fitAddon.onResize` → `ws.send(...)` | **`FitAddon` 没有 `onResize`**；它在 **`Terminal`** 上 | 实测 `@xterm/addon-fit@0.11.0` 的 typings |
| 6 | `07-ui-pages.md` §四 | 组件清单 9 个，且「凭据怎么建」**没有落点** | 补 `ServerCredentialDialog`（**对话框**，页面数仍是 4）+ `ServerCommandPanel` → **11 个** | §2.2 区块 7 只写「更换凭据（只选不填）」 |
| 7 | `09-test-plan.md` §5.1 | 「31 个 REST 端点」 | **32** | 同上第 4 条 |

> ⚠️ 第 2 条**我自己上一轮改反过**：当时只看了本模块的错误码表，
> 把对的 `CONFIRMATION_REQUIRED` 改成了错的 `SERVER_` 版本。
> **教训：回写矛盾之前，先确认「哪一边是平台级约定」** —— 只在一个模块内找证据，方向可能是反的。

#### 跨模块改动（**仅三处，均为加法**）

1. `IamPermissionCatalog` 三处：`TENANT_COMMON_CROSS` / `PLATFORM_ADMIN` 加 `"server:"`；`TENANT_MEMBER` 加 **`"server:view"`**（⚠️ **不能给前缀** —— 那会让普通成员默认获得「对生产机执行任意命令」）
2. `Nexora_Core` 新增 `security/secret/`（`SecretCipher`）与 `common/persistence/`（`JsonbStringTypeHandler` 上提）
3. `GlobalExceptionHandler` 加 `NoResourceFoundException` → 404（**平台级**：所有模块的不存在路径都受益）
4. 前端 `api-client` 新增 `api.upload()`（multipart 通道）+ `AuthenticatedApiIntegrationTest` 加 multipart 重载

#### 未覆盖事项（如实登记）

- **SSH 传输层的真实行为**（假 SSH 服务器，`09-test-plan.md` §3.7 用例 188–190）—— 未做
- **心跳任务的端到端**（需要真实服务器才能采到指标）—— 未做
- **E2E**（全仓无 playwright / cypress，M10 不引入，与 M09 同一判断）
- **前后端真实联调**（与 M02–M09 同一状态）
- **指标曲线的渲染**未在 jsdom 里测（ECharts 依赖真实布局）—— 只测了「`null` → 「—」」这条格式化规则
- `ServerQueryFacade` 的**调用方当前为零**（M11/M12/M13 未交付）
- ~~构建产物 **2.2 MB**（echarts + xterm 进入主 chunk）—— 未做代码分割~~
  → **✅ 2026-10-05 已做路由级代码分割**（见下），主 chunk **2,240 kB → 1,369 kB（−39%）**

---

### M11 交付记录（2026-10-05）

> 模块：**Nexora_Resource**（资源发现）。设计文档 9/9、后端实现、前端 6 页、权限登记。
> ⚠️ 本节记录的是**收尾阶段**的工作（契约审计 + 前端）；后端主体在此之前已交付。

#### 一、⚠️⚠️ 契约审计：把 `04-api-contract.md` 逐条对着实现核了一遍

**这是本次最有价值的动作** —— 发现 **12 处**不一致，而它们**全部通过了构建、
Checkstyle 与 71 个单测**（即：**静默缺陷**）。

**① 实现缺了 → 已补实现（6 处）**

| # | 缺口 | 症状（都不报错） |
|---|---|---|
| 1 | `ProcessParser` **不存在**（`01-module-design.md:55` 列了它、`09-test-plan` 用例 47–50 针对它） | 进程页「CPU% / 内存%」两列**永远填不上**；`ps` 命令**按 CPU 排序却不输出 CPU** |
| 2 | `GET /resources/applications` **不存在** | 「应用」页（本模块最有价值的一页）无法跨服务器展示 |
| 3 | 409 的 `data` **不带 `{version}`** | 前端只能整页重载。根因：`ResourceWriteSupport.requireVersion` 是**死代码**，调用方自己写了一份**不带 data** 的 |
| 4 | `ps` 命令**有两份定义**（列选择与 `head` 写法都不同） | 改了其中一份另一份不跟着变 |
| 5 | `ApplicationView.projectName` **恒为 `null`** | 「所属项目」列**显示不出项目名** —— 而那是这一页最要紧的一列 |
| 6 | `confirmLink` / `unlink` 返回 `containerCount: 0` | 确认关联后那一行**被擦成 0 个容器** |

**② 文档错了 → 已改文档（6 处，见 `04-api-contract.md` §八 8.1）**

容器 `id`/`applicationId`（实现没有）、容器 `state` 大小写（实现是**大写枚举名**，
且 `ValueObjectJsonShapeTest` 已有断言守着 → **文档错，不是实现错**）、
`rebuild`/`clean` 的 `confirmed` 位置（走 **query**）、`clean` 无 `targets`/无 `reclaimedBytes`、
应用缺 `serverId`/`serverName`。

> ⚠️ **判据：每条差异先问「哪一边是对的」**。信源优先级第 1 条是「仓库现有代码」，
> 但**不等于「一律以实现为准」** —— 实现漏掉一个端点时，照文档补实现才对。
> 判反方向会**制造新错误**（M10 在错误码那一处就判反过）。

#### 二、后端改动（**全部为加法或等价重构**）

| 类别 | 内容 |
|---|---|
| 新增 | `ProcessParser` / `ProcessEntry` / `ProcessListView`；`ResourceViewAssembler`；`listByTenant` + `countByTenant`；`listContainersByServers`；`ProjectFacadeAdapter.projectsByIds`；`ResourceAccessGuard.serverNames` |
| 修改 | `DiscoveryCommandCatalog.processesCommand(int)`（**命令唯一定义处**）；`ps` 命令补 `%cpu,%mem`；`ResourceController` 的应用端点改为 `/resources/applications`（支持 `serverId`/`projectId`） |
| 删除 | `ResourceWriteSupport` 的**死代码**版本校验；`ResourceQueryService` 的第二份版本校验与 `applicationsOf` |

> ⚠️ **`truncated` 的判定方式是「多取 1 条」**（`head (limit+1)`）——
> 「正好取到 `limit` 条」**无法区分**「只有这么多」与「被截断了」。

#### 三、前端（**6 个页面**）

- 5 个顶层页：`/resources`（资源）· `/resources/docker` · `/resources/nginx` ·
  `/resources/processes` · `/resources/applications`；
- 第 6 个是**项目详情页内的 Tab**：`/projects/:id/applications` ——
  走 M06 的 `projectTabs` + `projectRoutes` 贡献机制，**不改 M06 任何文件**。

⚠️ 两处容易踩的坑（已记录）：
1. **`.ts` 里写 JSX 会编译失败**（报 `'>' expected`，看起来像语法错，其实是扩展名不对）
   → Tab 放 `resource-tabs.ts`、路由放 `resource-project-routes.tsx`（与 M07 同形）；
2. **`order: 35` 是查过已占用取值后选的**（已占用 5/10/20/25/30/40/60/70/90）——
   撞序**不报错**，只表现为「两个 Tab 顺序不确定」。

#### 四、跨模块改动（**仅一处，加法**）

- 前端 `app/module-registry.ts` 登记 `resourceModule`；`App.tsx` 挂 `resourceRoutes`；
  `app/module-registry.test.ts` 的**精确清单断言**随 M11 从 12 条改为 13 条
  （⚠️ 这是**刻意的**：让「多了一条子路由」成为一次显式改动）。

#### 五、验证（实测）

| 项 | 结果 |
|---|---|
| 后端 `mvn -pl modules/Nexora_Resource test` | **71 测试全绿** |
| 后端 Checkstyle（带项目配置 `config/checkstyle/checkstyle.xml`） | **0 违规** |
| 前端 `tsc -p tsconfig.app.json --noEmit` | **0 错误** |
| 前端 `vitest run` | **332 测试全绿**（32 文件） |

#### 六、集成测试与架构测试（**2026-10-05 补齐**）

| 文件 | 内容 | 结果 |
|---|---|---|
| `modules/Nexora_Resource/src/test/.../discovery/DiscoveryParserTest.java` | **9 个解析器**逐条（容器 / 端口 / 镜像 / Compose / Nginx / 卷 / 网络 / 进程 / 分节）+ 目录守卫 | ✅ 全绿 |
| `modules/Nexora_Resource/src/test/.../application/DiscoveryOutcomeMapperTest.java` | **三个「不报错的分界」**：`SKIPPED` ≠ `FAILED`、`UNPARSEABLE` ≠「真的没有资源」、`exitCode` 形状 | ✅ 全绿（16 用例） |
| `modules/Nexora_Resource/src/test/.../web/RouteRegistrationTest.java` | 10 用例：5 组路由逐条 + **「恰好十七个端点」精确计数** + 4 条「**刻意没有的路由**」断言 | ✅ 全绿 |
| `Nexora_App/src/test/.../resource/ResourcePersistenceIntegrationTest.java` | 16 用例：写入可查（含 **jsonb 列**）/ 跨租户（**读不到 + 写被拒**）/ 约束 / 归属 / 乐观锁 | ✅ 全绿 |
| `Nexora_App/src/test/.../resource/ResourceApiIntegrationTest.java` | 12 用例：**契约承诺的状态码**（401 / 403 / 404 / 409 / 428）+ 二次确认门的**顺序** + 跨租户 404 | ✅ 全绿 |
| `Nexora_App/src/test/.../architecture/ResourceArchitectureTest.java` | 8 条模块专属规则（含「跨模块只能依赖 `api`」「解析器必须是纯函数」「目标包非空自检」） | ✅ 全绿 |

跑法：
```bash
mvn -pl Nexora_App test -Dtest='ResourcePersistenceIntegrationTest,ResourceApiIntegrationTest,ResourceArchitectureTest' -Dnexora.test.datasource=local
mvn -pl modules/Nexora_Resource test
```

#### 六之一、⚠️ 测试计划逐组核对覆盖率 —— 26 个用例曾**没有任何落点**

契约审计之后对**测试计划**做了同一件事：**逐条问「这一组用例落在哪个测试文件里」**。

| 缺口 | 规模 | 处置 |
|---|---|---|
| `Image` / `Compose` / `Nginx` / `Volume` / `Network` **五个解析器完全没有测试** | 用例 **21–46（26 个）** —— 而设计把它们称作「**本模块最重要的一组**」 | ✅ 补（+23 用例） |
| `DiscoveryOutcomeMapper` 的三个分界无落点 | 用例 **151–168** —— 本模块**最要紧的逻辑** | ✅ 补（+16 用例） |
| 复合外键只测了「读不到」，没测「**写被拒**」 | 用例 **127–130** | ✅ 补（+1 用例） |

> ⚠️⚠️ **最贵的一条误判**：我一度以为「发现流程需要一台真实被管机器，所以测不了」——
> 而 `DiscoveryOutcomeMapper` 是**纯函数**（只吃「分节结果」，不碰网络与数据库），
> **完全不需要 SSH**，而它恰恰是本模块最要紧的逻辑。
> **判据：「测不了」之前先问「被测的那一层到底是什么」——
> 「流程要 SSH」不等于「流程里的每一段都要 SSH」。**
>
> ⚠️ `NginxConfigParserTest` **按计划 §八 第 3 条要求**在类注释里标注
> 「样本是**按文档构造**的，不是本机实测」（本机没装 nginx）——
> 把两者混在一起会让下一个人以为 nginx 也被实测过。
>
> ⚠️ **三处「计划与实现的出入」已如实登记**（见 `09-test-plan.md` §11.1）：
> `PortNumber` / `Protocol` 两个值对象**不存在**；
> 用例 187–188 的结构约定与实现有出入（**符合硬约束 ①**）；
> 前端**组件级**用例 215–237 未做。**没有用「大概测到了」冒充。**

#### 六之二、⚠️ 第四次审计：**事件清单** —— 契约写了 3 个，实现了 1 个

对 `06-event-contract.md` §一 做同一件事（逐条问「落点在哪个文件」）：

| 契约列出的事件 | 原实现 | 现状 |
|---|---|---|
| `ResourceDiscoveryCompletedEvent` | ✅ | ✅ |
| **`ResourceApplicationLinkedEvent`** | ❌ **不存在** | ✅ **已补** |
| **`ResourceOperationExecutedEvent`** | ❌ **不存在** | ✅ **已补** |

⚠️ 这两个分别是「**用户的决定**」与「**谁动了生产容器**」的唯一出口 ——
（建议不落库 → 库里没有「平台推的 vs 用户选的」的区别标志）。
**契约承诺了、代码里没有**，与 `/resources/applications` 同一类。

**已补**：两个事件 record + 发布点（`confirmLink`/`unlink`、`OperationExecutor.execute`）
+ 两个守卫测试：
- `ResourceEventContractTest`：**扫源码目录**断言**恰好 3 个**事件类
  （⚠️ 用「扫目录」而不是「列常量」—— 前者能发现「**多**了一个」，
  而「多发状态变化事件」正是本模块刻意防的方向，`06-event-contract` §2.2 论证过）
  + 逐个核对 record 分量名；
- `ResourceApplicationLinkedEventPublishTest`：⚠️ **「类存在」≠「真的发出来了」**
  （M05 的 `PersistentAuditEventPublisher` 漏实现 → 审计表一条都写不进且无报错）——
  用 `ArgumentCaptor` 抓 `publish` 实参逐字段核对，并断言**版本冲突时不发**。

⚠️ 两条**发布纪律**：**失败也要发**（「重启成功了」与「重启失败了」同样是事实），
且必须在 `throw` **之前**发；**只读动作不发**（`LOGS`/`INSPECT`/`PROCESSES` 与写操作走同一入口，
但不在契约的 `action` 取值里）。**判据：「谁改了东西」才是事件，「谁看了东西」是审计。**

⚠️ 顺带修掉契约里的**一处自相矛盾**：§3.2 **同一节有两份表**，操作人字段一份叫
`linkedBy`、另一份叫 `operatedBy` —— **已删除旧表**（一处只能有一个权威版本）。
并**回写** `containerRowId` 为**可空 `Long`**（契约写 `long`，但同一张表的 `action` 含
服务器级的 `CLEAN`，强行给 `0` 会让订阅方以为「容器 0 被清理了」）。

#### 六之三、✅ 前端**代码分割**（`docs/PROGRESS.md` 长期登记的性能债）

**做法**：把「只有某些页面才需要的重型库」改成**路由级懒加载**
（`server/routes.tsx` 里的 `ServerDetailPage` / `ServerTerminalPage`），
`<Suspense>` 包在**元素那一层**（不是 `App.tsx` 的 `<Routes>` 外 ——
放外层会让**整个后台外壳含侧栏**在加载时消失一下）。

**实测**（`npm run build`）：

| chunk | 前 | 后 |
|---|---|---|
| 主 chunk | **2,240.51 kB** | **1,368.76 kB**（−872 kB，**−39%**） |
| `ServerDetailPage`（echarts） | — | 531.23 kB |
| `ServerTerminalPage`（xterm） | — | 338.58 kB |

⚠️ **「chunk 过大」提示仍会亮** —— 因为 `react` + `react-dom` + `radix-ui`
**本身加起来就超过 500 kB**。那条提示是**阈值**，不是错误。

> ⚠️ **顺带查明（Vite 8 的 API 变了）**：`build.rollupOptions` 在 Vite 8 已**废弃**
> （是 `build.rolldownOptions` 的别名），而 Rolldown **没有 `manualChunks`** ——
> 替代品是 `output.codeSplitting.groups`（`{ name, test, priority, minSize, maxSize }`）。
>
> ⚠️ **但<u>没有</u>采用 vendor 分包**，两个理由：
> ① **它不减少首屏字节**（仍是静态依赖，会被一起加载）—— 收益只是**缓存粒度**；
> ② ⚠️ Rolldown 自己的文档警告：**手动分包在「模块有副作用」时可能改变应用行为**
> （缓解手段是 `output.strictExecutionOrder`）。
> **在没有浏览器端到端验证的前提下，为一个「只改善缓存」的收益去承担「可能改行为」的风险，不划算。**

#### 六之四、顺带修掉的一处**架构退化**（Checkstyle 抓到的）

补事件后 `ResourceOperationService` 涨到 **529 行**，触发 `checkstyle-service-length`（≤500）。
⚠️ **没有靠删注释过关** —— 该规则的价值在于「逼你把两件事分开」，而那个类确实在做三件事
（编排 / 执行 / 记录）。抽出两个协作者：

| 抽出 | 内容 | 结果 |
|---|---|---|
| `OperationCommandCatalog`（`adapter/output/operation/`） | 全部操作命令（与 `DiscoveryCommandCatalog` 同源：**命令的唯一定义处**） | 命令不再内联在服务里 |
| `OperationExecutor`（`application/`） | 执行 + 审计 + 发事件（`OperationOutcome` / `OperationFailure` 也随之迁入） | 服务只留「编排」 |

**529 → 392 行**。并补 `OperationCommandCatalogTest`（6 用例，覆盖测试计划用例 119：
`docker stop <name>` 逐字断言，以及「日志必须带 `--tail` 与 `2>&1`」「清理必须带 `-f`」
「重建用 `cd` 而不是 `-f <file>`」这几个**少了也不报错**的选项）。

> ⚠️ **`RouteRegistrationTest` 与 `ResourceApiIntegrationTest` 都是补的**：
> M05–M10 **每个模块都有**它们，而 M11 交付时**没有** ——
> 而 M11 有 **17 个端点分布在 5 个控制器**上。漏了它们**不报错**，只是少一层网，
> 而「契约写了 `/resources/applications` 而实现没有这个端点」**正是它们会直接拦住的**一类。
>
> ⚠️ **`ResourceApiIntegrationTest` 覆盖的是「单测测不到的那一层」**：
> 单测直接调 Service 会**绕过拦截器与异常处理器**。
> 其中一个用例刻意用**不存在的容器 id** 断言 428 ——
> 这证明「确认检查」**排在「查容器」之前**，而不只是「某个请求返回了 428」。

> ⚠️ **全量验证**：`mvn install -Dnexora.test.datasource=local`（**不跳过 checkstyle**）
> → 全仓 **BUILD SUCCESS**，`Nexora_App` **421 测试全绿**（含 `NexoraModulithTest` 的模块边界校验），
> 三条 checkstyle 门禁（base / controller-length / service-length）全部通过。

#### 六之五、前端测试对齐：补 `lib/resource-format.test.ts`（22 用例）

M10 有 `lib/server-format.test.ts`，而 M11 的 `lib/resource-format.ts` **没有任何测试** ——
**本会话第 3 次遇到「别的模块都有而 M11 没有」**（前两次是 `RouteRegistrationTest`
与 `ResourceApiIntegrationTest`）。

⚠️ **它当场红了 2 个，而问题在我自己的实现里**：

```ts
if (port.rawText.includes("-")) { return port.rawText; }   // ❌ 死分支
```

**每一条普通端口映射里都有 `->`（箭头本身含一个连字符）** ——
因此该条件对**所有**端口都为真 → 友好格式那一支
（`0.0.0.0:2222 → 22/tcp`）**永远走不到**，而代码注释与 `types.ts`
都写着「普通映射用友好格式，范围用 rawText」→ **文档与实现不一致，且不报错**。

**修法**：`/\d-\d/.test(port.rawText)`（`2181-2182` 匹配；`2222->22` 里 `-` 后是 `>`，不匹配）。

> ⚠️ **通用判据：「找一个子串」时先问「这个子串会不会出现在我不想要的地方」** ——
> `-` 出现在 `->` 里、`%` 出现在 `%CPU` 里、`:` 出现在时间戳里。
> 这一类**用错了也不报错**，只让某个分支永远执行或永远不执行。
>
> ⚠️ 该测试还包含**状态映射表的清单一致性断言**（容器 8 态 / 轮次 4 态 /
> 命令 4 态 / 失败 5 类 / 资源 6 类 / 差异 3 类 / 发现分节 9 个）——
> 后端新增一个状态而前端映射表漏了，徽章只会**静默退化成英文枚举**。

#### 六之六、⚠️ **前后端真实联调**（M11 首次做，**在真实浏览器里**）

> ⚠️ **这是 M02–M10 都没有做过的一层验证**（长期登记为「与 M02–M10 同一状态」）。
> 用的是 `web-app-integration-check` skill 的方式：**无头 Chrome + CDP，零依赖**
> （Node 22 内置 `WebSocket`，不装 playwright/puppeteer）。

**环境**（全部复用本机已有设施，**没有另拉任何镜像**）：

```bash
# ① 独立 E2E 库（不动开发库 nexora、也不动测试库 nexora_test）
psql -c 'CREATE DATABASE nexora_e2e;'
# ② 后端：换库 + 主密钥 + 引导出一个**已知密码**的 admin（空库时才会引导）
env -u SERVER__PORT -u SERVER__HOST NEXORA_DB_NAME=nexora_e2e \
  NEXORA_SECRET_MASTER_KEY="$KEY" NEXORA_IAM_BOOTSTRAP_ADMIN_PASSWORD='…' \
  java -jar backend/Nexora_App/target/Nexora_App-0.0.1-SNAPSHOT.jar
# ③ 前端 dev server（/api 自动代理到 8086）
cd frontend && npm run dev
# ④ 无头 Chrome + 联调脚本（脚本已放在 .workbuddy-ai/e2e-m11.mjs）
node .workbuddy-ai/e2e-m11.mjs http://localhost:5173 0 admin '…'
```

**结果（6 条路由逐条）**：全部 `✓ 无问题`（无控制台异常、无 4xx/5xx、未被踢回登录）：

| 路由 | 主内容（节选） |
|---|---|
| `/resources` | 「资源…还没有发现到任何容器」✓ |
| `/resources/docker` | 「请先选择一台服务器」✓ |
| `/resources/nginx` | 「来自 nginx -T 的解析结果」✓ |
| `/resources/processes` | 「进程列表是实时拉取的」✓ |
| `/resources/applications` | 「关联由人确认…还没有发现到任何应用」✓ |
| `/servers`（M10） | 「还没有服务器」✓ |

✅ 顺带验证了 **`resourceModule` 的两个 navItems 真的出现在侧栏**（「资源发现」+「应用」），
以及 **`<strong>` 修正在真实渲染里生效**（页面上不再出现字面 `**`）。

**✅ 2026-10-06：把 E2E 从「M11 专用」升级为「全模块通用」，并立刻又抓到一个缺陷**

脚本换成 `.workbuddy-ai/e2e-all.mjs`（`e2e-m11.mjs` 保留作最小复现）。三处改进：

| 改进 | 为什么必须 |
|---|---|
| **不硬编码路径**，运行时从侧栏枚举 | 新模块只要注册进侧栏就被覆盖，**不会「忘了加」** |
| **BFS**：每访问一页，把**页内**的内部链接也跟进队列 | ⚠️ 只枚举侧栏会漏掉「页内 tab」—— M11 的 `/resources/{docker,nginx,processes}` 就在 tab 上，**第一次跑只覆盖了 25 条，漏了它们** |
| 运行时**文案层扫描**（字面 `**` 与反引号） | 这一类缺陷「编译通过、单测通过、界面不崩」 |

**覆盖**：**34 条路由**（25 条侧栏 + 9 条页内链接，含 `/requirements/templates`、`/system/iam/roles/{1..7}`、
`/system/iam/users/1`）→ 全部 `✓ 无问题`。

**⚠️⚠️ 它抓到的缺陷：后端下发的权限点描述里带 markdown 标记**

`/system/iam/roles/{id}` 页面上渲染出了**字面的 `**不可逆**` 与 `**会中断服务**`**。
根因在 `IamPermissionCatalog`：

```java
new PermissionPoint("resource:container:remove", "删除容器（**不可逆**）", true)   // ❌
```

这些描述由**后端下发**、前端**纯文本**渲染 ——
而前端那条守卫（`frontend/src/jsx-text-hygiene.test.ts`）扫的是**前端源码**，
**结构上扫不到后端字符串**。

> ⚠️ **判据：守卫的覆盖范围是「它扫的那些文件」，不是「这类缺陷」**。
> 我把 TD-10 的守卫做成「全仓」时，以为覆盖了这类缺陷 ——
> 实际只覆盖了**前端**这一半。**同一缺陷的载体换到后端，守卫就失效了。**
> （与 5.11「两种形态都测了 ≠ 歧义情形测了」同一家族：**覆盖了<一个维度>不等于覆盖了<缺陷>**。）

**处置**：修掉 4 处描述 + 补**后端对应守卫**
`IamPermissionCatalogTest.权限点描述不得含markdown标记`（**已验证它会红**）。
危险程度本来就有**结构化通道**（`PermissionPoint.highRisk`），文案不需要用标记表达。

#### 六之七、⚠️⚠️ 端到端联调**立刻抓到一个**单测与类型检查都拦不住的缺陷

`/resources/nginx` 的页面上出现了**字面反引号**：`` 来自 `nginx -T` 的解析结果 ``。

**根因**：JSX 文本与**字符串 prop** 里的反引号会**原样渲染** —— 与「`**` 不解析 markdown」
是**同一类缺陷的另一半**（我上一轮只修了 `**`，守卫也只查 `**`）。

**修法**：
1. 修 M11 的 2 处（`NginxPage` 的 JSX 文本 + `emptyText` 字符串 prop、
   `ResourcesPage` 的 JSX 文本）—— ⚠️ **字符串 prop 里写不了 JSX，只能去掉反引号**；
2. **把守卫扩到反引号**（`hasLiteralBacktick`：成对反引号 + 不含 `${` +
   第一个反引号不是被 `=`/`(`/`,`/`return`/`{` 引出）—— ⚠️ 启发式**刻意偏保守**（宁可漏报，不可误报）；
3. 守卫随即在**另外 4 个模块**里查出 **5 处**同类残留（`project` 1 / `requirement` 2 / `task` 2），**一并修掉**。

> ⚠️ **这一条的价值在于「它证明了 E2E 这一层的必要性」**：
> 那两处反引号**编译通过、类型检查通过、377 个单测全绿** ——
> 只有**在真实浏览器里看一眼**才会发现。
>
> ⚠️ **同时它也证明了「守卫要能覆盖同一缺陷的<u>全部</u>形态」**：
> 我上一轮只查 `**`，于是反引号这一半**又漏了一轮**。

#### 六之八、⚠️ 顺带修掉的一处**文档缺陷**

`docs/PROGRESS.md` 的「后端：启动」命令**跑不起来** ——
M10 的 `SecretCipher` 在主密钥缺失时 **fail-fast**（刻意的），
而那条失败发生在 **bean 装配阶段**，堆栈很长，看不出「只是少一个环境变量」。
**已在原处补正**（含生成密钥的命令 + `NEXORA_DB_NAME` 换库的说明）。

#### 六之九、⚠️ 端到端联调暴露的两处**可复现性**问题

1. **`.workbuddy-ai/` 里已有一批 E2E 脚本**（`ui-check.mjs` / `ui-write2.mjs` 等，来自**更早的会话**）
   —— 但**任何文档里都没提到它们**；
2. 开发库里那个 `e2e-demo`「**端到端验证租户**」与 `gammaowner*` 账号**同样没有任何文档**
   —— 它们的密码已不可知（只有哈希），**因此那套 E2E 环境<u>不可复现</u>**。
   ⚠️ 本次改用「**另开一个库 + 引导已知密码的 admin**」绕开了这一点，
   并把脚本落在 `.workbuddy-ai/e2e-m11.mjs`（与既有脚本同一处）。

**✅ 2026-10-06 补：把「怎么重建」写下来（这才是可复现性缺口的正解）**

```bash
# ① 独立 E2E 库 —— 既不动开发库 nexora，也不动测试库 nexora_test
docker exec bigdata-major psql -U postgres -c 'CREATE DATABASE nexora_e2e;'

# ② 后端：换库 + 主密钥 + 引导出一个**已知密码**的 admin（**空库时才会引导**）
cd backend && env -u SERVER__PORT -u SERVER__HOST \
  NEXORA_DB_NAME=nexora_e2e \
  NEXORA_SECRET_MASTER_KEY="$KEY" \
  NEXORA_IAM_BOOTSTRAP_ADMIN_PASSWORD='<自定，勿入仓库>' \
  JAVA_HOME="E:/Jdk/jdk21" java -jar Nexora_App/target/Nexora_App-0.0.1-SNAPSHOT.jar

# ③ 前端 dev server（/api 自动代理到 8086）
cd frontend && npm run dev

# ④ 无头 Chrome（CDP 端口 9333）+ 脚本
node .workbuddy-ai/e2e-all.mjs http://localhost:5173 0 admin '<上面那个密码>'
```

> ⚠️ **登录身份是固定的**：租户 `0`（平台租户）、用户 `admin`。
> 它们由 `PlatformAdminBootstrapInitializer` 引导，见 `application.yml` 的
> `nexora.iam.bootstrap.*`（`admin-username` 默认 `admin`）。
>
> ⚠️⚠️ **密码「不可知」时，正解是<u>重建那个库</u>，不是猜密码** ——
> 引导**只在库为空时执行**，所以库一旦非空，`NEXORA_IAM_BOOTSTRAP_ADMIN_PASSWORD`
> 就完全不起作用（这一点极易误判成「密码设错了」）。
> 重建比修补快且可靠（与 `nexora_test` 同一处置）。
>
> ⚠️ **密钥与密码都不入仓库** —— 上面写 `<自定>` 的地方由运行者注入。

**脚本清单**（`.workbuddy-ai/`，与既有脚本同一处）：

| 脚本 | 用途 |
|---|---|
| `e2e-all.mjs` | **通用版**：登录 → **运行时枚举侧栏全部链接** → 逐条导航，报告网络/异常/文案问题 |
| `e2e-m11.mjs` | M11 专用（硬编码 6 条路径）—— 通用版出现后它是**子集**，保留作最小复现 |

⚠️ 通用版**不硬编码路径** —— 新模块只要注册进侧栏就会被覆盖，不会「忘了加」。

#### 六之十、⚠️ 全量验证中修复的一处**历史测试缺陷**（M08，非本次改动引入）

第二次全量跑出现 **1 处失败 / 421**：`Nexora_Task` 的
`TaskPersistenceIntegrationTest.评论软删除`（`Expected size: 1 but was: 0`）。

**排查（每一步都是判定实验）**：`git status` 确认本次改动**完全不碰 `Nexora_Task`**
→ 查库确认**无残留数据** → 单独跑该类**仍失败** → 读到断言
`filteredOn(comment -> comment.id() == top.id())` → 查序列
`project.task_comment_id_seq.last_value = **136**`。

**根因**：`TaskComment.id` 是**装箱的 `Long`**，而 `==` 比的是**引用**；
JVM 的 `Long` 缓存只覆盖 **−128..127**。
因此该断言在 id ≤ 127 时**碰巧通过**（同一缓存对象），
序列越过 127 后**永久失败** —— ⚠️ **它此前一直是「假绿」**。

**处置**：改为 `Objects.equals(comment.id(), top.id())`，并在断言处写下完整成因。
⚠️ 已 grep 全仓测试，**这是唯一一处**该写法（但 `grep` 只能证明「存在」，不能证明「穷尽」）。

> ⚠️ **这是本次会话记录的第 5 种「假绿」形态：边界值恰好还没到。**
> 它与「先确认数法」「只有真插一条才暴露」「跨 realm 的 `instanceof`」同一家族 ——
> **一条守卫测试「通过」可能只因为它还没跑到那个边界。**

#### 六之十一、⚠️⚠️ 集成测试抓到**第 7 处静默缺陷**：`published_ports` 的 jsonb 往返**永远失败**

`PublishedPort.isExposedOnly()` 是**派生 getter**，被 Jackson 当成属性序列化；
而 record 的反序列化**不认多出来的字段** → 仓储 `catch` 成空列表 →
**所有容器的端口列在界面上永远是空的**，且日志里一个字都没有。

> ⚠️ **它只能由「写进去 → 读出来 → 断言内容」的集成测试发现** ——
> `PortParser` 的纯函数单测全绿，因为它**根本不经过 jsonb 列**。
> 与 M04「jsonb 列用 varchar 写」、M10「`LIKE 'v%:'`」**同一家族**。
>
> 修法：派生 getter 加 `@JsonIgnore` + `fromJsonList` 失败记 WARN + 守卫断言
> 「JSON 的键恰好等于 record 的分量」。

#### 六之十二、M11 未完成事项（**如实登记**）

- ✅ **E2E 已从「M11 专用」升级为全模块通用**（2026-10-06，`.workbuddy-ai/e2e-all.mjs`）：
  **34 条路由**（侧栏 25 + 页内链接 9）全部 `✓ 无问题`，覆盖 **M01–M11 的读路径**；
  ⚠️ **仍未覆盖**「选服务器 → 触发发现 → 看结果」的**写路径**
  （本机没有可被 SSH 管理的机器）；
- ✅ **前后端真实联调已覆盖 M01–M11 的读路径**（不再是「M02–M10 仍未做」）；
  ⚠️ 但**各模块的写路径**（表单提交、状态流转、二次确认）仍**未覆盖** ——
  本次只验证了「页面能渲染、接口能连通、控制台无异常」；
- ✅ **技术债 TD-9 已修**（2026-10-06）：缺 `version` 一律 **400**，M10 的 8 个写端点已对齐平台规则；
- ⚠️ **技术债 TD-8**：`countContainers` 的匹配规则在 Java（**读**）与
  `relinkContainersToApplications` 的 SQL（**物化 `application_id`**）各有一处，
  且 `application_id` 目前**没有任何读路径**（写了但没人读）；
- ⚠️ **O-42**（4 个值对象）—— 需**语义决定**，见 `OPEN-DECISIONS.md`；
- ⚠️ **用例 229–233 的「组件级」已补**，但**「点发现按钮 → 看到 409 被正确接住」**
  这条**端到端**仍未做（需要一台可 SSH 的机器）。

---

### M12 交付记录（2026-10-12）

> **M12 = Nexora_Monitor**（服务器监控 / 应用探测 / 告警），§47 开发顺序的第 11 个模块。
> 设计文档 9 份在 `docs/modules/Nexora_Monitor/`；本记录只写**交付事实与验证结果**。

#### 一、已实现的功能点

| 层 | 内容 |
|---|---|
| 领域层 | 15 个 `MetricKind`（仪表 / 计数器）/ 3 种聚合（avg / max / sum）/ 4 个纯函数领域服务（选档、聚合、求值、清单）；`Probe` / `AlertRule` / `Alert` 三个聚合的状态机与不变式 |
| 持久化 | 迁移 `V1200`（`observability` 5 张表：rollup / probe / probe_result / alert_rule / alert）；桶对齐用 `epoch` 取模（与会话时区无关） |
| 适配器 | 指标样本读（M10 `api`）/ 出站探测（**复用 Core 的 `OutboundAddressPolicy`** 四道闸；TCP / PORT 直连**已校验的那个 IP**）/ 告警投递（M20 `sendByEvent`） |
| 端点 | **15 条路由全实现**（指标 4 / 探测项 5 / 告警 3 / 规则 3）；M12 的 4 个权限点按 **M03 的四处**全部注册 |
| 后台任务 | 3 个：聚合（原始样本 → rollup）/ 探测调度（专用 `ScheduledExecutorService`，**不动平台默认调度器**）/ 告警求值（状态机推进 + 投递） |
| 前端 | **6 个页面**（总览 / 服务器指标 / 探测列表 / 探测详情 / 告警 / 规则）+ `MetricSeriesChart`（`null` 画断点不补 0）；O-33 错误文案守卫接入 `MONITOR_` |

#### 二、前后端是否已联调通过

**✅ 已通过（真实浏览器，CDP 驱动，`.workbuddy-ai/e2e-m12.mjs`）**：

- 阶段一（main，**20 项断言全绿**）：登录 → 总览 → 指标页（**ECharts 真的画出来**：canvas=1106x320；档位回显在场）→ 新建探测项（二次确认含 SSRF 说明）→ **立即探测：HTTP 目标被 SSRF 拦（`TARGET_BLOCKED`，防护正确生效）** → **编辑时类型选择器禁用（`kind` 不可变）** → **新建 TCP 探测并探测成功（真实出站建连）** → 探测详情（记录 + 可用率）→ 新建规则 → 侧栏导航
- 阶段二（alerts，**4 项全绿**）：预置 FIRING 行 → 静默（对话框含「不再通知」；`silenced_until` 落库）→ 确认（对话框含「不会停止后续通知」；`acknowledged_by` 落库）
- **库内核实**：`probe_result` 里 probe#1 = `TARGET_BLOCKED`、probe#2 = success；`alert` #1 = FIRING + silenced + acked

#### 三、已完成的测试与验证结果

| 层 | 数量 | 说明 |
|---|---|---|
| M12 单元测试 | **138** | `mvn -pl modules/Nexora_Monitor test` |
| M12 持久化集成测试 | **21** | `-Dnexora.test.datasource=local`；真插真读 + 库层 CHECK 反例 |
| M12 API 集成测试 | **21** | 15 条端点的状态码与错误路径（`09-test-plan` §4.5）；异常路径断言「不是 500」 |
| M12 架构测试 | **6** | ArchUnit：分层 + 非空守卫 +「领域层不依赖 `java.net.http`」 |
| M03 权限守卫 | 13 | 「平台管理员持有全部已注册权限点」「`TENANT_MEMBER` 对 monitor **恰好**只有 `monitor:view`」 |
| 前端门禁 | 46 文件 / **433 用例** | typecheck / lint（0 error）/ format:check / vitest |

#### 四、⚠️ 联调抓到的一处真实缺陷（**交付前修复**）

**探测项 `PATCH` 收下 `kind` 却静默丢弃**（用旧 kind 校验新 target → 报「探测 URL 语法非法」这种**指向错误方向**的消息）。

- 领域层是对的（`Probe` 注释逐字「`kind` 不可变」），**错在接线层**；
- 修复：后端**显式拒绝**（400 `MONITOR_PROBE_KIND_IMMUTABLE`）+ 前端编辑时**禁用**类型选择器 + 文档回写（`00-scope` §9.3 第 2 条）；
- ⚠️ **这是「单测 + 类型检查都拦不住、只有真实浏览器联调才暴露」的一类**（与 M11「E2E 第一次跑就抓到缺陷」同族）。

#### 五、⚠️ 顺带对齐的平台约定

**新建资源返回 `201 Created`** —— 新增集成用例断言 create 状态码时发现本模块两个 create 端点返回 200。
M03 / M06 / M07 / M08 的契约**逐字写 201**（多数约定）→ 已补 `@ResponseStatus(CREATED)` 并回写 `04` §一。

#### 六、⚠️ 交付后自查：checkstyle 抓到 **6 处 `IllegalCatch`**（已修）

⚠️ **开发期一直带 `-Dcheckstyle.skip=true`，所以这 6 处从未被门禁拦过** ——
补跑 `checkstyle:check`（三条执行：`checkstyle-base` / `-controller-length` / `-service-length`）后暴露：
5 个类里 6 处 `catch (RuntimeException)`（聚合任务 ×2、求值任务、探测任务、求值服务的投递段、指标适配器的 jsonb 解析段）。

- ⚠️ **为什么它是真问题**（不只是风格）：它与平台既有纪律**直接冲突** ——
  M10 `ServerHeartbeatTask` 与 M20 `NotificationDispatchJob.guarded()` 都逐字写着
  「**只捕可预期的两类**（领域异常 / 数据访问异常），未预期的不吞 ——
  让它冒到调度器（Spring 记 ERROR 并继续调度），否则真正的问题**再也不出现**」。
  M12 的 6 处把**所有** RuntimeException 都吞成了 WARN，等于把 bug 藏进日志噪音里。
- **修复**：逐处收窄为 `NexoraException | DataAccessException`（任务/投递段）
  与 `JacksonException`（jsonb 解析段，与 M10 `ServerTerminalWebSocketHandler` 同款）；
  javadoc 里原先「异常必须在这里兜住」的错误理由一并改写。
- **实测**：`mvn checkstyle:check` → **0 violations**（三条执行全绿）。

#### 七、2026-10-12 续：D9 保留期落地（**逐租户**）

- ✅ **三个配置键**（`MonitorConfigKeys`）：`nexora.monitor.retention.{m5,h1,d1}-days`，缺省 **30 / 180 / 730**（= `§59`）；
- ✅ **读取**（`MonitorSettings`，走 M04 `SystemConfigFacade`）：M04 不可用 → 缺省 + WARN（清理绝不因此停摆）；
  ⚠️⚠️ **值 ≤ 0 夹回缺省** —— 0 天保留期 = cutoff 落在「此刻」= 该租户该档位**一次删空且不可逆**；
- ✅ **清理改逐租户**（`MetricRollupService.purgeExpired`）：各租户保留期可不同 → **不存在**全局 cutoff；
  租户清单取自**数据本身**（`findTenantIds`）而**不是**租户目录 —— **停用租户的历史数据也要清**；
- ✅ **迁移 `V1201`**：`idx_rollup_retention` → `(tenant_id, granularity, bucket_start)`
  （V1200 的旧索引服务的是「一次删**所有**租户」的旧形态）；✅ 已在 `nexora_test` 真实应用（`success=t`）；
- ✅ **测试**：单测 **144 全绿**（+6）、持久化集成 **25 全绿**（+4）、checkstyle **0 violations**；
- ⚠️ **辨析（写进 `00-scope` D9）**：「阈值 / 探测频率」**不按此形态做** ——
  它们是逐条规则 / 逐条探测的**数据**（`alert_rule.threshold` / `probe.interval_seconds`），
  不存在「模块级默认值」这个配置位；将来若需要「新建时的默认值」，**那时再登记键**。

#### 八、2026-10-12 续：D5 容器监控**后端**落地（cAdvisor）

- ✅ **数据源端口** `ContainerMetricPort`（域层）：出口是**领域形状** `ContainerMetric`
  （CPU% / 内存 / 网络速率 / IO 速率 / 重启次数），**不泄漏** cAdvisor 的指标族与标签；
- ⚠️⚠️ **抓两次算差分**（本模块**唯一**「实时抓取」的读路径）：cAdvisor 的 CPU / 网络 / IO
  都是**累计计数器**（官方 `prometheus.md` 类型列逐条核实），官方 `rate(...)` 需要 Prometheus
  （D2 不引入）→ 适配器抓两个点自己差分（间隔 2 秒 ≥ 默认 housekeeping 1 秒）；
  差分为负（计数器重置）→ `null`（**不取绝对值**）；
- ⚠️ **重启次数是「标签」不是指标**（依 cAdvisor **master 源码** + issue #3584 核实）：
  `container_label_restartcount`，**仅 > 0 时输出** → **缺 = 0 次**（真实值）；
- ⚠️ **地址安全模型 = 与 M10 心跳同一信任级**（同一份 `server.host`）：
  **不套** `OutboundAddressPolicy`（那是给「用户当场输入的探测目标」的；服务器是已登记资产
  且通常在私网）；改做四条收敛：固定 `/metrics` / **不跟随重定向** / 响应体上限 16 MiB / 双超时；
- ✅ **端点** `GET /monitor/servers/{serverId}/containers`（`monitor:view`，契约 §2.6）：
  **服务器不存在 = 404**（`MONITOR_SERVER_NOT_FOUND`，与指标端点**刻意不同**）；
  **cAdvisor 不可达 = 200 + 空列表 + 降级**（`impact = MONITOR_CADVISOR_UNAVAILABLE`）；
- ✅ **端口配置** `nexora.monitor.cadvisor.port`（M04 租户配置，缺省 8080，非法值夹回）；
- ✅ **§22 技术清单已回写**（引入 cAdvisor，仍不引入 Prometheus）；
- ✅ **测试**：解析器 8 + 适配器 6（**真实 HTTP 桩**）+ 服务 3 + API 集成 **24**（21 + 3 新，
  含真实桩端到端 + Redis 缓存失效方案）；checkstyle **0 violations**；
- ⚠️ **未做**（逐条登记在 `00-scope` §9.5）：housekeeping 调大时的速率偏差 /
  每服务器端口（需 M10 加字段）/ 与 M11 清单合并（需先给 M11 加 `api` 包）。

#### 九、2026-10-12 续：容器监控**前端** + 修掉「页面无入口」的真实缺口

- ✅ **容器页** `/monitor/containers`：服务器下拉（离线标记留在选项里 —— 它解释了后面的降级）
  + 实时指标表（容器 / 镜像 / CPU%（单核）/ 内存 / 网络 / 磁盘 IO / 重启次数）+ 手动刷新；
- ✅ **两条硬要求逐条落地**（`07-ui-pages` §2.2）：**两种空两句不同的话**
  （降级提示 vs「这台服务器上没有容器」）；**速率 `null` → 「—」不许补 0**、
  CPU% 单核口径在列头标明；
- ⚠️⚠️ **顺带修掉一个真实缺口**：`navItems` 此前**只注册了 `/monitor` 一项** ——
  `applications` / `alerts` / `rules`（与新的 `containers`）**没有任何界面入口**（只能手敲 URL）。
  「**交付了但不可用**」的一族（`MEMORY.md` 2.19）；⚠️ **e2e 用直接跳转 URL 掩盖了它**。
  → 按 M05/M04/M11 机制逐页注册（侧栏 5 项），`module.test.ts` 用「恰好 5 项」钉住；
- ✅ **前端本模块测试从 0 → 2 个文件**（`module.test.ts` + `monitor-display.test.ts`）——
  此前 M12 前端**只有** O-33 守卫里的 MONITOR 块（「别的模块都有而它没有」的一族）；
- ✅ **O-33 守卫**：`MONITOR_SERVER_NOT_FOUND` 加入 `KNOWN_DIFFERENCES`（双快照）；
- ✅ **门禁**：typecheck / lint（0 error）/ format / **48 文件 450 用例**全绿；
- ✅ **真实浏览器联调（新增 `containers` 阶段，6/6 全绿）**：
  侧栏 5 项入口；选「有桩的那台」→ **真实桩数据**（`web-1 / nginx:1.27 / 24.8% /
  50.0 MiB / 256.0 MiB / ↓496 B/s`）；切「不可达的那台」→ **降级提示 + 「未取得容器列表」
  且不出现「没有容器」**（两种空分得开的**浏览器级**证据）。
  ⚠️ 桩：`.workbuddy-ai/tmp/cadvisor-stub.mjs`（18091，递增计数值）；`main` 阶段同步回归通过；
- ⚠️ **仍未做**（`00-scope` §9.5）：housekeeping 调大时的速率偏差 / 每服务器端口（需 M10 加字段）/
  与 M11 清单合并（需 M11 加 `api` 包）。

#### 十、2026-10-29 续：容器页 Vitest 回归与契约状态校正

- ✅ **新增两个前端测试文件、8 项用例**：`ContainersPage.test.tsx` 的 6 项覆盖真实空列表与 cAdvisor 降级空态、impact 过滤、CPU 单核口径及 250% 展示、速率 `null` 与 `0`、服务器切换；`use-monitor.test.tsx` 的 2 项验证按 `serverId` 隔离查询和 `null` 时禁用请求。
- ✅ 组件测试仅 mock Select 交互，避免 jsdom 缺少 `scrollIntoView`；页面表格与降级提示仍由真实组件渲染。
- ✅ 验证：聚焦 Vitest 2 个文件 / 8 项全绿；`typecheck` 通过；全前端 `format:check` 通过；`lint` 0 错误、3 条既有 Fast Refresh 警告（`badge.tsx`、`button.tsx`、`tabs.tsx`）。
- ✅ `docs/modules/Nexora_Monitor/04-api-contract.md` 已将容器页面从过期的「前端待做」更新为已交付，保留 housekeeping 速率偏差、每服务器端口、与 M11 清单合并三项限制。
- 本轮未重跑浏览器联调 / E2E 或后端测试，也未启动 Vite、浏览器/CDP 或后端服务。

#### 十一、未完成事项（如实登记）

- ⚠️ **M12 其他页面级 Vitest 覆盖仍不完整**（容器页关键行为已于 2026-10-29 补测；其余页面测试未全部落地）。测试计划中的列项或 E2E 脚本覆盖不等同于 Vitest 页面覆盖；其余登记项见 `00-scope` §9.5；
- ⚠️⚠️ **新发现（2026-10-12，属 <u>M10</u>）**：**M10 的 raw 样本清理从未被调用** ——
  `ServerMetricSampleRepository.deleteOlderThan`（含 `ServerCommandLogRepository` 的同名方法）
  **没有任何生产调用方**（全仓逐处核对）→ raw「7 天保留」**实际未运行**。
  ⚠️ 本模块**不重复保留 raw**（D6），因此该缺口必须由 M10 补一个驱动任务；
- ⚠️⚠️ **新发现（2026-10-12，属 <u>M12 自己</u>）**：**`probe_result` 的保留期从未被定义** ——
  `§59` 只覆盖指标四档；它会随「探测数 × 频率」**无限增长**（需产品决定保留期）；
- ⚠️ 需要维度的指标（磁盘 / 网卡 / 设备）**不能**用于告警规则 —— 创建时 fail-closed 拒绝（**已知限制**；补齐需要「按维度取最新桶」）；
- ⚠️ M20 收件人**不校验所属租户**（配错会「投递永远失败」—— 已登记为观察项）。

---

### M13 设计记录（2026-10-12）

> **M13 = Nexora_Log**（日志采集 / 检索 / 告警），§47 开发顺序的第二批。
> ⚠️ **本记录是<u>设计阶段</u>的**（未写任何代码）——9 份文档齐后开工，**开工前提见 `09` §十**。

#### 一、设计交付物（**9 份齐**）

`docs/modules/Nexora_Log/` 的 `00`–`09`（约 3 700 行）：

| # | 文档 | 要点 |
|---|---|---|
| 00 | scope | §23 十一项逐条归位；D1–D10（**用户六问全拍板**）；**上游两处缺口**（§34 无日志段 / §54 无日志条目） |
| 01 | 模块设计 | D101 **复用 `ServerExecutionFacade` + `origin` 枚举**（比原案「新通道」缩成一个参数）；D102 复合命令分节；D103 **注入面四条纪律**；D104 游标四规则；D105–D111 |
| 02 | 领域模型 | 两聚合 + `SourceCursor`（**独立写路径**）+ `LogAlert`（**当前状态不是历史**）；值对象三件套；**标签白名单仅三个** |
| 03 | 数据库设计 | `V1300__log_core.sql`（`observability` 4 张表）；**27 项「真插一条」预实测**（9 合法 / 18 被拒，含库层第二道防注入三例） |
| 04 | API 契约 | 8 + **1** 端点（`07` 增补 `GET /log/limits`）；14 错误码；游标分页 `nextFrom`；**跟随=轮询**（不引 SSE）；「四种不做成错误码」 |
| 05 | 权限矩阵 | 3 权限点（**第 4 次**四处注册）；`log:view` 与 `monitor:view` 刻意分开 |
| 06 | 事件契约 | **0 发布 / 0 订阅**（六个候选逐条核对全部不成立）；M20 走显式 `sendByEvent`（`log.alert.fired`/`resolved`） |
| 07 | 前端页面 | **3 页首次定义**（§34 缺口处置 + 回写登记）；两种空 / 游标三联 / 告警三联；**新发现两处**（端点 9、TD-14） |
| 08 | 参考项目 | Grafana Loki / Explore（**License 一手核实 AGPL-3.0 ×2**）；不采用五条；依赖零新增 |
| 09 | 测试计划 | 用例 **551–800**；八个重心；**不做 12 条**如实登记；开工前提清单 |

#### 二、判定实验（**六组**）

| # | 结论 |
|---|---|
| E1/E2 | Loki 最小闭环 + 租户隔离 **6/6**（401 无 org / ns 字符串 / **数字 400** / org 隔空 / `720h→30d` 归一化） |
| E3 | `SYSTEMD` **端到端不可验**（本机无 journald 在写）——字段靠文档 + 夹具，**如实登记未覆盖** |
| E4/E5 | 文件游标原语（`tail -c +N` / inode=轮转 / `size<offset`=收缩）；分节形状；⚠️ **`tail` offset 超 EOF 时 rc=0 的坑** |
| **E6** | **`docker logs --since` 纳秒过滤含边界**（本轮补做）——**修正**了「秒级精度」的未实测推断（6 处文档已回写，commit `2594bda`） |

#### 三、⚠️ 如实登记（不冒充已覆盖）

- **开工前提**：M10 改动（`CommandOrigin` 五条 + **命令日志清理——长期缺口升级为运行前提**）/ M03 四处注册 / **TD-14 上提** / 文档回写（§34/§38/§54 + `04` 小修正 ×2）；
- **两处新缺口**（写 `07` 时发现，均已定处置）：① 检索页要显示的保留期/跨度上限**没有出口** → 追加端点 9；② 时间范围选择器**第二份** → **TD-14 上提**（ROADMAP 已登记）；
- **未覆盖**：`SYSTEMD` 端到端 / 真实 SSH 注入 e2e（纯函数替代）/ DOCKER 经通道端到端 / 多实例 / Loki 集群 / 量级性能（`09` §八 共 12 条）；
- ⚠️ **约定**：`nexora-loki` 容器（3.7.8）**保留运行**——集成测试与联调都要用它。

---

### M13 交付记录（2026-10-13）

> **M13 = Nexora_Log**（日志采集 / 检索 / 告警），§47 开发顺序的第二批。
> 设计文档 9 份在 `docs/modules/Nexora_Log/`（2026-10-12 完成）；本记录写**实现事实与验证结果**。

#### 一、实现范围（六个提交）

| 提交 | 内容 |
|---|---|
| `78efc1c` | **后端主干**：领域层（两聚合 + `SourceCursor` + 3 值对象 + 6 纯函数服务）/ 4 实体 4 仓储 / Loki 自写 HTTP 适配器 ×3 / M10·M20 适配器 / 6 应用服务 / 9 端点 3 控制器 / 双专用调度器 / api 包（`LogQueryFacade` 最小面） |
| `d09683a` | **两条真 Loki 实测修正** + **五个集成测试类**（53 例） |
| `3b685e7` | **前端 3 页**（检索 / 源 / 规则）+ navItems 恰好 3 项 + O-33 接入 `LOG_` |
| `3f98749` | **实现期回写**：两条 Loki 实测语义进 `01`/`04`、边界 9–12 进 `02`（见 §三） |
| `3b648fb` | **e2e 抓到「鸡生蛋」修复**：源的服务器下拉改取 M10 服务器清单（见 §六） |
| `e205b80` | **采集轮桩闭环集成测试**（`LogIngestIntegrationTest` 5 例 —— 见 §二/§五） |

#### 二、验证证据

| 层 | 结果 |
|---|---|
| 模块单测 | **58**（游标四规则含 E5 的 rc 坑 / 构造器注入用例组 / 分节解析节尾锚定 / 翻译器元字符 / 规则不变式 / 两态状态机含冷却 `>=` 边界 / `\|k` 往返） |
| 持久化集成 | **~20**：27 项「真插一条」转永久 + 仓储往返（数组列 / 清 NULL / 乐观锁）+ 租户隔离 + 迁移 `V1300` 实跑 |
| Loki 集成 | **4**：push→query 闭环 / **org 隔离**（真多租户）/ **同纳秒 `\|k` 翻页不丢不重** / 死端口降级 |
| API 集成 | **~20**：9 端点状态码（201/428/400/409/404）+ 跨租户 `performAs` + 真 Loki 检索 + `SERVER_GONE` |
| 采集轮桩闭环 | **5**（桩 `@Primary` 门面 + 真 Loki）：SCHEDULER origin 整链 / 复合命令构造 / 推真 Loki 可检索 / 空批不推 / rc=1→`READ_FAILED` / 空返回→`SERVER_GONE` / 失败后退避不发起调用 |
| 配置覆盖（801，实现期补） | **1**：M04 租户覆盖写入（直插 + 手动失效缓存）→ `/log/limits` 读到 —— 「M13 真的读 M04」的回归守卫；⚠️ 写入必须发生在**任何请求之前**（实测钉住的顺序） |
| 架构 + 声明守卫 | **7 + 6**：分层 / 无 `events` 包 / **14 错误码恰好** / api `@NamedInterface` 自检 / 标签恰好 3 |
| 前端门禁 | typecheck 0 / lint 0 error / format ✓ / **52 文件 477 用例全绿** |

#### 三、⚠️ 实现期推翻设计稿的两处（**已回写 `01` D106 / `04` §3.1 / `02` §九**）

1. **`|=` 不支持 `(?i)`**（实测：字面匹配）→ 大小写不敏感一律走 `|~` + **RE2 元字符转义**（`quoteRe2Meta`；RE2 无 `\Q\E`，不能用 `Pattern.quote`）；
2. **`query_range` 的 `end` 排他**（`start` 含）→ 适配器统一 `end = to + 1ns`，否则翻页游标那一纳秒的行**整组消失**（`|k` 机制失去前提）。

#### 四、✅ 前置（2026-10-12 已完成）

M10（`CommandOrigin` + 命令日志清理）/ M03（四处注册 + 两处静默缺口修复）/ TD-14（时间范围选择器上提）——详见当日提交与本文件上一节。

#### 五、未完成事项（如实登记；已闭环项就地标 ✅）

- ✅ **真实浏览器 e2e 已跑**（2026-10-13，17 项全绿，抓到并修复「鸡生蛋」 —— 见 §六）；
- ✅ **采集编排的桩通道闭环**已补（`e205b80`：桩 M10 通道 + 真 Loki，5 例 —— 见 §二）；
- ⚠️ `SYSTEMD` 端到端（E3 已知不可验）/ `DOCKER` 经 SSH 端到端 —— 与设计稿同款的未覆盖；
- ⚠️ `07` §4 的「采集后刷新列表」已由 mutation 失效保证，但**页面级 vitest 未补**（由 e2e 覆盖）；
- ✅ **M04 配置键已对账（2026-10-13）**：M04 **无强制键注册表**（`PLATFORM_CONFIGS` 只放平台默认值；M12 的键同样未种植）；
  `PUT /system/configs/{key}` 为 **upsert**（新键声明 `valueType` 即可），键格式三层一致（值对象 / V404 CHECK）。
  实测（手工 HTTP 全链 + 永久用例 801）：PUT 租户覆盖 → `/log/limits` 变 10/48 → DELETE 回落 30/168。**不种植**（与 M12 同款：代码内缺省 + 租户覆盖）。

#### 六、✅ 真实浏览器 e2e（2026-10-13，`.workbuddy-ai/e2e-m13.mjs`，**17 项全绿**）

- ✅ **侧栏 3 入口**逐个**从侧栏点入**（不是直接跳 URL —— M12 的教训）；
- ✅ 新建源（**高危二次确认** → 201 落行 → 游标「从未成功采集」）；
- ✅ **立即采集「失败是结果」**：无凭据 → 信息条「采集失败（未配置凭据）」+ 操作建议 + 列表自动刷新（游标摘要转「已连续失败」）；
- ✅ 新建规则（挂新源）→ 告警状态「**从未触发**」；
- ✅ 检索空态「**没有匹配的日志**」（无降级 —— 与「存储挂了」分得开）+ **跟随开关起停**；
- ✅ 各阶段无控制台异常、无 4xx/5xx。
- ⚠️⚠️ **e2e 抓到一个真实缺陷并已修（鸡生蛋）**：新的源**创建不成功** ——
  表单的服务器下拉从「有源的服务器」派生 → 全新环境无源 → 下拉空 → 第一个源建不出来。
  → 修法：创建表单改取 **M10 的服务器清单**（`useServers`）；检索页保持派生口径（刻意）。
  教训与判据已回写 `07` §4.2（「**表单要的是世界的事实，列表要的是页面的口径**」——两者别混用）。

#### 七、⚠️ 收尾期抓到并修复的三处 IAM 静默缺口（2026-10-13）

> 由「M04 配置键对账」顺手跑的**非本模块集成测试**牵出 —— 三处都**无守卫会红**，全部如实回写。

1. **`monitor:view` 被顶替的回归（M13 前置引入）**：`b70931d` 改 `TENANT_MEMBER` 清单时把 `"monitor:view"`
   **顶替**成 `"log:view"`（注释还在、授予项没了）——与 M12 的 `1a7a194` 误删 `notification:preference` **完全同型**。
   当时全部守卫全绿（monitor 没有成员级守卫），**抓到它的是集成测试**
   `MonitorApiIntegrationTest.普通成员可读`（403）。→ 恢复 `monitor:view`，注释里记下事故。
2. **`project:view` 前缀吞掉 `project:view-config:manage`（长期存在，本次发现）**：
   `TENANT_MEMBER` 的「只读点清单」一直放在 **`crossModulePrefixes`（前缀语义）槽位**，而 M06 起的
   十份设计都写「**完整编码**（不是前缀）」；`resolvePermissions` 对前缀槽做 `startsWith` ——
   于是每个普通成员**实际持有「项目视图（筛选配置）的增删改」**（M06 矩阵 §4.2 明确 ❌）。
   → 修法：11 个编码移入 **`iamPermissions`（精确槽）**，前缀槽清空——**文档对、实现漂移，按文档修实现**。
   ⚠️ 残余如实登记：已存在的租户角色副本不会被自动刷新（`ensureForTenant` 已存在则跳过）——
   本次修复对**新租户 / 平台模板**生效；测试库每轮重建不受影响。
3. **新守卫（防整类「改清单静默丢 / 换行」）**：`IamPermissionCatalogTest` 新增
   《普通成员持有<u>恰好</u>那 11 个权限（全集守卫）》——「换行」「丢行」「前缀放大」三类一次覆盖，
   上面两个事故都会被它抓住（逐前缀守卫只保护自己那个前缀，抓不到「换行」）。

**验证**：`IamPermissionCatalogTest` + `PermissionEnforcementIntegrationTest` + `MonitorApiIntegrationTest`
+ `LogApiIntegrationTest`（含 801）= **63 例全绿**。

---

### M17 设计记录（2026-10-13）

> **M17 = Nexora_Database**（数据库连接与只读查询），§47 开发顺序的第二批（M12/M13/M17）**收官模块**。
> 设计 9 份齐：`docs/modules/Nexora_Database/`（`00`–`09`，共 ~2900 行）。

#### 一、定稿要点（与既有模块**刻意不同**处）

| # | 决策 | 说明 |
|---|---|---|
| 1 | **三层只读防线**（检查器 / **显式会话只读** / 只读账号） | ⚠️ **不把 JDBC `setReadOnly` 当防线**——E2 实测：PG 驱动**一个字节都不发**（写账号下 DELETE 真的执行）；MySQL 驱动反而会发（两库相反）→ 平台两方言都**显式发** |
| 2 | 检查器 = **JSqlParser 5.4**（对拍 4.9 后选定） | `parse()` 静默截断 → 必须 `parseStatements==1`；DML-CTE 靠特性位 `MODIFIES_DATA`；`INTO OUTFILE` 显式查；`/*!` 原文预检 |
| 3 | **TENANT_MEMBER 默认 0 个 `database:*`**（**本项目第一例「全不给」**） | 表数据=业务事实（比日志更敏感）；D73「指向更严」= 0；守卫写法：**正向断言空集** |
| 4 | 执行查询**不要 `confirmed`**（高危标记保留） | M13 `collect` 先例 + 高频只读动作；治理在权限点 + 审计 + 限额 |
| 5 | 连接**不池化**；每查询建连 + 初始化包 | 只读与超时与连接同生共死；第二阶段评估 |
| 6 | 元数据**实时**（四层懒加载），不落库 | 「快照是会撒谎的副本」；落库只有 3 表 |

#### 二、判定实验（**写实现之前**）

- **E1**：JSqlParser 5.4 vs 4.9 对拍，**57 例矩阵 0 与预期不符**；5 类绕过面（多语句 / DML-CTE / FOR 锁 / SELECT INTO+OUTFILE / 可执行注释）全拦；
- **E2**：真库语义（PG 18.6 + MySQL 8.0.45）——会话只读硬拒（DELETE / DML-CTE / nextval / 多语句）、
  超时四机制、双库 `DatabaseMetaData`、`allowPublicKeyRetrieval` 必需性、pgjdbc 无 `setLargeMaxRows`；
- **V1700**：三表「真插一条」**39 项 = 14 合法 / 25 被拒，0 与预期不符**（含**明文密码入库被拒**的核心防线）。

#### 三、提交

| 提交 | 内容 |
|---|---|
| `13facfd` | `00-scope`（逐条归位 + D1–D13 + 6 待拍板）+ `01-module-design`（D101–D113 包布局与机制） |
| `4f208c2` | `02-domain-model`（两聚合 + append-only 历史 + 16 错误码）+ `03-database-design`（V1700 + 39 项预实测） |
| 本提交 | `04`–`09`（12 端点 / 权限矩阵 / 0 事件 / 4 页 / 参考项目 / 用例 802–1050） |

#### 四、⚠️ 开工前（如实登记）

- **6 项待拍板**（`00` §九：页面数 / 成员 0 权限 / MySQL 进 v1 / 历史存 SQL 原文与 30 天 / 不池化 / 测试不做写探测）；
- **M03 四处注册是跨模块前置**（照 M13 先例）；
- **M05 预判表回写（B→A）**随实现提交；`Nexora_Database/pom.xml` 依赖新增（JSqlParser 5.4 + MariaDB Connector/J 3.5.10）。

---

### M17 实现交付记录（2026-10-13）

> **M17 = Nexora_Database**（数据库连接与只读查询）——第二批次（M12/M13/M17）**收官模块**。
> 设计 9 份 + 实现 + 测试 + 前端 4 页 + 真实浏览器 e2e 全部落地。

#### 一、实现范围（18 个提交）

| 提交 | 内容 |
|---|---|
| `7b9145c` | **M03 前置**：database 权限点四处注册 + 成员「恰好 0 个」守卫（红验证） |
| `1fc7eae` | 实现①：SQL 只读检查器（六规则）+ 61 例矩阵 |
| `93e93e3` | 实现②：值对象与枚举（注入面闸门 + 字节口径） |
| `ede4c0c` | 实现③：两聚合 + 历史条目 + ConnectionParams 白名单 |
| `e59d923` | 实现④：V1700 迁移 + 持久化三件套 |
| `4f5db6d` | 实现⑤：JDBC 适配器四件套（**会话只读初始化包**） |
| `cc2f847` | 实现⑥：应用层 8 件套（**双引用创建环的「预取主键」解法**） |
| `0754b70` | 03 回写：创建环三步序 |
| `34cfd2f` | 实现⑦：Web 层四控制器 + 11 DTO + 路由契约守卫 |
| `0561811` | **修**：softDelete 恒 500（ignoreNulls 陷阱） |
| `5f5f82f` | 测试：持久化 31 例 |
| `823aef3` | 测试：执行链真库 20 例 + `scripts/m17-demo-fixture.sh` |
| `e43185a` | **修**：列连接 NPE（`Map.of()` 空表 `get(null)`） |
| `6997450` | 测试：API 34 例（16 错误码逐一） |
| `225ae63` | 实现⑧：api 包（D112：`DatabaseQueryFacade` + `QueryResultSnapshot`） |
| `edaca11` | 测试：声明守卫 9 + 架构 8 + 元数据补测 3 + 夹具 m17_meta |
| `2fa3936` | 09 回写两处（租户 0 / truncated 靶子） |
| `dd41b59` | **前端 4 页** + 侧栏一次注册齐 4 项 |

#### 二、验证证据（**全部实测**）

| 层 | 数量 | 关键点 |
|---|---|---|
| 模块单测 | **125** | 检查器 61 / 值对象 13 / 聚合 16 / JDBC 9 / 应用 19 / 路由 7（checkstyle 0） |
| 持久化集成 | **31** | 库层形状 19（逐条断言**对的那条**约束名）/ 迁移 4 / 隔离 2 / 仓储 6 |
| 执行链集成 | **20** | 写账号会话只读硬拒（PG DELETE/DML-CTE/nextval + MySQL）×真库 / 超时 ×2 库 / 截断 / 历史审计 / 失败族 / 软删 |
| API 集成 | **37** | 16 错误码逐一（code + HTTP 双断言）/ 428×3 / 恒 200 信封 ×4 / 隔离 / 元数据补测 |
| 声明 + 架构 | **17** | 恰好 16 码 / 恰好 4 键 / 恰好 2 驱动 / 恰好 R1–R6 / api 声明面（**红验证闭环**） |
| 前端 | **487**（全量） | 含 `module.test`（navItems 恰好 4 项 + order 180）+ parity（`DATABASE_` 16 条差异） |
| 真实浏览器 e2e | **20/20** | `.workbuddy-ai/e2e-m17.mjs`（连跑两轮幂等）：侧栏 4 入口 → 建连接（二次确认）→ 测试连接（只读账号识别）→ 树四层 → 查询 3 行 → 被拒 R3 → 历史详情/回填 |

#### 三、实现期抓到并修复的**两个真实缺陷**

1. **`softDelete` 恒 500**：patch 更新误用 `ignoreNulls=false` 把未设列写成 NULL → NOT NULL 违例（M10 注释逐字预言过同款陷阱）；
2. **列连接必 500**：`resolveServerNames` 空表 `Map.of()` 上 `get(null)` 抛 NPE（不可变集合的 null 语义）。

#### 四、⚠️ 实现期修正的设计出入（**已逐条回写**）

- `03` §3.1：双引用创建环的「**预取主键**」解法（原稿只说「先建凭据」没说 id 从哪来）；
- `09` §4.2：租户 0 实为 **读=200+空 / 写=500**（「4xx」守卫未实现 —— M13 的 672 同）；
- `09` §4.4：truncated 靶子不能用 `information_schema`（PG 驱动报 `SYSTEM VIEW`，会被过滤 → 假绿）。

#### 五、测试基建发现（已入记忆 DETAIL D9.3/D9.4）

- **集成测试 `@Transactional` 实由 `FlexTransactionManager` 管**（SqlSession 级）：mapper 写入回滚，
  **JdbcTemplate 直插 autocommit 不回滚** —— jdbc 夹具必须显式清理（M13 的 `@AfterEach` 是**承重的**）；
- 容器 mysql 客户端默认 latin1（中文双重编码）→ 夹具脚本一律 `--default-character-set=utf8mb4`；
- PG 驱动对 serial 列报 `typeName="serial"`（不是 int4）—— e2e 断言等**实测值**（先 curl 后端再写断言）。

#### 六、⚠️ 未完成/登记项

- 编辑器语法高亮 / 未保存即测：**第二阶段**（`07` §十 就地登记）；
- `TLS_FAILED` / `TIMEOUT` 两种测试连接 kind：API 层未覆盖（适配器分类单测覆盖，`09` 已登记）；
- §62 的 20MB 字节帽：服务端集成以适配器层小帽代替（服务层映射有单测）——如实登记。

---

## 十二、M14–M23 交付与缺陷清理（2026-10-13 ~ 2026-10-21）

> 本节只记**结论与入口**；逐模块细节见 `ROADMAP.md` 的模块行与各模块 `09-test-plan.md` §八（未覆盖项）。

### 一、模块盘：**M00–M23 全部交付**

P0（M00–M05）/ P1（M06–M11）/ P2（M12–M20）/ P3（M21 Billing、M22 AI、M23 Plugin）全部有
设计 9 份 + 后端 + 前端 + 测试。**没有 M24。**

### 二、当前验证基线（2026-10-21 实测）

| 层 | 数量 | 说明 |
|---|---|---|
| 后端单元 + 架构 | **2315**（26 模块，含 5 跳过） | `mvn clean install`，0 失败；checkstyle 0 violation |
| 集成（含真库 / 真 HTTP） | 另跑，需 PG + Loki | `-Dnexora.test.excludedGroups= -Dgroups=integration -Dnexora.test.datasource=local` |
| 前端 | **716**（84 文件） | typecheck 0 error / lint 0 error / format 干净；含**路径一致性**守卫（见本节之十） |
| 跨模块全链路冒烟 | **156 项断言 / 24 段** | `scripts/e2e/full_chain_smoke.py`，**24 个模块全覆盖**，连跑三遍全绿（见本节之五） |
| 并发冒烟 | **32 项断言 / 7 段** | `scripts/e2e/concurrency_smoke.py`，连跑三遍全绿（见本节之七） |
| 跨租户隔离冒烟 | **50 项断言 / 11 段** | `scripts/e2e/cross_tenant_smoke.py`，含**跨模块矩阵**，连跑三遍全绿（见本节之八/九） |
| 告警流水线冒烟 | **22 项断言 / 8 段** | `scripts/e2e/monitor_alert_smoke.py`，**等两轮调度**，含**通知链路**（模板→工作流→收件人→站内信），见本节之十一/十二 |
| 跨模块通知冒烟 | **28 项断言 / 7 段** | `scripts/e2e/notification_smoke.py`，**三个生产者**（M12/M14/M15）→ M20，含**收件箱按用户隔离**，见本节之十三 |
| M08 深链路冒烟 | **39 项断言 / 8 段** | `scripts/e2e/task_deep_smoke.py`，补齐交接文档登记的**六项空白**（评论/附件/树/字段/看板/变更），见本节之十九 |
| M02/M03 深链路冒烟 | **18 项断言 / 5 段** | `scripts/e2e/organization_deep_smoke.py`，部门移动 + 子树重建 + 数据范围实时性，**挖出跨 5 模块 16 处的裸 update**，见本节之二十 |
| M05 审计深链路冒烟 | **19 项断言 / 6 段** | `scripts/e2e/audit_deep_smoke.py`，归档五步生命周期 + 平台级审计 + 统计，**挖出 `target_uri` 语义漂移与 detach 非幂等**，见本节之二十一 |
| M03 IAM 角色深链路 | **28 项断言 / 6 段** | `scripts/e2e/iam_role_deep_smoke.py`，权限绑定 / 菜单绑定 / 继承，**本轮无真缺陷**（4 个安全点确认生效），见本节之二十二 |
| M02 事件订阅冒烟 | **12 项通过 + 1 项已登记缺口** | `scripts/e2e/organization_event_smoke.py`，**挖出 O-60（停用企业不影响其下项目）**，见本节之二十四 |

⚠️ **构建命令有两条**（2026-10-21 起），见 `ROADMAP.md` §5.6 —— `mvn install` **不再依赖 Loki**。

⚠️⚠️ **后端测试数从 2265 更正为 2243（现 2315），原因是「数法」而不是「少了几十条」**：
`2265` 那次是 `mvn install`（**不带 `clean`**）后数 `TEST-*.xml`，而 `target/surefire-reports/`
**会累积历史报告** —— 同一会话里先跑过集成测试（`-Dgroups=integration`），
那些报告就留在目录里被一起数进去了。
→ 现在的口径是 **`mvn clean install` 之后**数 `<testsuite tests="...">`：
**2315 条 / 222 个测试类 / 0 失败 / 5 跳过**（2026-10-23 09:07 实测；比 10-21 多的 72 条 = 字典项 3 + 权限覆盖 3 + 退款行锁 1 + 租户作用域 5 + 异常处理器 4 + 告警规则装箱 1 + 后台操作人 2 + 收件箱过滤 4 + **只读对抗矩阵 48** + **Mapper 置空守卫 1**）。

⚠️ **集成测试组（全仓，另跑）**：`mvn test -Dnexora.test.excludedGroups= -Dgroups=integration -Dnexora.test.datasource=local` → **3148 例 / 0 失败 / 0 跳过**（2026-10-23 起 Loki 就绪后**首次全绿**；此前 5 例红是 Loki 没起）。见本节之十六 / 十七 / 十八。
⚠️ **S3 真实端点集成（第三条命令，默认跳过）**：5 例 → **5/5 通过**，见本节之十七。
⚠️ 这与 `MEMORY.md` 1.2「先怀疑数法」是同一条纪律 —— 这次是**目录累积**这种新形态。

### 三、本轮（2026-10-20 ~ 21）清掉的缺陷

| 编号 | 处置 |
|---|---|
| O-37 | 补 M02 部门/员工事件订阅者（快照刷新 + 离职回收）；**原条目只写了「一半」** |
| O-38 | 审计 7 → **27** 处 + 覆盖守门人（源码扫描）；按聚合拆出团队/岗位服务 |
| O-39 | `CUSTOM` 数据范围守门人 8 例（红验证：改回 `all()` 精确红 2 条） |
| O-36 | 补「响应里的 version」端到端用例（对比实验：旧用例全绿、新用例变红） |
| O-55 | `sync-builtin` 端点（默认 dry-run / 只增不减 / 写审计）+ 角色解析确定性；**前提已更正** |
| O-25 遗留 / M08 契约 | 实测**早已完成**，更正索引（「⬜ 待做」是过时的） |
| CICD 500 行 / 错误码 19→20 | 拆出 `RunFailureHandler`；契约与清单守卫同步 20 |
| 非正数标识 500 | 修在 HTTP 边界（`@Positive` → 400），门面错误码不动 |

### 四、仍需项目方拍板

- **O-55 收尾**：是否把老租户从「角色副本」迁回「模板 + 覆盖行」（一次性数据迁移，
  须先把副本上的裁剪搬成覆盖行，否则裁剪会静默丢失）；
- `TD-4` / `TD-8` 等平台级技术债：均为「本期接受 / 观察 / 需你定」。

---

### 五、跨模块全链路冒烟（2026-10-21 新增，同日扩到全模块）

> **为什么单开一节**：24 个模块各自都有冒烟（`m15/m16/m18/m21/m22_smoke.py` 等），
> 但那些脚本**结构上只碰一个模块**，而 `ROADMAP.md` §三 的结论是
> 「39 个问题里没有一个在接口内部，全部在接缝上」。本节补的就是这一段。

**脚本**：`scripts/e2e/full_chain_smoke.py`（真实 HTTP + 真库 `nexora_e2e` + 真 Flyway + 真对象存储）
**结果**：**24 段 / 154 项断言 / 连跑三遍全绿 / 单轮 9–20 秒**（异步段会等终态）
**覆盖面**：**24 个模块全部串进同一条链**（M00 无业务端点、M03 只走登录与权限面）

**链路（24 段）**：登录 → 权限面 → 组织（企业/部门/员工/入职/挂部门）→ 项目（负责人自动成 OWNER）
→ 需求（状态机四步）→ **存储附件（两种顺序）** → 任务（关联需求 + 状态机 + 工时）
→ 测试（项目/套件/用例/关联需求与任务）→ 服务器（凭据/服务器/连接测试）→ 监控（探测项挂服务器 → 执行 → 落库）
→ CI（仓库/流水线/触发 run → 等终态）→ 制品（`sourceRunId` 指向真 run）→ 部署（目标引用服务器 → 发布 → 4 段阶段时间线）
→ 数据库（连 e2e 库自身 → 只读查询 → 写语句被拦）→ 报表（数据集真连 M17 → 校验 → 渲染）
→ 通知（模板 → 站内信 → 收件箱读回）→ 计费（商品/套餐/订阅）→ 插件（登记 → 校验）
→ **系统（M04 自定义字段 → M07 取值）** → **租户（M01 覆盖 → M04 回落）**
→ **资源（M11 发现任务引用 M10 服务器）** → **日志（M13 源引用 M10；Loki 不可达 → 降级标记）**
→ **AI（M22 假上游 → 提案 → 真 M17 执行，与 M17 直接查询对拍）** → **审计（22 个前缀）**

**这条脚本证明的是「机制」，不是「接口能返回 200」**：

| 机制 | 断言方式 |
|---|---|
| M19 的「事件订阅 + 登记时查快照」**两条都要有** | 附件走**两种顺序**：① 先核实后登记 → 直接 `READY`（快照路径）；② 先登记后核实 → `PENDING` → 事件推到 `READY`（订阅路径）。任一缺失都会有一半红 |
| M04 与 M07 对「自定义字段」的**同一套定义** | M04 建字段 → M07 的 `PUT /requirements/{id}/custom-fields` 接受 → 从需求详情读回取值 |
| M22 的提案**真的**由 M17 执行 | AI 执行结果与「M17 直接 `select count(*)`」**逐字相等** |
| M13 的降级**可见** | Loki 不在时检索仍是 200，但带 `degradations[impact=LOG_STORAGE_UNAVAILABLE]` —— 「空结果」与「查不了」必须能区分 |
| M05 的审计是**跨模块**的唯一出口 | 按**本轮时间窗翻页**取全，断言 **22 个模块前缀**全在 |

#### ⚠️ 抓到的四个真缺陷（都已修 + 红验证）

| # | 缺陷 | 根因 | 处置 |
|---|---|---|---|
| **1** | **M09 除「创建」外<u>每一个</u>写操作都 400** —— 状态流转 / 步骤整组替换 / 标签替换 / 关联需求与任务 / 改字段。报错「变更分类 STATUS 不应携带字段名」 | `TestCaseWriteSupport.changeLogs` 把 `change.fieldName()` **无条件**传给 `TestCaseChangeLog.append`，而 `ChangeType` 的不变式是「只有 `UPDATED` 携带字段名」。**M07 / M08 的同位置都有 `changeType.carriesFieldName() ? change.fieldName() : null` —— M09 是唯一漏掉的** | 补上三元判断；新增 `TestCaseWriteSupportChangeLogTest`（**4 例**，逐分类断言 + 一条 `UPDATED` 对照）。**红验证**：回退该行 → `STATUS`/`LINK` 两例精确变红、`UPDATED` 对照仍绿 |
| **2** | 刚建好的服务器调 `connection-test` **偶发 409「服务器已被他人修改，请刷新后重试」** —— 而没有任何人在改它 | 探测是**数秒**的网络调用（实测 3.6 s），期间 M10 自己的 `ServerHeartbeatTask`（60 秒一轮、**覆盖全部服务器**）已写过这一行；`persist` 用**加载时**的版本 → 必冲突。⚠️ 这句文案会把用户引向「谁在改我的服务器」这个错误方向 | `testConnection` 在探测**之后**重新加载再写回；新增 `ServerConnectionTestReloadTest`（**1 例**）。**红验证**：把 `fresh` 换回 `server` → 精确变红 |
| **3** | **建字典项不传 `value` → 500 INTERNAL_ERROR** | `CreateDictionaryItemRequest.value` 的 javadoc 写着「**可为 null**」，而库里 `core.sys_dictionary_item.value` 是 **`NOT NULL`**；ORM 把 null 显式写进 INSERT → 撞约束。**契约与库层对同一字段给了两个答案** | 应用层兜底：**未给就取 `code`**（字典通行约定；改成「必填 400」是收紧契约，会让现有调用方失败）；新增 `DictionaryCommandServiceItemValueTest`（**3 例**，含「显式给的 value 必须原样保留」）。**红验证**：回退兜底 → 2 例精确变红 |
| **4** | **资源发现的审计全部落在 `tenant_id = 0`** —— 租户在自己的审计页看不到自己的发现记录，同时污染平台租户的审计 | `DiscoveryService.trigger` 把任务丢给 `discoveryExecutor` 时**没有绑定租户上下文**（拦截器只作用于请求线程），而审计取的是 `TenantContext.get()`。**M14 的 `RunOrchestrationService` 早就写了这一句并注明「2026-10-13 实测」—— M11 没抄到** | 绑定 + `finally` 清理（与 M14 同一手法）；由全链路冒烟的 `resource.*` 断言守住（修前该前缀根本不出现） |

> ⚠️ **四个缺陷的共同形态**：都不是「某个接口写错了」，而是**两个各自正确的东西之间的那一步**——
> 聚合的变更集对、`TestCaseChangeLog` 的校验也对，错的是「谁负责把字段名摘掉」；
> 探测逻辑对、心跳逻辑也对，错的是「这几秒里没人动那一行」的假设；
> DTO 说可选、库说非空，两边都「照自己的文档做」；
> 发现逻辑对、审计逻辑也对，错的是「后台线程也有租户上下文」的假设。
> **这正是「单模块测试结构上发现不了」的那一类。**

#### 仍需项目方拍板

- **O-56**：M07 的创建响应**刻意不含 `version`**（契约 §3.1 的示例里也没有），
  但它同时返回 `allowedActions: ["submit","cancel"]` —— **两个动作都要求 `version`**。
  → 调用方「创建后立刻流转」必须多一次 GET。M08 的创建响应是完整详情（含 `version`），
  M09 的三个创建端点返回**裸标识** —— **三个模块三个答案**。本脚本按契约走（先 GET 再流转），未改契约。

---

### 六、权限点覆盖面：一条**跨模块**守卫（2026-10-21 新增）

> 前两轮全在验证「接口跑得通」。这一轮换一个维度：**「声明了权限点」与「漏声明了」看起来一模一样** ——
> 而漏声明的后果是**任何登录用户都能调这个端点**。运行期也测不出来：冒烟脚本用的是 `TENANT_OWNER`，
> 它本来就什么都能调。

#### 发现：24 个模块里只有 4 个有这道静态守卫

`AiArchitectureTest` / `PluginArchitectureTest` / `ReportArchitectureTest` / `BillingArchitectureTest`
各自断言了「每条端点都有 `@RequiresPermission`」。**其余 20 个模块没有任何东西能发现漏注解** ——
谁加一个 `@PostMapping` 忘了注解，**全仓没有一个测试会红**。

#### 处置：`EndpointPermissionCoverageTest`（**3 例**，跨模块一条规则）

| 断言 | 守什么 |
|---|---|
| 每个端点都有 `@RequiresPermission`（白名单之外一条不许漏） | 漏注解 = 静默开放 |
| 豁免清单**每一条都真实存在** + 条数**恰好 16** | 端点改名后白名单静默失效，掩盖「新端点没权限点」 |
| 权限点前缀必须是**已注册模块**（22 个） | 前缀写错 = 声明了一个永远不生效的点（没人持有 → 连管理员也 403） |

⚠️ **只按类名过滤，不按包名**：第一版按 `package.contains(".adapter.input.web")` 过滤，
而 `PlatformInfoController` 在 `com.nexora`（Nexora_App）下 → **它逃出了这道守卫**
（放宽过滤后立刻多出 `PlatformInfoController#modules` 这一条）。这是 `MEMORY.md` 2.1 的「空匹配静默通过」的变体。
⚠️ **先断言「扫到了端点」**（`hasSizeGreaterThan(200)`）：过滤器写错时 0 条，而「没有一条缺注解」对空集合**恒真**。

#### 实测：14 个端点没有权限点 —— 逐个判定，15 条豁免**逐条写理由**

| 端点 | 判定 | 依据（都去代码里核过，不是猜） |
|---|---|---|
| `AuthController#{login,logout,me,changePassword}` | 豁免 | 身份来自会话本身，谈不上业务权限点 |
| `CiWebhookController#handle` | 豁免 | 外部 webhook，**token 即鉴权**，已在 `PUBLIC_ENDPOINTS` 放行 |
| `InvitationController#accept` | 豁免 | 契约 §九明写「**仅需登录**」；⚠️ 但发现了一个真风险 → **O-57** |
| `NotificationInboxController#{list,detail,markRead,markAllRead,unreadCount}` | 豁免 | 归属由**收件人过滤**保证：`NotificationAccessGuard.requireUserId()` + SQL `recipient_user_id = ?`，另有 **6 条跨用户集成用例**守着 |
| `PlatformInfoController#{ping,modules}` | 豁免 | 存活探针 / 平台模块目录（不含租户数据），菜单只按**模块启用**过滤（O-52） |
| `TenantController#{current,mine,switchTenant}` | 豁免 | 会话自身的租户；`switchTenant` 在控制器内**逐行校验「只能切到自己所属的租户」** |

#### ⚠️ 顺带发现一个真风险（已登记 **O-57**，本轮未改）

`POST /invitations/{token}/accept` 的 `userId` **取自请求体**，服务层直接
`employee.bindUser(command.userId())` —— **没有校验它等于当前会话用户**。
该端点需要登录（不在 `PUBLIC_ENDPOINTS`），会话身份是现成的，不用它是多余的；
后果是拿到令牌的人可以把员工绑到**别人的** `userId` 上。
⚠️ 但这是**已知的临时形态**：前端 `AcceptInvitationPage` 让用户**手填**「你的账号标识」，
页面上就写着「账号绑定与后续登录流程由 M03 提供，当前尚未接入」。
→ 改成取会话用户会让这个页面失效，属跨模块行为变更，**须先拍板**（三条备选见 `OPEN-DECISIONS.md`）。

#### 红验证

去掉 `EXEMPT` 里的 `AuthController#me` 一条 → 该用例**精确列出** `["AuthController#me"]`；加回去 → 全绿。

#### 与既有测试的分工

`PermissionEnforcementIntegrationTest`（运行期）证明的是「**声明了会生效**」（401 / 403 / 粒度）；
本守卫证明的是「**每一条都声明了**」。两件缺一不可 —— 前者发现不了「压根没声明」的端点。

---

### 七、并发冒烟：**两个请求同时到**时防线还在不在（2026-10-21 新增）

> 前三轮（单模块冒烟 / 全链路 / 权限守卫）全是**单线程**的：它们证明「一次请求做对了」，
> 但证明不了「两次请求同时来，只有一个生效」。而本项目的历史缺陷里，
> **累计类校验与状态机闸门恰恰是只在并发下才出问题的**（`MEMORY.md` 4.15：M21 两笔在途退款各自都能过校验）。

**脚本**：`scripts/e2e/concurrency_smoke.py`（**7 段 / 32 项断言**，连跑三遍全绿）
**手法**：`threading.Barrier(2)` 让两个请求**同一瞬间**出发 —— 顺序发两次也能触发乐观锁，
但**触发不了**「两个都在读到旧状态之后才写」的窗口，而那正是要测的东西。

**断言口径（每条都问三个问题）**：
1. **恰好一个成功** —— 两个都成功 = 防线不存在；
2. **另一个是 4xx** —— 5xx 说明「撞了防线但没翻译成业务错误」；
3. **错误码是那一个具体的** —— 不是泛化的 `BAD_REQUEST` / `INTERNAL_ERROR`。

| 段 | 场景 | 期望的防线 | 首轮实测 |
|---|---|---|---|
| C1 | 同一服务器并发触发两次资源发现 | 应用层 `findRunning` + 库层 `uk_discovery_run_running` | **202 + 500** |
| C2 | 同一需求并发 `submit` | 状态机 + 乐观锁 | 200 + 409 `REQUIREMENT_CONCURRENT_MODIFICATION` ✅ |
| C3 | 同一需求并发 `approve` | 乐观锁 | 200 + 409 ✅ |
| C4 | 同 code 并发建字典类型 | 服务层查重 + `uk_sys_dictionary_type` | **201 + 500** |
| C5 | 同一邀请令牌并发接受 | 邀请状态机 | **200 + 200** |
| C6 | 同一 AI 提案并发执行 | 提案状态机 + 乐观锁 | 200 + 409 `AI_VERSION_CONFLICT` ✅ |
| C7 | 同一笔支付并发两笔退款（合计超额） | 累计校验「已占用 + 本次 ≤ 已付」 | **201 + 201（退了 120%）** |

#### ⚠️ 抓到的三个真缺陷（都已修）

| # | 缺陷 | 根因 | 处置 |
|---|---|---|---|
| **1** | **撞唯一索引 → 500**（M11 发现轮次、M04 字典类型） | 各模块的「查重 + 插入」都是**先查后插**：并发下两个请求都查到「不存在」，第二个 INSERT 撞库层唯一约束。库层防线本身是对的，但 Spring 抛 `DuplicateKeyException` —— 它不是 `NexoraException`，落进 `Exception` 兜底 → **500**。用户看到「服务器内部错误」，真实原因是「别人先建了」 | ① **全局**：`GlobalExceptionHandler` 新增 `DuplicateKeyException → 409 CONFLICT`，消息里只带**约束名**（不带 `Key (...)=(...)` 那段真实数据）；② **模块级精确翻译**：M11 → `RESOURCE_DISCOVERY_IN_PROGRESS`、M04 → `SYS_DICTIONARY_CODE_DUPLICATED` |
| **2** | **同一邀请令牌并发接受 → 两个 200** | 邀请表**没有 `version` 列**，「先读、内存跃迁、整行 save」在并发下两个请求都读到 `PENDING`、各自写回 `ACCEPTED`，**后写的覆盖先写的** → 两个调用方都以为成功，「令牌一次性」被悄悄绕过 | 新增 `acceptIfPending`：`UPDATE … WHERE status='PENDING'`，**影响 0 行 = 被别人先领走** → `INVITATION_ALREADY_ACCEPTED`（`MEMORY.md` 4.15 的条件更新，不是乐观锁）。⚠️ 用**补丁实体 + ignoreNulls=true**，否则会把其余列刷成 NULL |

> ⚠️ **缺陷 1 的通用面**：这不是两个模块的问题，是**全仓的形态** —— 任何「先查后插」在并发下都靠库层唯一约束兜底，
> 而兜底抛的异常默认是 500。所以修在**全局处理器**（一处），模块只在有更好错误码时覆盖。

| **3** | **同一笔支付并发退款 → 退了 120%**（真金白银） | `RefundCommandService.create` 是 check-then-act：「已占用 + 本次 ≤ 已付」里的「已占用」由 `sumReservedByPayment` **读出来**，`findById` 不加锁 → 两个并发请求读到同一个旧值（0），**都能通过校验**。实测在 **9900** 的支付上并发两笔 **5941** → 库里合计 **11882** | 退款创建改用 `PaymentStore.lockById`（`SELECT … FOR UPDATE`），把「读支付 → 读已占用 → 校验 → 插入」串行化在**支付那一行**上（累计口径的对象）。⚠️ 锁必须加在**被累计的父行**，且与读累计值在**同一事务**里；守卫 `RefundCommandServiceLockTest`（断言用 `lockById`、不用 `findById`），红验证：换回 `findById` → 立刻红 |

> ⚠️ **C7 是这一轮唯一「钱」的场景，也是最该先跑的一段**：
> 缺陷 1/2 的结果是「多了一条记录 / 多了一次状态跃迁」，可以事后清理；
> 而 C7 的结果是**多退了一笔钱**，事后只能靠对账发现。
> ⚠️ 它与 `MEMORY.md` 4.15 记的 M21 历史缺陷**同形**（当时修的是「只算成功态、不算 PENDING」），
> 但那次修的是**口径**，这次修的是**并发** —— 口径对了，不加锁照样超额。

#### ⚠️ 本轮自己造成的一个回归（被脚本当场抓到）

用 Python 改 `InvitationCommandService` 时，`s.replace(旧, 新)` **匹配到了两处同形代码**
（`acceptInvitation` 与 `sendInvitation` 都以 `save` + `publish` 结尾），把**发出邀请**的
`save` 也一起删了 → 发邀请返回 **201 但 `id: null`、库里没有行**。
→ 被 C5 抓到（「发出邀请 → 201 且带令牌」过了，但接下来两次 accept 都 404）。
→ 教训：`str.replace` 的 `assert 旧串 in 内容` 只证明**存在**，不证明**唯一**；
批量改文件必须 `assert 内容.count(旧串) == 1`（`MEMORY.md` 六 的补充）。

---

### 八、跨租户隔离冒烟：**A 能停用 B**（2026-10-22 新增）

> 前四条脚本（单模块 / 全链路 / 权限守卫 / 并发）**全部只用一个租户**（`tenant 1`）。
> 也就是说，这个 SaaS 最重要的那条不变量 ——「A 看不到也动不了 B 的数据」——
> 从来没有被端到端验证过。而它坏掉时的表现是**最坏的一种**：不报错、不告警，只是悄悄生效。

**脚本**：`scripts/e2e/cross_tenant_smoke.py`（**10 段 / 33 项断言**，连跑三遍全绿）
**前置**：需要一个能登录的平台管理员（租户 0）。⚠️ 引导只在「系统里一个用户都没有」时创建它，
而 e2e 库里早有用户 → 引导被跳过、密码未知，因此**一次性重置**（只对 e2e 库）：

```sql
UPDATE core.iam_user
   SET password_hash = (SELECT password_hash FROM core.iam_user WHERE username = 'notify'),
       status = 'ACTIVE'
 WHERE username = 'admin';
```

**它验证的十件事**：开租户（M01）→ 在新租户里建第一个 `TENANT_OWNER`（M03 平台级建号）→
新账号登录且**会话租户就是新租户** → 两边各建自己的数据 →
**A 读/改 B 的项目与需求 = 404**、**B 读 A 的 = 404** → 列表互不含 →
**伪造 `X-Tenant-Id` 头无效** → **A 读/写 B 的租户配置与开关 = 404** → 审计互不含。

#### ⚠️⚠️ 抓到的缺陷：M01 的租户管理接口没有「作用域」概念

| 实测 | 结果 |
|---|---|
| A（租户 1 的所有者）`GET /api/v1/tenants?page=1&pageSize=5` | **200，列出全部 2 个租户** |
| A `GET /api/v1/tenants/{B}` | **200，读到 B 的编码 / 名称 / 状态** |
| A `POST /api/v1/tenants/{B}/disable` | **200 —— B 立刻变成 `DISABLED`** |
| A `PUT /api/v1/tenants/{B}/settings/{key}` | **200，写进了 B 的配置** |
| A `GET /api/v1/tenants/{B}/features` | **200，读到 B 的开关** |

**根因不是「缺权限点」**（`tenant:view` / `tenant:setting:update` / `tenant:disable` 都是有的、也是对的）——
缺的是**作用域判定**：这些权限点**租户所有者都持有**，而路径里的 `{tenantId}`
被直接当成操作目标，**没有和会话租户比对**。
> 一句话：`tenant:disable` 这个权限点的语义是「管理租户」，
> 但它没有回答「管理**哪个**租户」—— 而答案显然是「自己的」。

**处置**：新增 `TenantScopeGuard`（M01 web 层，**一处实现**）：

- **平台级**（会话租户 = `0`）→ 允许跨租户。依据是 O-19 的结论：
  平台管理员是**归属租户 0 的真实账号**，所以「会话租户是 0」就等价于「平台级调用」，
  不必再查角色（M01 也不该依赖 M03 的角色模型）；
- **租户级** → 路径租户必须等于会话租户，否则 **404**（不是 403 —— 403 等于确认「这个 id 存在」）；
- `GET /tenants` 对租户级调用者**只返回自己那一条**（否则「列出租户」就是一份跨租户名录）。

覆盖 **11 个端点**：`TenantController` 的 `detail` / `update` / `enable` / `disable` / `archive`
（后三个共用私有 `changeStatus`，守卫只写一次）+ `TenantConfigurationController` 的
`settings` 4 个 + `features` 3 个。
守卫单测 `TenantScopeGuardTest`（3 例：平台放行 / 同租户放行 / 跨租户 404）；
**红验证**：把判定改成恒真 → 跨租户那例立刻红。

#### ⚠️ 两个「测不到」的坑（值得记）

1. **缺 `version` 的 PATCH 会先被 Jakarta Validation 拦成 400** ——
   400 只证明「请求体不合法」，**证明不了跨租户被挡住**。给 `version: 0` 才真正走到业务层拿到 404。
2. **企业编码是 `^[a-z][a-z0-9-]{1,31}$`**（小写开头、不许大写）——
   大写编码会 400，脚本会误以为「建企业失败」。

---

### 九、跨模块隔离**矩阵**：M01 的越权是一类，不是一处（2026-10-22 新增）

> 上一节只测了 M01。而「路径里的 id 不按租户过滤」是**一类**缺陷 ——
> 只测一处会给人「隔离已验证」的错觉。这一节把它做成矩阵：**每个模块抽一个资源，
> 用 B 的 token 造，用 A 的 token 去碰**。

**脚本**：`scripts/e2e/cross_tenant_smoke.py` 的 `T4b` / `T4c`（整条脚本 **11 段 / 50 项断言**）

| 模块 | B 造的资源 | A 的探针 | 结果 |
|---|---|---|---|
| M04 系统 | 自定义字段 | `PATCH /system/custom-fields/{id}` | **404** ✅ |
| M10 服务器 | 服务器 + 凭据 | `GET /servers/{id}` | **404** ✅ |
| M14 CI | 仓库 | `PATCH /ci/repositories/{id}`（无 GET-by-id，用改） | **404** ✅ |
| M15 部署 | 环境 | `PATCH /deployment/environments/{id}` | **404** ✅ |
| M17 数据库 | 连接 | `POST /database/query`（**拿它查库**） | **404** ✅ |
| M13 日志 | 日志源 | `PATCH /log/sources/{id}` | **404** ✅ |
| M19 存储 | 预分配的对象 key | `GET /storage/objects/download-url?key=…` | **404** ✅ |
| M22 AI | provider | `GET /ai/providers`（看 A 能否看到 B 的） | **200 —— 能看到** ⚠️ 设计如此 |

#### ⚠️ 抓到的缺陷：**HTTP 方法写错 → 500**

矩阵第一版用了 `GET /ci/repositories/{id}`，而该路径只有 `PATCH`/`DELETE` —— 返回的是
**500 INTERNAL_ERROR**，日志里是 `HttpRequestMethodNotSupportedException`。

- **根因**：它**不是** `NexoraException`，落进 `Exception` 兜底 → 500。
- **为什么这算缺陷**（不只是状态码不好看）：
  ① 5xx 告警被「客户端方法写错」污染，真正的事故淹没在噪声里；
  ② 调用方看到「服务器内部错误」会去查服务端，而**正确动作是改方法**。
- **处置**：`GlobalExceptionHandler` 补两条 —— `HttpRequestMethodNotSupportedException → 405`、
  `HttpMediaTypeNotSupportedException → 415`（`ErrorCode` 补 `METHOD_NOT_ALLOWED` / `UNSUPPORTED_MEDIA_TYPE`）。
  断言写进 `T4c`：`GET /ci/repositories/1` → **405 `METHOD_NOT_ALLOWED`**。

> ⚠️ **同一个坑在本轮出现两次**：我先按「应该有 GET」写探针，两次拿到 500 都以为是跨租户泄漏。
> **500 不等于越权** —— 它只说明「这个请求把服务端弄炸了」。
> 判据必须落到**具体状态码 + 错误码**，否则会把「我调错了」当成「系统有洞」。

#### ⚠️ M22 的「共享」不是漏了隔离，是**设计取舍**（登记 O-58）

`platform.ai_provider` 是**平台级资产**（`tenant_id = 0`，库里有 `ck_ai_provider_platform` 钉住），
设计原话是「租户看到的是『平台配了哪些模型』」。所以脚本**反过来断言**：A 也能看到 B 建的那条 ——
把设计口径钉在脚本里，避免下一个人误以为漏了隔离。

⚠️ 但这意味着：**任何持有 `ai:manage` 的租户所有者都能改全平台的模型端点**
（设计文档自己写了「换 `base_url` = 把所有租户的数据导到另一个地址」）。
这不是实现 bug，是**权限点归属**的取舍 → **O-58**，三条备选见 `OPEN-DECISIONS.md`，本轮未改。

---

### 十、前端 → 后端**路径**守卫（2026-10-22 新增）

> 前九条都是后端。这一轮补前端的第一个**跨栈**守卫：
> 前端 ~418 处 API 调用与后端 ~514 条路由是**手写对齐**的，而没有任何东西在检查它们还对得上。

**新增**：`frontend/src/guard/api-path-parity.test.ts`（**4 例**，纯文本比对，不启后端、不连库）

| 断言 | 守什么 |
|---|---|
| 扫描范围非空（后端 > 400 / 前端 > 300） | 正则写错 = 空匹配 = **全绿但没查** |
| 前端每一处调用都能在后端找到 | 路径写错 / 后端改路径 / 后端删端点 → **运行时 404**，编译与单测都发现不了 |
| `KNOWN_DYNAMIC` 没有失效条目 | 动态路径改了要同步清理，否则白名单变化石 |
| 每条动态登记都有理由 | 空理由等于没登记 |

**实测结论：0 处真实漂移**（418 处调用全部对得上），只有 1 条需要白名单：
`POST /tenants/{id}/{action}`（`enable`/`disable`/`archive` 由参数决定）。

⚠️ **这条守卫今天是绿的 —— 它的价值是「以后红」**：
「前端调了一个不存在的端点」既不是编译错误、也不是单测能发现的，只有真点到那个按钮才 404。
**红验证**：把 `/ai/limits` 改成 `/ai/limit` → 守卫**精确报出** `GET /api/v1/ai/limit ← frontend/src/modules/ai/api.ts`；改回即绿。

#### ⚠️ 写这条守卫时踩的四个坑（都影响「扫得全不全」）

1. **后端有的控制器没有类级 `@RequestMapping`**（方法上写绝对路径，如 `InvitationController`）——
   按类级前缀拼路径会**整类漏掉**。→ 没有类级前缀时用空串，方法路径原样用。
2. **类级前缀只能从 `class` 声明之前找** —— 否则会把某个方法上的 `@RequestMapping`
   当成类前缀，**后续拼出来的路径全错**（而且不会报错）。
3. **模板串里的函数型插值**（`${toQueryString({ confirmed })}`）内部有 `}`，
   会让 `${...}` 规则**提前截断**，把路径尾部吃成 `**)}`。→ 先剥离查询串助手，再把其余函数型插值当路径参数。
4. **`${BASE}` 这类模块常量要先替换**，否则 `/organizations` 会被归一成 `*`，
   与后端的 `/api/v1/organizations/...` 永远对不上。

> ⚠️ 四个坑的共同点：**都不会让守卫报错，只会让它少扫**。
> 所以第一条断言必须是「扫到了多少」—— 这正是 `MEMORY.md` 2.1 那条纪律的又一次复现。

---

### 十一、监控告警流水线：**规则 → 评估 → 实例 → 确认/静默**（2026-10-22 新增）

> M12 的核心能力是「阈值触发告警」，而它**只有定时任务**（`@Scheduled` 60 秒一轮、`initialDelay` 90 秒），
> 没有 HTTP 触发口。于是：全链路只验证到「探测项能执行、结果落库」（S9），
> **告警会不会出来**从来没被验证过；单测覆盖的是 `AlertRuleEvaluator`（纯函数），
> 覆盖不到「调度器真的接上了」。
>
> ⚠️ 这条链断掉的典型形态：求值器全绿、探测结果也在库里，但**告警永远不出现** ——
> 因为调度器没注册、事务边界不对、或规则查询漏了 `enabled`。

**脚本**：`scripts/e2e/monitor_alert_smoke.py`（**7 段 / 17 项断言**，约 90–200 秒）
**慢是刻意的**：把等待换成直调 `evaluateAll()` 就测不到「调度器有没有接上」。

| 段 | 断言 |
|---|---|
| S1 | 探测失败被记录（目标端口无服务） |
| S2 | 能建 PROBE 规则（绑到该探测项） |
| S3 | **等两轮调度**：先 `PENDING`，再 `FIRING`；严重级与对象键都对 |
| S4 | ⚠️ **现状**：告警触发了但收件箱**一条都没有**（未配工作流 → 不发，见 **O-59**） |
| S5 | 确认 → `acknowledgedAt`；静默 → `silencedUntil`；**两者都不改状态机** |
| S6 | 环回目标被出站策略拒绝（`TARGET_BLOCKED`），且计为失败 |

#### ⚠️ 抓到的缺陷：PROBE 规则不传 `probeId` → **500**

`AlertRule` 的 PROBE 构造器把 `probeId` 声明成**原始类型 `long`**，而应用层传的是 `Long` ——
`null` 在**调用点**拆箱就 NPE 了，**领域层那条不变式（`probeShaped` 要求 probeId 非空）根本没机会执行**。

- 正确行为是 **400**（`MONITOR_RULE_SOURCE_MISMATCH`：「规则类型与它的条件字段不匹配」）；
- 修法：构造器参数改成**装箱 `Long`**，让 `null` 能进到 `applyConditions`，由领域层拒掉。
- 这正是 `MEMORY.md` 2.14 那条「原始类型 + 缺失字段 = 静默的 0」的**反向**形态：
  这里是「原始类型 + 缺失字段 = **500**」。判据一样 —— **可空的东西必须装箱**。

#### ⚠️ 顺带修掉链路里一个「假绿」

链路的通知段用了 **mustache 语法** `{{name}}`，而渲染器只认 `${name}`（`01-module-design` D104）——
于是模板**原样入库**，库里就是 `全链通知 {{name}}`，而链路只断言了「读回了这条通知」→ **一直绿**。

- 修：模板改用 `${name}`；**并加两条断言** —— 标题里必须是变量值、渲染后不得残留 `${` 或 `{{`。
- ⚠️ 这类「断言太松」比缺陷本身更值得记：**「读回了」不等于「渲染对了」**。

#### ⚠️ 恢复路径（FIRING → RESOLVED）为什么端到端测不了

`OutboundAddressPolicy` 拒绝环回 / 私网 / 链路本地 / 组播地址（SSRF 防线），**没有配置开关**；
而这个沙箱里连 `https://example.com` 都被解析到内网地址（透明代理）→
**任何**探测都拿不到「成功」结果 → 恢复路径需要一次成功探测，端到端无法构造。

→ 该路径由**单元测试**覆盖（`AlertRuleEvaluator` 的 `FIRING + NOT_SATISFIED → RESOLVED`，含 4 条非法边不可达）；
→ 脚本里改为断言**防线本身**（`TARGET_BLOCKED`），并把这个环境限制写在段注释里 —— **不假装测过**。

---

### 十二、事件驱动通知：**配了也发不出去**（2026-10-22 新增）

> `NotificationFacade.sendByEvent(eventCode, variables)` 是所有模块「出事通知人」的**唯一出口**：
> M12 告警、M14 CI 失败、M15 发布失败都调它。而它的机制（事件码 → 工作流 → 模板 → 渠道 → 收件人）
> **从来没有被验证过** —— 因为没有任何 HTTP 入口能触发它。

**验证方式**：把告警脚本的 S2b 段改成「先配模板 + 工作流（带收件人）」，再跑一遍完整告警链路。
**结果**：配好之后**依然收不到** → 顺着查，挖出两个实现缺陷。

#### ⚠️⚠️ 缺陷 1：工作流**根本没有收件人字段**

`sendByEvent` 的判定是：工作流不存在 → `noWorkflow`；停用 → `disabled`；
**启用但没配收件人 → `recipientsMissing`（明确拒绝，不静默跳过）**。

而收件人配不上：

| 层 | 有没有收件人 |
|---|---|
| `UpsertWorkflowRequest`（DTO） | **没有** |
| `UpsertWorkflowCommand`（命令） | **没有** |
| `NotificationCommandService.upsertWorkflow` | **没调** `updateRecipients` |
| `NotificationWorkflow.updateRecipients`（领域） | 有，但**零调用方**（只有单测调） |
| `NotificationWorkflowResponse`（响应） | **没有**（配了也读不回来） |

→ 于是每条工作流都恒为「启用但没配收件人」→ `recipientsMissing` → **静默不发**。
这正是 `MEMORY.md` 2.19 那类「**交付了但不可用**」：领域能力齐了，入口没接。

**修**：三层都补 `recipientUserIds`（`null` = 不改、空列表 = 清空、重复 id 去重），
服务在 create/update 后调 `updateRecipients`；响应把收件人读回来。

#### ⚠️⚠️ 缺陷 2：后台线程里 `resolve()` 直接抛异常，**把整个求值循环打断**

补上收件人后**仍然**收不到。查库：告警 `state = FIRING` 但 `notified_at` **为空**，
而日志里没有任何 M12 的 WARN —— 只有一个：

```
ERROR o.s.s.s.TaskUtils$LoggingErrorHandler - Unexpected error occurred in scheduled task
cn.dev33.satoken.exception.SaTokenContextException: SaTokenContext 上下文尚未初始化
  at ... CurrentOperatorResolver.resolve(CurrentOperatorResolver.java:38)
  at ... NotificationFacadeImpl.sendByEvent(NotificationFacadeImpl.java:94)
  at ... AlertEvaluationService.notify(AlertEvaluationService.java:243)
```

- **根因**：Sa-Token 的上下文**依附于请求**。在 `@Scheduled` 线程里调 `StpUtil` 不返回 `null`，
  而是**抛** `SaTokenContextException`。`CurrentOperatorResolver.resolve()` 没有判这一层。
- **后果**比「通知没发出去」更重：异常从 `notify()` 冒出去（它只 catch 领域/DB 两类），
  **整个 `evaluateAll()` 循环被打断** —— 同一轮里后面的规则全部不评。
  而且**下一轮也不会补发**：状态已经是 FIRING，不再产生 `PENDING → FIRING` 的转换（`firesOn` 只认这一条边）。
- **修**：`resolve()` / `userId()` 先判「当前线程有没有请求上下文」，
  没有就返回 `anonymous` / 空。⚠️ 判据用**事实**（有没有请求）而不是 `catch` Sa-Token 的异常 ——
  后者会连带吞掉「请求里 token 解析失败」这类真问题（那本该是 401）。
- **守卫**：`CurrentOperatorResolverBackgroundTest`（2 例：无请求 → `anonymous` / 空）。
  顺带记一条：**单测里塞 `ServletRequestAttributes` 并不会初始化 Sa-Token 的上下文**，
  那样测出来的是脚手架假象 —— 已从测试里删掉并注明。

#### 验证

`monitor_alert_smoke.py` **22/22**（7 → 8 段）：模板 → 工作流（带收件人）→ 告警 `PENDING` → `FIRING`
→ **站内信到达** → 变量已渲染（不残留 `${`）。回归：全链路 156、并发 32、跨租户 50 全绿。

> ⚠️ 这两个缺陷**任何一个单测都发现不了**：第一个是「入口没接」（领域测试全绿），
> 第二个是「线程模型」（单测在测试线程里跑，没有请求上下文的问题只在真调度里暴露）。
> 只有**把整条链在真实调度里跑一遍**才会现形 —— 这正是这一轮的价值。

---

### 十三、跨模块通知：**三个生产者 → M20**（2026-10-22 新增）

> `NotificationFacade.sendByEvent(eventCode, …)` 是所有模块「出事通知人」的**唯一出口**，有三个生产者：
> M12 告警、M14 CI 失败、M15 发布失败。第十二节修好了它背后的两个实现缺陷，
> 本节把**另外两个生产者**也验到底 —— 它们与 M12 的差别是「调用方在**异步执行线程**里」。

**脚本**：`scripts/e2e/notification_smoke.py`（**7 段 / 28 项断言**）

| 段 | 断言 |
|---|---|
| N1 | 建模板 + 工作流（带收件人）；只配 `ci.run.failed` |
| N2 | CI 失败 → **通知到达收件箱**（异步执行线程里的 `sendByEvent` 是通的） |
| N3 | ⚠️ **停用工作流 → 不发**（`DISABLED` 是「我没开」，不是错误 —— 适配器只对 `RECIPIENTS_MISSING` 记 WARN） |
| N4 | 启用后再发一次 → **通知到达** |
| N5 | ⚠️ 标题里是**变量值**、不残留 `${`（「收到了」≠「渲染对了」） |
| N6 | ⚠️⚠️ **收件箱按用户隔离**：现建第二个账号，读不到别人的通知；详情 404（不是 403） |

#### ⚠️ N6 为什么单列（这是本模块最严重的一条）

收件箱的 5 个端点**没有权限点**（`04` §1.1 —— 造一个 `notification:inbox` 会是**死配置**）。
于是**唯一的防线是「按当前用户过滤」**，两处缺一不可：

1. `NotificationAccessGuard.requireUserId()` —— 拿不到就 **401**（而不是拿 `"anonymous"` 去查库）；
2. 仓储 SQL 里的 `recipient_user_id = ?`。

⚠️ 漏掉第 2 处的后果是**租户内任何人都能读全租户的通知，而且不报错** ——
它**不会让任何一条现有测试变红**（成功路径依然成功）。
脚本用「现建第二个账号 + 用它读收件箱」把这个反例真的构造出来（不是"跳过"）。

**新增守卫**：`InboxRecipientFilterGuardTest`（4 例，源码级）——
断言收件人过滤**恰好 4 处**（`findByIdForRecipient` / `inboxFilter` / `countUnread` / `markAllRead`），
且四个方法**逐个点名**都有（防止「总数对但错位」）。
**红验证**：摘掉 `countUnread` 那一行 → **2 例立刻红**。

#### ⚠️ 写这条守卫时踩的两个坑

1. **`indexOf(方法名)` 会命中类注释** —— 类注释里正好写着「四个方法都有那个条件」，
   于是守卫在一片注释里找条件，永远找不到（**守卫自己写的第一个版本就栽在这**）。
   → 必须匹配**实现行**（`public … 方法名(`）。
2. **同一规则有两种形状**：直接写条件，或委托 `inboxFilter(...)` 助手
   （`listInbox` 用后者 —— 计数与列表共用一组条件，避免「列表 3 条、总数 10 条」）。
   → 断言必须接受两种形状，但**必须命中其中一种**。

---

### 十四、只读 SQL 检查器：**对抗性验证挖出「拆自己安全带」（2026-10-23 新增）**

> AGENTS.md 的硬底线之一是「第一阶段数据库查询默认只读」。M17 的只读防线是**三层**：
> ① 检查器（`ReadOnlySqlValidator`）② 连接初始化显式发 `SET … TRANSACTION READ ONLY` ③ 账号只读。
> 既有 58 例矩阵测的是「**已知**的攻击形状」；这一轮反过来 —— 拿 **27 条对抗性输入**去打，
> 看哪些能穿过去。

**结果：放行 8 条，其中三条关掉的正是第 ② 层防线自己。**

| 输入 | 后果 |
|---|---|
| `SELECT set_config('default_transaction_read_only','off',false)` | **关掉会话只读** |
| `SELECT @@max_execution_time := 0` | **关掉超时兜底** |
| `SELECT /*+ MAX_EXECUTION_TIME(999999999) */ * FROM t` | **把超时拉到形同没有** |
| `SELECT @x := 1` | MySQL 用户变量赋值（会话状态） |
| `SELECT nextval('s')` | 推进序列（原口径靠第 ② 层拒） |

#### 处置：新增 **R7「会话副作用」**

判据三条，**全在 AST 上**（不做文本匹配，否则会被注释 / 大小写 / schema 前缀 / 字符串字面量绕过）：

1. **禁止函数名集合**（去 schema 前缀、小写）：`set_config` / `setval` / `nextval` / `lastval` / `pg_reload_conf` / `pg_rotate_logfile`；
2. **变量赋值**（`VariableAssignment`）；
3. **语句级提示**（`getOracleHint()`）。

⚠️ **刻意保持窄**：`pg_read_file` / `dblink_exec` / `lo_import` / `pg_terminate_backend`
是**账号权限**层的问题，按 `01` D104 原口径不在检查器展开 ——
已在 `ReadOnlySqlValidatorAdversarialTest` 的「刻意放行」里**逐条登记**，避免下一个人当成漏拦。

**用例**：`ReadOnlySqlValidatorAdversarialTest`（**46 例**：31 条必须拒 + 6 条刻意放行 + 10 条不得误伤）。
既有 58 例矩阵同步更新（`nextval` 从「刻意放行」移到「R7 拦」——这是**设计口径的变更**，已回写 `01` D104）。

#### ⚠️⚠️ 实现期两条判定实验结论（都反直觉，别再踩）

1. **`ExpressionVisitorAdapter` 默认不向下递归** ——
   `WHERE x = (SELECT set_config(…))` 在 `EqualsTo` 层**既不访问 `Function` 也不访问子查询**（探针输出 `seen=[]`）。
   要进子查询**必须**在构造时给一个 `SelectVisitor`。
   ⚠️ 我最初只重写 `visit(Function)`，结果「藏在子查询里的 `set_config`」**整条漏掉** ——
   这个缺口是**测试抓出来的**，不是看代码看出来的。
2. **jsqlparser 5.4 的 API 与 4.x 不同**（本项目用 5.4，我一开始照 4.6 的 javap 写，编译就炸）：
   - 括号子查询是 `ParenthesedSelect`（4.x 叫 `SubSelect`）；
   - `SelectItem` **自带** `getExpression()`（4.x 的 `SelectExpressionItem` 已并入）；
   - 变量赋值是 **`VariableAssignment`**，**不是** `UserVariable` ——
     后者只对应「**读**」（`SELECT @x`，无副作用，不该拦）。我按 `UserVariable` 写，三条 MySQL 用例全漏。

> ⚠️ 这三条都是「**猜 API / 猜结构**」的代价。判定实验（写 20 行探针 + 跑一次）比读文档便宜得多。

---

### 十五、密钥不外泄：**动态**契约守卫（2026-10-23 新增）

> AGENTS.md 的硬底线之一：「所有 Secrets 禁止明文进入代码、日志、审计、示例」。
> 而这类缺陷的形态**特别难发现**：① **不报错**（多带一个字段，状态码与现有测试全不受影响）；
> ② **不可撤销**（一旦进了响应体/日志/审计表，可能已被缓存、采集、截图 —— 只能轮换）；
> ③ 多为「顺手」造成（为排查把实体直接返回）。

**新增**：`Nexora_App/src/test/java/com/nexora/contract/SecretLeakContractTest.java`（**3 例**）

**做法**：**真的调一次会写凭据的端点**（`POST /server-credentials`，提交一段独特的明文），
然后在**整段响应报文**里断言三样都不出现：

1. 刚提交的**明文**；
2. 凭据**密文**列名（`encryptedSecret` / `encryptedKey` / `ciphertext` / `cipherText` / `privateKeyPem` / `secretBase64`）。

⚠️ **为什么扫「整段报文」而不是逐字段**：逐字段只能覆盖**你以为会出现的字段**，
而缺陷恰恰来自「多了一个你没想到的字段」—— 扫整段对新增字段天然免疫。

⚠️ **反过来也要防「断言太松」**：`doesNotContain(secret)` 在 **secret 为空**时**恒真**（等于没测）。
所以用例先断言「明文非空」，再断言「确实写入成功（2xx）」，最后才断言不回显。
另有 **1 例专门自检「至少观察到一段非空报文」** —— 防止守卫退化成「什么都没扫」。

**红验证**：往 `ServerCredentialResponse` 里注入一个 `encryptedSecret` 字段 →
守卫**立刻红**并指出是哪个 token、在哪个响应里；恢复后即绿。

#### ⚠️ 首跑的一次误报（值得记：守卫也会「对着正确的设计报错」）

第一版把 **`keyVersion`** 也列进了禁止词 —— 它出现在建凭据的响应里（`"keyVersion":"v1"`），
于是守卫红了。但**那是设计明确要求的**：
`04-api-contract` §173 要求返回它、DTO 注释写明「**版本号不是密钥材料**」，
`01-module-design` §317 的审计口径也记它（轮换运维需要知道「这条凭据用的哪版主密钥」）。

→ 已收窄断言，并把判据写进注释：**「能不能据此还原/定位密钥材料」**，
而不是「名字里有没有 key」。
> ⚠️ 这条与 `MEMORY.md` 1.10 同族：**守卫报红时先问「是我错了还是它错了」** ——
> 把正确的设计判成缺陷，会让下一个人去「修」对的东西。

---

### 十六、⚠️⚠️ **第一次跑集成测试组，挖出我自己引入的三个回归**（2026-10-23）

> **触发点**：这一轮新增的 `SecretLeakContractTest` 属于 `@Tag("integration")` 组 ——
> 而父 pom **默认排除**它（`mvn install` 只跑单元 + 架构，不需要 PG / Loki）。
> 为了验证新守卫，第一次手动跑了完整集成组：
>
> ```
> mvn -pl Nexora_App test -Dnexora.test.excludedGroups= -Dgroups=integration -Dnexora.test.datasource=local
> ```
>
> **结果：840 例里 13 例失败 —— 其中 7 例是我这几轮改动引入的回归。**

#### 回归 1（第六轮引入）：平台级判据太窄，平台管理员读不到自己租户

`TenantScopeGuard` 第一版把「平台级」定义成**会话租户 = 0**。
但**会话里只存了租户、没存角色**（`TenantSession` 只写 `nexora.iam.tenantId`）——
于是「持有 `PLATFORM_ADMIN` 且归属**非 0** 租户」的会话被误判为租户级，
`TenantApiIntegrationTest` 报 **404**（读自己租户的详情/配置都被拦）。

**修**：判据改成「会话租户 = 0 **或** 持有 `tenant:platform:manage`」（新注册的平台级权限点，
只有 `PLATFORM_ADMIN` 持有）。守卫从静态工具类改成 Spring bean 以注入 `PermissionChecker`。
⚠️ **两个条件取「或」**：只靠会话租户会漏掉上面的合法形态；只靠权限点则让跨租户兜底依赖 M03 的配置。

#### 回归 2（第四轮引入）：`revokeInvitation` 的落库被误删

第四轮改 `acceptInvitation` 时用 `str.replace` 删掉了「不再整行 save」的那一行 ——
但那次替换**同时命中了 `revokeInvitation` 里同形的 `save`**（与当时 `sendInvitation` 那次误删同族）。
后果：**撤销只改内存、不落库** → 接口返回 `REVOKED` 而库里仍是 `PENDING` →
**接受已撤销的邀请照样成功**（`撤销邀请` 用例期望 409 得到 200）。

**修**：补回 `save`。⚠️ 与 accept 不同：accept 有 `acceptIfPending` 做条件更新，
**revoke 没有对应的条件更新方法**，所以它的落库只能靠 save。

#### 回归 3（本轮引入）：无 ON 的 JOIN 让校验器抛 `IndexOutOfBoundsException`

R7 扫描 JOIN 的 ON 表达式时调了 `Join#getOnExpression()` ——
而 jsqlparser 5.4 的这个方法内部是 `onExpressions.get(0)`：
**没有 ON 子句时（`CROSS JOIN` / `JOIN … USING`）列表为空 → 抛异常 → 冒到控制器成 500**，
而那是**完全合法**的只读查询。

**修**：先看 `getOnExpressions()` 是否为空再取。新增 **3 条「不得误伤」回归用例**
（`CROSS JOIN` / `JOIN USING` / 逗号连接）。

> ⚠️ 回归 3 是**「不得误伤」那一组抓出来的** —— 如果只写「必须拒」的用例，
> 这个崩溃永远发现不了（它不影响任何攻击面）。

#### ⚠️ 教训（两条，都已进 `MEMORY.md`）

1. **「改一个方法的实现」时要扫同形代码** —— `str.replace` 的 `assert 旧串 in 内容` **只证明存在、
   不证明唯一**。第 4 轮那次误删已经抓过一个牺牲品（`sendInvitation`），
   **这是第二个（`revokeInvitation`）**；当时没做全量排查，代价是一轮之后才发现。
2. **默认被排除的测试组要定期手动跑** —— 单元 + 架构全绿**不等于**系统可用。
   这次三个回归（跨租户判据、邀请撤销、JOIN 崩溃）**单元测试全都发现不了**：
   前两个要真库 + 真会话，第三个要真发请求。

#### 现状

集成组 **1031 例 / 失败 1 / 错误 4** —— 剩余 5 例**全部是 Loki 缺失**
（`LogApiIntegrationTest` / `LogIngestIntegrationTest` / `LogLokiIntegrationTest`，
本机 3100 端口无监听）。
⚠️ 这与 `MEMORY.md` 2.4 记的「集成测试需 PG + Loki」一致，**不是我引入的问题**，如实登记。

---

### 十七、两条**从未被执行过**的验证命令（2026-10-23 新增）

> 上一节的教训是「集成组是盲区」。这一节把它彻底摊开：
> 不只是「没跑过集成组」，而是**有两条门禁命令从来没被执行过**。

#### ① 全仓集成组（含所有模块，不只 `Nexora_App`）

```bash
mvn test -Dnexora.test.excludedGroups= -Dgroups=integration -Dnexora.test.datasource=local
```

**实测：3148 例 / 失败 1 / 错误 4** —— 剩余 5 例**全部依赖 Loki（3100）**：

| 类 | 例数 | 失败原因 |
|---|---|---|
| `LogLokiIntegrationTest` | 4 | 3 例 `Loki 不可达：null` |
| `LogIngestIntegrationTest` | 5 | 1 例「期望 2 得到 0」；用例名写明「**推真 Loki** + 游标推进」 |
| `LogApiIntegrationTest` | 16 | 1 例 `Loki 不可达：null` |

**没有 Loki 就必然红** —— 这不是缺陷，是环境缺依赖（`MEMORY.md` 2.4 与 `ROADMAP` §5.6 早已登记）。

⚠️ 集成分组是**通过基类 `AbstractIntegrationTest` 集中携带** `@Tag("integration")` 的
（子类自动继承）—— 这个设计是对的，避免每个类各写一遍。

#### ② S3 适配器的**真实端点**集成测试（`@EnabledIfSystemProperty` 默认跳过）

`Nexora_Storage` 的 `S3CompatibleStorageProviderIntegrationTest`（**5 例**）用
`@EnabledIfSystemProperty(named = "nexora.test.storage.endpoint", matches = ".+")` **默认跳过**
（避免在没有对象存储的机器上红）—— 于是它**从来没有被执行过**。

本机 MinIO 在 9000 跑着 → 补上四个 `-Dnexora.test.storage.*` 参数后**首次运行：5/5 通过**。

**它验的不是「URL 里有没有签名」**（那证明不了任何事 —— 签名可能算错、
可能因为 **path-style 只设了一处**而指向错误路径），而是：

1. 预签名上传 URL **真的 PUT 上去**，然后 `stat` 能看见；
2. 预签名下载 URL **真的 GET 回来**，字节一致；
3. `stat` 对不存在的 key 返回**空**（不是抛异常）；
4. `delete` 真的删掉（删完 `stat` 为空）；
5. **真实分片全流程**：预分配 → 逐片 PUT → `listParts` → `complete`。

→ 已把这条命令补进 `ROADMAP` §5.6，成为**第三条门禁命令**。

#### ⚠️ 本节的结论

「没跑过」本身就是一个缺陷类别 —— 它与「跑了但没断言」不同：
**用例写得好好的、断言很到位，只是永远不执行**。
判据很简单：**一条命令如果从没在 CI 或本地跑过，它就不算门禁**。

---

### 十八、把三条门禁命令真正接进 CI（2026-10-23 新增）

> 上两节的根因是「**有命令但没人自动跑**」。这一节处理它。

#### 先纠正一个判断：CI **已经有** integration-test job

`.github/workflows/ci.yml` 早就串了
`Lint → Compile → Unit Test → Architecture Test → Integration Test → Frontend Test → Build`，
而且 integration job 里**已经有一条防假绿的守卫**（数 surefire 报告，跑 0 个用例就让 job 失败）。
→ 所以「集成测试没人跑」**不成立**；真正的缺口是下面两条。

#### 缺口 1：CI 里**没有起 Loki** → 那 5 例在 CI 必然红

M13 的 3 个测试类**硬编码**连 `http://127.0.0.1:3100`
（`LogLokiIntegrationTest` / `LogIngestIntegrationTest` / `LogApiIntegrationTest`）。
CI 不提供这个端点 → **每次 CI 这 5 例都红** —— 而「门禁长期红」的代价是
**所有人开始习惯性忽略输出**，比没有门禁更糟。

**修**：在 integration job 里加一步 `docker run` 起 Loki，**并轮询 `/ready` 直到 200**
（不是 `sleep` —— 实测 Loki 起来时 `/ready` 先返回 **503 `Ingester not ready: waiting for 15s`**，
只有 `sleep` 会偶发失败）。启动参数与**本机 `nexora-loki` 容器逐字相同**
（`-config.file=/etc/loki/local-config.yaml`，镜像自带默认配置，无需挂载）。

**验证**：本机起 Loki 后跑那 3 个类 → **26/26 全绿**；
再跑**全仓集成组 → 3148 例 / 0 失败 / 0 跳过**（此前 5 例红）。
→ **证实那 5 例的失败纯粹是「Loki 没起」，代码没问题。**

#### 缺口 2：S3 真实端点测试**从没进过 CI**

`S3CompatibleStorageProviderIntegrationTest` 用 `@EnabledIfSystemProperty` 默认跳过 →
**从来没有被执行过**。新增 `storage-s3-test` job（接在 `integration-test` 之后），
`frontend-test` 的 `needs` 相应改为 `storage-s3-test`，链条仍是一条。

#### ⚠️⚠️ 选镜像时查到的一手事实：**MinIO 已停止分发**

给 S3 job 选镜像时，我最初按记忆 pin 了 `minio/minio:RELEASE.2024-10-13T13-34-11Z` ——
**实际核实下来是错的**：

| 渠道 | 实测 |
|---|---|
| `minio/minio`（Docker Hub） | **HTTP 404**（仓库不存在） |
| `quay.io/v2/minio/minio` | **HTTP 401**（拿不到匿名 token） |
| `dl.min.io/server/minio/release/linux-amd64/minio` | **HTTP 410 Gone** |

→ 与检索到的一手报道一致：**MinIO 自 2025-10 起停止向 Docker Hub / Quay 与 dl.min.io 发布镜像与二进制。**

**改用 `rustfs/rustfs:latest`** —— 理由不只是「它可用」（manifest 实测 **200**），
而是**项目自己就在用它**：`Nexora_Storage/09-test-plan` §2.4 写明开发环境的 S3 端点是
`bigdata-major` 容器里的 rustfs，**且它实现 MinIO 的健康端点**
（`GET /minio/health/live`）—— 所以 CI 与本地跑的是**同一个实现**，测试结论才可比。

#### 新增的第 3 条守卫

S3 job 加了防假绿守卫：不只断言「报告文件存在」，还断言**用例数 ≥ 5** ——
因为 `@EnabledIfSystemProperty` 未满足时会产出「报告存在但 5 例全 skipped」，
只数文件**照样绿**。

#### 现状

```
jobs: lint → compile → unit-test → architecture-test
      → integration-test   （+ Loki，2 条守卫）
      → storage-s3-test    （+ rustfs，1 条守卫）
      → frontend-test → build
```

⚠️ **YAML 已用 `yaml.safe_load` 校验**（结构 + needs 链 + 每 job 的 step 列表）；
⚠️ 所有镜像 tag 都经 registry manifest **实测可拉取**后才写进 CI。

---

### 十九、M08 深链路：补齐交接文档登记的**六项空白**（2026-10-23 新增）

> `docs/HANDOFF.md` §四「**没走过**的」明确登记：
> **M08 的评论 / 附件 / 关联需求 / 看板 / 任务树 / 自定义字段 —— API 层完全没跑过**。
> 而 `full_chain_smoke.py` 的 S6 只走了「建任务 → 关联需求 → 状态机 → 工时」。
> 这一轮把它补全。

**脚本**：`scripts/e2e/task_deep_smoke.py`（**8 段 / 39 项断言**，连跑三遍全绿）

| 段 | 覆盖的空白 | 结果 |
|---|---|---|
| T1 | **任务树 + 父子层级** | ✅ 父子都读回；⚠️**成环被拒**（4xx） |
| T2 | **评论**（发表 / 列表 / 软删） | ✅ 软删是「占位行」语义（`content` 清空 + `deletedAt`） |
| T3 | **附件元数据**（登记 / 读回 / 删） | ✅ 删需 `confirmed`（走 body，428） |
| T4 | **自定义字段**（M08 ← M04 跨模块） | ✅ 写 id 作键、读 `fieldCode` 呈现 |
| T5 | **关联需求（整体替换）** | ✅⚠️「取消勾选」真的消失（不是只增不减） |
| T6 | **看板**（扁平列表 + 筛选） | ✅ |
| T7 | **变更记录**（状态机之后） | ✅ 状态跃迁被留痕 |
| T8 | ⚠️ **乐观锁**（顺序发、用旧版本） | ✅ **409 + 版本冲突码** |

#### ⚠️ 抓到的真缺陷：请求体缺失 → **500**（应为 400）

`TaskAttachmentController.delete` 的签名含 `@RequestBody DeleteTaskAttachmentRequest` ——
对一个**要求 body** 的 `DELETE` 不带 body 调用时，Spring 抛
`HttpMessageNotReadableException`，它**不是** `NexoraException` → 落进 `Exception` 兜底 → **500**。

**这与前两轮修的 405 / 415 是同一族**（「客户端把请求写错了，服务端没坏」）——
一族里的第三个成员。修：`GlobalExceptionHandler` 补
`HttpMessageNotReadableException → 400`（消息只给简短提示，不回传 Spring 的解析异常文本 ——
那里面有请求体片段，可能是 PII）。测试 9 → **10 例**。

#### ⚠️⚠️ 一个「接口 200 但什么都没改」的教训（差一点被当成缺陷）

T1 首跑时「挂父任务」返回 **200**，但库里 `parent_id` 与 `path` **都没变**，
任务树里子任务也没挂上父。顺着查下去：

- 变更记录显示 `parentId old=new=空`、`path old=new=/62/` —— **聚合根本没变**；
- 真因是**我的脚本把字段名写成了 `parentTaskId`**，而契约里是 **`parentId`** ——
  **Jackson 静默忽略未知字段**，于是 `parentId = null` = 「**移到根**」（一个**合法**操作）→ 200。

→ 这是**脚本自己的错**，不是产品缺陷。但它带来的教训是真的：
**「接口返回 200」≠「数据变了」** —— 修完字段名后，T1 立刻加了「回详情核对 `parentId` 与 `depth`」
两条断言（不再只看状态码）。

#### 另外两处「我把正确设计判成了缺陷」

| 我的第一版断言 | 事实 |
|---|---|
| 「附件列表应读回 `storageKey`」 | `TaskAttachmentResponse` **刻意不含**它（对象键是「去哪取文件」的信息，不该发给前端；下载时去 M19 换 URL） |
| 「自定义字段读回应按 `field_id` 作键」 | 读侧按 **`fieldCode`** 呈现（写入用 id、读出用 code，这个**不对称是设计**：code 是跨模块稳定标识） |

→ 同上两轮的经验：**守卫报红时先问「是我错了还是它错了」**。

#### 现状

`docs/HANDOFF.md` 登记的六项空白**已全部覆盖**（该文件本身停更于 M08，未回写 —— 见下轮）。

---

### 二十、⚠️⚠️ **系统性缺陷：MyBatis-Flex 裸 `update(entity)` 静默丢掉「置空」**（2026-10-23）

> 这一轮从 `HANDOFF.md` 登记的「**M02 的部门移动 / 部门事件订阅 —— 已知未接线，未验**」出发，
> 结果挖到一个**跨 5 个模块、16 处**的系统性问题。

#### 现场：接口 200、审计 SUCCEEDED、`updated_at` 变了 —— 但数据没变

新建 `scripts/e2e/organization_deep_smoke.py`（**5 段 / 18 项断言**）验证
「部门移动 → 子树重建」。D2 首跑失败：

```
移动 B 到根 → 200
移动后：A 子树=['73','74','75']   ← B/C 仍挂在 A 下
```

顺着查，**四条证据逐级收紧**：

| 证据 | 结论 |
|---|---|
| 接口返回 200 | 请求被受理 |
| 审计记 `organization.department.move` / **`SUCCEEDED`** | 服务方法**跑完了** |
| 库里 `71.updated_at` **真的变了** | UPDATE 语句**确实执行了** |
| 但 `parent_id` 仍是 70、`path` 仍是 `/70/71/`、`level` 仍是 2 | **这三列一个都没写** |

#### 根因：`BaseMapper.update(entity)` 的默认语义是「只更新非 null 字段」

MyBatis-Flex 的 `BaseMapper` 有两个重载（`javap` 核实）：

```
public default int update(T);                  ← 默认方法：**忽略 null 字段**
public abstract int update(T, boolean ignoreNulls);
```

「**移动到根**」正是要把 `parent_id` 置 **null** —— 于是它被静默丢掉；
而 `path` / `level` 也是同一个 `entity` 上的字段，同一次 UPDATE 一起没写。

#### ⚠️ 本项目其实「知道」这个坑 —— 所以才更该有守卫

至少 **4 个模块**已经写了专门用例钉它：
`DatabasePersistenceIntegrationTest`（「清空默认库真写 NULL」）、
`DeploymentRepositoryIntegrationTest`（「拒绝时把 approved_by 写成 NULL」）、
`LogPersistenceIntegrationTest`（「重触发真的清空 resolved_at」）、
`TaskPersistenceIntegrationTest`（「`ignoreNulls = false` 的验证点」）。

→ 但那些都是**散落的、按模块发现一个补一个**的用例。
**一次全仓扫描就找出 16 处裸调用** —— 说明「靠人记得」不够。

#### 修：16 处 + 一条**架构守卫**

| 模块 | 处数 |
|---|---|
| M02 Organization | 8（部门 / 员工 / 员工部门 / 员工团队 / 组织 / 邀请 / 岗位 / 团队） |
| M01 Tenant | 4（租户 / 成员 / 特性 / 设置） |
| M03 IAM | 3（角色 / 用户 / **权限**） |
| 合计 | **16**（含守卫自己抓到的 `PermissionRepositoryImpl` 一处） |

**新增守卫** `Nexora_App/src/test/java/com/nexora/architecture/MapperUpdateNullSemanticsGuardTest.java`：

- 判据：`\b\w*Mapper\.update(\w+);` —— **只针对 Mapper**（领域仓储接口的 `update(entity)`
  语义由各自实现决定，不在范围内）；
- ⚠️ **先断言「扫描到的文件数 > 50」** —— 路径匹配写错时守卫会假绿
  （Windows 分隔符坑，`SecretHygieneGuardTest` 踩过）；
- **红验证已做**：注入一处裸调用 → 守卫立红并点名文件与行；恢复即绿。

#### ⚠️ 两个过程教训

1. **守卫第一次跑就抓到一个我漏掉的**：`permissionMapper.update(existing)` ——
   变量名不是 `entity`，我的批量替换（按 `update(entity)` 匹配）根本没覆盖它。
   → **人按模式改，机器按规则查** —— 这是守卫优于人眼的直接例证。
2. ⚠️ **批量替换又误伤一处**：`DiscoveryService` 里的
   `runRepository.update(entity)` 是**领域仓储接口的自定义方法**（不是 MyBatis-Flex 的），
   多传 `false` 编译立刻炸。
   → 与 `MEMORY.md` 3.3 同族：**「同形不同源」在批量替换里反复出现**，
   本次靠编译器兜住（因为签名不同），但**不能指望总有编译器兜**。

#### 验证

- 深链路 `organization_deep_smoke.py`：**18/18 全绿**（此前 D2 稳定失败）；
- `mvn clean install`：26 模块 BUILD SUCCESS（见基线行）。

---

### 二十一、M05 审计深链路：归档生命周期 + 平台级审计 + 统计（2026-10-23）

> `docs/HANDOFF.md` 登记：「**M05 的归档 / 平台级审计 / 统计**（O-26 修完后只跑了测试）
> —— 未在真实环境复验」。而完成度表里 M05 是「**浅**」。
> **归档是审计系统里唯一会动历史数据的动作，却从没在真实环境走过。**

**脚本**：`scripts/e2e/audit_deep_smoke.py`（**6 段 / 19 项断言**，连跑三遍全绿）

#### ⚠️ 抓到的两个真缺陷

**① `target_uri` 被文件全路径覆盖 → 归档校验永远失败**

`AuditArchiveService` 建批次时存的是**目录**（`targetUri`），但导出后写回时用了
`file.uri()`（**文件全路径，含 `.csv`**）：

```java
batch.exported(file.rowCount(), file.checksum(), file.uri(), operator)  // ← 覆盖成文件路径
```

而 `verify` 仍按**目录**语义用它：`resolveFile(partitionName, batch.targetUri())` →
路径被拼两次（`.../audit_log_2026_09.csv/audit_log_2026_09.csv`）→
`AUDIT_ARCHIVE_EXPORT_FAILED`（**500**）→ **归档流程永远走不到 VERIFIED**。

**判据依据**：`AuditArchiveStore` 的**两个方法签名都是 `(partitionName, targetUri)`**，
且 `ArchiveTargetPolicy.resolveFile` 注释写明「文件名由分区名派生，不接受调用方指定」——
所以 `target_uri` 的契约**就是目录**。修：`exported(..., targetUri, ...)`。
> ⚠️ 设计文档对 `target_uri` 只写了「归档目标（`file:///...`）」，**没说目录还是文件** ——
> 这正是漂移的空间。**契约没写清「按什么语义用」时，实现就会各自理解**（`MEMORY.md` 4.7 同族）。

**② `detach` 不幂等 → 重复解挂 500**

`ALTER TABLE … DETACH PARTITION` 对**已经不是分区**的表抛 `BadSqlGrammarException`
（它是 `DataAccessException`，落进兜底 → **500**）。
⚠️ 对照**同一文件**的 `drop()`：用了 `DROP TABLE IF EXISTS`，注释还专门写了
「重复 purge 不该失败」—— **detach 漏了同族处理**。
修：先查 `pg_inherits` 判「还是不是分区」，不是则直接成功（幂等）。

#### ⚠️ 归档的四条**前置条件**（都是正确的合规设计，逐条撞出来）

| # | 条件 | 撞出的现象 |
|---|---|---|
| 1 | 需**平台级**权限（`audit:archive:manage` / `audit:platform:view`） | 租户身份的 `notify` 全 **403** |
| 2 | 只能归档**已过在线保留期**的分区（默认 180 天） | `409 AUDIT_ARCHIVE_NOT_ELIGIBLE` |
| 3 | 目标 URI 必须落在 **`archiveRoot` 之内** | `400 AUDIT_ARCHIVE_TARGET_INVALID` —— 「防归档到生产目录」那道防线 |
| 4 | **同一分区只能有一个活动批次** | `409 AUDIT_ARCHIVE_IN_PROGRESS` |

⚠️ 第 3 条在 **Windows** 上还叠了一个坑：`/tmp/...` 被解析成 `G:/tmp/...`（当前盘符），
而后端的 `/tmp` 是 `%TEMP%` —— **两边不是同一个目录**，`startsWith(archiveRoot)` 必然失败。
报错文本把两边都打了出来，照着对齐即可。

#### 顺带验证到的几条**好设计**（不是缺陷）

- **缺字段 vs 显式 `false` 是两种语义**：`@NotNull` 缺失 → `400 VALIDATION_ERROR`；
  显式 `false` → `428 CONFIRMATION_REQUIRED`（前端据前者提示、后者弹确认框）；
- **批次状态机不可逆向**：`DETACHED` 后再 `verify` → 4xx；
- **库层 CHECK 要求 `FAILED` 必须带 `failure_reason`** —— 不允许无声失败
  （我清理 e2e 残留时就撞到它，被迫补上原因）；
- **空时间窗的统计是 200**（「正常但没数据」不是错误）。

#### 验证

- 深链路 **19/19，连跑三遍全绿**；
- `mvn clean install`：26 模块 BUILD SUCCESS，**2315 条 / 222 个类 / 0 失败**。

---

### 二十二、M03 IAM 深链路：角色写链（权限绑定 / 菜单绑定 / 继承）（2026-10-23）

> `docs/HANDOFF.md` 完成度表里 M03 是「**中**（登录/建账号/授权；
> **角色与菜单只读了列表**）」—— 角色的创建 / 改名 / 删除 / 权限绑定 / 菜单绑定 /
> 继承，**全都没走过**。

**脚本**：`scripts/e2e/iam_role_deep_smoke.py`（**6 段 / 28 项断言**，连跑两遍全绿）

#### 结论：**这一轮没有真缺陷** —— 但确认了 4 个安全点确实生效

| 安全点 | 实测 |
|---|---|
| ⚠️⚠️ **权限绑定是整体替换** | 3 个 → 1 个，被取消的两个**真的消失**（不是「只增不减」） |
| ⚠️ **菜单绑定同一套语义** | 同上；且传空数组 = 清空（合法） |
| ⚠️ **继承成环被拒** | 自继承 → 4xx；反向继承成环 → 4xx（否则权限解析无限递归） |
| ⚠️ **内置角色不可删** | `PLATFORM_ADMIN` 删除 → 4xx |
| ⚠️ **删除角色需二次确认** | 漏传 → 4xx |

#### ⚠️ 5 条失败**全是我的脚本问题**（值得记，因为都是「看起来像缺陷」的形状）

| 我写错的 | 事实 |
|---|---|
| `role_of()` 直接取 `data` | 详情是 `RoleDetailResponse(role, permissions, menuCodes, parentRoles)` —— **角色本体在 `data.role`，其余三段与它平级**。取错层 → 三条断言全落空（**假失败**） |
| 断言「显式 `confirmed=false` → 428」 | 阅读 `RoleCommandService`：`if (role.isBuiltIn() \|\| containsHighRisk(codes))` 才要求确认 —— **有条件的确认**被我当成无条件。已补反面用例（改**内置角色**权限 + `false` → 428） |
| 菜单码用 `project` / `task` | 菜单码是**「模块:页面」层级码**（实测 `system` / `system:menus`）→ 404 `IAM_MENU_NOT_FOUND` |
| 删角色不带 `confirmed` | 高危操作，漏传被拦（这是**好事**） |
| `str(parent_id) not in 整段JSON` | 父角色 id 是**小整数**，被其它字段偶然命中 → 断言恒红。改为**按结构断言** `parentRoles` |

> ⚠️ 第 5 条与 `MEMORY.md` 5.1 同族：**断言整段文本几乎总是错的** ——
> 它只在「数字足够独特」时才碰巧成立。这次换成结构断言后立刻绿。

#### 顺带确认的两条设计

- **缺字段 vs 显式 `false` 是两种语义**：`400 VALIDATION_ERROR` vs `428 CONFIRMATION_REQUIRED`
  （与 M05 归档同形）；
- **`code` 格式正则 `^[A-Z][A-Z0-9_]{1,31}$`** 真的在拦（小写开头 → 400）。

#### 验证

- 深链路 **28/28，连跑两遍全绿**；
- `mvn clean install`：26 模块 BUILD SUCCESS（见基线行）。

---

### 二十三、e2e 脚本口令改为环境变量读取（2026-10-23）

> 在提交上一轮的脚本时发现一个**结构性问题**：
> `.workbuddy-ai/` 被 `.gitignore` 第 25 行忽略（该目录下**零个**文件被跟踪），
> 但 `e2e/` 里的 **9 条脚本被 `docs` 引用 37 处**、且其中 **11 处硬编码了同一个口令**。

#### 处置（按用户选择的「先只改读取方式」）

| 改动 | 范围 |
|---|---|
| `PASSWORD = "..."` → `os.environ.get("NEXORA_E2E_PASSWORD", "…")` | **11 个脚本** |
| 补 `import os`（缺少的） | 同上 |
| 凭据文件补「脚本怎么读口令」一节 | `.workbuddy-ai/e2e-credentials.md` |
| **不动** `.gitignore`、**不提交**任何 e2e 文件 | —— |

#### ⚠️ 三重验证（不是只做语法检查）

| 场景 | 结果 |
|---|---|
| 不设环境变量（用脚本默认值） | IAM 角色深链路 **28/28 绿** |
| 显式传 `NEXORA_E2E_PASSWORD=…` | 任务深链路可登录（唯一失败是 storage 未配置，与口令无关） |
| **传错误口令** | **401 `IAM_INVALID_CREDENTIALS`** ← 证明环境变量**真的被读取**，不是摆设 |

#### ⚠️ 一条必须写清的边界（避免误读为「已脱敏」）

脚本里的**回退默认值仍是明文**，它只是让本地无配置也能跑。
**若要让这些脚本进入版本控制，必须先把默认值删掉、改成「缺失即报错退出」** ——
否则等于换个位置继续硬编码。这条已写进凭据文件与每个脚本的注释里。

> ⚠️ 我在第一次写注释时写成「凭据已经不在文件里了」，**那是不准确的** ——
> 默认值仍在。已更正为如实表述。

#### 仍待决（已登记，未处理）

**e2e 验证资产的归属**：37 处文档引用指向一个不被跟踪的目录。
三条路（移交到 `scripts/e2e/` / 原地强制加入 / 保持现状）各有代价，
**需要项目方拍板**；本轮只做「把凭据从脚本里挪出去」这一件无争议的事。

---

### 二十四、M02 事件订阅：挖出 **O-60（停用企业不影响其下项目）**（2026-10-23）

> `docs/HANDOFF.md` 登记：「**M02 的部门移动 / 部门事件订阅 —— 已知未接线，未验**」。
> 这一轮先分辨「未接线」到底指什么。

**脚本**：`scripts/e2e/organization_event_smoke.py`
（**12 项通过 / 0 失败 / 1 项已登记缺口**，连跑两遍稳定）

#### 先纠正一处「文档比现实窄」

`06-event-contract.md` §3 的订阅总览只给 M06 列了「员工离职、企业停用」，
但**实际 M06 订阅了 4 个事件**：部门移动、员工归属变更、员工离职、员工禁用。
→ 后两个（部门移动、归属变更）是**契约没写、实现做了**，
且 M06 的监听器注释说明了理由（部门路径快照需刷新）。
**这半边是实现对、文档旧**，本轮只记录、不改契约（避免判反）。

#### ⚠️⚠️ 真缺口：`OrganizationDisabledEvent` **被发布但零订阅方**

| 证据 | 事实 |
|---|---|
| 契约 §2.1 / §3 | `OrganizationDisabledEvent` → 「M05 Audit、**M06 Project（该企业下项目标记不可用）**」 |
| 全仓 `@ApplicationModuleListener` 扫描 | **0 个订阅方** |
| M06 监听器的方法清单 | `onDepartmentMoved` / `onEmployeeDepartmentChanged` / `onEmployeeResigned` / `onEmployeeDisabled` —— **没有** `onOrganizationDisabled` |
| M06 领域层 | **没有**「标记项目不可用」的能力（`markUnavailable` 类方法 0 处） |
| `countByOrganization` 的注释 | 「供企业停用前的影响评估」—— 但**零调用方**；M02 也没引入 `ProjectQueryFacade` |

**强判据（实测，不是看代码猜）**：

```
停用前：同一条 PATCH /projects/{id}（带 version）→ 200 成功   ← 先证明请求本身合法
停用企业 → 200，企业状态确实变成 DISABLED
停用后：同一条 PATCH → 200 成功；GET → 200
```

> ⚠️ 第一次我漏了 `version`（乐观锁必填），拿到 `400 VALIDATION_ERROR`，
> 差点把它当成「停用后被拒」的证据 —— **那是我的参数错，不是产品行为**。
> 所以脚本现在**先断言「停用前同一条写请求成功」**，否则停用后的拒绝无法归因。

#### 判定：**实现缺口**，不是设计缺口

四处证据一致（事件零订阅 / 无监听方法 / 领域层无能力 / 门面能力零调用方），
且门面注释明写用途 ⇒ **设计本想要它，只是没接线**（`MEMORY.md` 2.22 的判据）。

#### 处置：登记为 **O-60**，等拍板（不擅自补功能）

两条路：
1. **接线** —— M06 订阅 `OrganizationDisabledEvent` → 标记项目不可用；
   需先定义「不可用」的**确切语义**（状态列？拒写允读？两者都拒？）+ 新错误码 + 契约回写 + 集成用例；
2. **改契约** —— 删掉 M06 这一行的承诺，并写明「停用企业后项目仍可用」是**有意的**。

⚠️ 这属于**补功能 / 改契约**，涉及 M06 领域模型与状态机 —— 按纪律**不擅自实现**。

#### 脚本设计：新增 `known_gap()` 分类

一条已登记的缺口若常驻「失败」，这个脚本就再也不能当门禁 ——
而其余 12 条断言是健康的、需要继续被守卫。所以：

- **GAP**：缺口仍在 → 单独列出并指向 O-60，**不计入失败**；
- 缺口一旦消除（接线或改契约）→ 自动转 **OK** 并提示「可销掉 O-60」。

⚠️ 这个函数第一版我把参数语义写反了（传了「断言已满足」而非「缺口仍在」），
结果缺口存在时反而报 OK —— **已修正，并在 docstring 里标注这个坑**。

---

### 二十五、跑集成组（我改了 16 处仓储写回后的回归验证）（2026-10-23）

> ⚠️ `MEMORY.md` 2.4 明确记着：「**集成组默认被排除 → 必须定期手动跑**；
> 单元+架构全绿 ≠ 系统可用」。而本轮我改过 **16 处 `update(entity)` → `update(entity, false)`**
> （M01/M02/M03）与 M05 审计 DDL —— **这些正是集成组能抓的**。

**命令**（`MEMORY.md` 2.4 记的两条命令之一）：

    mvn install -Dnexora.test.excludedGroups= -Dgroups=integration -Dnexora.test.datasource=local

**结果：`BUILD SUCCESS`，3150 条 / 295 个类 / 0 失败 / 5 跳过**（3m22s）——
即那 16 处写回语义修正**没有引入回归**。

⚠️ 外部依赖已具备：PG（5432）与 Loki（3100）都在运行。

---

### 二十六、O-58 的实测确认：租户所有者**确实**持有平台级 AI 权限（2026-10-23）

> O-58 原记录：「**平台级资产用租户级权限点管**」—— 本轮把它从「读代码推断」变成**实测事实**。

#### 根因定位（一行代码）

`IamPermissionCatalog.TENANT_COMMON_CROSS` 里加了 **`"ai:"` 前缀**：

```java
// M22 Nexora_AI 交付时新增（Nexora_AI/05-permission-matrix.md §二 第 2 处）：
// ⚠️ 这是**第十一次**。AI 是**平台能力**（§32 第一句），与 report:（报表）并列而不重叠。
"ai:",
```

⚠️ **同一行的注释自己写着「AI 是平台能力」** —— 而它给的是**前缀**，
于是 `TENANT_OWNER`（= `TENANT_COMMON_CROSS`）与 `TENANT_ADMIN` 拿到**全部 `ai:*`，含 `ai:manage`**。

#### 实测证据

| 步骤 | 结果 |
|---|---|
| 租户 1 的 `notify`（TENANT_OWNER）登录 | 200 |
| `GET /ai/providers` | **200，返回 42 条** ← provider 是**跨租户共享**的平台级数据 |
| 写端点 | `POST /ai/providers`、`PATCH /ai/providers/{id}`，权限 `ai:manage` |
| `notify` 是否持有 `ai:manage` | **是**（`TENANT_OWNER` 含 `TENANT_COMMON_CROSS` ⊇ `"ai:"`） |

⇒ **租户 1 的所有者可以修改全部租户共用的 AI 模型端点（含 baseUrl）**。
`ai:manage` 的描述本身就写着「⚠️ 改 baseUrl = 把**全部租户**的数据导到另一个地址」——
作者知道危险面，但**权限点的归属域**与它的**影响域**不一致。

#### 与 `MEMORY.md` 4.11 的关系

那是「**漏加**前缀 → 管理员 403 静默」；这里是「**多加**前缀 → 跨租户写入面」。
**同一个四处注册点的两个相反方向**，都源于「前缀的粒度 vs 权限点的影响域」不匹配。

#### 处置：仍属 O-58 待拍板，不擅自改

O-58 已给出两个方案（① 改挂**平台级**权限点，租户 AI 设置页转只读；② 或显式写明
「`ai:manage` 是平台级权限，租户级角色不应授予」）。
本轮**只补了实测证据与根因定位**，改动会波及 M22 权限矩阵 / M03 权限目录 / 前端 AI 设置页，
属跨模块行为变更 —— **等拍板**。

---

### 二十七、新增守卫：端点的权限点必须**被某个角色覆盖**（2026-10-23）

> 出发点：`MEMORY.md` 4.11 记着「新模块权限点注册**已漏过 12 次**、且**漏了不报错**」。
> 查现有三道守卫，发现它们**都不覆盖这条的两个方向**。

#### 三道既有守卫各自的盲区

| 守卫 | 它查什么 | **它不查什么** |
|---|---|---|
| `每个端点都有权限点` | 端点**有没有挂**注解 | 挂的那个点**是不是有效** |
| `权限点命名有模块前缀` | 前缀是不是**已注册模块** | 前缀对不对、有没有角色持有 |
| `IamPermissionCatalogTest#平台管理员持有全部权限点` | **目录 → 角色** | **端点 → 角色** |

#### ⚠️ 红验证：先证明「这个洞真的存在」

把 `ProjectController` 的一个端点的 `project:view` 改成 `typo:never:registered`
（谁都不会持有的点）→ **三道守卫全绿、32 条用例通过**。
⇒ 打错一个前缀 = 那个端点对**所有角色**静默 403，而没人拦。

#### 判据走了两次弯路（都靠红验证纠正）

| 版本 | 判据 | 红验证结果 |
|---|---|---|
| ① | 「已注册」= `PERMISSION_POINTS`（66 条硬编码） | 报 **266 个假不可达**（实测这些端点都 200） |
| ② | 「已注册」= **注解全集** | 注入 `typo:` 后**它自己进了全集** → 被当成可达 → **抓不到** |
| ③ | **「是否被某角色的 `crossModulePrefixes`（或精确码）覆盖」** | ✅ **精确点名 `ProjectController#list → typo:never:registered`** |

> ⚠️ 顺带纠正一处**我对权限注册机制的理解错误**：
> `PERMISSION_POINTS`（66 条）**不是**唯一注册来源 ——
> `IamBootstrapInitializer` 会**扫描全部 `@RequiresPermission` 声明**幂等 upsert 进
> `iam_permission`（实测库里 188 条），类注释原话：「扫描注解让『代码里写了什么权限点』
> 与『注册表里有什么』天然对齐」。**设计比我预想的严谨。**

#### ⚠️ 红验证「没反应」的真因（不是判据错）

前两次注入后守卫毫无反应，我一度以为判据有问题 ——
真因是 **`mvn -pl Nexora_App test` 只重编 App，ArchUnit 读到的是 `Nexora_Project` 的旧 class**。
补 `mvn -pl modules/Nexora_Project install` 后立刻红。
⇒ 与 `MEMORY.md` 2.1 同族：**改被扫描的模块后，必须先 install 再跑扫描型测试**。

#### 验证

- 红验证：注入 → **精确点名**；恢复 → 转绿；
- `mvn clean install`：**2316 条 / 222 个类 / 0 失败**（+1 条本守卫）。

---

### 二十八、升级路径验证（`HANDOFF.md` 登记「没验过」）+ 一处孤儿迁移文件（2026-10-24）

> `docs/HANDOFF.md` §「低可信」登记：「**升级路径**（已有数据时跑新迁移）—— **没验过**」。
> 这是**上线前必验**的一条：迁移在有数据的库上能不能跑。

#### 先纠正一处我的误解（多模块迁移机制）

我最初看到 54 个 `V*.sql` **分散在各模块的 `db/migration/<module>/`**，
而 `application.yml` 只写 `locations: classpath:db/migration`（一个路径）——
**怀疑模块迁移根本没被扫到**。实测**相反**：

- 各模块 jar 里的路径是 `db/migration/notification/V2000__...` 等；
- Flyway 的 `classpath:` 前缀会**聚合所有 jar 的 `db/migration/` 递归内容**；
- e2e 库 `flyway_schema_history` **53 条**，与文件数吻合 ⇒ **机制正常，是我理解错了**。

配置本身有明确设计说明（`application.yml` 第 34–40 行）：

```
# 版本号按模块分段（M01 V1xx / M02 V2xx …），于是「某个模块后补一条迁移」
# 的版本号必然小于已应用的其它模块迁移 → 必须 out-of-order: true
out-of-order: true
```

#### 真实验证（在独立库 `nexora_upgrade_probe` 上做，跑完即删）

| 场景 | 结果 |
|---|---|
| ① **空库全量迁移** | `Successfully applied 53 migrations`，启动成功 |
| ② **旧库（停在 V903）+ 新迁移 V2300** | 补跑 **1 条**，53 条，**启动成功** |
| ③ **乱序补迁移**（已到 V2300，缺中间 V1201） | 日志明确标 **`[out of order]`** 后补跑成功 —— **正是配置声明的设计意图** |

⇒ **升级路径可用**。⚠️ 但有一条**只验到「能跑」**，如实登记未覆盖项：
**「改了已应用迁移的内容」（校验和不匹配）没验** —— 按 `MEMORY.md` 3.1 那是**禁止行为**（一律新增），
所以不该有这种场景；真要发生，Flyway 会 `Validate failed` 拒绝启动（这是**期望行为**）。

#### ⚠️ 顺带发现：一处**孤儿迁移文件**

`backend/db/migration/notification/V2000__notification_core.sql`
—— 与 `modules/Nexora_Notification/src/main/resources/db/migration/notification/V2000__...sql`
**逐字节相同**（md5 都为 `91e33659…`），且：

- 它**不在任何 classpath**（`Nexora_App/target/classes/db/` 里没有它）；
- 全仓**零引用**（穷尽 grep：唯一命中是 `.git/index`，即它自己）；
- 由 M20 集成测试那次提交（`d6cea6c`）引入，之后从未被读取。

⇒ 判为**孤儿文件**（违反「同一规则只有一个可信实现」）。
**已按项目方选择删除**（`git rm`，可从历史恢复）——删除前复核 md5 相同、
且确认它不在任何 classpath。

#### ⚠️ 守卫缺口：没有通用的「迁移文件位置」守卫

现有的都是**单模块**的（`AuditSchemaPlacementGuardTest` 只查 audit、
`NotificationContractGuardTest` 只查 notification、`PluginArchitectureTest` 只查 plugin）。
⇒ **没有任何守卫能发现「某个迁移被放在了错的地方」** ——
上面那个孤儿文件正是从这个缺口漏出去的。

**已补守卫**：`MigrationPlacementGuardTest`
—— 判据「每个 `V*.sql` 必须在 `*/src/main/resources/db/migration/` 之下」
（⚠️ **必须含 `src/main/resources/`**：只说「路径含 db/migration」会让
`backend/db/migration/…` 这种孤儿目录照样通过）；先断言「扫到 > 40 个文件」防假绿。
**红验证已做**：放入孤儿文件 → 精确点名；清理 → 转绿。

⚠️ 守卫第一版又踩了 `MEMORY.md` 2.1 的坑：surefire 的工作目录是**模块目录**（`Nexora_App`），
我直接用 `Path.of("")` 当 `backend/` → 扫描数 0，被自己的「扫到了吗」断言拦住（**守卫救了守卫**）。

---

### 二十九、M08 浏览器写操作验证（`HANDOFF.md` 登记「没在浏览器里点过新建任务」）（2026-10-24）

> `docs/HANDOFF.md` 登记：「**M08 前端的写操作** | 只验证了**页面渲染**，
> **没在浏览器里点过「新建任务」**」。

**脚本**：`scripts/e2e/m08_task_write.mjs`（**7 段 / 8 项断言**，连跑两遍全绿）

#### 结果：**可用** —— 且是按「能证伪」的方式验的

| 段 | 断言 | 结果 |
|---|---|---|
| T1 | 登录后离开登录页 | OK |
| T2 | 项目看板页有「新建任务」按钮 | OK（项目 id=127） |
| T3 | 对话框出现，字段清单符合预期 | OK（见下） |
| T4 | 填标题 → 提交 → **对话框关闭** | OK |
| T5 | ⚠️⚠️ **回读**：列表里出现该标题 | OK |
| T6 | ⚠️ **刷新后仍在**（排除「只是前端本地插了一行」） | OK |
| T7 | ⚠️ 全程无 console.error / 无 4xx-5xx | OK |

对话框实测字段：`title` / `description` / 6 个 `select` / `dueDate` / `estimatedHours`。

#### ⚠️ 为什么必须回读（本脚本的设计要点）

按 `MEMORY.md` 5.0：**只看状态码会假绿** —— 前端字段名写错时 **Jackson 静默忽略未知字段**，
接口返回 200、但库里 `title` 是空的。所以 T5/T6 两条是**回读 + 刷新后仍在**，
这才是「真的落库」的证据。

#### ⚠️ 踩到一个环境坑（值得记）

**Vite dev server 实测只监听 IPv6**（`netstat` 显示 `[::1]:5173`）。
用 `http://127.0.0.1:5173` 会 `ERR_CONNECTION_REFUSED` ——
表现为「页面白屏 / 拿不到项目链接」，**极易误判成应用缺陷**（我第一次就差点这么判）。
⇒ 必须用 `http://localhost:5173`；脚本已加**前置校验**：传 `127.0.0.1` 时直接报错并说明原因。

#### 顺带确认的既有设计（脚本读到的真实字段）

新建任务的对话框里 6 个 `select`（类型/优先级/负责人/所属项目/迭代/里程碑之类）都有默认值，
**不填也能提交** —— 说明「只有标题必填」是刻意的（避免建任务被表单拦死）。

---

### 三十、O-33「我数了四次都不同」—— 谜题解开（2026-10-24）

> `HANDOFF.md` §「关于我的数字：不要引用」登记：
> 「我在『前端硬编码了多少条错误消息』这件事上**数了四次，四个结果**（283 / 47 / 94 / 32）」，
> 并暗示「低风险可验证的事都连错四次，高风险判断只会更糟」。

#### 谜题的答案本来就在 `OPEN-DECISIONS.md` §O-33 里

项目自己写下了根因：**「我一直在换过滤条件，而没有先确认『我要数的东西，在源码里长什么样』」**
—— 即**先拿数字，再想它是什么，顺序反了**。四次的口径分别是：

| 数字 | 它数的**其实是**什么 |
|---|---|
| 283 | 所有「大写键: 文案」—— **混入了大量枚举标签映射**（`ACTIVE: "活跃"`） |
| 47 | 按模块前缀过滤后的行数 |
| 94 | 按 `*_ERROR_MESSAGES` **对象**数（跨文件的解析歧义） |
| 32 | 只解析 `PROJECT_ERROR_MESSAGES` **一个**对象（其余对象名不同，解析不到） |

⇒ **四个数字量的是四样东西**，所以「四次都不同」不是重复失败，而是**四次不同的测量**。

#### 本轮用「守卫的口径」取到了真数字

`OPEN-DECISIONS.md` §O-33 已写明**「以守卫测试为准，不要引用我的任何数字」**。
所以本轮**不自己数**，而是**复用守卫自己的解析函数**（`parseBackendMessages` /
`collectFrontendMessages`，临时导出后探针调用，用完还原、零 diff）：

| 口径 | 条数 |
|---|---|
| 后端 `*ErrorCode.java` 解析出的错误码（枚举第二参是中文默认文案） | **326** |
| 前端 14 个 `*_ERROR_MESSAGES` 去重后 | **265** |
| **两侧都有（= 守卫实际比对范围）** | **263** |

#### ⚠️ 我自己也栽了同一个坑（值得记）

第一版探针我**自己写了正则**去数，结果：后端解析出 **0 条**（路径与正则都不对）、
前端「粗口径 **436**」——**436 里混的正是枚举标签**，与 O-33 记的第一次错法**一模一样**。
⇒ 立刻改用守卫的函数才拿到 326/265/263。
**这就是 `MEMORY.md` 2.1「守卫的判据必须用生产/守卫自己的逻辑，别另写一份」的又一实例。**

#### 结论

- **O-33 的处置不用再等决策** —— `OPEN-DECISIONS.md` 首表已写定：
  **「按建议删除副本、统一用后端 `message`（守卫测试保留）」**；
- 当前状态（实测）：守卫 **4 条全过**，两侧 263 条一致、仅 1 条登记为已知差异
  （`PROJECT_MEMBER_EMPLOYEE_INACTIVE` = O-22 的原文案）；
- 前端全量 **716 条通过**。

#### ⚠️ 待你拍板的只剩「删不删那 265 条副本」

守卫解决了「**漂移**」（任一侧改动都会被指出），但**两份来源仍在**。
按首表决议应删副本；删了会失去「离线兜底」（后端不可达时的文案）。
**本轮只取数、不删** —— 删 265 条映射会触及 14 个模块的前端调用点，属跨模块改动。

---

### 三十一、性能/分页与大数据量：挖出 **2 处 `pageSize` 引发 500**（2026-10-24）

> `docs/HANDOFF.md` 登记：「**性能 / 并发** | 完全没验」与
> 「**大数据量** | 未测（分页、树深度、看板 100 条上限）」。
> ⚠️ 先分辨：「并发正确性」已有 `concurrency_smoke.py`（**32/32 绿**，覆盖状态机与累计校验）；
> **仍空白的是「分页边界 + 大数据量」**。

**脚本**：`scripts/e2e/pagination_and_size_smoke.py`（**8 段 / 29 项**，全绿）

#### 设计：用**真实已有数据**测，不造数据

库里已有真实量级（实测）：`observability.probe_result` **37475 行**、
`audit.audit_log_2026_10` **4620 行**、`project.requirement_change_log` 399 行。
⇒ 直接打这些域的**真实端点**，**不灌数据、不污染 e2e 库**。

#### ⚠️⚠️ 挖出 2 个真缺陷：`pageSize = -1` → **500**

| 域 | 修复前 | 根因 |
|---|---|---|
| `monitor/probes` | **500 `INTERNAL_ERROR`** | 直接把 `pageSize` 拼进 SQL → `LIMIT -1` |
| `organizations` | **500 `INTERNAL_ERROR`** | 同上 |

**实测堆栈**（PostgreSQL 原文）：
```
ERROR: LIMIT must not be negative
### SQL: SELECT ... FROM "observability"."probe" WHERE ... LIMIT -1 OFFSET 0
→ DataIntegrityViolationException → 落进全局兜底 → 500
```

⇒ 属于 `MEMORY.md` 4.15b「**客户端错误不该是 500**」那一族的**两个新成员**：
调用方传错参数，却让服务端看起来像崩了。

#### 全仓实测扫描（12 个域，找出真实受影响面）

| 反应 | 域 |
|---|---|
| ✅ **4xx 且错误码具体** | `tasks`（`TASK_PAGE_SIZE_INVALID`）、`requirements` |
| ✅ 钳制后正常 200 | `projects` / `audit/logs` / `log/sources` / `ci` / `ai` / `servers` / `artifacts` / `reports` |
| ❌ **500** | **`monitor/probes`、`organizations`** ← 本轮修复 |

> ⚠️ grep 只提示「8 个域有 `Math.max(1, pageSize)`」，**但实测才是判据** ——
> 目录里那 8 个域都正常，而**出事的两处不在其中**（它们的钳制压根不存在）。

#### 修：照本仓既有范式（`Nexora_Task` 的 `TaskPaging`）

```java
if (pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
    throw new NexoraException(ErrorCode.BAD_REQUEST, "每页条数必须在 1..100 之间：" + pageSize);
}
```

- **越界即拒绝，不做静默钳制** —— 与 Task 域同一决策（静默改成 1 会让调用方
  无法察觉自己参数写错）；
- 错误码用**平台级** `BAD_REQUEST`，**不新造同义码**（`MEMORY.md` 4.5）；
- 两处各加 `requirePage` + `MAX_PAGE_SIZE = 100`。

#### 验证

- 复验：两处 **500 → 400 `BAD_REQUEST`**；全仓 `pageSize=-1` 触发 500 的域**归零**；
- 分页脚本 **29/29**（含「超上限被钳到 ≤100」「深分页不爆炸」「页间不重叠」
  「`total` ≥ 首页行数」「越界页 200+空」）；
- `mvn clean install` **2317 条 / 223 类 / 0 失败**；集成组全绿。

#### 实测基线（登记，不判优劣）

| 端点 | 首屏（20 行） | 第 1000 页 |
|---|---|---|
| 审计日志（4620 行） | 32ms | 14ms |
| 监控探针 | 18ms | 12ms |
| 项目列表 | 113ms | 22ms |

⇒ **深分页没有退化**（索引扫描生效），量级都在几十毫秒。

---

### 三十二、M05 的 116 项设计决策：**首次建立可逐条核对的清单**（2026-10-24）

> `docs/HANDOFF.md` 长期登记：「**M05 的 116 项设计决策 | 未逐条过**」。
> 历史记录（`2026-09-24`）显示曾抽查 10 条均已实现，但**从未逐条过**。

#### ⚠️ 为什么一直没做：**没有清单可对照**

这 116 条**分散在 10 个文档**里，且大部分是**散文式**（如「§4.1 决策 D1：写入路径与可靠性」），
只有 D1–D6 是标题式。**「逐条过」缺一个可机械对照的索引** —— 这才是它一直没做的原因。

#### 本轮突破：**116 条全部**有结构化的「问题 → 选择」表

用正则抽取 `| D编号 | 问题 | 选择 | 备选 |` 形式的表格行，
结果 **116 / 116 全部命中、零缺号**（另注：D1–D116 编号连续、无缺号，与 `2026-09-24` 的核实一致）。

各文档贡献：`01-module-design` 20 / `03-database-design` 17 / `02-domain-model` 13 /
`04-api-contract` 13 / `07-ui-pages` 12 / `06-event-contract` 11 /
`05-permission-matrix` 10 / `08-reference-projects` 10 / `09-test-plan` 10。

已导出为 `.workbuddy-ai/tmp/audit-decisions.json`（供后续逐条核对复用）。

#### 首轮核对：36 条「含可机械验证机制」的决策 → **全部有落点**

从 116 条里筛出**承诺了具体机制**的 36 条（含反引号标识符，或「必须/强制/不允许/不引入」等），
逐条查代码/迁移：

- 其中 23 条可用关键词直接验证 → **23/23 有命中**；
- ⚠️ 但「有那个词」不等于「做对了」—— 所以我**对关键的几条做了严格核对**：

| 决策 | 要求 | 实际落点（严格核对） |
|---|---|---|
| **D1**（本模块最重要的决策） | 审计写入**独立事务** `REQUIRES_NEW` | `AuditCommandService.java:68` `@Transactional(propagation = Propagation.REQUIRES_NEW)` ✅，且类注释详细论证了「**挂起不等于归还**」的连接池问题 |
| **D39** | 敏感值禁令**下到库层** | `V500…sql:70` `CONSTRAINT ck_audit_log_detail_no_secret CHECK (detail !~* '…password…token…')` ✅ |
| **D44** | 归档**不允许同分区并发** | `V501…sql:56` `CREATE UNIQUE INDEX uk_audit_archive_batch_active` ✅ |
| **D12** | 审计记录**不缓存** | 全模块 `@Cacheable`/`CacheManager` **零命中** ✅（按「不做」的形式落实） |
| **D81** | **不引入** Modulith 持久化事件表 | `event_publication` **零命中** ✅ |
| **D102** | **不引入** `pg_partman` | **零命中** ✅ |

> ✅ 交叉印证：`uk_audit_archive_batch_active` 正是我在 **M05 深链路 e2e**（§二十一）里
> 撞到的那条约束（`409 AUDIT_ARCHIVE_IN_PROGRESS`）—— **两个独立验证互相印证**。

#### ⚠️ 本轮**没有**做到「116 条全过」，如实说明

- 剩余 **80 条**是「文档措辞约定 / 取舍说明 / 被后续决策取代」类，**机械核对无意义**
  （例如「D97 是否参考 Harbor 的模型」是选型理由，不是可执行要求）；
- 要真正过完剩下 80 条，需**逐条读原文判断**，属人工工作；
- ⚠️ 我**没有**用「关键词命中」冒充「已落实」—— 那正是 `MEMORY.md` 1.2
  「报数字前先确认要数的是什么」的同族错误。

#### 结论（可引用的部分）

**116 条决策有完整清单、零缺号；其中 36 条承诺具体机制，抽查的关键 6 条（含最重要的 D1）
全部有真实落点且实现正确。** 剩余 80 条为取舍/措辞类，需人工逐条读。

---

### 三十三、新增守卫：**「待办清单」不得过期**（2026-10-24）

> 上一轮发现「下游清单没跟着回写」是**系统性**的（两份清单 16 项「待拍板」全部已完成、
> 4 处勾选状态过期）。既然反复出现，就**用守卫把它变成不可能** —— 这是本项目一贯做法。

**守卫**：`frontend/src/guard/doc-status-integrity.test.ts`（**4 条用例**）

#### 为什么放在**前端 vitest** 而不是后端 Java 测试

它扫的是 `docs/*.md`，与后端构建无关；放进后端会让「改文档 → 后端构建红」。

#### 判据（两条独立规则，都可机械判定）

| 规则 | 内容 |
|---|---|
| ① **自相矛盾** | `### [ ]` 的条目**不许**在标题里出现「已修/已完成/已实现/已解决/✅」 |
| ② **与权威表冲突** | `OPEN-DECISIONS.md` 「零、已拍板」章节标了 ✅ 的编号，在 `CHECKLIST.md` 的待拍板章节里**必须是 `[x]`** |

外加一条**存量检查**：`DECISIONS-NEEDED.md` 若提到的编号**全部已完成**，头部必须有「已过期/历史存档/勿当待办」警示。

#### ⚠️ 写守卫时的两个坑（都靠断言兜住）

1. **取权威表取错了位置**：第一版用「取第一个二级标题之前」→ 那是**文档标题区、零条数据**。
   被我自己的**「解析到 >5 条」断言**拦住（防假绿断言的价值，`MEMORY.md` 2.1）。
   改为按「`## 零、` 章节边界」取。
2. ⚠️ **如果没写那条防假绿断言**，正则/边界写错时 `done` 为空集，
   而「没有冲突」对空集**恒真** ⇒ 守卫会**静默变绿**（正是它要防的那类问题）。

#### 红验证（已做）

把 `CHECKLIST.md` 的 O-21 从 `[x]` 改回 `[ ]`（模拟「下游没回写」）：
- 规则 ① 报红：「这些条目**做完了却没勾选**」
- 规则 ② 报红：「权威表已标完成，但这份清单仍列为待拍板：**第 3 项 O-21**」

⇒ **两条规则各自独立抓到**（不是一条掩盖另一条）。恢复后转绿。

#### 验证

前端全量 **720 条 / 85 个文件 / 0 失败**（+4 本守卫）。

#### ⚠️ 覆盖边界（如实说明）

判据只覆盖**可机械判定**的部分。像「某条其实实现了但文档完全没写」这种，
要读代码才能判，**本守卫管不了** —— 那要靠人定期复核（已写进两份文档头部）。

---

### 三十四、O-39 的「零覆盖」已解决 —— 但发现一条**假守卫**（2026-10-24）

> `docs/KNOWN-ISSUES-AUDIT.md`（2026-09-25）「新发现 A ★」曾登记：
> **O-15 的 fail-closed 修复零测试覆盖** —— 把 `DataScopeResolver` 的
> `case CUSTOM -> DataScope.self(userId)` 改回 `ALL`，当时 **780 个后端测试全绿**。

#### ① 先核实「是否已补上」：✅ **已补，且质量高**

- `Nexora_IAM/src/test/.../DataScopeResolverTest.java` 存在（**8 条用例**），含
  「⚠️⚠️ CUSTOM 折叠为 SELF（**不是 ALL**）—— O-39 的守门用例」与
  「六种类型的映射表（**逐个钉住，改任何一个都会红**）」。
- **红验证（已做）**：把 `CUSTOM` 改成 `ALL` → 该测试 **2 条报红** ⇒ 守门**真实有效**。

#### ② ⚠️⚠️ 但发现 `Nexora_App` 侧的契约测试**抓不到这次越权回归**

`Nexora_App/src/test/java/com/nexora/project/DataScopeCustomContractTest.java`
有一条用例名叫「**O-15：IAM 侧把 CUSTOM 折叠为 SELF**」，看起来正是守这件事的。

**实测（两步都做了）**：把 `CUSTOM` 改成 `ALL` 后 ——
- 不 `install`：该测试 **3 条全绿**；
- **`mvn install` 了越权版 IAM 之后**：仍然 **3 条全绿**。

**根因**：那条用例**从不调用 `DataScopeResolver`** —— 它写的是
`var folded = DataScope.self(USER_ID);` 然后断言 `folded.type() == SELF`，
**自己构造 SELF 再断言是 SELF**，是**同义反复**。
（它确实调了 `resolve(...)`，但那是 **M06 侧的 `ProjectVisibilityResolver`** —— 一个纯函数，
用**手工构造**的快照测「M06 对不同 type 的反应」，与 IAM 的折叠逻辑无关。）

⇒ 这是「**守卫覆盖的是扫的那些文件，不是那类缺陷**」的又一例（`MEMORY.md` 5.11）：
真守卫在 **IAM 模块内**（只跑 IAM 时生效），而平台级契约测试**让人以为它守住了**。

#### ③ 修：加一条**跨界源码守卫**（与既有源码守卫同一做法）

在同一个测试类里新增：
`IAM的CUSTOM折叠在源码层必须是SELF()` —— **直接读 IAM 源码**断言
`case CUSTOM` 之后必须是 `DataScope.self(` 且**不含** `DataScope.all()`。

- ⚠️ **先剥掉注释行** —— 否则 Javadoc 里那句「折叠为 ALL 会让角色拿到全租户数据」
  会把守卫自己喂绿（`MEMORY.md` 5.1：守卫断言源码先滤注释行）；
- ⚠️ 先断言「文件存在」+「含 `case CUSTOM`」—— 路径/解析写错时防线会**静默变绿**。

**红验证（已做）**：改成 `ALL` → 报出
「IAM 对 CUSTOM 的折叠**必须收窄为 SELF**…」+ 实际值 `case CUSTOM -> DataScope.all();`。
✅ **且这次不需要 `install`** —— 因为它读**源码**，不依赖 jar（比依赖 jar 的做法更可靠）。

#### 验证

`mvn clean install`：**2318 条 / 223 个类 / 0 失败**（+1 本守卫）。

---

### 三十五、按「推荐方案」落地两条待决项：O-56 + O-57（2026-10-24）

> 触发：`docs/PENDING-DECISIONS-COST.md`（此前一轮为 6 条待决写好的「方案 + 代价」清单）
> 里 **O-56 / O-57** 的推荐方案①代价低、风险明确 —— 本轮按①执行。

#### O-56　M07 创建响应补 `version`（「给了动作清单却给不了它需要的字段」）

- **问题**：`POST /requirements` 的 201 响应同时返回 `allowedActions: ["submit","cancel"]`，
  而这两个动作的请求体要求 `TransitionRequest.version`（`@NotNull`）—— **响应告诉你现在能做什么，
  却不给你做它需要的字段**（只能再 GET 一次详情）。⚠️ M08 的答案是反的（`POST /tasks` 直接返回完整详情）。
- **改动**（方案①）：
  - `RequirementCreatedResponse` 加 `long version`（字段）+ `from(view)` 传 `view.version()`；
  - 契约 `04-api-contract.md` §3.1 的 201 示例补 `"version": 0`，并**写明**
    「**不要**把『创建后需再读一次详情拿 version』当契约」；
  - 前端 `RequirementCreated` 类型补 `version`（契约变更必须同步消费方）；
  - 用例：`ProjectGovernorApiIntegrationTest` 加 `version == 0` + `allowedActions` **同场断言**
    （两个字段必须同时在场 —— 这才是这条决策的实质）。
- ⚠️ **未动 M09 的「三个创建端点返回裸标识」** —— 那是**另一件事**（裸标识是刻意的形态），
  要与 M07 对齐需单独拍板；本轮不擅自扩大范围。

#### O-57　接受邀请的 `userId` 改为取自**会话**（不再由请求体自报）

- **问题**：`POST /invitations/{token}/accept` 原先由请求体自报 `userId`，
  直接用于 `employee.bindUser(...)` —— **持有令牌者即可把员工绑到任意账号（含他人账号）**，
  且**没有任何现象**。⚠️ 该端点需要登录（不在 `PUBLIC_ENDPOINTS`），会话身份本来就是现成的。
- **改动**（方案①）：
  - `AcceptInvitationCommand` **去掉 `userId`**；`InvitationCommandService` 注入
    `CurrentOperatorResolver`，用 **`userId()`**（平台唯一实现）解析当前账号，
    未登录 → **401**（而**不是**用 `resolve()` 的字符串 —— 未登录时是 `"anonymous"`，
    那会被当成一个合法账号绑上去）；
  - `InvitationController.accept` **去掉 `@RequestBody`**（端点不再有请求体）；
  - 删除零引用的 `AcceptInvitationRequest`（按 `ROADMAP` §5.2 自检第 3 条）；
  - 契约 `04` §7.4 写明「**请求体：无**」+ 变更理由；
  - 前端：`AcceptInvitationPage` 删手填框、`api.ts` / `hooks` / `types` 同步（无 body），
    并改 `api.test.ts` 断言「**不发请求体**」。
- **验证方式（能证伪）**：两条用例 —— ① 绑定的是**会话账号**（断言 `userId == currentUserId`）；
  ② **请求体里塞别人的 `userId`（999999999）被忽略**。
  ⚠️ **红验证**：把绑定改成固定错误账号 → **恰好那 2 条报红**（不是整类失败）。
- ⚠️ 顺带回写了 `EndpointPermissionCoverageTest` 豁免清单里那句**已过期**的理由
  （原写「userId 取自请求体 … 已登记 O-57」—— 风险已消除，留着会误导下一个人）。

#### 验证（实测）

| 项 | 结果 |
|---|---|
| `mvn clean install`（25 模块，含检查） | **2318 条 / 223 类 / 0 失败**（与基线一致） |
| 集成组（`-Dgroups=integration … =local`） | **842 条 / 0 失败**（25 模块全 SUCCESS，无回归） |
| `OrganizationApiIntegrationTest` | **28/28**（+1 新用例） |
| 前端四门禁 | `typecheck` ✅ / `lint` 0 error / `format:check` ✅ / `test` **720/720** |

⚠️ 本轮顺带修掉一处**我自己上一轮引入的门禁问题**：`doc-status-integrity.test.ts`
（上一轮新建）未过 prettier → 已格式化。

---

### 三十六、§34 页面清单的**首次逐项对照**：建对照表 + 守卫，挖出「工作台」（2026-10-25）

> 触发：用户要求「按建议继续推进实施文档」。本轮换了一个**更对题**的角度 ——
> 不再对着「待决清单」猜产品语义，而是**拿实施文档自己的硬要求逐条实测**（§34 页面清单 / §52 DoD）。

#### 为什么选 §34

§34「前端页面规划」是**页面的权威清单**，而它出过 **5 次「整段缺失」**
（日志 / 制品 / 计费 / 智能 / 插件 —— 分别由 M13/M16/M21/M22/M23 在**写设计文档时偶然发现**）
+ **第 6 次**（M14 的「CI/CD 段缺 Repositories」）。
⇒ **「偶然发现」本身就是问题**：§34 ↔ 实现之间**没有对照机制**。

#### 做法与产出

① 逐段解析 §34（**15 段 / 87 项**，解析稳定）；② 收集前端**全部真实路由字面量**
（`path="…"` / `path: "…"` / `to: "…"` 三个来源）；③ 逐项对账，产出
**`docs/UI-PAGE-INVENTORY.md`**（每项 = 真实路由 or 带理由的归位登记）。

**结果：87 项里 84 项有真实落点**，归位形态各不相同（Tab / 标签 / 区块 / 并页 / 内嵌组件），
**每一处归位都指向一条已写明的登记**（例：M12 的 Network/Traffic 定为**标签**
（`00-scope:84-91`）；M09 的 Suites 定为**工作区左树**（`07-ui-pages:171`）；
系统的 Permissions 是角色详情页的**内嵌组件**且「权限点只读」（`:45/115/169`））。

#### ⚠️ 挖出真缺口：**§34 第一段「工作台」整段没有入口**（已登记 **O-61**）

- **为什么一直没被发现**：§34 的**其他 14 段都各有一个模块认领**（「企业」→M02、「项目」→M06…），
  **只有「工作台」跨模块**（项目概览归 M06、服务器概览归 M10、部署归 M15、告警归 M12、
  待办归 M08、最近活动归 M05）⇒ **没有任何单个模块会认领它**。
- **逐项实测**：`Dashboard` / `Todo` / `Recent Activity` **三项零落点**；
  另 4 项（项目概览 / 服务器概览 / 部署 / 告警）**内容在别处有页面，但作为工作台卡片无落点**。
- ⚠️ 处置是**产品决策**（要不要做、归属哪个模块、放哪些卡片）⇒ **未擅自实现，只登记**。

#### ⚠️⚠️ 我自己在这次对照里**误报了一条，并撤回**

第一版我把「测试 → **Traceability**」也判成缺口，依据是「`traceability` 在前端 grep 零命中」。
**实测它是错的**：实现用的是**中文「跨模块关联」**（`TestCaseDetailPage.tsx:137` 的
`<h2>跨模块关联</h2>` + `TestCaseLinkPanel`，需求/任务两个外键），
且 `Nexora_TestCase/08-reference-projects.md:160` 对它有**一整节【高】级论证**。
⇒ 根因是**用英文词去 grep 中文实现** —— 正是 `MEMORY.md` 3.3「grep 只证存在、不证穷尽」
与 O-33「先拿数字再想它是什么」的**同族错误**。
**撤回理由与证据一并留在对照表 §四**（不删痕迹）。

#### 新增守卫：`frontend/src/guard/ui-page-inventory.test.ts`（6 条）

| # | 判据 |
|---|---|
| 1 | 扫描范围非空（§34 解析 > 80 项、路由字面量 > 50 条）—— 防「正则写错 → 空匹配 → 全绿」 |
| 2 | §34 每一项**都要有登记**（没有落点也没登记 = 交付物不完整且无现象） |
| 3 | 登记为 `route:` 的，该路由**必须真实存在**（防「文档说做了、其实没做」） |
| 4 | 登记为 `slot:` 的，标签必须在白名单内 + **理由非空**（归位是有代价的判断） |
| 5 | 登记表里**没有失效条目**（§34 改了要同步清理） |
| 6 | 「未实现」清单必须**显式列出**（不许静默消失，也不许静默变多） |

**红验证（已做，三种失效各注入一次）**：删两条登记 + 把一条路由改成不存在的
→ 规则 2 与规则 3 **各自独立报红**（不是一条掩盖另一条）；复原后复绿、零残留。

⚠️ **写守卫时又踩一次「守卫正则太窄」**：第一版只收「以 `/` 开头且不含 `/`」的路由字面量，
漏了 `path="organizations/:orgId/employees"`（不带前导斜杠）与 `path: "tasks/tree"`（两段）
→ **误报它们「找不到」**。⇒ 改为收**全部**字面量再做后缀匹配。
**误报的守卫会被删掉**，所以这处修正很重要（不是把判据放松，而是把**收集**放宽）。

---

### 三十七、§52 DoD 的 `License Review` 项：补齐 2 处空缺 + 建守卫（2026-10-25）

> 触发：继续按实施文档推进。本轮从 §52「Definition of Done」里挑了一项**可机械核对**的 ——
> `License Review`（§53 的模板第一项就是 `License：`）。

#### 发现：**§54 的权威清单里有 2 条缺 License**，且**模块级有 2 个模块零登记**

| 位置 | 缺口 | 说明 |
|---|---|---|
| §54 | **QA Studio** | **连 `License：` 字段都没有** |
| §54 | **ToolJet** | License 只写在「注意：」行里，**没有规范字段** |
| `Nexora_IAM/08` | 列了 4 个参考项目（Sa-Token / Casbin / Keycloak / Casbin 域模型），**零 License 记录** | 全仓 22 个模块里**只有它和 Nexora_System** 缺 |
| `Nexora_System/08` | 同上（Appsmith / ToolJet / Nacos / Apollo / Casdoor / Unleash） | 同上 |

⚠️ **这个缺口不是「没人知道」，而是「写下了待办但没人执行」**：
§54 的 M14 补充**逐字**写着「⚠️ §54 里另有 Coolify / QA Studio 两条同样缺 License 字段 …
**到那时照同一手法补** —— 也就是说**待办被写下了，但没有机制保证它被执行**。
⚠️ 与 `MEMORY.md` 1.7「待办/待拍板清单是最高危的过期文档」**同一形态**。

#### 修法（全部**一手核验**，不采信二手）

按 §54 既有的补充纪律「一手核验、勿从别处转抄」，逐个拉仓库 `LICENSE` **正文**：

| 项目 | 核验结果 | 证据 |
|---|---|---|
| QA Studio | **AGPL-3.0** | 根 `LICENSE` 正文 `GNU AFFERO GENERAL PUBLIC LICENSE / Version 3, 19 November 2007`（34,523 B）+ GitHub License API `spdx_id=AGPL-3.0` |
| ToolJet | **AGPL-3.0** | 根 `LICENSE`（34,503 B）+ README License 段逐字 + API —— **三处印证**；⚠️ 并**实测它不是 open-core**（探测 `ee/LICENSE` / `server/ee/LICENSE` / `LICENSE.EE` **全 404**） |
| Sa-Token | **Apache-2.0** | `master` 正文 |
| Casbin | **Apache-2.0** | `master` 正文 |
| Keycloak | **Apache-2.0** | API `spdx_id` |
| Nacos / Apollo / Casdoor | **Apache-2.0** | 各自正文 |
| Unleash | **AGPL-3.0** | `main` 正文 |

⚠️ **过程中 GitHub License API 被限流** —— 处理方式是**换 `raw.githubusercontent.com` 的一手正文**
（**限流不是「查不到」**；若把限流当成「无法核验」就会把这条又拖下去，正是它一直没被补的原因之一）。

⚠️ **两份文档都写明了「用法与许可的关系」**（不只是填一个名字）：
- `Nexora_IAM/08`：标明 **Sa-Token 是唯一被真正引入的依赖**（Apache-2.0 要保留许可与版权声明），
  而 Casbin / Keycloak 是**纯思想参考**（零代码 ⇒ 不产生分发义务）；
- `Nexora_System/08`：**两条 AGPL（ToolJet / Unleash）显式写明前提** ——
  「本模块用的是**读了它的产品设计**、不是用了它的代码」，故 AGPL 的网络条款不传染；
  ⚠️ 并写明**这个结论依赖「零代码参考」这个前提**（将来谁抄进代码，前提就破了）。

#### 新增守卫：`frontend/src/guard/license-registry.test.ts`（4 条）

| # | 判据 |
|---|---|
| 1 | 扫描范围非空（§54 解析 > 10 项、模块 08 文档 > 20 份） |
| 2 | §54 每个参考项目**必须有规范 `License：` 字段** |
| 3 | 每个模块的 `08-reference-projects.md` **必须有一张 License 登记表** |
| 4 | §54 每条**必须有 GitHub 地址**（§53 模板要求） |

⚠️ **它不核验 License 内容对不对**（那是人的事，且必须一手核验）—— 只回答「**有没有登记这一栏**」。
⚠️ 断言文案里写明「须一手核验」，因为**填错值它能过**。

#### ⚠️ 写守卫时踩了两次「判据」问题（都靠红验证抓出来）

1. **第一版判据太宽**（`/License|许可证|许可协议/i`「文件里出现过这个词」）：
   红验证时把登记栏整段删掉，**它仍然全绿** —— 因为正文里还有 `LICENSE` 正文引用、
   `Apache License` 等**顺带提及**。⇒ 改为要求「**有一栏** 登记」（四种真实格式之一）。
2. **第二版判据太窄**（只认表格/小节式）：**误报 15 个模块** ——
   实测仓库里有 **4 种真实写法**（`License：` 键值行 / `| … | License |` 表列 /
   `| … | License（实测） |` 带后缀列名 / `## License 登记` 小节）。⇒ 全部收。
   ⚠️ **误报的守卫会被删掉**（比漏报更危险）。

**红验证（已做）**：删 §54 的 QA Studio 字段 → 规则 2 精确报红；
删 `Nexora_IAM/08` 的 License 登记段 → 规则 3 **精确指出该文件**；复原后复绿、零残留。

#### 验证（实测）

| 项 | 结果 |
|---|---|
| 新守卫 | **4/4 绿**（红验证两条规则各自独立报红） |
| 前端四门禁 | `typecheck` ✅ / `lint` 0 error / `format:check` ✅ / `test` **730/730**（+4） |
| 后端 `mvn clean install` | **2318 条 / 223 类 / 0 失败**（与基线一致，本轮未动后端） |
| 复查 | §54 **14/14** 有 License；模块 08 **22/22** 有登记栏（此前 §54 缺 2、模块缺 2） |

---

### 三十八、§35 的 `Pagination`：上提共享翻页控件 + 冻结台账（TD-19）（2026-10-25）

> 触发：继续按实施文档推进。本轮挑 §35「页面组件统一规则」——
> 它把 `Pagination` 列进「**优先使用 shadcn/ui**」的清单，这是**可机械核对**的。

#### 发现：§35 清单里的 `Pagination` **在仓库里不存在**，而它已被复制 13 次

- `components/ui/` 下有 15 个 shadcn 组件，**没有 `pagination.tsx`**；
- 全仓 **13 处**各自实现「上一页 / 下一页」（9 个模块），且**已经分叉**：

| 维度 | 实测到的分叉 |
|---|---|
| 上一页下限兜底 | 一半 `Math.max(1, page - 1)`、一半直接 `page - 1` |
| 下一页边界判据 | `page * pageSize >= total` / `pageNumber * data.pageSize >= data.total` / 依赖调用方自算的 `totalPages` —— **三种来源** |
| 视觉 | 多数用 shadcn `Button`；**两处（testcase）手写** `rounded border px-3 py-1 disabled:opacity-50` |
| 文案 | `共 N 条 · 第 P 页` / `· 第 P / T 页` / `共 N 条，第 P 页`（**逗号**）/ `共 N 台` |

⇒ 违反 `AGENTS.md`「同一规则、状态机、事件流、权限判定、配置读取逻辑**只能有一个可信实现**」。

#### 做法（照 TD-11 / TD-18 的既有范式，但**没有一次全改**）

1. **补 primitives**：照 shadcn 官方 `pagination.tsx` 逐字补 `components/ui/pagination.tsx`
   （只改文案为中文）——从 GitHub 一手取源，并在类注释里写明**来源与许可**
   （shadcn = MIT；但按 §53「禁止无授权复制代码」，**只补标准组件、不搬业务实现**）；
2. **上提受控控件**：`components/list-pagination.tsx` —— 官方那套是 `<a>`（配合路由），
   而本平台翻页是**受控 state**，故用 `Button`：**语义正确优先于形状统一**。
   边界由组件自己按 `total` 判（见下），调用方只交 `page / pageSize / total / onChange`；
3. **反歧义的三条边界语义**（写进注释并被 12 例测试钉死）：
   - `page <= 1` ⇒ 上一页禁用；
   - ⚠️ 下一页用「**本页末尾是否已覆盖 total**」（`page * pageSize >= total`），
     **不用 `totalPages`** —— 前者在 `total` 变化（如删了一行）时立刻正确，
     后者依赖调用方先算对（不一致时的表现是「能点但翻不动」）；
   - ⚠️ `loading` 时两个按钮都禁用（把「加载中」与「没有下一页」**分开表达**）。
4. **只在能逐字保真的那一处做真迁移**：`ServerListPage` —— 文案「共 N 台」
   正好等于 `unit="台"` + `showPage={false}`，`disabled` 语义也一致。

#### ⚠️ 为什么**没有**把 13 处一次全改（如实说明）

13 处的**文案标点与边界写法各不相同**，而这些页面**零测试覆盖**
（实测：所属文件无一个 `.test.tsx`；e2e 脚本里也没有「上一页」字样）。
一次性统一会**改动用户可见文案**（`·` → `，` 之类）且**无法验证** ——
那是「顺手改一个用户看得到的界面且没有测试」，比不改更糟。
⇒ 采用 TD-11 的处置：**上提 + 冻结台账 + 守卫防新增**，逐处按需迁移，
并把「**迁移前先确认文案能逐字保真**」写进台账。

#### 新增守卫：`frontend/src/guard/list-pagination-single-home.test.ts`（5 条）

判据：① 扫描非空；② **新增的翻页实现必须先接入共享组件**（不许长第 15 份）；
③ 台账**没有失效条目**（迁移完要同步清理，防台账变化石）；④ 每条登记**必须写理由**；
⑤ **共享组件本身必须存在且含判据**（防「两边都空」的假绿）。

**红验证（已做）**：临时新增一份 `ProbePager.tsx` → 规则 ② **精确报出该文件名**；清理后复绿、零残留。

⚠️ 写守卫时**又踩一次判据问题**：第一版台账把 `use-cicd.ts`（**注释里**提到「上一页」、
没有「下一页」）也登记了 → 规则 ③ 报「失效条目」。⇒ 扫描判据改为
**「同时含『上一页』与『下一页』」**（只看前者会把注释命中当控件）。

#### 验证（实测）

| 项 | 结果 |
|---|---|
| 新组件测试 | **12/12 绿**（含「整除不多给一页」「total=0 两个都禁用」「loading 分开表达」等边界） |
| 新守卫 | **5/5 绿**（红验证精确报文件名） |
| 前端四门禁 | `typecheck` ✅ / `lint` 0 error / `format:check` ✅ / `test` **747/747**（+17） |
| 后端 | 本轮未动后端（上次全量 2318 条 / 223 类 / 0 失败） |

---

### 三十九、实施文档逐章核对：§44 七项 / §57 / §58 / §62 / §63 / §64（+ 建核对台账）（2026-10-25）

> 触发：继续按实施文档推进。本轮把 §44（API 规范）、§57（Secrets）、§58（高危命令）、
> §62（查询限额）、§63（Runner 安全）、§64（部署安全）逐条实测 —— 它们都有**可机械比对的落点**。

#### ⚠️ 先纠正我自己两处（本轮最有价值的产出）

1. **「44 个写端点缺 `@Valid`」是<u>假缺陷</u>**：我第一版只数「`@RequestBody` 的端点里有多少带 `@Valid`」
   → 44 处没有。**实测那些 DTO 根本没有任何约束注解**（`AiRequests`/`BillingRequests`/`SaveRepositoryRequest`
   的约束注解数 = **0**）⇒ 加不加 `@Valid` 都不生效，属**代码风格差异**。
   ⇒ 真判据是「**声明了却不生效**」：交叉核对「DTO 确有约束注解」×「该端点是否带 `@Valid`」
   → **165/165 全带，0 处缺口**。
2. **一条误报来自「同名类型跨模块」**：按**类名**聚合时，`Nexora_CICD` 的 `SaveRepositoryRequest`（有约束）
   被算到 `Nexora_Artifact` 的同名类型头上 → 误报 1 处。⇒ 判据改**按文件 / FQN 解析**后归零。
   ⚠️ 教训：**跨模块扫描不能用类名做 key**（本仓有多个同名 DTO）。

#### 逐章结论（全部实测）

| § | 要求 | 结论 |
|---|---|---|
| **§44** | DTO/Domain 分离、不暴露 Entity、OpenAPI、Validation、Permission、Audit、TraceId | ✅ **7 项全绿** —— 领域类型**不进方法签名**（只在 `private` 转换方法里出现，返回值一律 DTO）；端点 **512/512** 有 `@Operation`；Validation **165/165**；权限见 `EndpointPermissionCoverageTest`；22 模块均有审计；`TraceIdFilter` + `Result.traceId` 链路完整 |
| **§45** | 统一响应体四字段 + 分页四字段 | ✅ 一个形状（`PageSlice` 是**领域层**中间产物，与 `PageResult` 的分层**有论证**，非违规） |
| **§57** | Secrets 5 条禁令 | ✅ **5 条都有机制** —— `SecretLeakContractTest`（扫**整段报文**）；`SecretHygieneGuardTest`；审计库层 `ck_audit_log_detail_no_secret`（V500:70）；`SecretCipher` 缺主密钥 fail-fast |
| **§58** | 九条高危命令 + 默认 Deny/Confirm | ✅ **九条逐条在册**（`CommandPolicy.defaultPolicy()`）；默认 **`CONFIRM`**（有论证，非 `DENY`）；拦截在 **Agent 侧** |
| **§62** | Max Rows 10,000 / Timeout 10s / Max Result 20MB + 管理员可调 | ✅ **三个数字逐字一致**；且**租户级可配**（`DatabaseSettings` 唯一入口） |
| **§63** | Runner **不允许在主控 JVM 内** | ✅ **成立**（**重定义**形态）：`00-scope` D2「Runner = M10 的服务器（SSH 执行）」；实测生产代码**零** `ProcessBuilder`/`Runtime.exec`。⚠️ **§63 的「每 Job 独立 Container/CPU/Memory 限制」在 v1 <u>未</u>实现**，已登记第二阶段 |
| **§64** | 生产不能一键无审批发布 + 链路七段 | ✅ `PROTECTED` = 必须他人审批；**四眼原则**有专属错误码 `DEPLOY_SELF_APPROVAL`；`PROTECTED` 环境备份**必填**；关闭审批**允许但留审计** |

#### 新增：`docs/SPEC-CHAPTER-AUDIT.md`（实施文档逐章核对台账）

**为什么需要它**：本项目反复出现的形态是「章节里的要求没有落点，且**没有任何机制发现**」——
§34 出过 6 次「缺整段」（**全是写某个模块设计时偶然发现**）；§54 的 License 缺口
**连待办都写下了却仍拖了一个月**（§三十七）。⇒ 核对必须留痕。

台账登记：**已核 12 章**（§34/§35/§44/§45/§52/§53/§54/§57/§58/§62/§63/§64），
**待核 8 章**（§36/§37/§38/§39/§56/§59/§60/§61）。
⚠️ 每行**必须写判据**（不写「已核」两字）—— 否则无法判断结论是否可信（`MEMORY.md` 1.2）。
⚠️ 台账里的 ✅ 分**实测**与**转述**两种可信度，本轮把 §58/§63/§64 从「转述文档」
**降级重核为实测**后才敢留 ✅（§63 那一行因此**从「全绿」改写成「核心禁令成立 + 隔离是已登记的第二阶段项」**）。

#### 验证

- 本轮**只加文档**（无代码改动）：`git status` 仅 `docs/SPEC-CHAPTER-AUDIT.md` 与 `docs/PROGRESS.md`；
- ⚠️ 未跑全量构建（无代码变更）；前一轮全量：后端 **2318/223/0**、前端 **747/747**。

---

### 四十、实施文档逐章核对（收尾）：§36/§37/§38/§39/§56/§59/§60/§61 —— 「有数字/清单」的 20 章**已全部核完**（2026-10-25）

> 接 §三十九。本轮把台账里「待核 8 章」全部核完，并把台账更新为 **已核 20 章**。

#### 逐章结论（全部实测）

| § | 要求 | 结论 |
|---|---|---|
| **§36** | 8 个 PostgreSQL schema | ✅ **8 个齐全**（实际使用 core 78 / project 62 / platform 44 / infra 42 / devops 26 / observability 18 / data 6）。⚠️ `audit` 无 `CREATE TABLE audit.x` 是**正常的**：O-14 决定「M05 的表从 `core` 迁到 `audit`」，走 `V503` 的 `ALTER ... SET SCHEMA` |
| **§37** | Redis **禁止当主数据库** | ✅ 全仓仅 **2 处**使用：`RedisTerminalTicketStore`（**临时状态**）+ `SysRedisCache`（**Cache**）—— 都在 §37 明列的用途内 |
| **§38** | ES 使用边界 | ✅ **零 ES 依赖**；日志走 Loki；⚠️ §38 与 §23 的「优先 ES vs 第一阶段 Loki」**已回写并写在两处** |
| **§39** | 不为「看起来微服务化」注册内部模块 | ✅ `discovery` 只注册**应用自身**，22 个内部模块**一个都没注册** |
| **§56** | **所有业务数据必须带 `tenant_id`** | ✅ **131 张表，125 张含 `tenant_id`**；余下 6 张**全部是平台级元数据/租户自身**且**都有登记**（`core.tenant` / `iam_permission` / `iam_menu` / `sys_menu` / `sys_module` / `audit_archive_batch`） |
| **§59** | 4 档保留期（Raw 7d / 5m 30d / 1h 180d / 1d 2y） | ✅ **逐字一致**（`30` / `180` / `730`）；⚠️ Raw 7d **不归 M12**（是 M10 的表，注释写明「本模块不重复保留」） |
| **§60** | Hot 7d / Warm 30d / Archive 180d + **对象存储归档** | ✅ 三档在 M13 **D7 逐档落地并如实登记**（含**诚实说明**「单实例 Loki 下 Hot/Warm 没有独立存储层」）；Archive 第一阶段不做（登记第二阶段） |
| **§61** | 报表权限三层（**有 Report 权限≠能访问 DataSource**） | ✅ M18 拆成 4 个权限点（`view`/`manage`/`run`/`export`）并论证「能审不能取」「导出=数据外带」；⚠️ **取数零直连**——全模块无 `DriverManager`/`getConnection`，一律经 `DatabaseQueryFacade` |

#### ⚠️ 本轮三处「先疑后证」（如实记录）

1. **§56 的「6 张表不含 `tenant_id`」不是 6 处违规**：判据是「**业务数据**必须带」，
   而这 6 张是**平台级元数据**（权限点=代码契约、菜单/模块=平台元数据、`core.tenant`=租户自身、
   归档批次=平台级运维对象，库注释写「0 = 平台级」）。⇒ **逐张核实用途 + 找登记**后才下结论。
2. **`audit` schema 没有 `CREATE TABLE` 不是缺口**：那是 O-14 决定的**迁移式归属**
   （`ALTER ... SET SCHEMA`，且 V503 用 `DO` 块遍历分区，因为 PG 的 `SET SCHEMA` **不带走分区**）。
   ⇒ 只看 `CREATE TABLE` 前缀会误判「§36 漏了 audit」。
3. **§60 的三档不是「没实现」**：v1 只有**一个** `retention-days=30`，乍看比原文少两档；
   但 D7 把三档拆成「保留 + 归档」并给出分阶段方案（且登记了「单实例 Loki 无独立 Hot/Warm 层」这个**语义差别**）。
   ⇒ 判据不是「数字个数一致」，而是「**有没有把原文的数据生命周期逐档交代清楚**」。

#### 台账现状：`docs/SPEC-CHAPTER-AUDIT.md`

**已核 20 章** = 全部「有具体数字/清单」的章节：§34–§39、§44、§45、§52–§54、§56–§64。
**剩余 55 章**为叙事类（阶段划分 / 工程原则 / 团队流程 / 运维能力）。
⚠️ 台账已写明**下一轮的核法建议**：扫这些章里「**必须 / 禁止 / 不允许 / 不得 / 只能**」
这类**可证伪措辞**（§52 的 `License Review` 就是这样被发现的），
⚠️ 但需先定「哪些措辞算硬约束」，**避免把『建议』当『必须』制造误报**。

#### 验证

- 本轮**只改文档**（`docs/SPEC-CHAPTER-AUDIT.md` + `docs/PROGRESS.md`），**无代码/测试改动**；
- 未跑构建（无代码变更）；最近一次全量：后端 **2318/223/0**、前端 **747/747**。

---

### 四十一、叙事章里的「可证伪硬约束」扫描：未核的 6 章核完（§7/§8/§15/§33/§40/§72）（2026-10-25）

> 接 §四十。按台账 §4.2 的**建议核法**执行：扫全仓 75 章里
> 「**必须 / 禁止 / 不得 / 不允许 / 严禁 / 只能 / 一律 / 务必**」的句子。

#### ⚠️ 先定死判据边界（否则会制造误报）

**只收祈使式硬约束**（可证伪的断言）；**刻意不收**「建议 / 应该 / 推荐」——
后者是**取舍**，收了会把「有意不做」判成缺陷 → 误报 → **误报的守卫会被删掉**。

结果：**35 行命中、分布 24 章**（18 章已在 §三十九/§四十 核过）。**未核的 6 章本轮全核完**。

#### 逐章结论（全部实测）

| § | 硬约束 | 结论 |
|---|---|---|
| **§7** | **禁止每个模块自行创造 `Button`/`Dialog`/`Table`/`Select`** | ✅ **成立**：全仓**零**自造基础组件 —— 28 个业务 `*Dialog` 与 5 个 `*Table` 全部经**平台共享层**（`@/components/form/form-dialog`、`@/components/data-table`），而**这两个共享层各自套用 `ui/dialog` / `ui/table`**。⚠️ 30 处手写 `<button>` 是**一次性内联**（每文件 1–2 处），**不是自造可复用组件**；**零** `div/span + onClick` 反模式 |
| **§8** | 开工前 9 份文档 + 完成时 13 项交付物 | ✅ **22 个模块全部齐**（设计文档各 9–10 份；后端类/控制器/迁移/前端/`08` 一个不缺）。⚠️ 唯一例外 M19 Storage **前端 0 页** —— 它是**通道模块**、无页面需求 |
| **§15** | **高危操作必须二次确认**（7 项） | ✅ **7 项逐条查清**：① 删服务器 ② **重启服务器**（`RestartServerRequest.confirmed`，**不走 `CommandSupport`** —— 它有独立的 `graceful` 语义）③ 删容器 ④ 停/归档项目 ⑤ 回滚部署 ⑥ 删制品 ⑦ **执行查询 —— 刻意不确认**，M17 `04` §2.4 给了**三层判据**（连接创建时已确认凭据 / 查询只读可逆 / 治理在权限点+审计+限额里）并**已如实登记**「highRisk 标记与端点要 confirmed 刻意解耦」 |
| **§33** | 插件必须具备 6 字段 | ✅ **6 字段逐条齐全**且**各有专属值对象**（`PluginId`/`PluginName`/`PluginVersion`/`PluginAuthor`/`PluginApiVersion` + `dependencies`） |
| **§40** | **所有命令必须**：权限验证/审计/超时/输出限制/危险命令拦截 | ✅ **五项都有落点**（9/9/7/21/13 个文件） |
| **§72** | 最终工程原则（20 条） | ✅ 可机械核对的都有守卫：`ModuleArchitectureTest` 的 5 条 ArchUnit（循环依赖 / 核心不依赖业务 / 控制器不互调 / 控制器不直接依赖数据访问层 / **不直接暴露实体**）+ `MapperUpdateNullSemanticsGuardTest` + `ModuleGuardRegistrationTest`（17 模块可独立关闭）+ §57 审计守卫。⚠️「先设计后编码」等为过程性，不可机械判定 |

#### ⚠️ 本轮两处「先疑后证」（与上两轮同族，如实记录）

1. **`CommandSupport.confirm` 零命中 ≠ 七项都没接线** —— 真实方法名是 **`requireConfirmed`**
   （134 处、21 模块）。⇒ **又一次「我猜的方法名不存在」**（`MEMORY.md` 1.6 同族）。
   用真实名重核后才发现「重启服务器」走的是**另一条路径**（`RestartServerRequest.confirmed`）。
2. **§7 的「共享层是否套用 shadcn」第一版判错**：我用「首个 import 行是否含 `@/components/ui/`」判，
   而**多行 import 块**把 `@/components/ui/table` 放在第 11 行 ⇒ 误判「data-table 自造 Table」。
   ⇒ 必须**看完整 import 块**，不能只看首行。

#### 台账现状：`docs/SPEC-CHAPTER-AUDIT.md`

**已核 26 章** = 20 章「有数字/清单」+ 6 章「叙事章里的硬约束」。
⚠️ 剩余 **49 章**（阶段划分 / 纯理念 / 团队流程 / **业务能力描述** / 技术选型说明）
**仍标注为「暂时无法机械核对」** —— 其中「业务能力描述」类（§41 资源识别算法、§42 流量监控、
§43 AI 流量分析）**确实还没核**，需要读算法实现，成本更高。
⇒ **台账如实写明这一点，不假装核过**。

#### 验证

- 本轮**只改文档**（`docs/SPEC-CHAPTER-AUDIT.md` + `docs/PROGRESS.md`），无代码/测试改动；
- 未跑构建（无代码变更）；最近一次全量：后端 **2318/223/0**、前端 **747/747**。

---

### 四十二、§51「禁止屎山」14 条禁令逐条核对（2026-10-25）

> 接 §四十一。按「继续核可证伪硬约束」的思路，本轮挑 **§51**（14 条明确的禁令，全部可机械核对）。
> ⚠️ 我**没有**去做 O-61 工作台 —— 那是**产品决策**（要不要做 + 归属哪个模块），
> 按 `MEMORY.md` 7.7 与项目一贯做法，**不擅自实现**（已在 `OPEN-DECISIONS` 登记，等你拍板）。

#### 逐条结论：**12 条守住 + 2 条无独立守卫（已如实登记）**

| # | 禁令 | 结论 |
|---|---|---|
| 1 | Controller 超过 300 行 | ✅ **0 个超标** |
| 2 | Service 超过 500 行 | ✅ **0 个超标** |
| 3 | **Mapper 写业务逻辑** | ✅ **134 个 Mapper 全是纯接口声明**（**零 `default` 方法**） |
| 4–5 | Common / Utils 无限增长 | ✅ 无「无限增长」迹象（`com.nexora.core.common.*` 是**分层子包**：`net/` `tree/` `text/` `command/` `persistence/` `pagination/`…） |
| 6 | Controller 调 Controller | ✅ `ModuleArchitectureTest.控制器不得互相调用` |
| 7 | 跨模块 Mapper | ✅ `ModuleArchitectureTest`（跨模块规则） |
| 8 | 跨模块 Entity | ✅ 同上 + `控制器不得直接暴露实体` |
| 9 | 跨模块直接 SQL | ✅ 同上（模块只通过 Facade/事件/适配器） |
| 10 | Service A → B → C → D | ⚠️ **无独立守卫** —— `ModuleArchitectureTest` 只有 **5 条** ArchUnit 规则（循环依赖 / 核心不依赖业务 / 控制器不互调 / 控制器不直接依赖数据访问层 / 不暴露实体），**没有「服务不得链式依赖」这条**；那句「Service 链式调用形成依赖地狱」只出现在**注释**里，是「循环依赖」规则的动机。⇒ 判为**靠评审 + 循环依赖规则间接覆盖**（链式 A→B→C→D 若成环会被循环依赖规则抓到，**不成环的深链抓不到**） |
| 11 | 一个 Service 负责多个领域 | ⚠️ **无直接守卫** —— 只有行数门禁（≤500）间接约束「不臃肿」；「负责多个领域」**不可机械判定**（需人读职责）。本轮**未逐个人工核对**，如实登记 |
| 12 | 一个 DTO 被所有模块复用 | ✅ 各模块自持 `dto/`，跨模块只传 `api` 的快照（`MEMORY.md` 4.2） |
| 13 | 静态全局状态 | ✅ 静态项全是 `static final` 常量或**静态工具方法**（`List.of`/`Map.of`），**无可变全局状态** |
| 14 | `catch Exception` 后 return null | ✅ 全仓**代码里 0 处**（唯一命中在**注释**里，且注释本身在解释「为什么只捕两类」） |

#### ⚠️ 关键发现：**§51 的行数与 catch 禁令不是「靠自觉」，而是有门禁**

`pom.xml` 有 **3 个 Checkstyle 执行**：
- `checkstyle-base`（`config/checkstyle/checkstyle.xml`：含 **`IllegalCatch`** + `EmptyCatchBlock` + `NewlineAtEndOfFile` + `MissingSwitchDefault` 等）
- `checkstyle-controller-length`（`FileLength` + `maxFileLength=${checkstyle.controller.max-lines}`，`includes=**/*Controller.java`）
- `checkstyle-service-length`（同上，`**/*Service.java`）

⇒ 与 `MEMORY.md` 7.2「Checkstyle：`*Service` ≤500 行」一致，**且注释里明确写了「为什么用 Checkstyle 而不是 Spotless —— 行数限制只有 FileLength 能实现」**。

#### 验证

- 本轮**只改文档**（`docs/SPEC-CHAPTER-AUDIT.md` + `docs/PROGRESS.md`），无代码/测试改动；
- 未跑构建（无代码变更）；最近一次全量：后端 **2318/223/0**、前端 **747/747**。

---

### 四十三、落地决策 D99：需求详情补 `canReview`（四眼原则「点击前禁用」）（2026-10-25）

> ⚠️ 这是**第九轮**。前几轮我一直在「核文档」，本轮**改做一件真正推进项目的事**：
> 落地一个**已决策但没人执行**的缺口。
>
> **它满足三个条件，所以我可以直接做**：① 决定**已经作出**（D99，不是我发明的）；
> ② 归属**明确**（M07 自己的详情响应，不涉及「谁拥有这个功能」）；
> ③ 缺的是**接线**而非产品取舍（后端判定早已实现，只是没把结果告诉前端）。

#### 缺口的三条证据（这是「有待办、无机制」的又一现场）

| 层面 | 实测 |
|---|---|
| **设计** | `Nexora_Requirement/07-ui-pages.md:411` **逐字写着**：「`canReview` 是本稿新增的一个响应字段（`04` §3.3 **尚未包含它**——**这是一个缺口，必须补进 04 文档**）……**若不补这个字段**，用户会看到可点击的『批准』按钮，点了之后收到 403——而那是一个**看起来像 Bug 的失败**」 |
| **后端** | `canReview` **零实现**（详情 DTO / 读模型都没有它） |
| **契约** | `04-api-contract.md` **零命中**（D99 说「必须补进 04 文档」，**没做**） |
| **前端** | `RequirementActionBar.tsx:193` 写着「D99 的 `canReview` 字段后端尚未返回」+ 一句**常驻说明**兜底（「按钮不会提前禁用」） |

⇒ 与 §54 的 License 缺口（§三十七）**同型**：**决定写下来了，但没有机制保证它被执行**。

#### 改动（4 处 + 1 守卫）

| 文件 | 改动 |
|---|---|
| `RequirementDetailView` | 加 `boolean canReview` |
| `RequirementQueryService` | 注入 **`RequirementReviewPolicy`**（四眼原则的**唯一实现**），取值为 `!reviewPolicy.isSelfReview(requirement, actor)` —— ⚠️ **不另写一遍判定**，否则四眼原则就有两个实现 |
| `RequirementDetailResponse` | 加 `boolean canReview` + `from(view)` 传出 |
| `04-api-contract.md` §3.3 | 响应示例 + 字段表补 `canReview`，并写明「前端不得自行判断（拿不到员工 id）」 |
| 前端 `RequirementActionBar` | `canReview=false` 时**提前禁用**「批准/驳回」+ Tooltip；常驻说明改为「会提前禁用」；**保留**「点击后 403 的明确解释」作**纵深防御** |
| 前端 `types.ts` | 加 `canReview`；把「核対表」里第 2 条标为 ✅ 已解决（原写着「无 `canReview`」） |

#### 新增守卫：`RequirementCanReviewGuardTest`（3 条，**红验证已做**）

⚠️ **为什么用源码守卫而不是 HTTP 集成测试**：`canReview` 依赖「当前用户的员工 id」，
本模块**没有**那套夹具（现有两个集成测试都是持久化层、直接调仓储），
造夹具的成本远大于它守的价值；而本字段的失效方式是**固定三种**，源码层能全钉住。

判据：① 详情 DTO 与读模型**都含** `canReview`（且响应真的 `view.canReview()` 传出）；
② 取值**来自 `reviewPolicy.isSelfReview(...)`** 且**不是硬编码**（防「改成恒 true」）；
③ 前端**真的用**了 `requirement.canReview`（防「后端给了、前端退回点击后 403」）。

**红验证**：注入两种失效（后端改成硬编码 `true` + 前端退回 `(true as boolean)`）
→ **恰好 2 条报红**；复原后复绿、零残留。

#### ⚠️ 本轮被**项目自己的守卫**抓到一次（值得记录）

我把常驻说明写成 `**提前禁用**`（markdown 语法），而 **`jsx-text-hygiene.test.ts` 直接报红**
（JSX 文本不解析 markdown）⇒ 改成 `<b>提前禁用</b>`。
⇒ 这是「**项目已有的守卫真的在起作用**」的现场，也印证 `MEMORY.md` 5.9。

#### 验证（实测）

| 项 | 结果 |
|---|---|
| 新守卫 | **3/3 绿**（红验证 2 条各自报红） |
| 后端 `mvn clean install` | **2321 条 / 224 类 / 0 失败**（+3 本守卫） |
| 前端四门禁 | `typecheck` ✅ / `lint` 0 error / `format:check` ✅ / `test` **747/747** |

---

### 四十四、落地 O-6：主题读路径接进现成缓存链（补上 `ThemeChangedEvent` 缺失的订阅方）（2026-10-25）

> 第十轮。延续上一轮的做法（**找「已决策 + 归属明确 + 缺接线」的缺口**），本轮筛了 5 条候选，
> **4 条实测已落地**（D89 归档后能否加评论、D112 零调用方、`idx_requirement_tenant_status` 索引），
> 只有 **O-6 真缺**。⚠️ 这个过程本身值得记：**「待决清单」里的条目不能直接当缺口**。

#### 筛掉的 4 条（都**已落地**，只是文档没回写）

| 候选 | 实测 |
|---|---|
| D89（项目归档后能否加评论） | ✅ **已落地** —— `RequirementCommentCommandService:122` 走 `requireWritableRequirement`、`:190` 走 `requireProjectNotArchived`，注释里的承诺是真的 |
| D112（M14 的 `api` 零调用方） | ✅ **有意的设计**（「v1 零调用方 → 声明守卫」），且配了守卫 |
| `idx_requirement_tenant_status`（设计说「编码时必须加进 `V700`」） | ✅ **已在 `V700:172`** |
| M09 的 `TestProvider`（零实现零调用方） | ✅ **有意的设计**（实施文档 §19 原文要求留空接口），并配了守卫 |

#### O-6 的三条证据（一致指向「缺接线」）

| # | 证据 |
|---|---|
| 1 | `ThemeChangedEvent` **只有发布方、零订阅方**（全仓 `grep` 仅 4 处，全在 M04 自己：发布 + record + 工厂） |
| 2 | `ThemeQueryService` **每次直读** `themeRepository`（无任何缓存） |
| 3 | 同模块已有 **4 个 `Cached*Repository`**（config / flag / dictionary / customField / menu / module）+ **`SysCacheInvalidationListener`**（监听 6 个事件）—— **主题是唯一漏的读路径** |

⚠️ **关键判断：这不是「要不要做缓存」的新决策**。`SysRedisCache` 的类注释与
`01-module-design.md` §8 早已写明该模式（「读缓存 + 变更时**精确失效**」、
「**平台默认变更只需失效平台那一个键**」）。⇒ 属于**已决策 + 缺接线**，按上轮定的边界可直接做。

#### 改动（照 `CachedSystemConfigRepository` **同形**，不另创机制）

| 文件 | 改动 | 要点 |
|---|---|---|
| `SysCacheKeys` | 加 `theme(tenantId, code)` | **键构造仍只有一处**（拼错不报错、只让缓存永远失效不掉） |
| `CachedThemeRepository`（新） | **`@Primary`** 装饰 `themeRepositoryImpl` | 只缓存 `find`（两级回落热路径）；**空值也缓存**（`putAbsent`）；`findAll` 不缓存（低频）；**写路径自己失效**（启动初始化器不发事件） |
| `SysCacheInvalidationListener` | 加 `onThemeChanged` | **补上那个缺失的订阅方**（`AFTER_COMMIT` + `fallbackExecution`，与既有 6 个同形） |

#### 新增守卫 `ThemeCacheWiringGuardTest`（3 条，**红验证已做**）

① 事件**确有订阅方**且真的失效主题键（`MEMORY.md` 4.13「判据是订阅方存在」）；
② 装饰器存在 + `implements ThemeRepository` + **有 `@Primary`**
（⚠️ 没它时容器里两个同类型 bean，注入的是**无缓存那份**，装饰器形同虚设）；
③ **缓存键只有一处构造**（装饰器不得自拼 `nexora:sys:` 前缀）。
⚠️ **用源码守卫而非集成测试**：`AFTER_COMMIT` 的失效在 `@Transactional` 测试里**不会触发**
⇒ 会得到「测了但测错东西」的假绿（`MEMORY.md` 2.10 同族）。
**红验证**：撤掉订阅方法 + 撤掉 `@Primary` → **恰好 2 条报红**；复原后复绿、零残留。

#### ⚠️ 被项目自己的门禁抓到一次

新文件缺 `NewlineAtEndOfFile` → **Checkstyle 直接报错**（§51 的 `checkstyle-base` 里的规则）⇒ 已修。

#### 验证（实测）

| 项 | 结果 |
|---|---|
| 新守卫 | **3/3 绿**（红验证 2 条各自报红） |
| 后端 `mvn clean install` | **2324 条 / 225 类 / 0 失败**（+3 本守卫） |
| 全量集成组 | **842 条 / 0 失败**（其中 `SystemThemeApiIntegrationTest` **6/6**，主题读写未坏） |

#### 待决清单变化

**O-6 → 已解决**。剩余待决：O-58 / O-59 / O-60 / O-61 / e2e 资产归属 / O-33（删不删错误消息副本）。

---

### 四十五、扫「零发布方」事件：接线 2 个 + 登记 1 个 + 建全局守卫（2026-10-25）

> 第十一轮。上轮我说「这条线索接近清完」，本轮用**最机械的判据**验证它 ——
> **扫全部领域事件，找「有定义但零发布方」的**。这正是 O-6 的形态、也是 `ROADMAP` §5.2 自检第 3 条的核心。

#### 判据与结果

**121 个领域事件类**里，**2 个既无发布方也无订阅方**、**1 个有发布方但刻意不发布**：

| 事件 | 原状 | 处置 |
|---|---|---|
| `HighRiskOperationRecordedEvent` | ⚠️ **零发布零订阅** | ✅ **接线**：`AuditCommandService.record(...)` 落库成功且 `highRisk` 时发布 |
| `AuditArchiveCompletedEvent` | ⚠️ **零发布零订阅** | ✅ **接线**：`AuditArchiveService` 在 `DETACHED` / `PURGED` 时发布（`publishCompleted`） |
| `ServerCredentialRotatedEvent` | **零发布**（有工厂 `of(...)` 但从未调用） | ⚠️ **不接线、登记**（见下） |

⚠️ **为什么判它们是缺口**：两者的 `06-event-contract.md` **写明了触发条件、载荷与订阅方**
（M20 通知 / M12 监控 / M13 / 运维），类 javadoc 也写着用途，**但代码里从来没人发过**。
⇒ 与 O-6、§54 License、D99 **同族**：**契约承诺了、实现没接**。
⚠️ 同模块的 `AuditWriteFailedEvent` 是**反例**（它真的在 `AuditCommandService` 里发布）
⇒ 说明「定义了就要发布」是本项目既定做法，那两个只是漏了。

#### ⚠️ `ServerCredentialRotatedEvent`：**查证后判定「不需要发布」**（不擅改）

- 契约 §3.1 第 4 项**自己写着**：「**无预期订阅方**（安全事件，供 M05 检索）」；
- 而 M05 `01-module-design.md` §4.4 的规则是「**一个业务动作只允许一条审计落库路径，默认是端口**」，
  且 M05 **只订阅 `PermissionDeniedEvent`**；
- 实测：凭据轮换**已走 `writeSupport.audit(...)` 端口**（`server.credential.rotate`）⇒ 不需要事件通道；
- ⚠️ 且它**有专门的载荷禁令守卫**（`EventPackageGuardTest.凭据事件不含凭据材料`，7 个字段恰好）
  ⇒ 说明它是**刻意保留**的，不能删。

⇒ **结论：两处口径矛盾**（M10 声明「供 M05 检索」 vs M05 声明「不订阅，全走端口」）
—— 这是**文档一致性问题而非代码缺陷**，**登记**进守卫的 `INTENTIONALLY_UNPUBLISHED` 表
（带完整理由），**不擅自接线**。

#### 新增全局守卫：`DomainEventPublicationGuardTest`（3 条，**红验证已做**）

| # | 判据 |
|---|---|
| 1 | **每个领域事件都必须有发布方**（`new XxxEvent(` 或 `XxxEvent.of(`，排除定义文件自身）—— 防「定义了却没人发」 |
| 2 | 「**有意不发布**」登记表**不许失效**（已接线的事件必须从表里删掉，防台账变化石） |
| 3 | **反向锚点**：两个本次接线的事件仍在发布 —— 防「守卫的解析失效 → 判据 1 恒真变绿」 |

⚠️ **判据的取舍**：「被引用」不等于「被发布」（可能只被 `@ApplicationModuleListener` 订阅），
所以判据取**发布形态**（构造 / 静态工厂）而非「出现过这个名字」。

#### ⚠️ 写守卫时踩的两个坑（都靠红验证抓出来）

1. **`登记表无失效条目` 恒红**：判据扫到了**事件类自己**的 `of(...)` **定义**（形如发布调用）
   ⇒ 必须**排除事件名对应的定义文件**。
2. **红验证第一版无效**：我把 `publishEvent(new X(` 改成 `var x = new X(` —— **仍是构造调用**，
   所以守卫**正确地没红**（说明判据对，是我的注入方式不对）。改用**真正删掉整段**后才红。

#### 验证（实测）

| 项 | 结果 |
|---|---|
| 新守卫 | **3/3 绿**（红验证已做） |
| 后端 `mvn clean install` | **2327 条 / 226 类 / 0 失败**（+3 本守卫） |
| M05 集成组 | **37 条 / 0 失败**（归档链路 `AuditQueryIntegrationTest` 13 + `AuditSchemaPlacement` 7 + `AuditWrite` 6 …） |

⚠️ **如实说明**：本守卫**慢**（约 70 秒，要 walk 全部 2000+ Java 源文件）。
它是架构测试（不进集成组），可接受；但**若将来更慢**，应改为只扫 `domain/event/` 的**引用计数索引**。

#### 关于「这条线索是否已尽」

实测给出**明确答案**：121 个领域事件里，**零发布的只有 3 个**，且 3 个已全部处置
（2 接线 + 1 登记）。⇒ **「契约承诺了但没接线」这条线索，到此基本清完**
（前几轮已清 §54 License、D99、O-6、D89 等）。
后续若再找不到同类，应转向**另一类**问题（如「两份来源」的系统性扫描），而不是继续在同类里纠缠。

---

### 四十六、扫「同一事实两份来源」：上提附件上传状态机（TD-20）（2026-10-25）

> 第十二轮。上轮我判断「契约承诺了却没接线」这条线索已清完，本轮**换一类问题** ——
> 上轮结尾建议的那类：`HANDOFF.md` §五 自己点名的**「同一事实两份来源」**
> （它出现过三次：O-24 两个请求客户端 / O-25 两处角色来源 / O-33 两份错误消息，
> 并明确建议「**值得专门扫一遍**（如：状态枚举、权限点列表、配置默认值）」）。

#### 做法：按它给的三个方向扫，先扫「状态枚举」

**方法**：列全仓 `*Status.java`，按**类型名**分组，找「同名跨模块」的。

**结果**：只有 2 组重名 —— `UploadStatus` ×2、`MemberStatus` ×2。逐组核实「同名是否同概念」：

| 组 | 结论 |
|---|---|
| **`UploadStatus`（+ M07 的 `AttachmentStatus`）** | ⚠️ **真重复**：三份取值 `PENDING/READY/FAILED`、**转移判定式逐字相同**、状态机图逐字相同；且 **M09 的 javadoc 自己写着「与 M07 的 `AttachmentStatus`、M08 的 `UploadStatus` 逐字同源」** |
| **`MemberStatus`** | ✅ **不该合并**：项目版 `ACTIVE/INACTIVE`（`INACTIVE` 不删行、不参与权限判定）vs 租户版 `ACTIVE/REMOVED` —— **取值与语义都不同**，是同名不同概念（`TD-6` 的教训） |

#### 处置（照 TD-1 范式，「形状收进 Core，各模块保留自己的值对象与错误码」）

| 动作 | 内容 |
|---|---|
| Core 新增 | `com.nexora.core.common.state.AttachmentUploadStates` —— **工具类**（复数名 + 私有构造器，照 `MaterializedPaths` 同款），承载**形状**：三取值、`allowsTransition`（**状态机的唯一实现**）、`downloadable`、`settled` |
| M07 `AttachmentStatus` | `requireTransitionTo` / `downloadable` 改为**委托** |
| M08 `UploadStatus` | 同上 |
| M09 `UploadStatus` | 同上（含它独有的 `settled`，一并委托） |

⚠️ **公开 API 一字不变**（`requireTransitionTo` / `downloadable` / `settled` 签名不动）
⇒ 调用方零改动（这正是 TD-1/TD-3/TD-12 的既有手法）。
⚠️ **各模块保留自己的错误码**（`REQUIREMENT_ATTACHMENT_STATUS_INVALID` /
`TASK_ATTACHMENT_STATUS_INVALID` / `TEST_CASE_ATTACHMENT_NOT_WRITABLE`）
—— 错误码与文案是**模块契约的一部分**，不该被「统一」掉。

#### 新增守卫：`AttachmentStatusSingleHomeGuardTest`（3 条，**红验证已做**）

| # | 判据 |
|---|---|
| 1 | **转移判定式只允许出现在 Core 一处**（扫**表达式**而不是「枚举名」——名字不同是允许的，被禁的是**规则的第二份实现**） |
| 2 | **三份枚举都必须委托**（且公开 API 一字不变） |
| 3 | **反向锚点**：Core 的唯一实现仍在且含三值（防「文件没了 → 判据①全绿」） |

**红验证**：把 M08 改回自己判转移 → **恰好 2 条报红**（判据①抓到第二份、判据②抓到未委托），**各自独立**；复原后复绿、零残留。

#### ⚠️ 本轮被**项目自己的门禁**抓到一次（连续第三轮）

新文件缺 `NewlineAtEndOfFile` → **Checkstyle 直接报错** ⇒ 已修。
（前两轮分别是 `jsx-text-hygiene` 抓 JSX 里的 markdown、Checkstyle 抓尾行。）

#### ⚠️ 写守卫时又踩一次自己的判据问题

第一版把 `SINGLE_HOME` 写成不含 `backend/` 的路径，而判据① 比较的是 `root.relativize` **之后**的形式
⇒ 「唯一实现」那条断言**文件找不到**，另一条**比较值不对**。修掉后全绿。
⇒ 与「判据要能归因」同族：**归一化路径与用于比较的路径必须一致**。

#### 验证（实测）

| 项 | 结果 |
|---|---|
| 新守卫 | **3/3 绿**（红验证 2 条各自报红） |
| 三个模块的单测 | **全绿**（行为一字不变） |
| 后端 `mvn clean install` | **2330 条 / 227 类 / 0 失败**（+3 本守卫） |
| 全量集成组 | **842 条 / 0 失败** |

#### 关于这类问题的规模（**第一个数据点**）

按 `HANDOFF.md` 给的三个方向扫完**第一个（状态枚举）**：**2 组重名，1 组真重复**。
⇒ 说明这类问题**确实存在但不算泛滥**（与本轮之前的判断一致）。
⚠️ **另两个方向（权限点列表、配置默认值）尚未扫** —— 留作后续。

---

### 四十七、扫「同一事实两份来源」的另两个方向：权限点列表 + 配置默认值（2026-10-25）

> 接 §四十六（第一个方向：状态枚举 → TD-20）。本轮把 `HANDOFF.md` §五 建议的**另两个方向**扫完。

#### 方向二：权限点列表 —— **0 处漂移**，并补了守卫

**两份来源**：后端 `@RequiresPermission("task:cancel")`（真正的拦截）↔ 前端 23 个
`modules/<x>/permissions.ts` 里的常量（只做展示层显隐）。两者**手写对齐**，
前端拼错一个字母**不报错、不崩**，只会让那个按钮**永远不显示**（静默故障）。

⚠️⚠️ **第一版判据用错了参照物，得出「113 处前端权限点后端没有」——那是假缺陷**：
我拿 `IamPermissionCatalog` 的 `PERMISSION_POINTS`（75 条）去比。
**真实情况**：`PERMISSION_POINTS` 只是目录的**一部分**，
权限点的**权威来源是「扫描 `@RequiresPermission`」**（`MEMORY.md` 4.11b 逐字写着）。

⇒ 改用正确参照物后：**后端 191 个权限点 vs 前端 186 个，0 处漂移**。

**新增守卫** `frontend/src/guard/permission-code-parity.test.ts`（3 条，**红验证已做**）：
① 扫描非空（后端 > 100、前端 > 100）；② 前端每个权限点后端都必须真的要它
（拼错即红，报出**权限点 + 来源文件**）；③ **反向锚点**（三个已知权限点必须被扫到，
防「后端整体扫不到 → ② 对任何前端权限点都通过」）。
⚠️ **只查前端 → 后端**：反向（后端有、前端没写）是**进度**不是缺陷，查它会制造噪音，
**而噪音会让守卫被删掉**。
**红验证**：把 `task:cancel` 改成 `task:cnacel` → **精确报出该权限点与文件**。

#### 方向三：配置默认值 —— **0 处不合法**，并补了守卫

**两份来源**：13 个模块的 `XxxConfigKeys`（代码内缺省值，**63 个键**）
↔ M04 的 `ConfigKey` 值对象 + `SystemConfig` 表（带**键格式校验** `^[a-z][a-z0-9.-]{2,127}$`）。

**实测**：**63 个键全部符合 M04 的格式**。
⚠️ 但**同轮澄清一处「看起来像两份来源、其实不是」**：M04 种植的平台默认值用**不带前缀**的键
（`storage.upload.max-size`），而各模块用 `nexora.<模块>.<域>.<项>` ——
两者**都能过同一条格式校验**（它只约束点分小写命名空间）⇒ **风格差异是允许的**，不是缺陷。

**新增守卫** `ConfigKeyFormatGuardTest`（2 条，**红验证已做**）：
① 各模块 `ConfigKeys` 的每个键都必须符合 M04 格式（并**先断言解析到 > 40 个键**防空匹配）；
② **锚点**：三个已知合法键必须被扫到。
**红验证**：把 `nexora.log.retention-days` 改成 `Nexora.Log.Retention` → **2 条都报红**
（格式判据 + 锚点判据**各自独立生效**，证明锚点真在起作用）。

#### 三个方向汇总（`HANDOFF.md` §五 的建议已全部执行完）

| 方向 | 结果 | 产出 |
|---|---|---|
| 状态枚举（§四十六） | **2 组重名 / 1 组真重复** | ⚠️ TD-20（三份逐字同源 → 上提） |
| **权限点列表** | **0 处漂移** | ✅ 守卫 `permission-code-parity.test.ts`（3 条） |
| **配置默认值** | **0 处不合法** | ✅ 守卫 `ConfigKeyFormatGuardTest`（2 条） |

⇒ **「同一事实两份来源」这条线索到此也扫完了**：1 处真缺陷（已修）+ 2 处「已对齐但原先无守卫」（已补）。

#### ⚠️ 顺带修掉一处**我自己上一轮留下的门禁问题**

`RequirementActionBar.tsx`（§四十三 改的）**未过 prettier** ⇒ 已格式化。
（这是连续第二轮发现自己上轮的遗留——上轮是新建的 `doc-status-integrity.test.ts`。）

#### 验证（实测）

| 项 | 结果 |
|---|---|
| 新守卫 | 前端 **3/3**、后端 **2/2**（红验证均已做） |
| 后端 `mvn clean install` | **2332 条 / 228 类 / 0 失败**（+2） |
| 前端四门禁 | `typecheck` ✅ / `lint` 0 error / `format:check` ✅ / `test` **750/750**（+3） |

---

### 四十八、核 §41「服务器资源识别算法」：挖出「契约承诺了却恒为 null」的字段（2026-10-25）

> 第十四轮。按上轮说的最后一条路 —— 核 **§41/§42/§43「业务能力描述」**（需要读算法实现）。

#### §41 逐条核对结果

§41 给了三类的**字段清单** + Resolver 的 7 个输入。逐条对照 M11 的模型与解析器：

| §41 | 实现 | 结论 |
|---|---|---|
| Container：`labels` / `image` / `compose project` / `ports` / `mounts` | `DiscoveredContainer`（`composeProject`/`composeService`/`composeWorkingDir`/`imageRef`/`publishedPorts`） | ✅ **且比原文更细** |
| Nginx：`server_name` / `proxy_pass` / `upstream` | `DiscoveredNginxSite`（`serverNames`/`listenPorts`/`rootPath`/`proxyPasses`） | ✅ `proxy_pass` + `upstream` 合成 `proxyPasses`（有登记） |
| Process：`pid` / `command` / **`port`** | `ProcessEntry(pid, user, command, cpuPct, memPct)` | ⚠️ **没有 `port`** —— 但 M11 `00-scope` D6 已登记「Process 只在界面按需拉取、不参与 Resolver」，**不判缺口** |
| Resolver 的 7 个输入 | M11 的 `ResourceInventory` + `ApplicationKey` 链路 | ✅ |

⇒ **§41 本身无缺口**。但核对过程中**顺带挖出一个真缺陷**（见下）。

#### ⚠️⚠️ 真缺陷：M10 契约承诺的 `processName` **永远是 null**（三段断链）

`Nexora_Server/04-api-contract.md:146` 的**响应示例逐字写着**：
```json
{ "port": 22, "protocol": "tcp", "bindAddress": "0.0.0.0", "processName": "sshd" }
```

而实测**采集侧根本没有这个数据**：

| 环节 | 状态 |
|---|---|
| `ServerPortEntity` 有 `processName` 列 | ✅ 有 |
| **采集命令** | ❌ `ss -H -ltn` —— **不带 `-p`**，而 `ss` 只有在 `-p` 时才输出 `users:((\"name\",pid=…))` |
| `HostMetrics.ListenPort` | ❌ **只有 3 个字段**（port/protocol/bindAddress），**没有 processName** |
| 解析器 | ❌ 只取前 3 个字段 ⇒ `ServerPortRepositoryImpl.setProcessName(view.processName())` **永远写 null** |

⇒ **契约承诺的字段永远返回 `null`**（且**不报错**）。属「**已决策 + 归属明确 + 缺接线**」——
与 D99、O-6、事件零发布同族。

#### 修复（含一个**顺带发现的第二个缺陷**）

1. **采集命令加 `-p`**：`ss -H -ltnp`（保留三级降级：`ss -p` → `ss` → `netstat -p` → `netstat`）；
2. `ListenPort` **加 `processName`**；解析器新增 `processNameOf(line)`；
3. ⚠️⚠️ **顺带发现：加 `-p` 会让原解析器「整行丢弃」** ——
   原代码取 `parts[parts.length - 2]` 当本地地址，而**加 `-p` 后尾部多出 `users:` 段**，
   「倒数第二列」变成了 `0.0.0.0:*`（peer）⇒ 端口解析失败 ⇒ **带 `users:` 的行全被丢**。
   **实测现场**：3 行样本只解析出 1 行（剩下的是没有 `users:` 的那行）。
   ⇒ 改为「**从第 3 列起找第一个『形如 `host:数字`』的列**」（用「端口是纯数字」排除 `0.0.0.0:*`）。
   ⚠️ 这个缺陷**只有在我先写测试时才暴露**（改写单行解析后的 3 行样本）。

#### 技术难点处理（按任务要求「把握不准就去查」）

`ss -p` 的输出格式我**没有本机可测**（Windows 无 `ss`，容器里也无）。
⇒ 去 **iproute2 官方源码**一手核对（`misc/ss.c`）：
- `-p, --processes  show process using socket`（选项定义）；
- `USERS` 条目的格式**逐字**是 `("\\"%s\\",pid=%d,%sfd=%d),`（`:722-725`）；
- 因此进程名在 `users:(` 之后的**第一个双引号对**里。
⇒ 解析器按「找引号对」而不是「按列切」（进程名可能含空格，如 `my app (v2)`），并**容忍缺失**
（非 root 采集、或 `netstat` 兜底路径都没有 `users:` 段 ⇒ 那是**正常情况**，留 `null`）。

#### 验证（实测）

| 项 | 结果 |
|---|---|
| `HostMetricsParserTest` | **10/10 绿**（+2 新用例；**原有 8 条不受影响** ⇒ 行为未破坏） |
| **红验证** | 撤掉 `processNameOf` 调用 → **恰好那 2 条新用例报红**（原 8 条不红）；复原后复绿、零残留 |
| 后端 `mvn clean install` | **2340 条 / 230 类 / 0 失败**（+2 本守卫）|
| 全量集成组 | **842 条 / 0 失败** |

#### ⚠️ 同一轮**没有**做的事（如实说明）

M11 `00-scope` D6 还承诺「发现时**补上进程归属**」（复用 M10 的端口表）。
实测 M11 **只把 `ServerQueryFacade` 用于访问守卫**，从未读端口列表；而 M10 的门面
**根本没有端口读取方法**（`api` 包无 `ServerPortSnapshot`）。
⇒ 那需要**新增跨模块 API**（不是「接线」），且 M11 前端也没有端口列表页面
（`07-ui-pages` 的 `PortList` 是设计里的第 9 个组件，types 里没有端口类型）。
**⇒ 属「新增能力」，不在本轮的边界内 —— 只登记，不改**。

---

### 四十九、核 §42「流量监控」/ §43「AI 流量分析」：9 项采集 + 8 档展示 + 架构禁令（2026-10-25）

> 第十五轮。接 §四十八，核完 §41 后继续核 **§42/§43**（同属「业务能力描述」）。

#### ⚠️ 先说一个结构性发现：**§42/§43 从未被逐条核对过**

`Nexora_Monitor/00-scope.md` 有 `## 一、§22 的原文逐条归位`（**§22**，12 项逐条），
而 **§42 只在文件头被「依据」引了一句**（`> **§42**（流量监控）、**§59**（监控数据生命周期）…`）。
⇒ 与 §34（6 次「缺整段」）、§52（License）同型：**没有对照机制的章节，就没有人逐条过**。

#### §42 的 9 项采集：**7 有落点 / 2 零实现**

| §42 项 | 落点 |
|---|---|
| RX bytes / TX bytes | ✅ `MetricKind.NETWORK_RX` / `NETWORK_TX` |
| Packets | ✅ `NETWORK_RX_PACKETS` / `NETWORK_TX_PACKETS` |
| TCP connections | ✅ `TCP_CONNECTIONS`（M10 用 `ss -H -tn \| grep -c ESTAB`） |
| Response time | ✅ `ProbeResult.latencyMs`（⚠️ **探测**面，不是「被调用的响应时间」） |
| HTTP status | ✅ `ProbeResult.statusCode`（同上） |
| Container network | ✅ cAdvisor 的 `container_network_receive/transmit_bytes_total` |
| **HTTP requests**（请求量） | ❌ **全仓零实现** |
| **Application traffic**（应用流量） | ❌ **全仓零实现** |

⚠️ **两项「零实现」的性质是「属新增能力」而非「接线漏了」**（已登记 **O-62**）：
- `HTTP requests` 在**任何采集方式下都不来自 OS 计数器**（要么应用自报、要么网关按路径统计），
  而 M12 的采集通道是「**读 OS 计数器**」⇒ **结构上拿不到**；
- `Application traffic` 需「按应用维度的网络字节」——cAdvisor 给**按容器**、`/proc/net/dev` 给**按网卡**，
  需**再聚合一层**，而 M11/M12 **没有这条链路**。
- ⚠️⚠️ **且与 M12 `00-scope` D2 冲突**：D2 **明确「第一阶段不引入 Prometheus」**，
  而 `http_requests_total` 正是 Prometheus 生态的典型指标 ⇒ **两条要求互相冲突** —— 这是要拍板的核心。

#### §42 的 8 档展示：**8 档全部实现** ✅

`ServerMetricsPage.tsx` 的注释**直接写着**「§42 的 8 档」，逐档给出 `minutes` + `maxPoints`。
⚠️ 且 `Granularity` 的类注释**逐字论证**了「**展示档位**（§42 的 8 档，查询参数）
≠ **存储档位**（`Granularity` 的 M5/H1/D1，对应 §59 保留期）」——
「把两者当成一个会得到『按展示档位建表』的荒谬设计（8 张表）」。**这是有意的设计，不是缺口。**

#### §43 AI 流量分析的禁令：**成立**（判据是「零 import」）

§43 第一句是硬约束：「**AI 不直接读取原始高频指标**」。
实测 M22 的 `src/main/java` 里 **`MetricSample` / `monitor` / `MetricKind` 零命中**
⇒ **完全不 import 监控模块**，输入是 `AiRequests.AnalyzeOps(subject, context, confirmed)`。
⇒ 三块全部对上：
- **五段链路**：AI 侧**只接受 `context`**，前置的 Aggregator/Feature/Anomaly 由调用方完成；
- **输入 6 项**：⚠️「**由调用方给**」有明确登记（`00-scope` §三 #2）⇒ **不判缺口**
  （让 M22 逐个 import 六个模块会把它变成跨模块聚合器）；
- **输出 5 项**：✅ 逐条对上 `FindingKind` 的 `ANOMALY`/`ROOT_CAUSE`/`RECOMMENDATION`/`RISK`/`SUGGESTED_ACTION`。
  ⚠️ 但**「相关部署 / 相关服务」没有独立字段**（`AnalysisFinding(kind, summary)` 只有两个分量）
  —— 它们是**写在 `summary` 文本里的一句话**，不是结构化字段。**如实登记该差异**（不判缺口：
  模型输出本就是自由文本，结构化需约束输出格式）。

#### 新增产出

| 文件 | 内容 |
|---|---|
| `docs/TRAFFIC-CONTRACT-INVENTORY.md` | §42/§43 的**逐条落地对照表**（含 2 项未实现的**性质分析**） |
| `TrafficMonitoringContractGuardTest`（**4 条**，红验证已做） | §42 的 7 项采集面 + 8 档展示**不许消失** + 反向锚点 |
| `OPEN-DECISIONS` **O-62** | 那 2 项未实现的**取舍**（含「与 D2 冲突」这一核心） |

#### ⚠️ 写守卫时踩了**两个自己的判据缺陷**（都靠红验证抓出）

1. **`contains` 命中了 javadoc** ⇒ 红验证时**删掉枚举项守卫仍全绿**：
   `MetricKind` 的类注释里写着 `{@link #TCP_CONNECTIONS} 是**读数**…`，那个词**在注释里也出现**。
   ⇒ 按 `MEMORY.md` 5.1 改为 **`read()` 剥注释行**后才红。
   ⚠️ **这是「守卫自己失效」的现场** —— 若不严格做红验证，会交付一个**永远绿的守卫**。
2. **剥注释后锚点正则失配**：`read()` 已 `trim` 掉缩进，而我第一版正则要求 `\s+` 前导空白
   ⇒ 锚点报「只解析到 0 个取值」（**锚点自己救了自己** —— 它正是为防这类失效而写的）。
3. ⚠️ 另有一次**猜常量名**：守卫里写 `parsePoints`，真实是 `RANGE_PRESETS`（`MEMORY.md` 1.6 同族）。

#### 验证（实测）

| 项 | 结果 |
|---|---|
| 新守卫 | **4/4 绿**；**红验证**：删 1 个采集项 + 注释 1 个档位 → **恰好 2 条报红**（各自独立）；复原后零残留 |
| 后端 `mvn clean install` | **2340 条 / 230 类 / 0 失败**（+2 本守卫）|
| 全量集成组 | **842 条 / 0 失败** |

---

### 五十、补一条**项目缺失的守卫**：端点条数冻结（漏写整个控制器必须红）（2026-10-25）

> 第十六轮。上轮结尾我说「契约 vs 实现」值得系统地验一次。本轮做了，**结论是「没有缺口」**，
> 但过程中发现**项目缺一条守卫** —— 这比「找缺口」更有价值。

#### 先说过程：我一共数了**四遍**，四个不同的数字（`MEMORY.md` 1.2 的同族现场）

| 第几遍 | 判据 | 结果 |
|---|---|---|
| ① | 契约里 `GET /api/v1/...` 行内形式 | 271 条（**只有一半模块**有数，另一半全 0） |
| ② | 补上「表格形式」`\| # \| GET \| path \|` | 505 条（M17/M13/M19 仍 0） |
| ③ | 再补「模块前缀形式」+ 数表格**行数** | **22 个模块全部「不一致」** ← 明显错 |
| ④ | ③ 改「按 (METHOD, 路径) 去重」 | **0 处不一致** ✅ |

⚠️ ③ 之所以全红，根因是 **M10 的契约跨 4 个表、每个表从 `1` 重新编号** ⇒
按「行」去重会把重复编号的行**算漏**（M10 契约 25→32）。
⇒ **又是「先拿数字再想它是什么」**；而 ④ 的结论**与既有事实吻合**
（项目文档多处记着「实现期补了 N 条端点」：M21 原 19→23、M22 原 14→15、M14 +5…）。

#### 真正的产出：发现**项目缺一条守卫**

项目已有 `EndpointPermissionCoverageTest`（断言「**每条**端点都有权限点」），
⚠️ **但把整个控制器删掉（0 条端点）它也是绿的** —— 这一点 **M22 自己的守卫注释逐字写明了**：

> 「2219：**端点条数 == 15**（<b>只断言「每条都有注解」时，漏写整个控制器仍绿</b>）」

实测：**只有 M22 / M21 有「条数 == N」的冻结**，**其余 20 个模块都没有**
⇒ 「契约承诺 N 条、实现只做 M 条」这类缺口 **structural 上不会被发现**。

#### 新增 `EndpointCountFrozenGuardTest`（2 条，**红验证已做**）

- **冻结 23 个模块的端点条数**（合计 **512**）；
- ⚠️ **合计 512 是交叉印证来的**：与「端点 **512/512** 有 `@Operation`」那个数**精确吻合**
  —— 两个独立来源得同一个数，基数可信；
- ⚠️ 数法写明（`MEMORY.md` 1.2）：ArchUnit 字节码视角、数带 5 个 `@XxxMapping` 的方法、排除测试类；
- **不按包名过滤**（各模块 web 包不统一，按包过滤会漏模块）⇒ 靠「合计 == 512」兜住范围。

**红验证**：注释掉 M19 的 1 条端点 → 精确报
「`com.nexora.storage`：期望 10 条，实际 9 条」；复原后复绿、零残留。

#### ⚠️ 本轮踩的两个坑（都记进 `MEMORY.md`）

1. **数了四遍四个数字**（见上表）—— 根因是「**从自由格式文档抽结构**」这件事本身不可靠，
   每次都换一个过滤条件。⇒ **改用「代码侧的字节码视角」**（ArchUnit），比抽文档稳得多。
2. **照抄守卫时用错了 API**（`methods()...get(classes)` 编译失败）⇒
   按 `AiArchitectureTest` 的**真实写法**（`classes.stream().flatMap(...).filter(isAnnotatedWith)`）改。

#### ⚠️ 一个必须说明的偏差

我的文本数法（512）与 ArchUnit 数法**恰好一致**，但这**不保证永远一致**：
注释里提到的 `@GetMapping` 会被文本数法算进去、而 ArchUnit 不会。
⇒ **以守卫（ArchUnit）为准**，文本数法只用于交叉印证。

#### 验证

| 项 | 结果 |
|---|---|
| 新守卫 | **2/2 绿**；红验证精确报出模块名与两个数字 |
| 后端 `mvn clean install` | **2340 条 / 230 类 / 0 失败**（+2 本守卫）|
| 全量集成组 | **842 条 / 0 失败** |

---

### 五十一、扫「守卫自身是否有漏洞」：查出**一条守注释的守卫** + 建「守卫的守卫」（2026-10-26）

> 第十七轮。上轮发现 `EndpointPermissionCoverageTest` 的「写 0 条端点也是绿的」之后，
> 我意识到「**守卫失效**」是**最隐蔽**的一类缺陷 —— 它绿了，人就放心了。
> 本轮系统性扫一遍**守卫自身**。

#### 筛选过程：**两次误报**（判据收窄本身就是教训）

| 第几版判据 | 命中 | 结论 |
|---|---|---|
| ① 「有 `isEmpty`/`allMatch` 但无非空前置」 | 2 条 | ❌ **全是误报** —— 我的正则漏了 `hasSizeGreaterThan` |
| ② 「读源码 + `contains(词)` 但不剥注释」 | 5 条 | ❌ **又全是误报** —— 那些 `contains` 是**过滤路径**（`path.contains("/target/")`），不是断言 |
| ③ 「`assertThat(X).contains("裸标识符")`」+「**断言对象来自读文件**」 | 4 条 | ✅ **都是真候选** |

⚠️ ③ 中间还误报过一次：`PluginArchitectureTest` 断言的 `actions` 是**运行时反射结果**、
不是源码文本 ⇒ 补「断言对象必须来自 `read(…)` 赋值」的过滤器。
⇒ **这一轮的判据被推翻三次**，与 `MEMORY.md` 5.0「连续三轮第一版判据几乎都错」**同一个规律**。

#### ✅ 产出 1：`SourceGuardHygieneTest`（**守卫的守卫**）

自动检测「**读源码做 `contains` 断言、但不剥注释**」的守卫 —— 这类守卫在
「**声明被删、注释还在**」时**仍然全绿**。含：
- 白名单 **4 条**（各带理由：断言的是 `boolean canReview` / `public void x(` 等**声明形态**，
  注释里不会出现）；⚠️ **白名单不是「关掉守卫」** —— 有「**白名单条目仍成立**」的反向断言；
- **防假绿锚点**（扫到的守卫数必须 > 3）。

#### ⚠️⚠️ 产出 2（本轮最有价值）：查出一条**一直在守注释**的守卫

给 3 个守卫补「剥注释」后，`AttachmentStatusSingleHomeGuardTest` **由绿转红** —— 顺藤查出：

| 项 | 内容 |
|---|---|
| **它守的是什么** | 第一版 `TRANSITION_EXPRESSION` 匹配 `this == PENDING && (target == READY \|\| target == FAILED)` |
| **那段表达式在哪** | ⚠️ **只在 `AttachmentUploadStates` 的 javadoc 里**（第 24 行，作为代码示例） |
| **真实实现是什么样** | **字符串比较**：`PENDING.equals(from)` / `READY.equals(to) \|\| FAILED.equals(to)` |
| **后果（强判据）** | **把 javadoc 那段删掉它才红；而实现里再抄一份枚举式转移它<u>不红</u>** ⇒ **这条守卫根本没在工作** |

⚠️ 这是**我自己上轮（§四十六）写的守卫** —— 也就是说 **TD-20 上轮提交的那条守卫是无效的**。
⇒ 这印证了 `MEMORY.md` 1.7「**「已建守卫」这四个字本身要警惕**」。

**修正**：
- 判据改为匹配「**枚举实例比较**」（`this == PENDING && (target == READY`）；
- 期望值从「**恰好 Core 那一处**」改为「**一处都不许有**」
  （因为 Core 的唯一实现已改用**字符串比较**，不该命中该判据）；
- 补「**Core 必须是字符串比较形态**」的锚点（否则判据① 会因「唯一实现也没了」而全绿）。

**红验证**：在 M08 抄回一份枚举式转移 → **判据① 与判据② 各自报红**（2 条）；
复原后复绿、零残留。⇒ **新判据真的能抓**（旧判据在同一注入下**不会红**）。

#### 验证

| 项 | 结果 |
|---|---|
| 5 个相关守卫 | **15/15 绿**（含新 `SourceGuardHygieneTest`） |
| 后端 `mvn clean install` | **2342 条 / 232 类 / 0 失败**（+2 本守卫）|

#### ⚠️ 本轮方法论（已记入 `MEMORY.md`）

**「守卫绿了」≠「守卫在工作」** —— 判据可能命中的是**注释**而不是**声明**。
⇒ ① 凡「读源码做 `contains` 断言」的守卫**必须剥注释行**；
⇒ ② **必须做红验证** —— 本轮的无效守卫**正是在红验证下才暴露**的。

---

### 五十二、纠正 O-33 的错误处置：**不要删副本** —— 它是有意的展示层文案（2026-10-26）

> 第十八轮。前两轮连续「反向结论」（守卫质量普遍很好），本轮**转向落地一条待决**。
> 选 O-33 的理由：它首表**有明确处置**（「按建议删除副本」）、不涉及产品取舍。
> ⚠️ **结果发现：那条处置本身是错的。**

#### 核实过程

| 步 | 内容 |
|---|---|
| 1 | 缺口**确实存在**：`project-format.ts:202` 写着「**优先用本模块维护的文案**，没有映射时回落到后端 `message`」—— **14 个模块**都这样做（`*_ERROR_MESSAGES`） |
| 2 | 但读 `frontend/src/guard/error-message-parity.test.ts` 的类注释时发现它**逐字写着**：「前端这份映射的定位是**展示层文案**……它在后端事实描述之外**补『然后我该做什么』**，因此与后端默认文案**有意不同** —— **逐字相等不是目标**」 |
| 3 | 量化证据：`KNOWN_DIFFERENCES` **逐条登记了 263 条差异**，**98% 是前端更长**；差异**有统一模式** —— 前端 = **后端事实 + 一句行动指引** |

**实例（逐字）**：

| 错误码 | 后端 | 前端 |
|---|---|---|
| `PROJECT_ARCHIVED` | 项目已归档，内容只读 | 项目已归档，内容为只读。**恢复归档后可继续编辑。** |
| `PROJECT_ROLE_INSUFFICIENT` | 项目内角色不足 | 你在本项目中的角色不足，**请联系项目负责人。** |
| `PROJECT_CODE_DUPLICATE` | 项目编码已被占用 | 该编码在本租户内已被占用，**请换一个。** |

⇒ **「删除副本」会删掉这个两段式文案设计**，让界面提示**退化为「只有事实、没有下一步」**。

#### ⚠️ 这是「两处口径相反」的现场（`MEMORY.md` 1.8）

`OPEN-DECISIONS.md:37` 原写「**按助手建议**执行：**删除副本**、统一用后端 `message`」——
⚠️ **是「助手建议」，不是用户拍板**，且**当初没有核实**就写进了首表。
而它与**代码里逐字写明的设计意图相反**。⇒ 按纪律：**选权威来源（代码里的设计意图）并回写另一处**。

#### 改动（3 处）

| 文件 | 改动 |
|---|---|
| `OPEN-DECISIONS.md` 首表 O-33 行 | 改为「⚠️ **该建议已被核实为错误，不要执行**」+ 三条证据摘要 + 指向 §O-33 |
| `OPEN-DECISIONS.md` §O-33 | 新增「**处置更正**」小节（三条可核证据 + ⚠️ 说明「O-33 真问题仍成立，正确处置是**把守卫做实**而不是删那一侧」+ 教训） |
| `error-message-parity.test.ts` | 新增断言「**前端映射必须保留**」（`KNOWN_DIFFERENCES` 键数 > 30），失败信息**指向该改哪份文档** |

#### ⚠️ 特别说明：**O-33 不是假问题**

`PROJECT_MEMBER_EMPLOYEE_INACTIVE` 那次「后端改准确了、界面还是旧文案」是**真实发生过的**。
本轮**没有**说「O-33 不存在」，而是说「**它的处置方向错了**」：
- ❌ 删掉前端那一侧（会丢设计）
- ✅ **把守卫做实**（现有守卫已经做了：263 条差异逐条钉住**两侧快照**，任一侧改了都红）

#### 验证（实测）

| 项 | 结果 |
|---|---|
| `error-message-parity.test.ts` | **5/5 绿**（+1 本断言） |
| **红验证** | 清空 `KNOWN_DIFFERENCES` → **恰好 3 条报红**，含新断言（报出「前端映射被删空……不是过期副本」）；复原后复绿 |
| 前端四门禁 | `typecheck` ✅ / `lint` 0 error / `format:check` ✅ / `test` **751/751**（+1） |

#### ⚠️ 本轮方法论

**「首表里写着『按建议执行』」不等于「已决策」** —— 要能追到依据。
本轮的处置**是助手自己的建议**，且与代码里的设计意图相反，**却进了首表**（会被下一个人当指令执行）。
⇒ 与 `MEMORY.md` 1.7「**待办/待拍板清单是最高危的过期文档**」同族。

---

### 五十三、同步「待决代价清单」：O-33 结案 + 补 O-61/O-62（2026-10-26）

> 第十九轮。上轮我说「下一轮逐条核实 6 条待决的建议依据」。
> ⚠️ **查证发现这件事已经被做过了** —— `docs/PENDING-DECISIONS-COST.md`（2026-10-24 建）
> **每条都实地查过文件与行号**，且**自己就发现了 2 处待决描述与实际不符**。
> ⇒ **本轮改为「同步它的时效性」**（它写于 10-24，此后代码与登记都变过）。

#### 核实：它已覆盖的 4 条**仍然准确**

抽查 O-58 / O-60 的现状（行号与结论）：

| 项 | 文档写的 | 实测（2026-10-26） | 结论 |
|---|---|---|---|
| O-58 `IamPermissionCatalog:412` 有 `"ai:"` 前缀 | 是 | ✅ **仍在 412 行** | 准确 |
| O-58 写端点用 `ai:manage` | `AiProviderController:75/90` | ✅ **正是 75/90 行** | 准确 |
| O-58 `:649` 与 `:412` 自相矛盾 | 两处相反 | ✅ 核实：`:649` 是 **TENANT_MEMBER** 段、`:412` 是 **TENANT_COMMON_CROSS** 段 ⇒ **确实是同一文件内的两个相反结论** | 准确 |

⇒ **这份文档的依据是可靠的**（与本轮「核实建议依据」的命题相反：这次是**正面结论**）。

#### ⚠️ 发现并修正的 3 处**过期**

| # | 问题 | 处置 |
|---|---|---|
| 1 | **O-33 小节整段过期**：它写「决议已定：**删副本**」，且「风险」栏写「**两份来源长期并存**」—— 而这**正是上轮核实推翻的东西**（那是**有意的展示层文案**，不是漂移） | 整段替换为「⚠️ **已结案：不删副本**」+ 三条证据；头部进度行同步 |
| 2 | **文档缺 O-61 / O-62**（这两条是 10-24 之后才登记的） | 各补一节（含方案对照与代价） |
| 3 | 标题写「待决 **6** 条」 | 改为「待决条目」（数字会漂） |

#### 💡 本轮**新增的判据**（供 O-61 拍板用）

O-61 若选「做工作台」，**最小可用版本是纯前端**（「我的待办」= `GET /tasks?assignee=<me>`、
「最近活动」= `GET /audit/logs?pageSize=10`、`Dashboard` = 聚合已有端点）。
⚠️ **但实测出一个前置条件**：
- `GET /tasks` **确实支持 `assigneeEmployeeId`**（`TaskController:113`，注释写着「我负责的」筛选）✅
- 而 **`/auth/me` 不返回 `employeeId`**（`grep` 零命中）⇒ **前端拿不到自己的员工 id**
⇒ **选① 会顺带需要一个新的「当前用户 → 员工」读端点**（与 §四十三 D99 那次遇到的**同一个缺口**）。

#### 现在的待决状态（**已收敛为 6 条**）

| 编号 | 内容 | 推荐 | 代价 |
|---|---|---|---|
| **O-58** | 平台级资产用租户级权限点管（租户所有者可改全平台 AI 端点） | ① 改挂平台级点 | 中 |
| **O-59** | 告警开箱即用不通知任何人（**背后的实现缺陷已修**，剩「要不要预置模板」） | ① 预置 | 中 |
| **O-60** | 停用企业不影响其下项目（事件零订阅方） | ① 接线 | 中高（**需先定「不可用」语义**） |
| **O-61** | 工作台整段无落点 | ① 做 / ② 写明 | 中 / 零 |
| **O-62** | §42 两项采集零实现 | ① 写明 / ② 做 | 零 / 高（**与 D2 冲突**） |
| **e2e** | 资产归属（37 处文档引用指向不被跟踪的目录） | ① 移入版本控制 | 中（**必须先删 16 处明文口令**） |
| ~~O-33~~ | ✅ **已结案**（不删副本） | — | — |

⚠️ **其中 O-62 与 M12 D2 是<u>两条要求互相冲突</u>**、O-61 **需先定归属**、
e2e **需先处理明文口令** —— 这三条**不是「选①或②」那么简单**，各自还带一个前置决策。

---

### 五十四、修主 chunk **回涨 964 kB** 的回归 + 建「重型依赖必须懒加载」守卫（2026-10-26）

> 第二十轮。上轮的三处怀疑（`AFTER_COMMIT` 缺失、异步监听碰请求上下文）**全被推翻**，
> 本轮改扫**项目自己的待办清单**（`CHECKLIST.md` / `DECISIONS-NEEDED.md`）——
> 结果挖出一条**真实回归**。

#### 挖掘过程

| 步 | 内容 |
|---|---|
| 1 | `DECISIONS-NEEDED.md` **已明确标注「已过期（历史存档）」**（5 项全部已解决）⇒ 处理得很干净，无货 |
| 2 | `ROADMAP.md` 的 11 个 `[ ]` 是**检查清单模板**（供模块开工用），**不是未完成项** |
| 3 | ✅ `CHECKLIST.md` 有一条**真待办**：「M10 的构建产物 **2.2 MB**（echarts + xterm 进入主 chunk）」——**有可测判据** |

#### ⚠️ 核实发现：**它是一条回归**，不是未做

- 项目 **2026-10-03 已经做过**这一步（`server` 模块的 `ServerDetailPage` / `ServerTerminalPage`
  改为 `lazy` + `Suspense`，主 chunk **2,240 → 1,368 kB**，`PROGRESS.md` 有记录）；
- ⚠️ **但其余 23 个模块没有一个跟上**（实测只有 `server` 有 `lazy(`）⇒
  主 chunk **回涨到 2,332 kB**（**+964 kB**）。
- ⇒ **「已经在某个模块验证过的做法，不会自动推广到其它模块」** —— 与 `MEMORY.md` 1.7 同族。

#### 处置（照 `server/routes.tsx` 的**既有范本**，不自创）

实测**只有两个模块**带重型库（echarts）：`monitor`（`MetricSeriesChart`）与
`report`（`ChartRenderer`）—— 规模小、风险可控：

| 模块 | 懒加载的页面 |
|---|---|
| `monitor` | `ServerMetricsPage`（用 ECharts 画指标曲线） |
| `report` | `ReportsPage` / `DashboardsPage`（经 `ChartRenderer` 用 ECharts） |

⚠️ 照范本的三个细节：① 具名导出 ⇒ `.then(m => ({ default: m.X }))`；
② **`<Suspense>` 包在元素层**（放 `App.tsx` 外层会让整个后台外壳消失一下）；
③ **轻页面不懒加载**（多一次往返与闪烁）。

#### 实测效果

| 项 | 前 | 后 |
|---|---|---|
| 主 chunk | **2,332.65 kB**（gzip 667.67） | **1,640.54 kB**（gzip **434.52**） |
| 变化 | — | **−692 kB / −30%** |
| echarts | 在主 chunk 里 | **独立 chunk** `installCanvasRenderer` 516 kB（gzip 174.89） |

⚠️ 「chunk > 500 kB」提示**仍会亮** —— `react` + `react-dom` + `radix-ui` 本身就超过 500 kB，
那是**阈值提示**不是错误（与 `PROGRESS.md` 的既有结论一致）。
⚠️ 顺带核实：**项目已论证过不采用 vendor 分包**（Rolldown 无 `manualChunks`，替代品
`output.codeSplitting.groups`「只改善缓存粒度、不减少首屏字节」且有副作用风险）⇒ **本轮不动它**。

#### 新增守卫 `frontend/src/guard/heavy-import-lazy.test.ts`（3 条）

判据：**含 echarts / xterm / monaco 的「页面」必须经 `lazy(` 引入**。含扫描非空锚点 + 反向锚点。

⚠️ **本守卫的判据被推翻两次**（都靠锚点/红验证抓出）：
1. 第一版**只看页面自身的 import** ⇒ **扫到 0 个页面**（重型库在**组件**里，页面只 import 组件）
   —— **锚点当场报红**；
2. 第二版加了「模块根 `components/` 里有重型库就算」的兜底 ⇒ **误报 `ServerListPage`**
   （那让 `server` 的**每个**页面都被判重型）⇒ 删掉兜底，只认「页面自己 import 的文件」这条链。
**红验证**：把 `report/DashboardsPage` 改回静态导入 → **精确报出该文件**；复原后复绿、零残留。

#### 验证（实测）

| 项 | 结果 |
|---|---|
| 新守卫 | **3/3 绿** |
| 前端四门禁 | `typecheck` ✅ / `lint` 0 error / `format:check` ✅ / `test` **91 文件 / 754 用例**（+3） |
| `npm run build` | 通过（主 chunk 1,640.54 kB） |

---

### 五十五、扫「测试计划承诺 vs 实际」：M08/M09 的集成测试清单缺 5 个（O-63）（2026-10-26）

> 第二十一轮。上轮发现「**在某个模块验证过的做法不会自动推广**」是个通用模式，
> 本轮把它推广到**测试套件**：每个模块都该有的测试，是否真有？

#### 方法

1. 按**模块类型**统计测试文件（单元 / 集成 / 架构 / 路由）；
2. ⚠️ 第一版把集成测试统计成 **0**（它们在 `Nexora_App/src/test/java/com/nexora/<模块>/`，
   不在模块自己的 `src/test`）⇒ **两处都要看**；
3. 发现 `09-test-plan.md` 里有**「集成：」清单块**（`  类名      （用例 N–M）`）——
   **逐字承诺了类名** ⇒ 拿它当判据，逐条核对**文件是否存在**。

#### ✅ 结果：**只有 M08 / M09 用了这种清单块**，且**都有缺**

| 模块 | 09 承诺 | 缺失 |
|---|---|---|
| **M08 `Nexora_Task`** | 4 个集成类 | ❌ `TaskDegradationIntegrationTest`（用例 179–190）、`TaskEventIntegrationTest`（191–196） |
| **M09 `Nexora_TestCase`** | 5 个集成类 | ❌ `TestCaseApiIntegrationTest`（127–190）、`TestCaseCrossModuleIntegrationTest`（159–174）、`TestCaseEventIntegrationTest`（151–158、183–186） |

⚠️ **M09 有 35 个端点，此前<u>零 HTTP 集成测试</u>** ——
「逻辑对不对」有 `TestCasePersistenceIntegrationTest`（**直插仓储**）覆盖，
「**接线通不通**」没有。这正是 `MEMORY.md` 2.13 / O-17/O-18/O-23/O-24 的共同教训。

#### ⚠️ 本轮尝试补 `TestCaseApiIntegrationTest`：**未跑通，已回退**（如实报告）

写了一个 6 用例的类（走 HTTP + 真实会话 + M08 同款夹具），**2 条通过、4 条报 404**。
用探针定位（`>>> PROBE`）拿到**决定性证据**：

```
>>> PROBE testProjectId=734 PROJECT_ID=99000101
>>> PROBE status=404 body={"code":"TEST_PROJECT_NOT_FOUND","message":"测试项目不存在或无权访问：734"}
```

⇒ id `734` **确实存在**（刚插入的），但服务端判**不可见**。追到根因链：

```
POST /test-projects/{id}/test-cases
  → TestCaseAccessGuard.requireVisibleTestProjectForRead
    → governor() = visibleProjects().unrestricted()          ← 依赖 M06 门面
    → isProjectVisible(tenantId(), userId, projectId)        ← 需要 M06 项目的可见性判定
```

⚠️ 我按 **M08 `TaskApiIntegrationTest` 的同款写法**建了 M06 项目 + 测试项目，
**但 M09 多了一层「单项目可见性」判定**（M08 的 `/tasks` 走列表过滤，不过这一层）。
⇒ 夹具还缺一环（员工的角色/成员身份链），**我没有在合理轮次内定位到**。

**处置（诚实）**：**删掉那个文件**（不留未验证的代码），但把**定位过程、判据、错误码、根因链**
全部留在 `OPEN-DECISIONS.md` 的 **O-63** —— 下一个人可从这里接着做。

#### 本轮产出

| 项 | 内容 |
|---|---|
| **O-63** | 登记「09 清单承诺的 6 个测试类不存在」+ 未跑通测试的**根因链与判据** |
| 方法论 | **「清单块」格式（带用例号的类名清单）是可机械核对的承诺** —— 与 §五十一 的「守卫的守卫」同族：**写了清单不等于兑现** |

#### ⚠️ 本轮没有交付的功能改动

除文档外**无代码改动**（回退了未跑通的测试）。⇒ 本轮价值在**发现与登记**，不在交付。

---

### 五十六、补齐 `TestCaseApiIntegrationTest`（O-63 里价值最高的一项）：**6/6 绿**（2026-10-26）

> 第二十二轮。上轮把 M09 的 `TestCaseApiIntegrationTest` 追到一半回退了（未跑通）。
> 本轮继续 —— **最终交付并 6/6 绿**。

#### 关键：**换成「不依赖那条未打通链」的覆盖范围**

上轮的阻塞在 `POST /test-projects/{id}/test-cases`（走 `requireVisibleTestProjectForRead`）。
本轮**不再硬啃那条链**，而是先问：**哪些端点不走它？**
⇒ `GET /testcases`（用例池列表）只用 `guard.governor()` 做**过滤**、**不抛 404** ⇒ 可测。

#### 覆盖的 6 条（红验证已做）

| # | 用例 | 断言 |
|---|---|---|
| 1 | 列表可用 | 200 + `records`/`total`/`page`/`pageSize` 结构完整（不是 500/403） |
| 2 | 按测试项目筛选 | 200 + `records` 是数组（**另一条列表路径**，过滤条件不同） |
| 3 | `pageSize` 越界 | **400**（⚠️ `MEMORY.md` 2.13：`-1` 曾被拼进 SQL `LIMIT` → 500） |
| 4 | 无会话 | **401**（不是 403、也不是 200） |
| 5 | **跨租户不可见** | 先证明**本租户看得到**（防「空对空」），再断言另一租户**看不到**；⚠️ 列表侧正确形状是**过滤**而非 404 |
| 6 | 空标题 | **不是 201** + 回读**没落库** |

**红验证**：把第 5 条的 `doesNotContain` 反转成 `contains` → **该条报红** ⇒ **断言真的在工作**（不是空对空）。

#### ⚠️ 过程中踩了 **4 个夹具真因** —— 全部因为「我在猜」

| # | 我以为 | 真相 |
|---|---|---|
| 1 | 集成测试在模块自己的 `src/test` | 在 `Nexora_App/src/test/java/com/nexora/<模块>/` |
| 2 | 分页响应字段是 `items`/`pageNumber` | 是 **`records`/`page`/`pageSize`/`total`**（`PageResult`） |
| 3 | 手写 `INSERT` 插用例 | `test_case` 还要 **`project_id` + `code`**（都 NOT NULL）⇒ **应走仓储**（手写会一条条撞 not-null） |
| 4 | `mockMvc.perform` + 手工 header 换身份 | 要用基类的 **`performAs(token, …)`**（手工 header 会 401） |

⇒ **这 4 条都是「先写、再看真实结构」的反例**（`MEMORY.md` 1.6「别凭记忆造 API」）。
**已全部记入 O-63**，下一个人不必再踩。

#### ⚠️ 仍未覆盖（如实登记）

`POST /test-projects/{id}/test-cases` 与 `GET /test-cases/{id}` —— 走
`TestCaseAccessGuard.requireVisibleTestProjectForRead` → M06 `visibleProjects().unrestricted()`。
那条链**本轮仍未打通**（探针证据：id 确实存在、服务端判不可见）。**已留在 O-63。**

#### 验证

| 项 | 结果 |
|---|---|
| `TestCaseApiIntegrationTest` | **6/6 绿**；红验证：反转跨租户断言 → **该条报红**；复原后零残留 |
| 后端 `mvn clean install` | **2342 条 / 231 类 / 0 失败**（+6）；全量集成组 **848 条 / 0 失败**（+6）|

---

### 五十七、**打通 O-63 那条链**：`TestCaseApiIntegrationTest` 扩到 **10/10 绿**（2026-10-26）

> 第二十三轮。上轮交付了 6 条（绕开那条未打通的链）。本轮**把它打通**。

#### ⚠️⚠️ 根因是**夹具**，不是产品缺陷 —— 而且是个很隐蔽的坑

上一轮我推算的根因（M06 可见性判定失败）**方向对了但具体点错了**。本轮**用探针逐层打**：

```
>>> PROBE tenant=9900301 userId=14724 unrestricted=true projectIds=[] truncated=false
>>> PROBE M06 projectId=2231
>>> PROBE isProjectVisible(刚建的 M06) = true
>>> PROBE POST status=201 body={"code":"SUCCESS",...,"data":838,...}
```

**真相**：`Project.create(...)` 的 id 是**数据库自增**（`KeyType.Auto`），**不是**硬编码常量。
我此前建 `TestProject` 时传了硬编码的 `projectId` ⇒ **那个 M06 项目根本不存在** ⇒
M06 的可见性判定为 false ⇒ 建用例 **404 `TEST_PROJECT_NOT_FOUND`**（message 里正是那个硬编码 id）。

⇒ **一处修正（用 `save` 的返回值），链路全通**。
⚠️ **这是本轮最值钱的教训**：`isProjectVisible(硬编码 id)=false` vs `isProjectVisible(save 返回的 id)=true`
—— **同一个用例内**、**只差一个 id 来源**。

#### 另一条：跨租户 `PATCH` 返回 **400 而非 404**

`UpdateTestCaseRequest.version` 是**必填**，我的请求体没带 ⇒ 被**参数校验**拦成 400。
⚠️ 若不留意，这个 400 会被误读成「跨租户被拒了」—— 而**测的根本不是同一件事**。
带上 `version` 后确实返回 **404**（`MEMORY.md` 2.22c 的原话：「**写请求必须带 `version`**，
否则 400 会被误当『被拒』」）。

#### 本轮新增的 4 条（10/10）

| # | 用例 | 断言 |
|---|---|---|
| 7 | 建用例走 HTTP | 201 + **独立读请求**回读逐字段一致（`title`/`priority`/`expectedResult`） |
| 8 | 建后列表可见 | `GET /testcases?keyword=` 能查到（**列表与详情的过滤条件不同**） |
| 9 | 跨租户读详情 | **404**（不是 200/空——空会泄露「它存在」） |
| 10 | 跨租户写 | **404** + **回读数据未变**（只断言状态码不够） |

**红验证**：把第 9 条反转成期望 200 → **该条报红**（`expected:<200> but was:<404>`）；复原后复绿、零残留。

#### 验证

| 项 | 结果 |
|---|---|
| `TestCaseApiIntegrationTest` | **10/10 绿**（+4） |
| 红验证 | 跨租户断言反转 → 报红；复原后零残留 |
| 后端 `mvn clean install` | **2342 条 / 231 类 / 0 失败**；全量集成组 **852 条 / 0 失败**（+4）|

---

### 五十八、补 `TaskEventIntegrationTest` 并**查出一个真缺陷**（契约 D78 没兑现）（2026-10-26）

> 第二十四轮。继续 O-63 —— 补 M08 承诺的 `TaskEventIntegrationTest`（用例 191–196）。
> ⚠️ **结果：这个测试一写就抓出一个契约缺陷。**

#### ✅ 真缺陷：`PATCH /tasks` 内容不变时**仍然发** `TaskUpdatedEvent`

| 项 | 内容 |
|---|---|
| **契约要求** | `Nexora_Task/06-event-contract.md` **§5.1** 与决策 **D78** **逐字写着**：「`PATCH` 但内容不变 → **0**（`ChangeSet` 为空 → `TaskUpdatedEvent` 不发）」 |
| **实测（强判据）** | 用**同样的标题** PATCH → 事件的 `changedFields=[]`：**`TaskUpdatedEvent[tenantId=9600901, taskId=3004, …, changedFields=[], …]`** |
| **根因** | `TaskWriteSupport.updatedEvent(mutation)` **无条件**返回单元素列表；两个调用点（`update` / `changeType`）直接用它 |
| **⚠️ 关键：领域层本来就对** | `Task.updateBasicInfo` 只在 `!candidate.equals(title)` 时才 `changes.add(...)`；`ChangeSet.isEmpty()` **早就存在**；`publish()` **也早已支持空列表**（`if (events != null && !events.isEmpty())`）⇒ **缺的只是调用方那一层判定** |

**修复**：`updatedEvent` 开头加
`if (mutation.changeSet().isEmpty()) { return List.of(); }` —— 两个调用点同时受益
（也符合「同一规则只有一个可信实现」）。

**红验证**：**撤回**该判定 → 用例 193 **恰好报红**（`Expecting empty but was: [TaskUpdatedEvent[…changedFields=[]…]]`）；
复原后复绿、零残留。⇒ **测试真的在守这条契约**。

⚠️ **为什么这个缺陷活了这么久**：这条契约**此前只有文字、没有测试** ——
`TaskEventIntegrationTest` 是 `09-test-plan` 承诺过、但**从来没被写出来**的类（O-63）。
⇒ **「写进契约」不等于「有人守着它」**（与 `MEMORY.md` 1.7 同族）。

#### 本轮交付的 4 条（用例 191–196 的可用部分）

| # | 用例 | 断言 |
|---|---|---|
| 191 | 创建任务 | **恰好 1 个** `TaskCreatedEvent`；载荷含 `tenantId`/`taskId`/`projectId`/`taskType`/`code` |
| 192 | `REVIEW → DONE` | **恰好 2 个**（`TaskStatusChangedEvent` + `TaskCompletedEvent`）——★ 断言**数量与种类** |
| 193 | **PATCH 内容不变** | **0 个** `TaskUpdatedEvent` ← **本轮抓出的缺陷** |
| 196 | **全部事件载荷** | **反射**断言每个事件都带 `tenantId` 与 `occurredAt`，且 `tenantId` 是**真实租户**（不是枚举默认 0） |

#### ⚠️ 过程中踩的 3 个真因（都记进类注释）

| # | 我以为 | 真相 |
|---|---|---|
| 1 | 流转端点是 `POST /tasks/{id}/transitions` + `{"action":...}` | **独立路径** `POST /{id}/start`、`/submit-review`、`/complete`，请求体**只有 `version`** |
| 2 | `POST /tasks` 返回裸标识 | 返回**完整详情** ⇒ 取 `$.data.id`（不是 `$.data`） |
| 3 | `@RecordApplicationEvents` 只收领域事件 | ⚠️ **也收 Spring 自身的事件**（实测混入 `PrepareTestInstanceEvent`）⇒ 必须**按包名过滤**到 `com.nexora.task.domain.event` |

#### 验证

| 项 | 结果 |
|---|---|
| `TaskEventIntegrationTest` | **4/4 绿** |
| 红验证 | 撤回缺陷修复 → 用例 193 **恰好报红**；复原后零残留 |
| 后端 `mvn clean install` | **2342 条 / 231 类 / 0 失败** |

---

### 五十九、扫「守卫的判据是否守**存在的**东西」：查出 **6 条恒真守卫**（2026-10-26）

> 第二十五轮。上轮（§五十一）建了「守卫的守卫」（查 `contains` 是否剥注释）；
> 本轮换一个更基础的判据：**守卫断言的包名/路径，在仓库里真的存在吗？**

#### ⚠️⚠️ 查出：6 条架构守卫断言的是**不存在的包名** ⇒ 恒真（假绿）

| 项 | 内容 |
|---|---|
| **守卫写的是** | `MODULE + ".events.."`（**复数**） |
| **仓库里实际是** | `.domain.event`（**单数**）—— 实测 `find -name event` **15 处**、`find -name events` **零处** |
| **后果** | 断言恒真 ⇒ **守着一个不存在的包名** |

**红验证（决定性）**：往 `Nexora_Artifact` 塞一个
`com.nexora.artifact.domain.event.ProbeArtifactEvent`（**先确认 `.class` 进了 jar**，
说明 ArchUnit 扫得到）→ 原断言**仍然全绿**。
⚠️ 期间还发现 **ArchUnit 的 `..event..` 模式也<u>不匹配</u>** 该包
（用 `@ArchTest` 探针确认类已被扫到、但模式不中）⇒ 不能用「改模式」绕过。

#### 处置：**不修它，删掉它**（因为另一条守卫已覆盖）

⚠️ 关键：抓到这个探针的**不是**这 6 条，而是 **`DomainEventPublicationGuardTest#每个领域事件都有发布方`**
—— 它扫描**全仓 `domain/event/`（正确包名）**，报出「`ProbeArtifactEvent` **没有任何发布方**」。

⇒ 按「**同一规则只有一个可信实现**」：删掉那 6 条**恒真的重复断言**（连同空的 `@ArchTest` 方法
—— ⚠️ 中途发现删断言后**留下了空方法**，那也是假绿，一并删干净）。

**覆盖未丢的验证**：删掉后**重新注入探针** →
`DomainEventPublicationGuardTest` **仍然精确报出 `ProbeArtifactEvent`** ⇒ 覆盖没丢。

#### ⚠️ 中途一个重要发现：`@ArchTest` 的**执行**要看跑法

- `mvn test -Dtest=XXXArchitectureTest` → **只跑 `@Test`，`@ArchTest` 不跑**
  （实测 `DatabaseArchitectureTest` 8 个 `@ArchTest` 只报 `Tests run: 1`）；
- `mvn test -Dgroups=architecture`（**不指定类**）→ `@ArchTest` **才跑**
  （实测 `AiArchitectureTest` 报 `Tests run: 9`）。
⇒ ⚠️ **「用 -Dtest 单跑一个架构守卫类」得到的绿，不能代表 `@ArchTest` 也通过** ——
`MEMORY.md` 2.4「没跑过的命令不算门禁」的又一实例。**已记入记忆**。

#### 验证

| 项 | 结果 |
|---|---|
| `-Dgroups=architecture`（全量架构守卫） | **60/60 绿** |
| 覆盖未丢验证 | 重新注入探针 → `DomainEventPublicationGuardTest` **精确报红** |
| 后端 `mvn clean install` | **2336 条 / 231 类 / 0 失败**（+6）|

#### ⚠️⚠️ 追加（同轮）：`-Dgroups=architecture` **不是**有效的架构守卫门禁

排查过程中又查出一件**更重要**的事（**且最终结论是「我的用法问题」，不是项目缺陷**）：

| 命令 | 跑的架构守卫 |
|---|---|
| `mvn test -Dgroups=architecture` | ⚠️ **只有 18 个类 / 60 条** —— **10 个纯 `@ArchTest` 类（共 72 条规则）不执行** |
| `mvn clean install`（全量门禁） | ✅ `ResourceArchitectureTest`(8)、`StorageArchitectureTest`(7)、`TenantArchitectureTest`(5)、`TestCaseArchitectureTest`(6) **都跑** |

**实测证据**：
- `IamArchitectureTest`（10 个 `@ArchTest`、0 个 `@Test`）在 `-Dgroups=architecture` 下**报告都不生成**；
  单独 `-Dtest=IamArchitectureTest`（不带 groups）→ **`Tests run: 10` 正常**。
- 洁净 `mvn clean install` → `ResourceArchitectureTest` **8 条**、`TenantArchitectureTest` **5 条**都执行
  （总 216 条）。

⇒ **`-Dgroups` 的 JUnit Platform tag 过滤会把「纯 `@ArchTest` 类」整批滤掉**
（ArchUnit 的 JUnit5 引擎按自己的方式注册用例，与 tag 过滤的交互与预期不同）。

⚠️ **这条已影响过我**：本会话前面几轮我多次用 `-Dgroups=architecture` 验证「守卫是否报红」
—— **那些验证对「纯 `@ArchTest` 类」不成立**（它们根本没进那次运行）。
⇒ **正确的架构守卫门禁是全量 `mvn test` / `mvn install`**；要用 groups 时必须**先确认该类的
`@ArchTest` 真被执行**（看报告里的 `tests=` 数）。
⚠️ 与 `MEMORY.md` 2.4「**没跑过的命令不算门禁**」同族 —— 这里是「**跑了但没跑到**」。

---

### 六十、补 `TaskDegradationIntegrationTest` 并**修掉一个 fail-closed 缺口**（2026-10-26）

> 第二十六轮。继续 O-63 —— 补 M08 的 `TaskDegradationIntegrationTest`（用例 179–184）。
> ⚠️ **一写就又抓出一个真缺口**（与上一轮 `TaskEventIntegrationTest` 同型）。

#### ✅ 修掉的缺口：「M06 门面**抛异常**」时**直接 500**

| 项 | 内容 |
|---|---|
| **契约要求** | `04-api-contract.md` §1.7 降级清单第 1 条：「`ProjectVisibilityFacade.visibleProjects` **抛异常** → 任务池返回**空列表** + 降级（**不是 500**）」 |
| **类注释的设计意图** | 适配器的类注释**逐字写着**：「它把『对方不可用时怎么办』收在一处……那样必然出现『**有的入口降级、有的直接 500**』」 |
| **实测** | 桩掉门面让它抛异常 → 任务池 **500**（异常冒泡） |
| **根因** | `visibleProjects` **只处理 `facade == null`（bean 缺失）**，**不 catch 调用抛出的异常** ⇒ 「不可用」只覆盖了一半语义 |

**修复**：加 `try/catch (NexoraException | DataAccessException)` → 返回 `VisibleProjects.none()`
（**安全方向**：拿不到可见性就「看得少」，**绝不能改成 `all()`** —— 那是越权）。

⚠️ **修法受项目纪律约束**：`checkstyle` 的 `IllegalCatch` **禁止** catch
`Exception`/`Throwable`/**`RuntimeException`**（§51「禁止吞错」）
⇒ 只能 catch **具体类型**（照 `AuditArchiveService` 的 `catch (NexoraException | DataAccessException | UncheckedIOException)` 先例）。

**红验证**：**撤回** catch → 用例 182 **报 503**（`expected:<200> but was:<503>`）；复原后复绿、零残留。

#### ⚠️ 未达成的另一半：`degradations` 记录仍不产生（已登记 O-65）

契约该条要求「空列表 **+ `degradations`**」，本轮只达成**前半**。
原因：`TaskQueryService.degradations()` 是**无状态**的（只读 bean 存在性），
而「本次调用抛过异常」是**请求态** ⇒ 记它需要**请求级状态传递**（架构级改动）。
⇒ **如实登记 O-65**，测试里**不假装通过**（断言现状 + 指向该条目）。

#### 本轮交付的 6 条

| # | 用例 | 断言 |
|---|---|---|
| 181 | M06 不可用 → 写任务 | **fail-closed**（5xx） |
| 180 | M07 不可用 → 写关联 | **fail-closed**（5xx） |
| 182 | M06 不可用 → 任务池 | ★ **`records == []`**（**不是全部**，那是越权） |
| 183 | M06 的 `labelsOf` 抛异常 → 详情 | `labels == []`（**不是 500**） |
| 184 | M06 的 `cyclesOf` 抛异常 → 看板 | `cycle == null`（**不是 500**） |
| 185 | 降级字段位置 | `degradations` 在 **`Result` 顶层**（不是 `data.degradations`）；无降级时**不序列化** |

#### ⚠️ 过程中踩的 4 个真因（都记进类注释）

| # | 我以为 | 真相 |
|---|---|---|
| 1 | 桩 `projectRoleOf` 就能模拟「M06 不可用」 | ⚠️ **不生效**：`actorOfProject` 用 `employeeId.flatMap(...)`，而集成测试账号**没有员工身份** ⇒ 短路不调用；且 `TENANT_OWNER` 是治理者，**按设计绕过项目角色** |
| 2 | `degradations` 在 `data` 里 | 是 **`Result` 的顶层字段**（与 `data` 平级）—— 路径写错会让所有降级断言静默失效（已补用例 185 钉住） |
| 3 | 桩异常抛 `RuntimeException` 就行 | 适配器**只 catch 具体类型**（checkstyle 禁泛型）⇒ 抛泛型**绕过降级、直接 500** |
| 4 | `@MockitoBean` 是「包一层」 | 是**整体替换** bean ⇒ **必须先给「正常」的默认桩**，否则连建任务这种正常路径都 404 |

#### 验证

| 项 | 结果 |
|---|---|
| `TaskDegradationIntegrationTest` | **6/6 绿** |
| 红验证 | 撤回 catch → 用例 182 **报 503**；复原后零残留 |
| 后端 `mvn clean install` | **2336 条 / 231 类 / 0 失败**（+6）|

---

### 六十一、补 `TestCaseEventIntegrationTest`：**反射断言**守住三条禁令（2026-10-27）

> 第二十七轮。继续 O-63 —— 补 M09 的 `TestCaseEventIntegrationTest`（用例 151–158 / 183–186）。

#### ⚠️ 本轮**没有**查出缺陷（如实报告 —— 与前两轮不同）

同批的另两个类（`TaskEventIntegrationTest` / `TaskDegradationIntegrationTest`）
**各自抓出一个真缺口**。本轮**先核实了可疑点，结果是「M09 已正确」**：

| 核实项 | 结果 |
|---|---|
| 用例 151「`PATCH` 内容不变 → **不发** `TestCaseUpdatedEvent`」 | ✅ **M09 已正确**：`TestCaseWriteSupport.updatedEvent` **有** `if (changeSet == null \|\| changeSet.isEmpty()) return List.of();`（**与 M08 那个「无条件发」的缺陷正好相反**） |
| 事件类自带校验 | `TestCaseUpdatedEvent` 的构造器**自带**「空变更不应发事件」的 `IllegalArgumentException` ⇒ **领域层也守** |

⇒ **不是每一条承诺都缺**。这条如实记下，避免「每次都写『又抓到一个缺陷』」的失真。

#### 覆盖的 6 条

| # | 用例 | 断言 |
|---|---|---|
| 152 | 只改 `title` | **1 个** `Updated`、**不发** `VersionCreated` |
| 153 | 改 `precondition` | **2 个**（`Updated` + `VersionCreated`） |
| 151 | 内容完全不变 | **0 个**（M09 已实现） |
| 155 | 替换步骤且内容不同 | **2 个**（`StepsReplaced` + `VersionCreated`） |
| 158 | `DRAFT → ACTIVE` | **恰好 1 个** `StatusChanged` |
| **183–186** | **反射断言**（★ 本轮重点） | ① 事件类 **public** 且是 record；② 载荷**不含领域类型**；③ 字段名 ∉ `{description, precondition, expectedResult, snapshot, stepsContent, content}`；④ **都有 `occurredAt` 且非空** |

⚠️ **183–186 是反射断言而非逐个点名** ⇒ **将来新增的事件类也会被覆盖**。

#### ⚠️ 红验证走了两次才成立（值得记）

- **第一次**：往 `TestCaseUpdatedEvent` 注入一个 `precondition` 字段 —— 结果**编译失败**
  （构造器变了、调用方不匹配）⇒ 用的是**上一次成功的 class**，红验证**根本没生效**。
- **第二次**：改成「加字段 + 调用方传 `null`」（保持业务不变）⇒ ⚠️ **仍然全绿**！
  查因：用例 `事件形状与禁令` **只触发了 `Created` / `StepsReplaced`** ——
  **`Updated` 事件不在样本里**，所以注入违禁字段也抓不到。
  ⇒ **补触发**（补一次 `PATCH`）后才报红。
- **第三次**：注入 `description` 字段 → **精确报出**
  「185：`TestCaseUpdatedEvent` 的载荷含**正文类**字段」✅

⇒ **教训**：**反射断言的样本必须覆盖到目标类型**，否则「注入也抓不到」＝**空对空**。

#### ⚠️ 过程中踩的 3 个夹具真因

| # | 我以为 | 真相 |
|---|---|---|
| 1 | 步骤只需 `action` | ⚠️ **`expectedResult` 必填**（服务端校验 `每一步预期结果不能为空`） |
| 2 | `activate` 随时可用 | ⚠️ `DRAFT → ACTIVE` **要求用例有步骤**，否则 **400** |
| 3 | `@RecordApplicationEvents` 只收领域事件 | ⚠️ **也收 Spring 自身的事件** ⇒ 必须**按包名过滤**（与上轮同一个坑） |

#### 验证

| 项 | 结果 |
|---|---|
| `TestCaseEventIntegrationTest` | **6/6 绿** |
| 红验证 | 注入 `description` → 用例 185 **精确报红**；复原后零残留 |
| 后端 `mvn clean install` | **2342 条 / 0 失败**；架构守卫 **216 条 / 0 失败** |

---

### 六十二、补齐 O-63 最后一个类：`TestCaseCrossModuleIntegrationTest`（8/8 绿）（2026-10-27）

> 第二十八轮。**O-63 的 5 个类至此全部补齐**（M08 的 3 个 + M09 的 2 个）。

#### ✅ 本轮查出的**文档冲突**（按 `MEMORY.md` 1.8 处置）

| 项 | 内容 |
|---|---|
| **09 测试计划写** | 用例 160/161：目标不可写 → **403** `TEST_CASE_LINK_TARGET_NOT_WRITABLE` |
| **04 契约写** | §2.2 **错误码表**逐字：`TEST_CASE_LINK_TARGET_NOT_WRITABLE` → **409** |
| **实测** | **409**（实现与契约一致） |
| **处置** | ⚠️ **两份文档冲突** ⇒ 按纪律**选权威来源并回写另一处**：**契约是权威**（它给了完整的码→HTTP 表）⇒ **已回写 09 的这两行**（`403 → 409`，并注明更正原因） |

⇒ 这也是 `MEMORY.md` 1.8 的**又一实例**：**同一事实两份来源**，且**测试计划那侧是错的**。
⚠️ 若我直接照 09 写测试（403），**会得到一个永远红的测试**，然后可能误以为「实现坏了」而改实现 ——
**把对的改成错的**。

#### 覆盖的 8 条

| # | 用例 | 断言 |
|---|---|---|
| 159 | 关联可写需求 | 成功 + **回读**能看到关联（写 2xx ≠ 关联上了） |
| 160 / 161 | 需求 / 任务不可写 | **409** `TEST_CASE_LINK_TARGET_NOT_WRITABLE`（**同一错误码**） |
| 162 / 163 | **M07 / M08 门面抛异常** | **5xx**（fail-closed，不是「跳过校验」） |
| **164** | M07 返回 `Optional.empty()` | ★ **404** `TEST_CASE_LINK_TARGET_NOT_FOUND`（**不是「不可写」**） |
| 165 / 165b | 跨项目 / 需求 `projectId` 为 `null` | **409** `TEST_CASE_LINK_CROSS_PROJECT` |

⚠️ **164 是本类最重要的**：适配器注释逐字写了「**为什么 ① 必须单独判**」——
`isRequirementWritable` 对「不存在」也返回 `false`，若只调它，用户会看到「目标不可写」而真实原因是
「这个 id 根本不存在」——**错误消息指向错误的字段**（M07 的 O-27 教训）。

**红验证**：注入「不存在时不抛 404」（回到那个错实现）→ 用例 164 **报 `expected:<404> but was:<200>`**；
复原后复绿、零残留。⇒ **测试真的在守那条顺序**。

#### 本轮踩的 2 个真因

| # | 我以为 | 真相 |
|---|---|---|
| 1 | `RequirementSnapshot` / `TaskSnapshot` 是短构造器 | ⚠️ 都是 **12–13 个字段**（含 `String` 日期、原始类型 id）⇒ 照完整签名构造 |
| 2 | 09 测试计划的 HTTP 码可直接照抄 | ⚠️ **它与契约冲突**（见上）⇒ **先核契约再写断言** |

#### 验证

| 项 | 结果 |
|---|---|
| `TestCaseCrossModuleIntegrationTest` | **8/8 绿** |
| 红验证 | 注入「不抛 404」→ 用例 164 **报红**；复原后零残留 |
| 后端 `mvn clean install` | **2344 条 / 232 类 / 0 失败**；架构守卫 **216 条 / 0 失败** |

---

### 六十三、扫「09 测试计划 vs 04 契约的 HTTP 码」+ 建「契约码表 ↔ 代码」对账守卫（2026-10-27）

> 第二十九轮。上轮查出「09 写 403、契约写 409」的冲突 ⇒ **本轮把它扩大成一次系统扫**。

#### 一、机械扫「09 的码 + HTTP」vs「04 契约的码表」

判据：从 04 契约抽「码 → 数字」表，再看 09 里出现「`CODE` + 数字」的行是否一致。

| 结果 | 内容 |
|---|---|
| 候选 | **2 处** |
| **Task:190**（用例 54） | ⚠️ **误报** —— 09 写「`TASK_PARENT_NOT_FOUND`（**不是** 403）」，**只否定 403、没给码** ⇒ 与契约的 **404** **不矛盾**，只是表述 |
| **TestCase:443**（用例 165/166） | ⚠️ **真冲突** —— 09 写 **400** `TEST_CASE_LINK_CROSS_PROJECT`，契约写 **409** ⇒ **已回写 09**（与上轮那处同族） |

⇒ 修完后**复查 = 0 处**。

#### 二、更本质的核对：**04 契约的码表 ↔ 代码的 `HttpStatus`**

⚠️ 「一个码对应哪个 HTTP」在仓库里有**两份来源**：
1. **代码**：各模块 `XxxErrorCode` 枚举**自带 `HttpStatus`**（**运行时真正生效**的那个）；
2. **文档**：`04-api-contract.md` 的错误码表（**人读**的那个）。

**机械对照 341 条 ⇒ 0 处不一致** ✅ ⇒ **契约码表与代码完全一致**，
也**反证了上一轮「按契约回写 09」的处置是对的**。

⚠️ 危险在于：**照错的文档写测试会得到一个永远红的用例**，
然后可能**误以为实现坏了而把对的改成错的**（上轮就是差点这样）。

#### 三、新增守卫 `ErrorCodeStatusParityGuardTest`

| 项 | 内容 |
|---|---|
| 判据 | 各模块「04 契约的错误码表」↔「`XxxErrorCode` 的 `HttpStatus`」逐条比对 |
| 锚点 | **对照条数必须 > 100**（防「解析失效 ⇒ 什么都没查 ⇒ 假绿」） |
| **边界（写清楚了）** | ⚠️ **不**解析 `09-test-plan.md`（形态太自由，本轮实测 2 处里 1 处是误报）⇒ 避免噪音 |
| **红验证** | 把 `Nexora_Monitor` 契约里 `MONITOR_PROBE_NOT_FOUND` 的 **404 改成 403** ⇒ **守卫报红**；复原后复绿、零残留 |

#### 验证

| 项 | 结果 |
|---|---|
| 新守卫 | **1/1 绿**（对照 341 条） |
| 红验证 | 改契约一处码 ⇒ **报红**；复原后零残留 |
| 后端 `mvn clean install` | **2336 条 / 231 类 / 0 失败**；架构守卫 **217 条 / 0 失败** |

---

### 六十四、建「06 事件契约声明数 ↔ 代码事件类数」守卫：**先错 33 处，收窄后 0 处**（2026-10-27）

> 第三十轮。上轮建了「04 契约码表 ↔ 代码 `HttpStatus`」的对账 ⇒
> 本轮换另一个**可机械核对**面：**06 事件契约声明的事件数 ↔ 代码里的 `*Event.java`**。

#### ⚠️⚠️ 第一版判据**错了 33 处**（全部误报）—— 这是本轮最值钱的部分

**宽判据**：「06 里提到的所有驼峰 `XxxEvent` 名，代码里都要有同名类」⇒ **33 处候选**。

⚠️ **逐类核实后，<u>全部是误报</u>**：各模块 06 是**论证型文档**，大量事件名出现在：
- **「候选事件逐条核对 → 为什么不成立」表** —— 如 M14 的 6 个候选
  （`RunFinishedEvent` / `StepFailedEvent` / `PipelineChangedEvent` / …）**全在「为什么不成立」列**；
- **「为什么没有 `XxxEvent`」小节** —— 如 M07 的 `RequirementDeletedEvent`；
- 其它模块「候选逐条核对」同型。

⇒ **「提到了这个名字」≠「承诺要发这个事件」**。

#### ✅ 收窄到「**声明式表格**」形态 ⇒ 4 个模块全部一致

```
| **发布** | **0** | 六个候选逐个核对，没有一个成立（§二） |
| **发布** | 12 | 当前无订阅方（§3.3） |
```

⇒ Database / Log / Monitor 声明 **0**（代码 0）、Requirement 声明 **12**（代码 12）⇒ **0 处不一致** ✅

#### 新增守卫 `EventContractCountParityGuardTest`

| 项 | 内容 |
|---|---|
| 判据 | 「06 的**声明式** `发布 N` 表格」↔「`domain/event/*Event.java` 文件数」 |
| 锚点 | **至少要解析到 1 个声明**（防形态变化 ⇒ 恒真） |
| **判据为什么这么窄** | ⚠️ 宽判据产出 **33 处误报**（见上）⇒ **误报的守卫会被删掉**（比没有更糟） |
| **覆盖面如实写清** | 全仓只有 **4 个模块**用了该形态；其余模块用别的写法，**本守卫不解析** |
| **红验证** | 把 Requirement 的声明改成 **13**（实际 12）⇒ **守卫报红**；复原后复绿、零残留 |

⚠️ 与既有的 `DomainEventPublicationGuardTest`（管「每个事件类都有发布方」）**互补不重叠**。

#### ⚠️ 本轮方法论（第 N 次验证）

**「文档里出现某个名字」≠「文档承诺了那件事」** —— 文档是**论证型**的，
混杂「承诺」「候选」「否决」「反例」。
⇒ **判据必须锚定「声明形态」**（表格行 / 具名小节），**不能只拿标识符匹配**。
⚠️ 且**「守卫覆盖窄」比「守卫天天误报」好**。

#### 验证

| 项 | 结果 |
|---|---|
| 新守卫 | **1/1 绿**（4 个模块对照） |
| 红验证 | 改声明一处 ⇒ **报红**；复原后零残留 |
| 后端 `mvn clean install` | **2338 条 / 232 类 / 0 失败**；架构守卫 **218 条 / 0 失败** |

---

### 六十五、答复「源码里没有支付配置」：**不是漏写，是有意的边界**（2026-10-27）

> 第三十一轮。用户问到「看了源码，好像没有支付配置，是你没写吗？」
> ⇒ 本轮**核实并给出可查的证据链**（不是凭印象回答）。

#### 核实结论：**没有漏写** —— `Nexora_Billing/00-scope.md` **§三** 明确决定「**v1 不接真实支付渠道**」

| 渠道 | v1 | 理由（文档原文） |
|---|---|---|
| `MANUAL` | ✅ 实现 | 无外部依赖，可完整跑通「账单 → 支付 → 已付」闭环，**且可测** |
| `STRIPE` / `ALIPAY` / `WECHAT_PAY` | ❌ | 需要 API Key + 真实网络 + webhook/商户号/证书；**没有凭据**（与 M20 的 SMTP 同一处境） |

文档还给了**三条论证**：① 端口先于实现（接真渠道**只加一个实现类**、不改领域）；
② 「接了半截更糟」（调不通的适配器会让「支付失败」与「配置缺失」在日志里长得一样）；
③ **合规**（真实收单涉及资金/发票/退款时效，是**法务与财务**的边界）。

#### ⚠️ 关键：**`MANUAL` 本身<u>没有任何可配置项</u>** ⇒ 没有配置页是**正确**的

- `ManualPaymentProvider` 的注释：「⚠️ **没有跳转地址：线下付款不需要用户跳到任何地方**」；
- 渠道由 **Spring 注入的实现类**决定（`PaymentProviderRegistry` 构造时收集全部 `PaymentProvider` 实现）——
  **没有可填写的东西**。

#### ✅ 已经**三处登记 + 一条守卫**（都核实过）

| 位置 | 内容 |
|---|---|
| `00-scope.md` §三 | 渠道逐条裁定 + 三条论证 + 「如实登记：在线收款不存在」 |
| **前端**（用户能看到的） | `BillingInvoicesPage`：「⚠️ **本平台未对接支付网关** —— 『确认到账』是人工声明，会写审计」；`BillingOverviewPage`：「⚠️ **本平台未对接支付网关**，收款由人工确认」 |
| `09-test-plan.md` §八 | 把「真实支付渠道」列为**本模块最大的缺口** |
| **守卫** `BillingArchitectureTest` **2158** | 断言「`PaymentProvider` 的实现**恰好 1 个**（`MANUAL`）」—— 注释逐字写着「**故意会红**……将来有人加 Stripe 实现，测试会红」。**实测 6/6 通过** ✅ |

#### 本轮改动

在 `Nexora_Billing/00-scope.md` **§3.1** 补了一节「**常见疑问**」，
把上面这张表（含证据位置与守卫名）写进去 —— **下一个人不必再问一次**。

⚠️ **本轮无代码改动**（结论是「现状正确」）⇒ 不启动全量构建。已跑 `BillingArchitectureTest`（**6/6 绿**）作为佐证。

---

### 六十六、补 `TestProvider` 的两条守卫：**文档承诺过、但测试从不存在**（2026-10-27）

> 第三十二轮。上轮（支付配置）的启示是「**明确不做的清单需要有守卫**」——
> 本轮顺着查：**各模块「零实现 / 不做」的设计，是不是都有守卫？**

#### ⚠️⚠️ 查出的缺口：**三处文档都指向一个不存在的测试**

| 位置 | 原文 |
|---|---|
| `Nexora_TestCase/00-scope.md` **§3.6 D6** 第 3 步 | 「**加一条守卫测试**：断言 `TestProvider` **没有**实现类……**若将来有人贸然加了一个只做半截的实现，这条测试会红**」—— ⚠️ **且它在同文里被列为「风险高」的第 4 项** |
| `TestProvider` 的 **javadoc** | 「**刻意没有实现类**：见 `09-test-plan.md` §4 的守卫测试」 |
| `Nexora_TestCase/09-test-plan.md` **用例 212 / 213** | 各有明确判据（「扫 `implements TestProvider` → 必须为 0」/「除自身定义外无引用」） |

⚠️ **而实测：全仓<u>零个测试</u>提到 `TestProvider`** —— 三处引用**都指向一个不存在的测试**。
⇒ 这正是它要防的形态：「**零实现没人守 ⇒ 将来加一个半截实现也不会红**」。

#### ✅ 处置：补上两条守卫（`TestCaseArchitectureTest`）

| 用例 | 判据（照 09 原文） | 额外的防假绿 |
|---|---|---|
| **212** `TestProvider没有实现类` | 扫**生产代码**有无 `implements/extends TestProvider` ⇒ **必须为 0** | ① 扫到的文件数 **> 500**；② **接口本身必须存在**（否则接口被删也会绿） |
| **213** `TestProvider没有调用方` | 扫生产代码，除自身定义与 `package-info` 的 javadoc 外**无引用** | 排除 `src/test/`（防自指） |

⚠️ **本轮踩的坑（已记注释）**：**守卫会扫到自己** —— `TestCaseArchitectureTest.java` 本身含
`TestProvider` 字面量 ⇒ 第一版**两条都报红**（自指误报）。**必须排除 `src/test/`**（判据是
「**生产代码**里有没有实现类」，测试里的字符串无关）。

**红验证**：塞一个 `implements TestProvider` 的类到
`Nexora_TestCase/src/main/java/.../infrastructure/plugin/` ⇒ **两条都报红**；删掉后复绿、零残留。

#### 本轮也核实了「同型的其它模块」（结论：**只有 TestCase 这一处**）

扫了 15 个模块 `00-scope` 的「明确不做」清单：
- 多数条目是**能力边界**（如「不做 metered billing」）——**没有可机械断言的形状**，硬做守卫会变成噪音源；
- 有可机械形状的（如 M20「`notification:view` 刻意不给成员」、M13「恰好 0 个 `database:*`」）
  **都已注明有守卫**；
- ⚠️ **唯独 `TestProvider` 这一处是「文档说了、测试没有」**。

#### 验证

| 项 | 结果 |
|---|---|
| 新增 2 条守卫 | **2/2 绿** |
| 红验证 | 塞实现类 ⇒ **两条报红**；删除后零残留 |
| 后端 `mvn clean install` | **2338 条 / 233 类 / 0 失败**；架构守卫 **220 条 / 0 失败** |

---

### 六十七、补 `ProjectArchitectureTest` + `RequirementArchitectureTest`：**M06/M07 的架构边界此前无人守**（2026-10-27）

> 第三十三轮。上一轮查出「**文档承诺的守卫从不存在**」（`TestProvider`）⇒ 本轮把它做成**系统扫**。

#### 一、先试「09 标了『已实现』的用例」（结论：**都说实话**）

机械抽 09 里的「✅ 已实现」标注 ⇒ 逐条核对它指向的**具体文件**：
- `m22_ui_ai_draft.mjs`（AI e2e）**存在**；`AiReportDraftButton.tsx` **存在**；
- `m23_ui_chain.mjs`（Plugin e2e）**存在**。
⇒ **这条线索走不通**（这些模块的标注可信）。

#### 二、换判据：**09 里具名的测试类，代码里是否真有**

机械抽 09 里的具名测试类（`XxxIntegrationTest` / `XxxArchitectureTest` / `XxxGuardTest`）
⇒ **69 个**；与代码里实际存在的 **302 个** 测试类比对 ⇒ **12 处「09 提到、代码里没有」**。

逐条核实后，**2 处是真缺口**：

| 模块 | 09 原文 | 实测 |
|---|---|---|
| `Nexora_Project` **§4.1** | 「新建 `ProjectArchitectureTest`，规则与 `OrganizationArchitectureTest` 同构」+ **11 条**规则清单 | ⚠️ **该类不存在** |
| `Nexora_Requirement` **§4.1** | 同一句、同样的清单 | ⚠️ **该类不存在** |

⚠️ **关键**：代码里 18 个 `*ArchitectureTest` 中**没有这两个**；
而 `ModuleArchitectureTest` **只有 5 条全平台通用规则**（循环依赖 / 核心不依赖业务 / Controller 三禁令），
**不含** M06/M07 的**分层纪律**（领域不依赖框架 / api 不依赖实体 / Controller 不触达持久化…）
与**跨模块依赖禁令**（09 的 192–196）。
⇒ **M06 与 M07 的架构边界此前<u>无人守</u>**。

#### 三、先核实「实现是否已违规」（决定是修实现还是补守卫）

- M06 的跨模块 import：`organization` 只依赖 `.api` 与 `.domain.event`；`iam` 只依赖 `.api`；
  `system` 只依赖 `.api`；**`audit`/`requirement`/`task`/`testcase` 零引用** ✅
- M07 同样只依赖 `.api` 与 `.domain.event` ✅
⇒ **实现本身合规**（只是缺守卫）⇒ **处置 = 补守卫**，不改实现。

#### 四、新增两个架构守卫（照 `OrganizationArchitectureTest` 模板）

| 类 | 规则 |
|---|---|
| `ProjectArchitectureTest` | **12 条**：其它模块只依赖 api / 领域不依赖框架 / api 不依赖实体 / 领域不依赖适配层 / Controller 不触达持久化 / 持久化不依赖 Web / **不依赖 M02·M03·M04 内部实现** / **不依赖 M05** / **不依赖 M07·M08·M09** / 分析范围非空 |
| `RequirementArchitectureTest` | **10 条**：同上（跨模块部分对应 M07 的依赖方向） |

⚠️ 每条都配**「分析范围非空」**锚点（`> 20` 个类）—— 防「包名写错 ⇒ 空匹配 ⇒ 恒真」。

**红验证**：往 `Nexora_Project` 的**领域层**塞一个带 `@Component` 的类 ⇒
`ProjectArchitectureTest.领域层不得依赖框架` **精确报红**
（`Class <...ProbeViolation> is annotated with <org.springframework.stereotype.Component>`）；
删掉后复绿、零残留。

⚠️ **第一次红验证失败的原因值得记**：我先试「让 M06 违规依赖 M08 的 `Task`」——
**编译直接失败**（Maven 的模块依赖不允许该 import）⇒ 用的是**旧 class**，红验证**根本没生效**。
⇒ 改用**模块内违规**（领域层加 `@Component`）才生效。

#### 五、剩余 10 处候选（已核实为**非缺口**）

`ActorResolverTest` / `AuditTenantNormalizerTest` / `ChartTest` / `ContainerSectionParserTest` /
`CouponTest` / `DashboardTest` / `DatasetTest` / `InvoiceTest` / `PaymentTest` / `RefundTest`
—— 这些都是**领域/单元测试**，09 里是**举例说明「要测哪些对象」**，不是承诺类名。

#### 验证

| 项 | 结果 |
|---|---|
| 新增 2 个架构守卫 | **22 条全绿**（12 + 10） |
| 红验证 | 领域层塞 `@Component` ⇒ **精确报红**；零残留 |
| 后端 `mvn clean install` | **2362 条 / 235 类 / 0 失败**；架构守卫 **242 条 / 0 失败** |

---

### 六十八、查出 **M07/M08 的「订阅 0」契约过期**（M19 对接后未回写）+ 建订阅对账守卫（2026-10-27）

> 第三十四轮。上轮的启示是「**文档承诺的测试类是否真存在**」⇒ 本轮把「**模块是否都有架构守卫**」做成系统核对。

#### 一、核对「各模块是否都有专属架构守卫」（21 个模块）

21 个模块中 **14 个有**、**7 个没有**（AI / Audit / CICD / IAM / Server / System / Task）。
⚠️ 注意 `IamArchitectureTest`（`Iam` 大小写）导致机械匹配误报 ⇒ 需**人工确认变体**。

逐条核实「09 是否承诺」：
- `AI`/`Audit`/`CICD`/`Server`/`System` —— 09 **未承诺**建架构守卫（`ModuleArchitectureTest` 覆盖通用规则），**不算缺口**；
- ⚠️ **`Nexora_Task/09-test-plan.md:645` 的「测试类清单」逐字承诺 `TaskArchitectureTest`（用例 206–223，18 条）**，
  而**代码里没有** ⇒ 与上一轮的 `ProjectArchitectureTest` / `RequirementArchitectureTest` **同型**。

#### 二、核实 M08 时**意外查出更大的问题**：**契约说的「订阅 0」与代码不符**

按 09 用例 207 核对「M08 不依赖 M09/M10–M23」时，发现 M08 **确实依赖 `storage.api` / `storage.domain.event`**：

```
Task/infrastructure/StorageObjectEventListener  ← 订阅 M14 的
    StorageObjectVerifiedEvent / StorageObjectFailedEvent
```

再查契约：`Nexora_Task/06-event-contract.md` **§4 标题写着「订阅：**0 个**（这是判断，不是遗漏）」**，
`01-module-design.md` **§4.9 决策 D9「M08 订阅 0 个事件」**，而**代码里有订阅者**。

**核实根因**：该监听器由 commit `31b81d8`「**M08 对接 M19**」加入 ——
⚠️ **契约写于 M14 交付之前**，对接后**没回写**。
⚠️ 且 D9 逐条裁定的是 **M06/M07 的 6 个候选**（那张表），**M14 不在其中**（当时未交付）。
⇒ **D9 的判断仍成立，但「订阅 0 个」这个<u>措辞</u>过宽**（它没有限定范围）。

#### 三、⚠️ 同一手法扫一遍 ⇒ **M07 也一模一样**

`Nexora_Requirement/06-event-contract.md` §8.1 也写「**订阅｜0**」，
而代码里 `requirement/infrastructure/StorageObjectEventListener`（commit `ba488fb`「**M07 对接 M19**」）
订阅**同样两个** M14 事件。⇒ **M07 与 M08 同型同因**。

#### 四、处置

**① 回写三份过期文档**（保留原论证、补上 M14 例外，`MEMORY.md` 1.7「决策完成必须回写清单」）：
`Nexora_Task/01-module-design.md` §4.9、`Nexora_Task/06-event-contract.md` §4、
`Nexora_Requirement/06-event-contract.md` §8.1
—— 均改为「**不订阅 M06/M07/M08 的那批候选**；**M14 的 2 个是例外**」，并给出 commit 号与理由。

**② 新增守卫 `EventSubscriptionParityGuardTest`**：
- 判据：**声明「订阅 0」**的模块，其**生产代码**里不得出现订阅注解；
- ⚠️ **订阅机制不止一种**：M08 用的是 **`@ApplicationModuleListener`**（Spring Modulith），
  **不是** `@EventListener` ⇒ 只 grep `@EventListener` 会**漏掉它**（差点因此误判「M08 没有订阅者」）
  ⇒ 判据收三种（`@ApplicationModuleListener` / `@EventListener` / `@TransactionalEventListener`）；
- ⚠️ **必须剥注释**（`MEMORY.md` 5.1）：实测 `Requirement.java` 的**类注释**里出现了
  `@ApplicationModuleListener` 这个词（在讲「异常被吞掉」的表里），不剥会**误判成订阅者**；
- 锚点：至少解析到 1 个「订阅 N」声明（防形态变化 ⇒ 恒真）；
- **红验证**：往 **Monitor**（仍声明「订阅 0」）塞一个带 `@ApplicationModuleListener` 的类 ⇒ **精确报红**。

⚠️ **如实记录守卫的已知边界**：M07/M08 经**补记**后，「订阅 0」那行**不再是纯数字形态**
（带了 `⚠️ 但 M14 的 2 个是例外`）⇒ **它们不再被这条守卫覆盖**。
**这是有意的**：补记后它们**不再是「声明 0」**，而守卫只对「声明 0」负责。

#### 五、⚠️ 顺带核实的第三件事（结论：**不是缺口**）

`09` 用例 207 写「M08 不依赖 M09/M10–M23」，而 M08 **依赖 M14** —— 核实后确认：
**「M10–M23」这个范围内 M14 是必需依赖**（附件上传核实），09 那行的**意图是「不依赖下游/无关模块」**，
M14 属于**上游必需依赖**。⇒ **09 该行的措辞也略宽**，但**不构成实现缺陷**（M14 依赖有 `04` 契约依据）。

#### 验证

| 项 | 结果 |
|---|---|
| 新守卫 | **1/1 绿** |
| 红验证 | Monitor 塞订阅者 ⇒ **精确报红**；零残留 |
| 后端 `mvn clean install` | **2363 条 / 236 类 / 0 失败**；架构守卫 **243 条 / 0 失败** |

---

### 六十九、补 `TaskArchitectureTest`：M08 的架构边界此前无人守（2026-10-27）

> 第三十五轮。`Nexora_Task/09-test-plan.md` 的「测试类清单」**逐字承诺**
> `TaskArchitectureTest`（**用例 206–223，18 条**），⚠️ 而**代码里长期没有** ⇒ 本轮补上。

#### 一、先核实「实现是否已违规」——**全部合规**，本类只是补守卫

| 用例 | 核查项 | 结果 |
|---|---|---|
| 207 | M08 不依赖 M09/M10–M23 | ✅ 只依赖 `storage`（**M14 上游必需**，有 `04` 契约依据）；`testcase`/`cicd`/… **零依赖** |
| 213 | 不依赖 M06/M07 内部 | ✅ 只依赖它们的 `.api` 与 `.domain.event` |
| 214 | 不引用 `IamQueryFacade` | ✅ **零引用**（可见性完全走 M06） |
| 215–219 | 权限注解齐全 | ✅ 35 个注解 / **全部在 15 点内** / 无 `issue:` 前缀 |
| 220 | 路径参数不用缩写 | ✅ 参数名全是全称（`projectId`/`taskId`/…） |
| 221/222 | 形状保证 | ✅ 变更日志仓储无 `update`/`delete`；查询门面无写方法 |

#### 二、✅ 顺带查出**用例 217 的一处笔误**（已回写）

09 用例 217 原文写「`task:view` 用 **15** 次」—— ⚠️ **实测<u>两处都是 13</u>**：
`05-permission-matrix.md` §5.2 的**全量对照表**（自称「35 个端点」，实际 13 次）
与代码（剥注释后精确统计 = 13）。
⇒ **09 笔误，已改为 13**（§5.2 是权威 —— 它给了逐端点的对照）。

#### 三、本轮**踩到的三个判据坑**（都记进类注释）

| # | 坑 | 后果 | 修法 |
|---|---|---|---|
| 1 | 正则写 `[a-z:]+`（**漏连字符**） | 数出 **34 ≠ 35**（`task:custom-field:manage` 被漏） | 改 `[a-z:-]+` |
| 2 | 未剥注释 | 数出第 16 个「权限点」`task:xxx`（它在 `TaskAccessGuard` 的 javadoc 里**举例**） | 剥块注释与行注释（`MEMORY.md` 5.1） |
| 3 | **收集范围过宽**：用例 219 扫了**全模块** `javaFiles()` | 把 `TaskWebConfiguration`（拦截器路径匹配）与 `TaskQueryService`（注释里提到）**误报成缺权限** | **只看 `*Controller.java`**（`MEMORY.md` 5.1：**收集比判据更常出错**） |

#### 四、新增 `TaskArchitectureTest`（11 个方法覆盖 18 条用例）

- **分层与边界**（206–214）：不依赖下游/无关模块、不依赖 M06/M07 内部实现、不引用 `IamQueryFacade`、
  领域层不依赖适配层与 Spring Web、其它模块只依赖两个命名接口、命名接口 `@NamedInterface` 存在；
- **权限覆盖**（215–219 / 223）：控制器方法都有 `@RequiresPermission`、取值在 **15 点**内、无 `issue:` 前缀、
  `/issues` 端点带 `task:view`、路径参数无缩写；
- **形状保证**（221/222）：变更日志仓储 append-only、查询门面无写方法。

**红验证**：塞一个 `ProbeController`（**缩写路径参数 `{tid}` + 缺权限注解**）⇒
**两条规则分别精确报红**（`没有 @RequiresPermission：ProbeController#bad` /
`用了缩写：ProbeController#bad → tid`）；删掉后复绿、零残留。

#### 验证

| 项 | 结果 |
|---|---|
| `TaskArchitectureTest` | **11/11 绿** |
| 红验证 | 塞探针控制器 ⇒ **2 条精确报红**；零残留 |
| 后端 `mvn clean install` | **2374 条 / 237 类 / 0 失败**；架构守卫 **254 条 / 0 失败** |

---

### 七十、⚠️ 一次**未产出交付**的探索：判据三次不成立（如实记录，含方法论价值）（2026-10-27）

> 第三十六轮。上一轮说「下轮核对『09 承诺的用例数 vs 实际测试方法数』」。
> ⚠️ **结果：判据三次都不成立，本轮<u>没有</u>产出交付**。如实记录过程与结论。

#### 尝试 1：数「09 里的用例行」⇒ **不可行**（正则把非用例表也数进去）

`grep -cE "^\| [0-9]+ \| "` ⇒ Task 302、Requirement 298 —— 而 Task 真实用例范围是 **1–248**。
**根因**：09 的用例表用 **`| # |` 表头**，只有少数地方用 `| N |`；
且**跨模块编号连续**（CICD 是 1331–1345、Log 是 639–643）⇒ **「编号」不是「每模块从 1 开始」**。
⇒ **数字全部不可信，判据废弃**。

#### 尝试 2：比「09 具名的测试类」⇒ **只覆盖 2 个模块**（Task / TestCase 用那种格式），其余 20 个模块**不用**。
⇒ 覆盖面太窄，且这次比对产出 **10 处「缺失」**——

#### 尝试 3：核实那 10 处 ⇒ **一半是误报，另一半是「无法用静态方法判定」**

| 项 | 核实结果 |
|---|---|
| `TaskCodePolicyTest` / `TaskHierarchyPolicyTest` / `TaskLinkPolicyTest` / `TaskWorkLogPolicyTest` / `TaskEnumConsistencyTest`（M08） | ⚠️ **测试类确实不存在**，且 `TaskHierarchyPolicy` / `TaskLinkPolicy` / `TaskAccessPolicy` **在全仓测试里零提到** —— **「领域服务零测试」是真的** |
| ⚠️ **但「承诺 95 条单元用例 vs 实有 24 个方法」不能当缺口** | ⚠️⚠️ **实测反例**：`TaskStatusPolicyTest` 只有 **12 个方法**，但**用双重循环穷举了整个状态矩阵**（`for (from : values()) for (to : values())`）⇒ **方法少 ≠ 覆盖少** |
| `SuiteTreePolicyTest` / `TestCaseCodePolicyTest`（M09） | 是**命名差异**：实际叫 `TestSuiteHierarchyPolicyTest` 等（M09 实有 **88 个方法** vs 承诺 78 ⇒ **超出**） |

⇒ ⚠️ **「用例数 vs 方法数」这个判据从根本上不可行**：
**唯一可靠的判据是「红验证」**（注入缺陷看是否报红），而那是**逐 policy 的**、成本高。

#### 我停下的原因（**避免产出假测试**）

试着给 `TaskHierarchyPolicyTest` 补测试时发现：`Task.create(...)` 用
`TaskPath.placeholder()`（**path 是占位**）、且 id 传 `null`
⇒ **`checkMove` 的环检测（用 `moving.path().contains(newParent.path())`）在单元测试里<u>测不到</u>**。
⚠️ 若强行写几点 `checkAttach` 的用例就算「补上了这个类的测试」，就是**「看起来测了、其实没测到」** ——
正是 `MEMORY.md` 反复警告的形态。⇒ **不写**。

#### ⚠️ 本轮的产出（只是结论，不是交付）

| # | 结论 |
|---|---|
| 1 | ⚠️ **「09 承诺的用例数」不可机械核对**（编号跨模块连续 + 表格形态不统一） |
| 2 | ⚠️ **「方法数」不能代表「覆盖量」**（实测 `TaskStatusPolicyTest` 用循环穷举）⇒ **禁止**用「方法数差」当缺口 |
| 3 | ✅ **一条真缺口**（值得后续处理，但**需要先设计夹具**）：`TaskAccessPolicy` / `TaskHierarchyPolicy` / `TaskLinkPolicy` **在全仓测试里零提到** —— M08 承诺过它们的测试类（09 §2.3–2.7） |
| 4 | ⚠️ 补它们的**前置**：需要一个「能设 id / path / depth 的 `Task` 测试夹具」（`Task.create` 做不到）—— 那是**独立的、值得先做的**一步 |

---

### 七十一、建 `TaskFixtures` 夹具 + 补 `TaskHierarchyPolicyTest`：**环检测这条逻辑此前完全测不到**（2026-10-27）

> 第三十七轮。上一轮我**主动停下**（避免假测试），并说「前置是做一个能设 id/path/depth 的 Task 夹具」。
> **本轮就是那一步**。

#### 一、先找到正确的做法：**不反射，用 `withPersistedIdentity`**

`Task` **没有** `restore(...)`（与 `DeploymentRelease` 不同），但它有一个**仓储回填专用**的方法：
```java
public Task withPersistedIdentity(long persistedId, TaskPath newPath)
```
⚠️ **它比反射好**：它**重新执行全部不变式校验**（构造器），因此
`「末段 = 自身 id」`、`「path.depth() == depth」` 两条**第一次真正生效**
⇒ **用夹具造出来的任务是合法的**，测试失败不会是「夹具造错了」造成的。

#### 二、`TaskFixtures`（照 `DeployFixtures` / `ArtifactFixtures` 的位置与风格）

| 工厂 | 用途 |
|---|---|
| `draft(code, title)` | 未持久化（id=null、path=`/0/` 占位） |
| `persisted(id, projectId, depth)` | 已持久化，路径按 depth 自动生成 |
| **`persistedAt(id, projectId, depth, path)`** | **精确指定路径**（环检测用例要这个） |
| `code(id)` / `pathFor(...)` / `parentFromPath(...)` | 辅助 |

⚠️ 命名用 `persistedAt` 而**不是**重载 `persisted` —— 后者与
`persisted(long,long,int,Long)` 在传字面量时**歧义**（实测编译不过）。

#### 三、⚠️ 建夹具时**踩的 3 个真因**（都记进注释）

| # | 坑 | 后果 | 修法 |
|---|---|---|---|
| 1 | 编码写成 `"T-" + id` | ⚠️ **所有用例在夹具里就抛**「编码格式非法」（**16 个 Error**，不是被测逻辑的问题） | `TaskCode` 的格式是 **`TASK` + 6–12 位数字** |
| 2 | `depth > 0` 但 `parentId = null` | ⚠️ 抛「父任务与层级不一致」（**12 个 Error**） | 不变式「**有层级就必须有父**」⇒ 从路径取**倒数第二段** |
| 3 | 重载歧义 | 编译不过 | 改名 `persistedAt` |

#### 四、⚠️⚠️ 最值钱的发现：**环检测的「方向」我一开始就搞反了**

`checkMove` 的环检测是：
```java
if (newParent != null && moving.path().contains(newParent.path())) { ... CYCLE ... }
```
`TaskPath.contains(other)` = `MaterializedPaths.isAncestorOrSelf(value, other.value)`（**含自身**）
⇒ 语义是「**moving 包含 newParent**」⇒ 即「**新父是我的后代**」。

⚠️ 我第一版写的用例是「把 `/9/12/` 移到 `/9/` 下」并期望它成环 ——
**那根本不是环**（那是把子挂到父下，**正常操作**）⇒ 测试报红，**而实现是对的**。
⇒ 真正的环是「把 `/9/` 移到 `/9/12/` 下」。
⚠️ 与 `MEMORY.md` 5.x「**API 语义猜错**」同族；**若我不做红验证、直接改实现，就会把对的改成错的**。

**红验证**：把环检测的方向**反转**（`newParent.path().contains(moving.path())`）⇒
**用例 57/58/66 三条报红**；复原后复绿、零残留。

#### 五、覆盖：`TaskHierarchyPolicyTest` **19/19 绿**

覆盖 09 §2.3 的用例 **53–66** 中**可纯领域测**的部分：
56 自身 · **57/58/66 环（★ 此前<u>完全测不到</u>）** · 55 跨项目 · 59 移到根 ·
60/61/62 深度上限（**61 是「子树高度也要算」**）· 65 深度增量 · 63 跨类型 · 64 兄弟前缀不误判 ·
`checkAttach` 三条 · `TaskHierarchyCheckResult` 的形态保证 ·
**外加两条「夹具自身的守卫」**（depth 与 path 不一致必须抛；造出的任务不再是 `/0/` 占位）。

⚠️ **覆盖边界（如实写清）**：用例 **53/54**（父任务不存在 / 不可见）**不在本类** ——
它们是「父任务**加载**」的失败路径（走仓储与可见性门面），属集成测试范畴
（`TaskApiIntegrationTest` 已覆盖「父不存在」的 HTTP 形态）。

#### 验证

| 项 | 结果 |
|---|---|
| `TaskHierarchyPolicyTest` | **19/19 绿** |
| 红验证 | 反转环检测方向 ⇒ **57/58/66 报红**；复原后零残留 |
| 后端 `mvn clean install` | **2393 条 / 239 类 / 0 失败**；架构守卫 **254 条 / 0 失败** |

---

### 七十二、补 `TaskLinkPolicyTest` + `TaskAccessPolicyTest`：**M08 的三个「零测试领域服务」至此全部有测试**（2026-10-27）

> 第三十八轮。上轮建好夹具后，「零测试领域服务」变得可做 —— 本轮补齐剩下两个。

#### 一、`TaskLinkPolicyTest`（13/13 绿）—— 09 §2.7 **明确承诺过**（用例 87–92）

| 用例 | 断言 |
|---|---|
| 88 | 需求与任务**不同项目** → `TASK_REQUIREMENT_PROJECT_MISMATCH` |
| 89 | 需求 `projectId` 为 `null`（M07 草稿）→ **同一错误码**（契约刻意合并：对用户的动作都是「换一条需求」） |
| 90 | 需求**不可写** → `TASK_REQUIREMENT_READ_ONLY` |
| 91 | 关联数超上限（21 > 20）→ `TASK_REQUIREMENT_LIMIT_EXCEEDED`；**91b** 恰好 20 → 允许 |
| 92 | 标签不属于该项目 → `TASK_LABEL_NOT_IN_PROJECT`；**92b** 项目下**没有标签**时挂载 → **也拒绝**（M06 不可用返回空 **不是「放行」**）；**92c** 超上限 |

⚠️ **本类专门钉住「判定的顺序」**（它也是契约的一部分、且**可观察**）：
`requireLinkable` 是 **① 数量上限 → ② 项目匹配 → ③ 可写性** ⇒
- 「超限 + 跨项目」抛 **`LIMIT_EXCEEDED`**（不是 `MISMATCH`）；
- 「跨项目 + 不可写」抛 **`MISMATCH`**（不是 `READ_ONLY`）。
⚠️ 若不钉住，调换顺序**没有任何东西会红**，而错误消息会指向另一个字段。

**覆盖边界（如实写清）**：用例 **87**（需求不存在 → `TASK_REQUIREMENT_NOT_FOUND`）**不在本类** ——
实测它在 `TaskLinkCommandService`（**应用层**，门面返回 `Optional.empty()` 时抛），
因为「拿不到快照」是门面的事，规则作用在「**已经拿到快照**之后」。

**红验证**：把「数量上限」检查**挪到项目/可写之后** ⇒ 「超限优先于项目校验」**报红**；复原后复绿。

#### 二、`TaskAccessPolicyTest`（17/17 绿）—— 09 **没有**专属小节，用例按实现语义写

⚠️ 与另两个不同：**09 §2 没给它专属小节**（只在 §12.1 的权限讨论里被提到）
⇒ 本类的用例**按实现的语义写**，每条注明它守的是哪句设计意图（**不编造用例号**）。

本类守两条**「方向错了不会报错、只会静默放行」**的语义：
1. **治理者恒通过**（`canActAs` 的第一项）—— 若不这样：
   ① 租户管理员**看得见、改不了**；② 唯一负责人离职后**任务无人能管**；
   ⇒ 用 `@ParameterizedTest @EnumSource` 对**每一个**角色要求都断言（含 `OWNER`）；
2. **`NONE` 对三档要求都不通过**（`ProjectRole` 等级 0）—— 把未知角色当 `MEMBER` 是**越权**。

外加：等级比较（`OWNER > MEMBER > VIEWER`）、**`VIEWER` 只读**（通过 `VIEWER`、**不通过 `MEMBER`**）、
「≥ 不是 =」、拒绝消息可定位（带「要求 / 实际 / 治理者标记」）。

⚠️ **本轮踩的一个判据坑**：`@EnumSource(ProjectRole.class)` 会把 **`NONE` 本身**也当作「要求」——
而 `NONE.level(0) >= NONE.level(0)` **是 true**（`atLeast` 是 `>=` 不是 `>`）⇒ 一条误报。
**修法**：`@EnumSource(names = {"OWNER","MEMBER","VIEWER"})` 排除它，并**单独记一条**
「要求是 `NONE` 时通过」的边界用例（把语义钉住，而不是假装它不存在）。

**红验证**：去掉 `actor.governor() ||` ⇒ **5 条报红**；复原后复绿、零残留。

#### 验证

| 项 | 结果 |
|---|---|
| `TaskLinkPolicyTest` | **13/13 绿** |
| `TaskAccessPolicyTest` | **17/17 绿** |
| M08 模块全量 | **94 条 / 0 失败**（+30） |
| 红验证 | 两处各已做；零残留 |
| 后端 `mvn clean install` | **2423 条 / 240 类 / 0 失败**；架构守卫 **254 条 / 0 失败** |

✅ **M08 的三个「零测试领域服务」（`TaskAccessPolicy` / `TaskHierarchyPolicy` / `TaskLinkPolicy`）至此全部有测试。**

---

### 七十三、把「零测试领域类」判据**推广到全仓**：查出 12 处 + 建「已知待补 vs 新增漂移」守卫 + 补 M07 状态机（2026-10-27）

> 第三十九轮。上轮在 M08 上试出的判据（「生产类在全仓测试里零提到」）⇒ 本轮**推广**。

#### 一、⚠️⚠️ 宽判据产出 **189 处**（几乎全是噪音）⇒ 必须收窄

第一版：**所有** `domain/**` 下的生产类都要在测试里出现过 ⇒ **189 处**。
⚠️ 其中绝大多数是**值对象 / 枚举 / 错误码 / 异常** —— **不需要**自己的测试。

⇒ 收窄到「**名字里带行为词**」的类（`Policy / Service / Rule / Calculator / Resolver / Checker /
Guard / Matcher / Evaluator / Planner / Strategy / Handler / Validator / Factory / Support`）
—— 这是本仓的**约定**（这些后缀的类都是**放判定的地方**）。
⇒ **12 处**（可人工逐条处理）。

#### 二、新增守卫 `DomainBehaviorTestCoverageGuardTest`

⚠️ **关键设计：把「已知待补」与「新增漂移」<u>分开</u>**。

| 概念 | 处理 |
|---|---|
| **已知待补**（11 处，本轮扫描结果） | **具名**登记进 `KNOWN_PENDING`（**带模块与理由**）⇒ **不报红** |
| **新增漂移**（将来新加的零测试行为类） | **报红** |
| **豁免**（端口等，本就不需测试） | 具名登记进 `EXEMPT`（**必须写理由**） |

⚠️ **为什么这样分**：守卫若因 11 处已知项**持续报红**，它就会被无视
（`MEMORY.md`：「误报的守卫会被删掉」）⇒ **分成两类，守卫才真正可用**。
⚠️ 并加两条**锚点**：`KNOWN_PENDING` **非空**（清空时连断言一起删）+ **只减不增**（`≤ 11`）。

**红验证**：塞一个 `ProbeCoveragePolicy`（有行为词后缀、零测试）⇒
守卫**精确报出** `Task：ProbeCoveragePolicy`；删掉后复绿、零残留。

#### 三、本轮补掉 **1 处**：`RequirementStatusPolicyTest`（19/19 绿）

⚠️ **为什么先补它**：`09-test-plan.md` §2.1 认定它是「**本模块最核心的用例集**」，
并**逐字**写着两句警告 —— 本类**就是为这两句写的**：

| 09 原文 | 本类怎么守 |
|---|---|
| 「**状态机的正确性无法靠 code review 保证 —— 只能靠穷举**」；且**它自己曾把 48 算成 45（漏 3 种）** | **穷举 8×8 = 64 组**，断言「**恰好 16 合法 / 48 非法**」，并与契约声明的 16 条**逐条**比对（**不是只对数字**） |
| `Transition` 是 record ⇒ 默认相等性**包含 `action`** ⇒ `ALLOWED.contains(...)` **永远 false** ⇒ **拒绝所有流转**，且「**这类缺陷的排查成本极高**」 | 断言 `(from,to)` 相等性（`action=null` 也要命中）+ `hashCode` 与 `equals` 一致 + 不同边不相等 |

**红验证**：把 `equals`/`hashCode` 的**重写都撤掉**（回到 record 默认）⇒ **5 失败 + 1 错误**
（`Expecting value to be true but was false` ×3、`Expecting code not to raise a throwable but caught`
—— 正是 09 说的「**拒绝所有流转**」）；复原后复绿。

⚠️ **顺带发现**：单独撤掉 `equals` 会被 **Checkstyle 的 `EqualsHashCode`** 挡住
⇒ **项目的守卫在起作用**（重写 `hashCode` 必须重写 `equals`）。

#### 四、剩余待办（**已具名登记**，不是「悄悄放过」）

`ArchiveTargetPolicy`(M05) / `LoginAttemptPolicy`(M03) / `ProjectCodePolicy`(M06) /
`RequirementAccessPolicy`·`RequirementCodePolicy`·`RequirementCustomFieldValidator`·
`RequirementPriorityValidator`(M07) / `ServerFilePathPolicy`(M10，**路径安全，高危**) /
`TenantCodeUniquenessPolicy`·`TenantOwnershipPolicy`(M01) / `TestCaseLinkPolicy`(M09)
—— **共 11 处**，全部在守卫的 `KNOWN_PENDING` 里带模块与理由。

#### 验证

| 项 | 结果 |
|---|---|
| `RequirementStatusPolicyTest` | **19/19 绿** |
| 新守卫 | **1/1 绿**（红验证已做） |
| 后端 `mvn clean install` | **2443 条 / 242 类 / 0 失败**；架构守卫 **255 条 / 0 失败** |

---

### 七十四、补 `ServerFilePathPolicyTest`（路径安全，17/17 绿）+ 查出**白名单前缀为根时失效**（登记 O-66）（2026-10-27）

> 第四十轮。上轮的待补清单里，`ServerFilePathPolicy`(M10) 标为「**路径安全，高危**」⇒ 本轮先补它。

#### 一、为什么它是「高危」

`00-scope.md` D8 的判据**逐字**写着：
> 「**文件管理的写操作」与「命令执行」是同一个安全等级的两种入口**。」

⇒ 若它被绕过，**命令执行的审计与策略就被绕过了**。

#### 二、`ServerFilePathPolicyTest`（17/17 绿）—— 守 javadoc 里**逐字写明**的三条语义

| # | 语义（javadoc 原文） | 本类怎么守 |
|---|---|---|
| 1 | 「一个空白的白名单最可能意味着**配置漏了**，而『配置漏了就允许一切』是**最坏的失败方向**」 | **null / 空集 / 全空值**三种空白名单都断言**拒绝**（fail-closed） |
| 2 | 「{@code "/tmpfoo".startsWith("/tmp")} 为 {@code true} —— 裸前缀匹配会让 {@code /tmpfoo} 被当成 {@code /tmp} 下的路径」 | 断言 `/tmpfoo` **不**匹配 `/tmp`；且**前缀本身**（`prefix == path`）要允许（少了 `equals` 那半会误拒） |
| 3 | 「让用户因为『多写了一个斜杠』而发现上传被拒，是最没必要的一类故障」 | `/tmp/`、`/tmp///` 都归一到 `/tmp` |

外加：多前缀是「或」、前缀含 `null` 元素不炸（**不能是 500**）、前缀被 `trim`、
**`normalizePrefix` 不会把根削成空串**（否则 `startsWith("")` 放行一切 = **白名单完全失效**）、
与值对象的分工（含 `..` 的路径**在值对象构造时就被拒** —— 白名单看不到它）。

**红验证**：把匹配改成**裸 `startsWith`**（引入明确漏洞）⇒ **4 条报红**（含「相邻目录名不被误放行」）；复原后复绿。

#### 三、✅ 顺带查出一个**行为边界**（已登记 **O-66**）

⚠️ **实测**：前缀配成根 `/` 时，**不匹配任何非根路径**。
- 根因：匹配是 `equals(prefix) || startsWith(prefix + "/")`，而 `normalizePrefix("/")` **仍是 `/`**
  （⚠️ **不能被削成空串** —— 那是**明确的安全事故**）
  ⇒ 判定退化为 `equals("/") || startsWith("//")` ⇒ **任何非根路径都不匹配**。
- ⚠️ **它是对是错取决于设计意图，而 `00-scope.md` / `04-api-contract.md` 都未声明**：
  - 若「配根 = 允许一切」是意图 ⇒ **缺陷**（但**方向是更严**：不会越权，只会「上传全被拒」
    —— **会立刻被发现**，**不是静默风险**）；
  - 若「根不该当白名单前缀」是意图 ⇒ **现状正确**。
- ⇒ **测试已按现状钉住**（`根前缀不匹配非根路径`），**不假装它对或错**；
  登记 **O-66** 待拍板（推荐「保持现状 + 在 `00-scope.md` 写明前缀不得为根」）。

#### 四、守卫的待补清单 **11 → 10**

`ServerFilePathPolicy` 已补 ⇒ 从 `KNOWN_PENDING` 移除，锚点收紧为 `≤ 10`。

#### 验证

| 项 | 结果 |
|---|---|
| `ServerFilePathPolicyTest` | **17/17 绿** |
| 红验证 | 改裸 `startsWith` ⇒ **4 条报红**；零残留 |
| 守卫 | **1/1 绿**（待补清单 11 → 10） |
| 后端 `mvn clean install` | **2460 条 / 243 类 / 0 失败**；架构守卫 **255 条 / 0 失败** |

---

### 七十五、补 `TestCaseLinkPolicyTest` + `RequirementCodePolicyTest`：待补清单 **11 → 8**（2026-10-27）

> 第四十一轮。继续按「已知待补清单」逐个补（上轮清了 `ServerFilePathPolicy`）。

#### 一、`TestCaseLinkPolicyTest`（8/8 绿）—— 与 M08 的 `TaskLinkPolicy` **同型**

守 javadoc 里**两条「容易被合并/简化」的设计论证**：

| 论证（javadoc 原文） | 本类怎么守 |
|---|---|
| 「**两个判定不能合并**」：{@code isRequirementWritable} **完全不看项目** —— 一条在**别的项目**里状态健康的 `ACTIVE` 需求它会返回 `true`；**合并后用户会看到「目标不可写」而真实原因是「跨项目」** | 断言本类**公开方法里没有 `writable`/`archived` 之类的判定**（一旦出现，就是「两个判定被合并」的信号） |
| 「**不得用快照的 `status` 自己判终态**」（`isTaskWritable` 的 fail-closed 是 `status` 表达不了的） | 断言两个错误码**分工不同**（`CROSS_PROJECT` ≠ `TARGET_NOT_WRITABLE`） |

外加：`isSameProject` 与 `requireSameProject` **同语义**（否则「先查快照就拒绝」的优化会与最终校验不一致）、
大数值按 `==` 判、**本类是纯函数（零实例字段）**、`CROSS_PROJECT` 的 HTTP 是 **409**。

⚠️ 顺带在用例里记下上轮纠出的口径：**09 曾写 400，契约是 409**（已回写 09）。

**红验证**：把 `requireSameProject` 的判定改成 `if (false)`（**静默放行跨项目**）⇒ **2 条报红**；复原后复绿。

#### 二、`RequirementCodePolicyTest`（11/11 绿）—— 桩端口，不着库

守 javadoc 里**逐字**写的边界：

| # | javadoc 原文 | 本类怎么守 |
|---|---|---|
| 1 | 格式「与 M06 的 `ProjectCode` **完全一致**」（`^[A-Z][A-Z0-9]{1,9}$`、`MAX_LENGTH = 10`） | 生成**前 200 个**编码，逐个断言**能被 `RequirementCode` 接受**（⚠️ 生成器与值对象是**两处**，不一致时只在**运行时**才炸） |
| 2 | 「序号零填充宽度（不足补零，**超过不截断**）」 | `1 → REQ000001`、`42 → REQ000042`（javadoc 的示例）、**`1234567 → REQ1234567`（不截断）** |
| 3 | 「`MAX_LENGTH` 与库层 `varchar(16)` 都还有余量 —— **这是一个已知的边界，不是静默截断**」 | `1000000 → 长度 10`（**恰好等于上限**）；`10000000 → 长度 11 ⇒ 值对象抛**（把「炸在哪里」钉住） |
| 4 | 序号**按租户独立**（端口契约） | 两租户各自从 1 开始；断言端口调用带了正确的 `tenantId` |
| 5 | 参考实现是 `INSERT ... ON CONFLICT ... RETURNING next_seq`（D48） | 断言**端口调用次数 = 生成次数**（**不缓存** —— 缓存会让两个节点拿到同一序号） |

**红验证**：把生成改成 `.substring(0, 6)`（**截断** —— javadoc 明确禁止）⇒ **3 条报红**；复原后复绿。

#### 三、⚠️ 本轮自己犯的两个错（都当场修了）

| # | 错 | 修 |
|---|---|---|
| 1 | 写了一段**无意义的占位断言**（`assertThat(...).isNull()` 里套 `null ? null : null`）—— 那是「凑数」 | **立刻删掉**（`MEMORY.md`：不做假测试） |
| 2 | 改守卫的待补清单时用字符串替换删行，**没匹配上**（`TestCaseLinkPolicy` 那行还在）⇒ 守卫报红（实际 9 条 vs 锚点 8）| ⚠️ 守卫**正常工作**（帮我发现没删净）；改用**位置替换**删行 |

#### 四、待补清单 **11 → 8**

已清：`ServerFilePathPolicy`(上轮)、`TestCaseLinkPolicy`、`RequirementCodePolicy`。
剩余 **8 处**：`ArchiveTargetPolicy`(M05) / `LoginAttemptPolicy`(M03) / `ProjectCodePolicy`(M06) /
`RequirementAccessPolicy`·`RequirementCustomFieldValidator`·`RequirementPriorityValidator`(M07) /
`TenantCodeUniquenessPolicy`·`TenantOwnershipPolicy`(M01)。锚点收紧为 `≤ 8`。

#### 验证

| 项 | 结果 |
|---|---|
| `TestCaseLinkPolicyTest` | **8/8 绿** |
| `RequirementCodePolicyTest` | **11/11 绿** |
| 红验证 | 两处各已做；零残留 |
| 守卫 | **1/1 绿**（清单 8 条 / 锚点 ≤8） |
| 后端 `mvn clean install` | **2479 条 / 245 类 / 0 失败**；架构守卫 **255 条 / 0 失败** |

---

### 七十六、补 `ArchiveTargetPolicyTest`：**「任意文件写入漏洞」的唯一防线此前零测试**（2026-10-27）

> 第四十二轮。待补清单里 `ArchiveTargetPolicy`(M05 Audit) 的 javadoc **第一句**就是
> 「**本类存在的唯一理由是安全**……没有这道校验，`POST /archive-batches` 就是一个
> **任意文件写入漏洞**」⇒ 本轮优先补它。

#### 一、它守的是什么（javadoc 逐字）

> 「{@code targetUri} 由调用方给出……服务端**必须**校验它落在配置的归档根目录之内。
> 没有这道校验，`POST /archive-batches` 就是一个**任意文件写入漏洞**：调用方可以把审计导到任意路径。」

⚠️ 且它**有两个调用点**（javadoc 原文）：
**应用服务在「建批次之前」先校验**（给出 400，而不是先建一条必然 FAILED 的批次再报错），
**适配器在「真正写文件之前」再校验一次**（纵深防御）——
「两处必须用同一套规则，否则会出现『**预检通过、实际写出根目录**』的错位」。

#### 二、`ArchiveTargetPolicyTest`（17/17 绿）

| 组 | 覆盖 |
|---|---|
| **越界必须拒** | `..` 逃逸 / **相邻目录名**（`/rootfoo` 不匹配根 `/root` —— ⚠️ 裸 `startsWith(String)` 会误放行，`Path.startsWith` 按**路径段**比才对）/ 无关绝对路径；根目录**本身**与多层子目录**允许** |
| **相对路径** | 「**基本都会被拒**」—— javadoc：「相对路径的含义随启动目录变化，而归档目标一旦写错，数据就落到了无人看管的位置」⇒ **被拒是有意的** |
| **三种写法** | `file:` URI / 裸路径；`file:` 前缀但 URI 非法 → `AUDIT_ARCHIVE_TARGET_INVALID`（**不是 500**） |
| **空值** | `targetUri` null/空白 → 拒绝（**不是 NPE**）；根目录 null/空白 → **构造时**就拒 |
| **`resolveFile`** | 文件名 = `<目录>/<分区名>.csv`（javadoc：「『目标目录』是环境信息，『文件名』是数据身份，后者**不该由请求方决定**」）；**自证不变式**（不依赖调用方记得先调 `resolveDirectory`）；分区名 `../escape` **在值对象就被卡死**（第一道防线） |
| **根目录规范化** | 含 `..` 时构造即 `normalize()` —— 否则「预检通过、实际写出根目录」的错位 |

**红验证**：把 `requireInsideRoot` 的判定改成 `if (false)`（= **引入那个漏洞**）⇒
**5 条报红**；复原后复绿、零残留。

#### 三、⚠️ 本轮踩的两个坑（都当场修）

| # | 坑 | 修 |
|---|---|---|
| 1 | 我写了一条**凑数的用例**（`assertThat(方法集合).isNotEmpty()` —— 无意义的断言，只为「记录已知局限」） | **删掉**，把局限写进**类注释**（那里才合适）；`MEMORY.md`：不做假测试 |
| 2 | 用例里手写 `"file://" + path` ⇒ **在 Windows 上抛** `IllegalArgumentException: Illegal character in authority`（`file://C:/...` 的 authority 段非法） | 改用**平台自己的** `Path.toUri()`（产出 `file:///C:/...`）⇒ 用例**平台无关** |

⚠️ 第 2 条是「**假设了 Unix 形态**」的典型 —— 与 `MEMORY.md` 的「跨平台路径」同族。

#### 四、待补清单 **8 → 7**

剩余：`LoginAttemptPolicy`(M03) / `ProjectCodePolicy`(M06) / `RequirementAccessPolicy`·
`RequirementCustomFieldValidator`·`RequirementPriorityValidator`(M07) /
`TenantCodeUniquenessPolicy`·`TenantOwnershipPolicy`(M01)。锚点收紧为 `≤ 7`。

#### 验证

| 项 | 结果 |
|---|---|
| `ArchiveTargetPolicyTest` | **17/17 绿** |
| 红验证 | 去掉越界校验 ⇒ **5 条报红**；零残留 |
| 守卫 | **1/1 绿**（清单 7 条 / 锚点 ≤7） |
| 后端 `mvn clean install` | **2496 条 / 246 类 / 0 失败**；架构守卫 **255 条 / 0 失败** |

---

### 七十七、补 `RequirementAccessPolicyTest`（16/16 绿）：待补清单 **7 → 6**（2026-10-27）

> 第四十三轮。`RequirementAccessPolicy`(M07) 与已做的 `TaskAccessPolicy`(M08) **同构**
> ⇒ 照同一结构写，但**额外守住 M07 特有的三条**。

#### 一、共有的两条（与 M08 同一论证）

| 语义 | 怎么守 |
|---|---|
| **治理者恒通过** —— javadoc：「否则会有两处死锁 —— **租户管理员看得见、改不了**；以及**唯一负责人离职后需求无人能管**」 | `@ParameterizedTest @EnumSource` 对**每一个**角色要求都断言（含 `OWNER`）；治理者 + `NONE` 也通过 |
| **未知角色一律 `NONE`**（决策 D40，fail-closed）—— 「若 M06 将来加了 `GUEST`，把它当作 `MEMBER` 会**越权**」 | 三档要求（`OWNER`/`MEMBER`/`VIEWER`）都断言**不通过**；**单独记一条**「要求本身是 `NONE` 时通过」（`atLeast` 是 `>=` 不是 `>`，与 M08 实测一致） |

#### 二、M07 特有的三条（本类的价值所在）

| # | javadoc 原文 | 本类怎么守 |
|---|---|---|
| 1 | 「**本类不做可见性判定**——可见性由 M06 的 `ProjectVisibilityFacade` 决定（决策 D2）」 | 断言公开方法里**没有 `visib`/`readable`/`canview`** —— 一旦出现就是**职责越界**（会绕过 M06 的 ORG 维度） |
| 2 | 「角色判定必须排在可见性**之后**：否则会**泄露『这个需求存在』**（非成员会收到『角色不足』而不是 404）」 | 断言拒绝消息**只讲角色层面**、**不含需求 id / 标题**（那才是泄露） |
| 3 | 「**唯一的例外是四眼原则**（`RequirementReviewPolicy`）—— **治理者不豁免内控规则**」 | 断言四眼判定**在另一个类里**，且本类**没有** `review`/`approve`/`reject` 方法 —— 合并会让治理者绕过四眼 |

**红验证**：去掉 `actor.governor() ||` ⇒ **5 条报红**；复原后复绿、零残留。

#### 三、待补清单 **7 → 6**

剩余：`LoginAttemptPolicy`(M03) / `ProjectCodePolicy`(M06) /
`RequirementCustomFieldValidator`·`RequirementPriorityValidator`(M07) /
`TenantCodeUniquenessPolicy`·`TenantOwnershipPolicy`(M01)。锚点收紧为 `≤ 6`。

#### 验证

| 项 | 结果 |
|---|---|
| `RequirementAccessPolicyTest` | **16/16 绿** |
| 红验证 | 去掉治理者恒通过 ⇒ **5 条报红**；零残留 |
| 守卫 | **1/1 绿**（清单 6 条 / 锚点 ≤6） |
| 后端 `mvn clean install` | **2512 条 / 247 类 / 0 失败**；架构守卫 **255 条 / 0 失败** |

---

### 七十八、补齐 Nexora_Tenant 两项领域策略测试，待补清单 6 → 4（2026-10-27）

依据根计划 §49（Domain / Policy 单元测试）及 `docs/modules/Nexora_Tenant/09-test-plan.md` §2.3，
收尾此前中断的两项测试。本轮未改变生产业务逻辑、API、数据库或前端行为。

| 新增测试 | 本次结果 | 核心断言 |
|---|---|---|
| `TenantOwnershipPolicyTest` | 8 条通过 | 所有者数量 0/1 拒绝、2 允许；不减少所有者时不查库；按传入租户查询；构造非空约束 |
| `TenantCodeUniquenessPolicyTest` | 5 条通过 | 编码占用拒绝/未占用允许；逐次使用正确编码；仓储异常不静默放行；构造非空约束 |

错误注入验证：删除所有者策略提前返回分支后，3 条测试因异常报错；
反转 `existsByCode` 判定后，3 条断言失败。两处生产文件已恢复且与 Git 基线无差异；恢复后重新构建通过。
这证明上述变异被捕获，不代表全部错误形态或数据库并发均已覆盖。独立只读审查未发现阻塞问题。

同步 `DomainBehaviorTestCoverageGuardTest`：删除两项 Tenant 待补记录，上限收紧为 4；
明确其类名文本匹配只是人工复核线索，不能证明覆盖率（注释、字符串及守卫清单自身都可能命中）。
剩余候选：`LoginAttemptPolicy`、`ProjectCodePolicy`、`RequirementCustomFieldValidator`、`RequirementPriorityValidator`。
同步 Nexora_Tenant 测试计划中的实现对照，不将整个模块标记为完成。

#### 本次实际验证

命令（均设置 `JAVA_HOME=E:/Jdk/jdk21`，使用 `-f backend/pom.xml`）：
- `mvn -B -pl modules/Nexora_Tenant clean test`：成功；错误注入后再以 `-o` 重跑恢复验证，37 条全通过。
- `mvn -o -B -pl modules/Nexora_Tenant test -Dtest=TenantOwnershipPolicyTest,TenantCodeUniquenessPolicyTest`：用于错误注入，预期失败（3 failures + 3 errors）。
- `mvn -o -B clean install`：后端 26 个 reactor 项全部成功，Checkstyle 0 违规。
- `git diff --check`：通过；生产策略文件 `git diff --exit-code`：通过，无变异残留。

统计口径：仅汇总本次 clean 后 `target/surefire-reports/TEST-*.xml` 的 tests / failures / errors / skipped，
共 249 份 XML；tests=2525，failures=0，errors=0，skipped=5，即 2520 条通过。
其中 Nexora_Tenant 37 条通过，Nexora_App 255 条通过（含架构检查及其他默认测试，不把它们统称纯架构规则）。
5 条跳过来自 `S3CompatibleStorageProviderIntegrationTest`，原因是未设置 `nexora.test.storage.endpoint`。

验证边界：默认 `integration` 标签组被排除；本轮未执行数据库并发/隔离验证、前端构建或浏览器联调。
Maven 模型警告及 Mockito 动态 agent 警告仍存在；首轮在线命令还出现外部仓库 metadata 401/证书警告，
未影响构建。本轮使用既有仓库实现与设计即可确定规则，没有新增技术选型，也没有声称进行过联网研究。

---

### 七十九、Nexora_IAM 登录锁定策略边界补测，待补清单 4 → 3（2026-10-27）

依据根计划 §49 和 Nexora_IAM/09-test-plan.md §2.5，新增 `LoginAttemptPolicyTest`（参数化展开13条），
增强已有 `UserTest`（现9条）。此前已有聚合锁定/到期测试，不能描述为“登录锁定完全零覆盖”。
本轮没有改变生产规则、API、数据库或前端；保留上轮 Tenant 改动。

- 策略：非正阈值、空/零/负时长拒绝；配置值与纳秒精度保留；阈值1/3/5/int上界；阈值前不锁、恰好及超过阈值锁；判定本身不累计状态。
- 聚合：逐次断言前4次不锁、第5次才锁及实际计数；锁定时长落在调用前后时间加配置时长的区间；到期测试以 `rehydrate` 代替短暂 `Thread.sleep`；成功及手动解锁清零。
- 区分生产调用：`AuthCommandService` 仅读策略参数，真正判定在 `User.recordLoginFailure`；不把 `shouldLock` 单测当生产入口接线证明。
- 同步测试计划中“达阈值返回锁定时长”的不准确描述：`shouldLock` 返回布尔值，时长由访问器单独返回。
- 待补清单删除 LoginAttemptPolicy，上限收紧≤3；剩余 ProjectCodePolicy、RequirementCustomFieldValidator、RequirementPriorityValidator。清单仅为人工复核线索，不代表全仓覆盖率。

#### 错误注入与执行

将策略和聚合的 `>=` 临时改成 `>`，编译成功后运行两类：策略6 failures，聚合1 failure + 1 error，合计8条报红。
恢复后 `git diff --exit-code -- backend/modules/Nexora_IAM/src/main/java` 无差异；
`JAVA_HOME=E:/Jdk/jdk21 mvn -o -B -f backend/pom.xml -pl modules/Nexora_IAM clean test`：64条通过，0失败/错误/跳过。
独立只读审查未发现阻塞性问题。

已执行后端默认 `clean install`，测试阶段完成；按本次 clean 后250份 Surefire XML 汇总，
tests=2539、failures=0、errors=0、skipped=5，即2534条通过；IAM64、App255。
5条跳过仍为未配置endpoint的S3实测。后台任务终态输出未能取回，不仅凭XML声称该次install最终退出成功；
另行执行 `install -DskipTests`：26个reactor项目全部SUCCESS，最终BUILD SUCCESS，Checkstyle 0违规；
日志 `outputs/iam-install-2026-10-27.log`。不将跳过测试的安装当作测试通过证据。
默认integration组被排除，未执行前端构建、真实浏览器或跨请求计数持久化验证。

#### 高优先级后续验证：错误登录计数是否随异常回滚

静态链路：AuthCommandService.login的@Transactional内 `save(user)` 后抛NexoraException(RuntimeException)。
UserRepositoryImpl.save没有独立事务；未发现全局回滚特例。审计独立事务只保护审计，不保护用户计数。
这构成待实测风险，尚不能写成已确认缺陷或已修复。已有API测试外层@Transactional且只断言401，不证明最终提交。
下一步用既有本地测试库、无外层测试事务、独立请求/服务代理及独立回读，验证前N−1次401、第N次423和库中计数/状态。
不要直接对全部NexoraException取消回滚；需要先确认实际事务管理器和更新行数。

官方核实来源（本轮已读取）：
https://docs.spring.io/spring-framework/reference/data-access/transaction/declarative/rolling-back.html
页面明确RuntimeException默认回滚，并支持精确类型的rollbackFor/noRollbackFor；框架事实不替代本项目集成实测。

---

### 八十、Nexora_IAM 错误登录计数回滚修复与改动收益审查（2026-10-28）

承接七十九的待实测风险，先用无外层测试事务的真实服务代理、MockMvc及独立JDBC回读复现：
错误密码返回401，但库中失败次数仍为0。有效复现运行3条，2 failures、0 errors；
早期夹具BIGINT参数类型错误不计入缺陷复现证据。

#### 最小修复与五条专项验证

- `AuthCommandService.login` 仅对私有 `LoginRejectedException` 设置精确类型 `noRollbackFor`；
  错误密码及锁定的正常拒绝可提交计数。未扩大为全部业务异常不回滚，HTTP错误码、领域阈值、配置默认值不变。
- 新增 `AuthLoginFailurePersistenceIntegrationTest`：401后计数提交、阈值423后锁定提交且锁定期再请求不变、
  同错误码普通业务异常回滚、save后未预期运行时异常回滚、禁用账号不变，共5条通过。
  前三类HTTP场景经MockMvc，两条故障用例直接调服务事务代理；每次结束后独立回读。
- 复用现有本地 `nexora_test`，只前后清理专用租户，未启动新基础设施。
- 最终命名后的专项重跑：`-pl Nexora_App -Dtest=AuthLoginFailurePersistenceIntegrationTest
  -Dnexora.test.excludedGroups= -Dgroups=integration -Dnexora.test.datasource=local test`，5条全绿，BUILD SUCCESS；
  日志 `outputs/iam-login-persistence-delivery.log`。
- 同步IAM设计§7.1与测试计划§3.1/§3.5.1，明确提交类测试不得使用外层回滚事务。

#### 用户要求“有利则合并、有弊保留原版”的审查结论

保留Tenant两策略补测、LoginAttemptPolicy补测及登录精确事务修复：前者不改生产规则，后者修复已复现缺陷。
未原样接受两处测试问题：UserTest恢复原有ACTIVE失败后成功场景，与锁定到期后成功场景参数化并存；
文本引用守卫排除自身源文件，补临时目录负向自测，避免清单登记被误算作测试引用。
没有更改锁定规则来迎合测试，也没有批量还原已验证有益工作。
守卫红验证：临时撤掉自身排除条件后，2条中1条失败（期望false、实际true，编译与运行均完成），
随后恢复条件；以恢复后的重跑结果为交付依据。

#### 回归证据与范围

- 修复后默认后端 `JAVA_HOME=E:/Jdk/jdk21 mvn -o -B -f backend/pom.xml clean install`：
  26个reactor项目全部SUCCESS，BUILD SUCCESS；日志 `outputs/iam-login-fix-regression.log`。
  以该次clean结束时250份Surefire XML求和：tests2539、failures0、errors0、skipped5，即2534通过；App255。
  5条跳过是未配置endpoint的S3实测。该轮在上述两个测试审查修正之前，不伪称最终源码的重新全量回归。
- 两处测试修正后，IAM模块65条（User10、LoginAttemptPolicy13）通过；文本引用守卫2条通过，
  均BUILD SUCCESS；红验证恢复后守卫再次2条通过。日志 `outputs/iam-review-unit.log`、
  `outputs/domain-guard-review.log`、`outputs/domain-guard-restored.log`。
- 专项integration与默认回归分开记录，不把重复执行混算为覆盖率或全链路验收。
- 独立只读审查未发现登录修复阻塞项。未运行完整集成组、前端构建或真实浏览器联调。
- 事务仍为REQUIRED：不保证外层回滚、rollback-only、数据库提交失败或并发原子累加；
  IllegalStateException故障注入不等同数据库断连测试。墙钟区间断言存在系统时间回拨的已知局限，
  本次不为此改生产时间API。无数据库迁移或前端行为变更。
- 官方机制依据沿用已核实的Spring回滚文档；本次没有声称采用未经核实的GitHub实现。

#### 本地整合提交（未推送远端）

- `4b1425d`：Tenant两项策略测试及对应实现说明。
- `f244fdf`：IAM登录拒绝计数事务修复、单元/专项集成验证及契约边界文档。
- `d839107`：文本引用守卫自身排除、负向自测及待补清单收紧。
- 构建日志与HTML交付摘要保留在本地outputs，不纳入业务源码提交。

---

### 八十一、Nexora_Project 编码策略直接补测与测试计划时效性修正（2026-10-28）

依据根工程计划§49，先核实剩余三项策略线索，不以类名未出现判定零覆盖。
`ProjectLifecyclePolicyTest` 已覆盖编码值对象格式与归一；本轮补的是 `ProjectCodePolicy`
的委托和仓储查重判定，不重复声称此前完全零覆盖。不扩展两项Requirement校验器。

#### 实现与边界

- 新增 `ProjectCodePolicyTest`（参数化展开13条）：归一不做格式校验，parse委托值对象，
  非法输入保留错误码且不查仓储；占用拒绝/未占用放行、创建排除ID为null、非null排除ID透传，
  且排除后仍按仓储结果决定；相同编码按不同租户查询、同租户不同编码逐次查询、仓储故障原样传播。
- 当前生产创建入口传null；非null用例只验证已有策略API，不代表允许修改不可变项目编码。
  Mockito入参验证不证明SQL租户隔离或排除自身SQL，应用层查重不保证并发唯一性。
- 修正项目09测试计划§2.3旧用例43/50及对应论证：旧稿要求拒绝小写和首尾空白，
  与现有ProjectCode/ProjectCodePolicy、既有测试、02领域模型及04 API的归一约定相反。
  以现代码与契约为依据同步文档，生产行为保持不变。
- 待补清单删除ProjectCodePolicy，上限3→2；剩余RequirementCustomFieldValidator、RequirementPriorityValidator。
  该守卫仍是类名引用启发式，不是覆盖率工具。

#### 测试有效性

- 首跑13条全通过；反转existsByCode条件后13条中6 failures、0 errors；
  恢复条件但丢弃excludeProjectId参数后2 failures、0 errors。两次均编译成功并实际执行，
  不把编译失败当作有效红验证。
- 恢复后 `git diff --exit-code -- backend/modules/Nexora_Project/src/main/java` 无差异，
  `JAVA_HOME=E:/Jdk/jdk21 mvn -o -B -f backend/pom.xml -pl modules/Nexora_Project clean install`
  BUILD SUCCESS；项目模块138条、0失败/错误/跳过，其中新增策略13条。
  日志 `outputs/project-code-policy-restored.log`；两项错误注入日志分别为red-inversion/red-exclusion。
- 独立只读审查未发现阻塞项；未为测试改变生产代码、数据库、API或前端行为。
  此处规则与API可由仓内源码及既有契约确定，本轮未遇需新选型的技术机制，未声称联网研究。
- 安装恢复后的Project后，再执行 `-pl Nexora_App clean test`（不使用groups或单类过滤）：
  BUILD SUCCESS；本次48份XML合计256条、0失败/错误/跳过，包含ProjectArchitectureTest12条、
  文本引用守卫2条。日志 `outputs/project-code-policy-app-regression.log`。
  项目11份XML合计138条，与应用报告分别统计，不把全仓旧报告相加声称全模块回归。
- `git diff --check` 通过；未执行后端全reactor、integration组、前端构建或浏览器联调：
  本轮只有项目单元测试、守卫清单与文档变更，已验证对应模块及应用默认架构门禁。
  未新增依赖或基础设施，既有编译参数废弃/Mockito动态agent警告未在本轮扩范围处理。

---

### 八十二、Nexora_Requirement 优先级字典纯判定直接补测（2026-10-28）

承接八十一，按根工程计划§49推进剩余领域行为测试。先核实优先级值对象、写入口、
M04字典快照及适配器边界；本轮仅补 `RequirementPriorityValidator` 的纯判定断言，
不把省略priority的API成功用例当作字典校验的覆盖证明，不扩展自定义字段校验器。

#### 实现与有效性

- 新增 `RequirementPriorityValidatorTest`，参数化展开12条：null优先级允许；非null时null/空字典拒绝；
  null元素/null编码不误放行、不产生空指针；匹配在末尾仍通过；code匹配而非label/value；
  大小写和前缀不等价；格式合法的自定义编码按当前字典判定；同实例逐次使用当前输入，不缓存旧结果。
- 初跑12条全绿。临时将 `item.code()` 改成 `item.label()`，编译成功并执行12条：
  4 failures、1 error、0 skipped，能发现合法编码误拒及同标签错误编码误放行。
  日志 `outputs/requirement-priority-red-label.log`；随后恢复code，生产源码与Git基线无差异。
  本次没有穷举所有变异，不把编译失败或正常产品缺陷与有意错误注入混淆。
- `DomainBehaviorTestCoverageGuardTest` 删除本项，上限2→1，仅剩 `RequirementCustomFieldValidator`。
  清单只是人工复核的引用线索，不等于全仓覆盖率。独立只读审查未发现阻塞项。
- 同步需求09 §2.6.1：只验证纯成员判定；503是应用/适配器责任，纯校验器收到null列表仍是400非法优先级。

#### 保留的边界与验证状态

- 所有字典夹具为启用项。M04返回包含停用项，当前M07按code存在判定；停用项能否新写入待契约明确，
  不在本轮固化新规则。Facade存在但items运行异常的503分类需独立故障实测，本轮不声称已修复。
- 不验证字典租户加载、平台回落、历史读降级或真实数据库写入。未新增依赖、基础设施、API或数据库迁移，
  生产业务行为保持原版。既有源码与契约足以确认本轮机制，没有声称进行新的联网/GitHub方案研究。
- 恢复后执行 `JAVA_HOME=E:/Jdk/jdk21 mvn -o -B -f backend/pom.xml -pl modules/Nexora_Requirement clean install`：
  BUILD SUCCESS，8份本次Surefire XML合计78条、0失败/错误/跳过，含新增优先级12条；恢复后的jar已安装。
  日志 `outputs/requirement-priority-restored.log`。生产目录 `git diff --exit-code` 无差异。
- 安装恢复后的需求模块后，执行 `JAVA_HOME=E:/Jdk/jdk21 mvn -o -B -f backend/pom.xml -pl Nexora_App clean test`，
  未使用groups或单类过滤：BUILD SUCCESS；48份本次XML合计256条、0失败/错误/跳过，
  含RequirementArchitectureTest10条（纯ArchUnit规则确实执行）、领域测试引用守卫2条。
  日志 `outputs/requirement-priority-app-regression.log`。需求与应用报告分别统计，不混算全仓旧报告。
- `git diff --check` 通过。未执行全reactor、完整integration组、前端构建或浏览器联调：
  本轮只变更测试、守卫清单和文档，已验证对应模块及应用默认架构门禁；不将此称为全链路验收。
  既有编译参数废弃、Mockito动态agent及LF/CRLF提示未阻断验证，不在本轮扩大处理。
- 验证通过后按一个逻辑工作包提交到本地，未推送远端。日志与HTML摘要保留在outputs，不纳入源码提交。

---

### 八十三、Nexora_Requirement 自定义字段纯判定补测与历史待补通道收口（2026-10-28）

依据根工程计划§49，核实最后一项领域行为待补线索。现生产、01 §9、02 §9.7要求string/text凭据形态拒绝，
而09用例97写“不做”；已先询问，用户明确选择“保留现实现并同步文档”。据此修正用例97，
不更改生产规则，不把文档冲突自动当成用户允许重定业务规则。

#### 改动范围

- 新增 `RequirementCustomFieldValidatorTest`：参数化展开58条，初跑及审查强化后均通过。
  覆盖字段定义归属、null定义/标识过滤、未知字段、启用必填、停用必填豁免与非空写拒绝、
  4096长度边界、类型正反例、小数双/单边界、选项两种结构与坏配置拒绝、多选每项合法性、
  引用正数格式/租户主键透传/正确端口/false与异常路径、合成凭据形态拒绝。
- 安全断言不只检查“错误不含完整输入”，而是固定安全消息与无cause，防止只回显令牌正文也假绿；
  引用false/异常用例同样检查精确端口调用。独立只读审查后上述问题已修正，无新增阻塞项。
- `DomainBehaviorTestCoverageGuardTest` 清单1→0，删除历史待补放行通道和非空断言；
  自身引用负向自测改为独立样本名，不再依赖清单首项。仍是文本引用启发式，不代表覆盖率100%。
- 需求09新增§2.6.2，记录已测和未测边界。没有新增依赖、API、迁移或前端行为。

#### 不扩大处理的边界

- `RequirementCustomFieldService.validateValues`空/null集合提前return；M04实际只遍历传入键，
  不能凭“含必填”Javadoc断言缺失必填也受保护。需独立入口与事务实测、明确必填和清空优先关系，
  本轮只记录风险，不擅改生产或声称修复。
- 不固化坏decimal validation的放行、重复定义优先级；server分支的拒绝按现状断言，
  不重复其过期注释“M10未交付”，也不擅自接线。端口参数测试不证明真实数据库租户隔离。
- 不验证整体替换落库、依赖503、读降级、默认值注入或原子事务回滚。涉及的Java/JSON解析机制
  本轮均由现有实现与实际测试确认，未遇新技术选型，不声称新的联网/GitHub方案研究。

#### 验证进展

- 初跑及审查后日志：`outputs/requirement-custom-field-initial.log`、`requirement-custom-field-reviewed.log`，
  均58条、0失败/错误/跳过、BUILD SUCCESS。
- 三轮单独可编译变异：关闭必填拒绝→1 failure；关闭敏感形态拒绝→14 failures；
  在安全错误消息追加合成输入→14 failures；均执行58条、0 errors/跳过。
  日志分别为 `requirement-custom-field-red-required.log`、`red-sensitive.log`、`red-echo.log`。
  全部撤销后生产目录 `git diff --exit-code` 无差异；不是编译失败，也不是新增待修产品缺陷。
- 全部恢复后执行 `JAVA_HOME=E:/Jdk/jdk21 mvn -o -B -f backend/pom.xml -pl modules/Nexora_Requirement clean install`：
  BUILD SUCCESS；本次9份Surefire XML合计136条、0失败/错误/跳过，含新增校验器58条；恢复后的jar已安装。
  日志 `outputs/requirement-custom-field-restored.log`。
- 安装恢复jar后执行 `JAVA_HOME=E:/Jdk/jdk21 mvn -o -B -f backend/pom.xml -pl Nexora_App clean test`，
  未使用groups/单类过滤：BUILD SUCCESS；本次48份XML合计256条、0失败/错误/跳过，
  含RequirementArchitectureTest10条、领域引用守卫2条，纯ArchUnit确实执行。
  日志 `outputs/requirement-custom-field-app-regression.log`。模块与应用分别统计，不加全仓历史报告。
- `git diff --check`通过；未运行全reactor、完整integration组、前端构建或浏览器联调，
  本轮仅测试、守卫和文档变更，不将门禁通过称为全链路验收。既有编译参数/Mockito/LF提示不扩改。
- 验证通过后仅本地提交，不推送远端；日志与HTML保留outputs，不纳入业务源码。

---

### 八十四、自定义字段「空集合 = 不修改」语义修正（M06 + M07，2026-10-28）

承接八十三留下的待核实项：`RequirementCustomFieldService.validateValues` 对空集合提前返回。
本轮先用真实数据库、真实入口取证，再由用户确认业务方向，最后改动生产并补两端回归。

#### 取证（改前）

- 临时探针（已删除）在 `nexora_test` 真实库上调用 `validateValues`：
  存在**启用且必填**的 requirement 字段时，`null` 与 `{}` 均**不抛异常**；
  同一字段传空白值 `" "` 正常抛 `REQUIREMENT_CUSTOM_FIELD_REQUIRED`。
- 缺口有两层：应用层早退**绕过必填**；即便透传，M04 的 `replaceValues` 会**先删除该对象全部取值**再插入，
  因此「提交空表单」等于「清空全部 + 跳过校验」。04 §8.2 的错误表却写着「必填未提供 → 400」。
- 用户决策：**空集合允许通过，但不能清空全部取值**；M06 与 M07 **两侧一起改**。

#### 改动

- M07 `RequirementCustomFieldService#replaceValues`：`values` 为 `null`/空时直接返回——
  不写 M04、不推进 `version`、不触发必填校验。要清空某字段须提交该字段的空白值，仍受必填与类型校验约束。
- M06 `ProjectCustomFieldService#replaceValues`：同一语义，避免同一前端组件在两条业务线上表现不一致。
- 同步口径：需求 04 §8.2 与 09 用例 96（原写「空 map 表示清空」）、项目 04 §7.2 与 09 用例 165a；
  以及两处控制器、请求 DTO、命令 record 的 javadoc。
- 未改动 M04 的 `replaceValues` 整体替换实现本身：它是通用机制，语义由调用方决定；
  本次只在两个业务入口收窄「空集合」的含义。

#### 验证

- 新增集成回归 7 条（需求 4、项目 3），断言的是**真实库副作用**：
  空集合后取值仍在且 `version` 未变；显式空白值仍被必填拒绝且无副作用；非空集合仍是整体替换（未提交项被清空、`version` +1）。
  鉴权链路用 `@MockitoBean` 固定，仓储与 M04 门面均为真实实现。
- 反向验证：分别撤掉两个入口的空集合分支后重装再跑——需求 4 条中 **2 failures**、项目 3 条中 **1 failure**，
  均编译通过并执行；恢复后 7 条全绿，`grep "false &&"` 无残留。
- 恢复后安装 `modules/Nexora_Requirement,modules/Nexora_Project`：BUILD SUCCESS，需求模块 136 条全绿
  （`outputs/custom-field-empty-restored-install.log`）。
- 夹具坑记录：定义若用仓储直写，会绕过 M04 的 `CustomFieldDefinitionChangedEvent`，
  门面读到旧缓存并报 `CUSTOM_FIELD_UNKNOWN`；测试改用 `CustomFieldCommandService.createDefinition`。
  另一坑是 App 模块依赖本地仓库 jar，**改了模块必须先 install 再跑 App 测试**，否则测的是旧行为。
- 应用默认 clean test：BUILD SUCCESS；48 份本次 XML 合计 256 条、0 失败/错误/跳过
  （默认排除 `integration`，新增的 7 条集成用例已按显式命令单独跑过，不混算）；
  日志 `outputs/custom-field-empty-app-regression.log`。
- 显式集成回归日志：`outputs/custom-field-empty-values-final.log`（恢复前基线）、
  `outputs/custom-field-empty-restored-verify.log`（恢复后 7 条全绿）；
  变异日志 `outputs/custom-field-empty-red-requirement.log`、`outputs/custom-field-empty-red-project.log`。
- 未运行全 reactor、前端构建或浏览器联调；前端如有依赖「空集合=清空」的调用方需按新语义核对（本次未改前端）。

---

### 八十五、M04 门面调用失败的 503 翻译（Nexora_Requirement，2026-10-28）

承接八十三/八十四留下的第二项待核实边界。先核对契约再动手：04 §1.7.2 与 §2.2 明确
「M04 的 `DictionaryFacade` 调用失败 → 503」，§1.7.1 要求读路径降级。
而实现里只判断了「Bean 是否存在」，门面抛异常会一路冒到全局处理器变成 500。

#### 为什么之前没做

`backend/config/checkstyle/checkstyle.xml` 的 `IllegalCatch` **禁止捕获
`Exception` / `Throwable` / `RuntimeException`**，全仓此前没有任何豁免先例。
仓库内既有做法（`AiInvoker` 捕 `DataAccessException`、`SysRedisCache` 捕 `DataAccessException`
与 `JacksonException`）都是**只捕具体基础设施异常，并注明编程错误照常抛出**。
本轮沿用该纪律，未添加任何 `SuppressWarnings` 或规则豁免。

#### 实现

- `SystemFacadeAdapter` 六个门面调用点按路径分向：
  - **写路径拒绝**：`dictionaryItems`（字典）、`requireCustomFieldDefinitions`（新增，
    自定义字段定义）、`replaceCustomFieldValues`（写入门面）在 `DataAccessException` 时
    翻译成 `REQUIREMENT_DICTIONARY_UNAVAILABLE` / `REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE`（503），
    并把原异常作为 cause 保留。
  - **读路径降级**：`dictionaryLabel`、`customFieldDefinitions`、`customFieldValues`
    返回空并记 WARN，避免详情页整页 500。
- 拆出 `requireCustomFieldDefinitions` 的原因：原 `customFieldDefinitions` **同时被读写两路调用**，
  而两路的失败方向相反。写路径若复用降级版，「依赖挂了」会被校验器报成
  「字段不存在」（400），把用户引向错误的修复方向。`RequirementCustomFieldService#validateValues`
  已改用它。
- 边界判定：**只有抛出才算调用失败**。门面约定「字典类型不存在返回空列表」，
  那必须继续走 400 非法优先级；把空列表也翻成 503 会把用户的输入错误说成服务故障。
  `NexoraException`（400/409 类业务错误）与编程错误（如 NPE）**原样上抛**。

#### 验证

- 新增 `SystemFacadeAdapterErrorTranslationTest` 9 条：字典写路径翻译且保留 cause、
  空列表不算失败、业务异常原样上抛、编程错误不被伪装成 503、读路径三方法降级、
  写路径定义读取成功/失败两态、写入门面业务异常与非业务异常分流、Bean 全缺席时读写分向、正常返回不被包装。
- 两轮可编译变异各 **1 failure**：分别把字典写路径、写路径定义读取的 `catch` 类型改掉
  （等价于原始缺陷）。日志 `outputs/facade-error-translation-red.log`、`...-red2.log`。
  恢复后 `grep` 无 `UncheckedIOException` 残留。
- 恢复后需求模块 `install`：BUILD SUCCESS，**145 条**（原 136 + 新增 9）全绿；
  日志 `outputs/facade-error-translation-final.log`。
  显式重跑上轮集成回归 7 条仍全绿（`outputs/facade-error-translation-integration.log`）。
- 应用默认 `clean test`：BUILD SUCCESS；48 份 XML 合计 **256 条**、0 失败/错误/跳过
  （`integration` 默认排除，已单独显式跑过）；日志 `outputs/facade-error-translation-app-regression.log`。
- 同步需求 04 §1.7.2（写明「调用失败」= DataAccessException）与 09 §2.6.1（移除已解决的待核实描述）。
#### 独立审查发现的局限（如实登记，未修）

- **读路径降级不进 `degradations`**：`degradations()` 仍只按「门面 Bean 是否存在」判定，
  运行期 `DataAccessException` 导致标签/定义/取值降级为空时，响应里**没有**提示记录，
  与 04 §1.7「降级需带 degradations」不完全一致。补齐需要「请求级降级收集」这一新机制
  （失败是运行期事实，无状态适配器无法事后回答），本轮不擅自引入；代码注释与 09 已如实标注。
- 已修正审查指出的注释不一致：`dictionaryItems` 原写「不可用时返回空列表」，
  与实际（调用失败抛 503、仅 Bean 缺失才空）不符，现已改写并说明两种「拿不到」的方向差异。

#### 未做

- 停用字典项的新写入规则仍待契约明确；未运行全 reactor、前端构建或浏览器联调。
  本轮改动只涉及 M07 适配器与调用点，未新增依赖、迁移或配置。

---

### 八十六、M08/M09 门面调用失败的翻译补齐（2026-10-28）

承接八十五：M07 补完后，同形态缺口在 Task（M08）与 TestCase（M09）的
`SystemFacadeAdapter` 仍然存在——都只判断门面 Bean 是否存在，运行期调用失败会变成 500。

#### 契约依据（先查再改）

- 两模块契约本就写明了正确行为，是**实现缺口**而非设计分歧：
  - `Nexora_Task/04-api-contract.md` §1.7 第 6 条：「`DictionaryFacade` / `CustomFieldFacade`
    抛异常 → 读『相关区块为空 + 降级』、写『相关写操作拒绝』」。
  - `Nexora_TestCase/04-api-contract.md` §2.2：`TESTCASE_API_DEPENDENCY_MISSING` 为 **503**。
- 核实了一处易混：M07/M06 的 `*_API_DEPENDENCY_MISSING` 是 **500**，
  但它是**供 M08/M09 调用 api 包**时的「参数非法」内部契约码，不面向 HTTP 客户端；
  与本轮使用的 `REQUIREMENT_DICTIONARY_UNAVAILABLE`（503）职责不同，无冲突。

#### 实现

- **M08 Task**（5 处）：`dictionaryItems`、`replaceCustomFieldValues` 在
  `DataAccessException` 时抛 `TASK_API_DEPENDENCY_MISSING`（503）；
  `priorityLabel`、`customFieldDefinitions`、`customFieldValues` 降级为空。
- **M09 TestCase**（2 处）：`priorityLabel`、`priorityLabels` 均降级为空——
  该适配器**只服务读路径**，标签是展示增强，契约的 503 约束的是写操作。
- 两处都只捕 `DataAccessException`（`checkstyle:IllegalCatch` 禁 `catch RuntimeException`），
  业务异常与编程错误原样上抛；「字典类型不存在返回空列表」不算调用失败，仍走 400。
- ⚠️ 有意**未**改 Task 的写路径校验结构：其契约声明自定义字段由 M04 校验、
  结果透传（`TASK_CUSTOM_FIELD_INVALID`），与 M07 自持校验器的设计不同。本轮不动该设计。

#### 验证

- 新增单测 10 条（Task 6、TestCase 4）：写路径 503 并保留 cause、空列表不算失败、
  编程错误不被伪装、读路径降级、Bean 缺失时读写分向、正常返回不被包装。
- 变异验证：撤 Task 写路径翻译 → 该模块 6 条中 **1 failure**；
  撤 TestCase 批量降级 → 4 条中 **1 error**。
  ⚠️ 首轮把两模块放在同一次运行里做变异时，Maven 在 Task 失败后**跳过**了 TestCase，
  日志里 `Nexora_TestCase ... SKIPPED`——那不是「测试没抓到」，而是模块没跑。
  改为**分别单独运行**后才得到有效证据，这点记下来避免误判为假绿。
- 恢复后两模块 `clean install`：各 100 条、0 失败/错误/跳过，BUILD SUCCESS
  （`outputs/task-testcase-error-translation-restored.log`）；无 `UncheckedIOException` 残留。
- 应用默认 `clean test`：48 份 XML 合计 **256 条**、0 失败/错误/跳过
  （`outputs/task-testcase-error-translation-app.log`）。
- 同步两模块 04 契约，标注「补齐实现」与其边界；未新增依赖、迁移或前端改动。

#### 遗留

- 八十五登记的「读路径降级不进 `degradations`」在本轮同样适用（M08/M09 亦同形态），
  仍待「请求级降级收集」的方案决策，本轮不擅自引入。

---

### 八十七、请求级降级收集：让运行期失败进入 degradations（2026-10-28）

承接八十五/八十六登记的遗留项。用户确认采用「请求属性收集」方案（而非适配器字段或自建 ThreadLocal）。

#### 方案依据（复用仓内既有做法）

`Nexora_Audit` 的 `PersistentAuditEventPublisher` 已用 `RequestContextHolder` 采集请求上下文，
并明确写明「非 HTTP 线程下为空是正常情况」。本轮沿用同一取舍，**没有新造 ThreadLocal + Filter**：
后者需要显式 finally 清理，漏清理就串线程；而 `RequestContextHolder` 由框架在请求结束时回收。

#### 实现

- 新增 Core 的 `DegradationCollector`：`record` 写入请求属性、`collected` 读出、
  `merge` 把「装配期判定」与「运行期收集」汇总。按 `dependency + impact` 去重。
- M07/M08/M09 适配器：三个读路径降级点（标签、字段定义、字段取值）各记一条；
  `degradations()` 改为 `DegradationCollector.merge(装配期)`。
- **不同影响用不同 `impact`**：`PRIORITY_LABEL_READ_FAILED` 与 `CUSTOM_FIELD_READ_FAILED`
  分开，装配期的 `DEPENDENCY_UNAVAILABLE` 与之并存。
  （若共用同一 impact，去重会让「标签读不到」与「字段读不到」互相吞并，
  提示内容取决于调用顺序——这是自查与独立审查都指出的坑。）
- 未新增依赖：Core 已有 `spring-boot-starter-web`；无迁移、无前端改动。

#### 独立审查发现并已修复的问题（均为本轮自引入）

| 问题 | 处理 |
|---|---|
| `synchronized (DegradationCollector.class)` 让**全 JVM 所有请求串行** | 改为锁**当前请求的属性对象**：不同请求互不阻塞，同一请求内才互斥 |
| 三处 `record` 共用 `system\|DEPENDENCY_UNAVAILABLE`，去重互相吞并 | 拆分 impact（见上），并补测试断言两类失败各自保留 |
| `existing()` 的 get→set 非原子 | 已被上述请求级锁覆盖；容器仍是每请求一份 |
| M07 两处注释仍写「运行期失败不进 degradations」 | 与新行为矛盾，已改写 |

#### 验证

- 新增 `DegradationCollectorTest` 6 条（Core）：非 HTTP 空操作、同请求去重、不同依赖分别记录、
  **两个请求互不串**、merge 保留两类、null 安全。
- 三个模块测试各增断言：读路径运行期失败**确实出现在 `degradations()`**；
  M07 另加「标签失败与字段失败各自保留」。
- 变异验证（各自单独运行，避免 Maven 跳过后续模块）：
  - 撤 `merge` 的收集循环 → Core 6 条中 **1 failure**；
  - 撤 M07 一处 `record` → 11 条中 **1 failure**；
  - 把两个 impact 改回共用 → M07 12 条中 **2 failures**。
- 恢复后四模块 `clean install`：Core 110、M07 148、M08 102、M09 101，全部 0 失败/错误/跳过。
- 应用默认 `clean test`：48 份 XML 合计 **256 条**、0 失败/错误/跳过。
  上轮集成回归 7 条显式重跑仍全绿。
- ⚠️ 过程中两次「测试失败」都是**旧断言与新语义冲突**（原先假设两类降级会合并成 1 条），
  按新语义修正断言而非改回缺陷行为；`Nexora_TestCase ... SKIPPED` 仍是 Maven 在
  前一模块失败后跳过后续模块，需分模块判定。

#### 仍未覆盖

- **异步线程**：`@Async` / 自建线程池不继承请求上下文，`record` 是空操作、降级会静默丢失。
  当前各模块读路径都在请求线程内、未用 `@Async`；已在类注释登记，若将来引入需显式传递上下文。
- 未运行全 reactor、前端构建或浏览器联调。

---

### 八十八、M02 门面调用失败翻译与写路径误降级修正（2026-10-28）

承接八十七的同一模式，把 M07 对 M02 的依赖按契约补齐，并修掉一处因此暴露的**真实缺陷**。

#### 契约依据

`01-module-design.md` §4.5.4 与 `04-api-contract.md` §1.7.2 已写明：
M02 不可用时**读降级（显示 `#<员工id>`）、写拒绝（503）**；
唯一例外是决策 D63——**更新需求基本信息**且负责人未被变更时放行。

#### 改动

- `OrganizationFacadeAdapter` 四个调用点：
  - 写路径 `requireEmployee` / `requireDepartment` → `DataAccessException` 时抛
    `REQUIREMENT_ORGANIZATION_UNAVAILABLE`（503），保留 cause；
  - 读路径 `findEmployeeQuietly` / `findEmployeeByUserIdQuietly` → 降级为空并记
    `DegradationCollector`（impact `EMPLOYEE_READ_FAILED`）；
  - `degradations()` 改用 `merge(...)`。
  - 新增写路径方法 `requireEmployeeByUserId`（见下）。
- **边界**：员工不存在时门面返回空 `Optional`，那是 400「员工不存在或已离职」（用户该换人）；
  **只有抛出**才是 503。两者对用户的指引相反，不能合并。
- 部门查询只在写路径（自定义字段 `department` 引用校验），失败即 503，**不产生**降级记录；
  因此该模块只有一个运行期 impact 常量。

#### 修掉的真实缺陷（自查 + 独立审查）

`RequirementCustomFieldService#userExists` 是**写**路径的自定义字段引用校验，
却调用了读路径的 `findEmployeeByUserIdQuietly`。该方法在 M02 运行期抛异常时降级成
「查不到」，于是校验返回 `false`，上游报 **400「引用的用户不存在」**——
用户会去改一个本来正确的输入。这与该方法自身的 javadoc（「M02 不可用时抛 503 而不是返回 false」）
和 04 §1.7.2 都相反，且**此前无任何测试覆盖**。

修法：新增 `OrganizationFacadeAdapter#requireEmployeeByUserId`（写路径，失败即 503），
`userExists` 改用它。

#### 验证

- 新增 `OrganizationFacadeAdapterErrorTranslationTest` **11 条**：写路径 503 保留 cause、
  员工不存在必须是 **400 BAD_REQUEST**（不是 503）、部门写路径 503、
  **写路径拒绝时不产生降级记录**（反向断言）、读路径两方法降级并进入 `degradations()`、
  **装配期与运行期两类记录合并后都保留**（覆盖此前未测到的 merge 分支）、
  编程错误不被伪装、门面缺席时读写分向、正常返回不被包装。
- 新增 `CustomFieldUserReferenceWritePathTest` **1 条**（服务层）：
  构造 user 类型字段 + M02 抛异常，断言 `validateValues` 抛 **503**。
- 变异验证（各自单独运行）：
  - 撤写路径 `requireEmployee` 翻译 → 适配器测试 **1 failure**；
  - 撤读路径 `record` → **1 failure**；
  - **把 `userExists` 改回读路径方法 → 服务层测试 1 failure，
    实际错误码从 503 变成 `REQUIREMENT_CUSTOM_FIELD_REFERENCE_INVALID`（400）**，
    精确复现了缺陷。
- 一处自引入的假绿已删除：最初写的「调用点守卫」只测适配器，**变异证明它抓不到
  服务层选错方法**（把调用改回读路径后仍全绿），因此改为真正的服务层测试。
  同时删掉一条无实质断言的凑数用例。
- 恢复后 M07 `clean install`：**160 条**、0 失败/错误/跳过。
  应用默认 `clean test`：48 份 XML **256 条**、0 失败/错误/跳过。集成回归 7 条全绿。

#### 未做 / 遗留

- 独立审查指出 D63 有一条**既有**裂缝（非本轮引入）：`actorOf` 依赖
  `currentEmployeeId()`，M02 挂掉 → 员工标识为空 → 角色 `NONE` → 非治理者
  改需求标题仍会 403。即 D63 的「放行」目前只对治理者成立。这属于
  「权限判定依赖 M02」的架构问题，需先明确 D63 的预期范围，本轮不改。
- 未运行全 reactor、前端构建或浏览器联调。

---

### 八十九、D63 边界收口：写路径角色解析失败必须是 503 而不是 403（2026-10-28）

承接八十八末尾登记的「既有裂缝」。**先复现，再修**，不是照着描述改代码。

#### 现象与实测（修复前）

`RequirementAccessGuard#actorOf` 用**读路径**的 `findEmployeeByUserIdQuietly`
解析「当前用户是哪个员工」。M02 运行期抛 `DataAccessResourceFailureException` 时它降级为空，
项目角色退化为 `NONE`，`requireAtLeast(NONE, MEMBER)` 抛
`REQUIREMENT_PROJECT_ROLE_INSUFFICIENT`（**403**）。

新增 `RequirementAccessGuardDependencyFailureTest`（4 条）**先跑出红**：
断言 503，实际 `REQUIREMENT_PROJECT_ROLE_INSUFFICIENT` —— 裂缝确认存在。

**为什么这是缺陷而不是设计**：`04-api-contract.md` §1.7.2 明确写路径的 M02 故障是
`REQUIREMENT_ORGANIZATION_UNAVAILABLE`（503）。403 的语义是「你没有权限，去找管理员加角色」，
而真相是「组织模块挂了，谁都得等」——用户会去改一个改不动的配置。

#### 与 D63 的关系（本轮把边界写清，不改 D63 的放行范围）

D63 的「放行」只针对**负责人在职校验**（`RequirementCommandService#update` 已按此实现）。
**项目角色解析是另一条硬依赖**：拿不到「我是谁」就**无法**判定角色，
此时既不能放行（会变成越权），也不该谎报 403。因此本轮修的是**错误码准确性**，
不是放宽或收紧任何人的实际权限——非治理者仍然被拒绝，只是原因变对了。

#### 改动

`RequirementAccessGuard`：

- 新增 `requireCurrentEmployeeId()`（私有）：写路径的严格解析，走
  `organizationAdapter.requireEmployeeByUserId`（八十八新增的写路径方法），失败即 503。
- 新增 `requireActorOf(Requirement)` / `requireActorOfProject(long)`：写路径专用的 actor 构造。
- `requireWritableRequirement` / `requireProjectCreatable` 改用 `require*` 版本。
- `actorOf` / `actorOfProject` 保留给读路径（审计、展示），javadoc 明确标注
  **「不要用它做写授权」**。
- 同一族的第二个授权点：`RequirementCommentCommandService#delete` 判「作者本人 或
  ≥ `OWNER` 或治理者」时也用了 `actorOf`，一并改为 `requireActorOf`。
  这里的 403 更误导——用户明明是项目负责人、界面也显示他是，系统却说「不是」。

**三个不引入依赖的分支**（否则会把治理者也一起挡在门外）：

| 分支 | 理由 |
|---|---|
| 治理者（数据范围 `ALL`） | 角色判定恒通过，不需要员工标识 |
| 无项目草稿 | 角色来自 `created_by`（账号标识），不查员工 |
| 员工无档案（门面返回空 `Optional`） | **有效答案**，仍是 403；只有**抛出**才算模块不可用 |

**顺序约束**：503 发生在 `requireVisibleRequirement`（404）与
`requireProjectWritable`（409）**之后**，否则一次依赖故障会盖掉「这条需求不存在」，
重新打开存在性泄露的口子。

#### 验证

- 新增测试 **4 条**：非治理者 503（修复前为 403）、治理者放行、无项目草稿放行、
  员工无档案仍 403。
- 另新增服务层测试 **1 条**（`RequirementCommentDeleteActorResolutionTest`）：
  让 `requireActorOf` 抛 503，断言 `delete` 原样上抛。守卫自己的测试只能证明
  `requireActorOf` 的行为，证明不了「这个调用点选了它」——把调用点改回 `actorOf`
  后 stub 不再被触发，测试立刻失败。
- 变异验证（各自单独运行，恢复后 `git diff` 确认生产源码无残留）：
  - 把 `requireActorOf` 改回 `actorOf` → **1 failure**，实际码从 503 变回
    `REQUIREMENT_PROJECT_ROLE_INSUFFICIENT`；
  - 去掉「治理者免依赖」分支（`governor ? currentEmployeeId() : requireCurrentEmployeeId()`
    改成一律 `requireCurrentEmployeeId()`）→ **1 failure**（治理者用例）；
  - 把评论删除的调用点改回 `actorOf` → **1 failure**。
- 恢复后 M07 `clean install`：**165 条**（160 + 4 + 1）、0 失败/错误/跳过。
  应用默认 `clean test`：48 份 XML **256 条**、0 失败/错误/跳过。
- 构建命令必须带 `-s E:/apache-maven-4.0.0/apache-maven-4.0.0-rc-5/conf/settings.xml`
  （本机本地仓不在 `~/.m2`，见 `README.md` 已知坑 3），`JAVA_HOME` 固定 JDK 21。

#### 文档同步

- `Nexora_Requirement/04-api-contract.md`：新增 §1.7.3「D63 的放行到哪为止」，
  含四行场景表与判据；§14 的 D63 行补注。
- `Nexora_Requirement/05-permission-matrix.md`：新增 §6.2.1，
  写清「⑤ 的前置依赖失败时 503 不是 403」与位置要求。

#### 未做 / 遗留（同一形态，但需要先拍板）

M08 `TaskAccessGuard#actorOf` 与 M09 `TestCaseAccessGuard` 是**同一形态**，
但两个模块都**没有**「依赖不可用 → 503」的错误码：

- M08 的 `TASK_API_DEPENDENCY_MISSING` **不能借用**——它是调用其它模块 `api` 包时的
  内部参数码（500），不是面向用户的依赖故障码；
- M09 的 `TestCaseErrorCode` 里没有任何 `*_UNAVAILABLE`。

新增错误码是契约变更（前端要按码分流、权限真值表要同步），不属于「实现补齐」。
已在 `Nexora_Task/04-api-contract.md` §1.7.1 与 `Nexora_TestCase/04-api-contract.md` §1.7.1
登记三个候选方案（A 新增 503 码 / B 维持 403 但改文案 / C 上提到 Core 统一处理），
**等拍板后再改**。

其余未做：全 reactor 构建、前端构建、浏览器联调、完整 integration 组。

---

### 九十、创建需求不得静默丢失创建人员工标识（2026-10-28）

承接八十九的同一判据，把「读路径降级被用在写路径」的扫描推到**写数据**这一侧。

#### 现象与实测（修复前）

`RequirementCommandService#create` 用 `guard.currentEmployeeId()` 取创建者员工标识——
那是**读路径**方法。M02 运行期故障时它降级为空，于是 `created_by_employee_id` 写成 `null`
而**创建照常成功**。

新增 `RequirementCreateCreatorIdentityTest`（3 条）先跑出红：断言「M02 故障 → 503」，
实际**没有抛任何异常**（创建成功）。

#### 为什么这不是「少显示一个名字」

`RequirementReviewPolicy#requireCanReview` 在 `createdByEmployeeId == null` 时**直接放行**
（`01-module-design.md` §4.3.4：这条放行**只**用于「创建者没有员工档案」）。
于是那条需求的四眼原则**永久失效**——创建者可以批准自己提的需求，
系统不报错、审计也没有「这次放行了」的痕迹（`requirement.approve` 本来就恒 `highRisk = true`，
所以连「异常偏高」都看不出来）。

**一次几秒的依赖抖动，会留下一条永远可以自批的需求。** 这比 403 更隐蔽：
403 至少会被用户报障，这个不会。

#### 改动

- `RequirementAccessGuard#requireCurrentEmployeeId` 由私有改为**公开**（写路径入口，
  M02 抛出即 503），javadoc 补上「记录创建人」这一用途与后果。
- `RequirementCommandService#create` 改用它，并把解析**提到 `codePolicy.next()` 之前**——
  被拒绝的创建不该消耗一个需求编码。
- **边界不变**：门面返回空 `Optional`（平台管理员代建，确实没有员工档案）仍照常创建，
  写入 `null` 是文档写明的可空场景。

#### 验证

- 3 条测试：M02 抛出 → 503；门面返回空 → 正常创建；`createdByEmployeeId` 为 `null` 时
  策略确实放行（钉住「为什么那个 null 不能由依赖故障产生」）。
- 变异：把调用改回 `currentEmployeeId()` → **1 failure**（「Expecting code to raise a throwable」），
  恢复后生产源码无残留。
- M07 `clean install`：**168 条**（165 + 3）、0 失败/错误/跳过；
  应用默认 `clean test`：48 份 XML **256 条**、0 失败/错误/跳过。

#### 顺带核实（不改）

M08 的 `TaskCommandService#create` 同样用 `guard.currentEmployeeId()` 写创建人，
但 M08 的四眼原则比的是「**负责人 vs 确认人**」（`TaskVerificationPolicy`），
创建人标识只作 `reporterEmployeeId` 缺省时的兜底（归属展示用），**不承载内控判定**，
因此不构成同类缺陷。`TaskVerificationPolicy` 在确认人为空时直接 400「必须指定确认人」，
不会静默放行。

---

### 九十一、M06 门面调用失败翻译补齐（2026-10-28）

八十五 / 八十六 / 八十八分别补了 M04 与 M02 的适配器，**M06 一直没补**。
`ProjectFacadeAdapter` 只有「Bean 是否存在」的判断，**没有捕获任何 `DataAccessException`**。

#### 现象

M06 门面在、但调用抛数据访问异常时：

- **写路径**（`requireVisibleProject` / `requireWritableProject`）冒到全局处理器变成 **500**；
- **读路径**（可见范围 / 项目名 / 项目角色）不产生 `degradations`，
  前端只看到空列表或空 `myRole`，不知道为什么。

契约 `04-api-contract.md` §1.7.2 与错误码定义（§2.2：
`REQUIREMENT_PROJECT_UNAVAILABLE`「M06 的 Facade 调用失败」）要求的是 **503**。

#### 改动

| 方法 | 调用失败时 |
|---|---|
| `requireVisibleProject` / `requireWritableProject` | `REQUIREMENT_PROJECT_UNAVAILABLE`（503），保留 cause |
| `visibleProjects` | `none()`（**不是** `all()`）+ impact `VISIBLE_SCOPE_UNAVAILABLE` |
| `findProjectQuietly` / `projectNames` / `isProjectWritable` | 空 / `false` + impact `PROJECT_READ_FAILED` |
| `projectRoleOf` | 空 + impact `PROJECT_ROLE_READ_FAILED` |
| `isProjectVisible` | **抛 503**（不返回 `false`） |

两处判断值得单说：

1. **`requireWritableProject` 不能退化成 409**：返回 `false` 会被翻译成
   「项目已归档」，用户会去恢复归档，而真正的问题是项目模块挂了。
2. **`isProjectVisible` 不能返回 `false`**：它是读路径里的**判定**入口，
   调用方 `requireProjectReadable` 把 `false` 翻成 404「项目不存在或无权访问」。
   依赖故障时返回 `false` 等于告诉用户「这个项目被删了」。它与
   「员工不存在 ≠ 组织模块故障」是同一条判据。该入口也被
   `RequirementTemplateCommandService`（写路径）使用，503 同样是正确方向。

**三类读降级用不同 impact**：降级按 `dependency + impact` 去重，
共用同一个会让提示内容取决于调用顺序（八十七轮踩过）。

#### 验证

- 新增 `ProjectFacadeAdapterErrorTranslationTest` **10 条**：写路径两处 503 并保留 cause、
  项目不存在仍 404、已归档仍 409、**写路径拒绝时不产生降级记录**（反向断言）、
  三类读降级各自进 `degradations`、`isProjectVisible` 抛 503、
  **三类运行期降级互不吞并且与装配期记录并存**。
- 变异验证（各自单独运行，恢复后 `git diff` 确认无残留）：
  - 撤写路径异常翻译 → **2 failures**；
  - `isProjectVisible` 改回 `return false` → **1 failure**；
  - 把 `PROJECT_ROLE_READ_FAILED` 改成与 `PROJECT_READ_FAILED` 同值 → **2 failures**。
- M07 `clean install`：**178 条**（168 + 10）、0 失败/错误/跳过；
  应用默认 `clean test`：48 份 XML **256 条**、0 失败/错误/跳过。

#### 全 reactor 基线（本轮同时补跑，此前一直缺这一项）

`mvn clean install`（26 个项目）：**BUILD SUCCESS**，用时 12 分 39 秒；
Surefire 汇总 **262 份 XML / 2675 条 / 0 失败 / 0 错误 / 5 跳过**。
5 条跳过为既有 S3 端点未配置，非本轮引入。

#### 未做

- M08 / M09 的 M06 适配器（`TaskProjectFacadeAdapter` 等）是否同形态**未核实**，
  且它们缺「依赖不可用 → 503」的错误码（已在八十九轮登记待拍板），本轮不动。
- 前端构建、浏览器联调、完整 integration 组仍未跑。

### 九十二、M08 的 M06 适配器补齐调用失败翻译（2026-10-28）

#### 现象（上轮「未做」项，本轮核实为**同形态缺陷**）

`TaskProjectFacadeAdapter`（`Nexora_Task/infrastructure/ProjectFacadeAdapter`）
与 M07 修复前一样：**只判断 Bean 是否存在**，零 `DataAccessException` 捕获。
唯一有 catch 的是 `visibleProjects`（2026-10-26 修过）。

**这条分支可达**，不是理论情况：读了 M06 的两个门面实现
（`ProjectQueryFacadeImpl` / `ProjectVisibilityFacadeImpl`），它们
**不做异常翻译**——读库失败时把 Spring 的 `DataAccessException` 原样抛出。
于是 M08 的读路径**500**，与契约 §1.7 首句「而不是 500」逐字相反。

#### 读代码时顺带发现的三处「凭空断言」

这三处不是 500，而是**说了没有证据的话**，比 500 更坏：

| 位置 | 原行为 | 真相 |
|---|---|---|
| `TaskDetailQueryService#labelsOf` | 项目标签读不到 → `byId` 为空 → 每个标签渲染成 `TaskLabelView.deleted(...)` | 标签还在 M06 里，只是这次没读到。界面显示「标签已删除」 |
| `TaskDetailQueryService#assigneeActive` | 用**写路径**的 `membersOf`（`requireAvailable()` + 503） | 一个布尔值让整个详情页 503 |
| `TaskLinkCommandService#replaceLabels` | 用**读路径**的 `labelsOf` 取项目标签 | 降级为空 ⇒ 每个**合法**标签被判成「标签不属于该项目」（400） |

第三处尤其隐蔽：它不是 500，而是一个**看起来合理**的 400。

#### 改动

- 读路径 `find*Quietly` 全部捕获 `DataAccessException` → 降级 + `DegradationCollector.record`；
- 写路径新增 `callStrict(action, Supplier)` 统一翻译为 503 并**保留根因**，
  避免六个 `require*` 各写一遍 try/catch 迟早漏一个；
- `isProjectVisible` 改抛 503：它是**判定入口**，`false` 会被
  `TaskAccessGuard#requireProjectReadable` 翻成 404「项目不存在或无权访问」；
- `findLabelsQuietly` / `findMembersQuietly` 返回 `Optional`——
  **「读不到」与「确实没有」必须是两件事**，这是把「凭空断言」从类型上堵掉：
  调用方拿不到 `List`，必须显式处理「读不到」那一支；
- `membersOf` 更名 `requireMembersOf`（严格），新增 `requireLabelsOf`（严格），
  写路径改用它；
- 五个 `impact` 分开：`VISIBLE_SCOPE_UNAVAILABLE` / `PROJECT_READ_FAILED` /
  `PROJECT_ROLE_READ_FAILED` / `PROJECT_MEMBER_READ_FAILED` /
  `LINK_METADATA_UNRESOLVED`（去重键是 `dependency + impact`）。

#### 验证

- 新增 `ProjectFacadeAdapterErrorTranslationTest` **19 条** +
  `TaskProjectDegradationCallSiteTest` **4 条**（详情两条 + 反向一条 + 写标签一条）。
- M08 `clean install`：**12 份 XML / 125 条**、0 失败/错误/跳过（此前 121 条）。
- 变异验证（分模块单独跑，每次恢复后确认无残留）：
  - `isProjectVisible` 改回 `return false` → **1 红**；
  - `requireLabelsInProject` 改用读路径 → **1 红**，实际码
    `503 → TASK_LABEL_NOT_IN_PROJECT`；
  - `requireWritableProject` 改用读路径 → **1 红**，实际码
    `503 → TASK_PROJECT_ARCHIVED`（「项目已归档」是不存在的事实）；
  - 详情标签降级改回空映射 → **1 红**，断言输出 `deleted=true`；
  - `assigneeActive` 改回 `orElse(false)` → **1 红**；
  - `TaskLinkCommandService` 改回读路径 → **1 红**。

#### 未做

- `TASK_ORGANIZATION_UNAVAILABLE`（写路径角色解析 403 → 503）仍待拍板；
  本轮把该条目的**事实错误**改正（`TASK_API_DEPENDENCY_MISSING` 是 **503**，
  不是「500」），并新增方案 D 与一处契约内部矛盾的说明，见下节。

### 九十三、M09 的 M06 适配器同形态补齐（2026-10-28）

`Nexora_TestCase/infrastructure/ProjectFacadeAdapter` 与 M08 修复前完全同形态：
**零** `DataAccessException` 捕获（连 `visibleProjects` 都没有）。按 M08 的形状补齐，
少了成员 / 迭代两族（M09 没有这两个字段）。

**没有补调用点测试，判据如下**：M09 的 `labelsOf` 在适配器之外**没有读调用点**
（`labelNames` 无外部调用者），因此不存在「把降级读成事实」的调用点可测；
判定入口 `isProjectVisible` 由适配器测试直接钉住。这与 M08 需要调用点测试的
理由不同——M08 的 `TaskDetailQueryService` 确实消费了标签与成员降级。

#### 验证

- 新增 `ProjectFacadeAdapterErrorTranslationTest` **18 条**。
- M09 `clean install`：**13 份 XML / 119 条**、0 失败/错误/跳过。
- 变异验证：
  - `isProjectVisible` 改回 `return false` → **1 红**；
  - `requireLabelsInProject` 改用读路径 → **1 红**，
    实际码 `503 → TEST_CASE_TAG_NOT_IN_PROJECT`。

#### 文档更正（重要）

登记 M08 / M09 待决策条目时写的依据有一处**事实错误**，本轮改正：

- 原文：`TASK_API_DEPENDENCY_MISSING` 是「内部参数校验码（HTTP 500）」。
- 实际：`TaskApiErrorCode.API_DEPENDENCY_MISSING` 的 `httpStatus()` 是
  **`SERVICE_UNAVAILABLE`（503）**，且 `TaskApiErrorCode` 类注释逐字解释了
  为什么取 503 而不是 M06/M07 的 500。
- ⇒「不能借用」的**结论保留**，但依据换成**语义边界**：它是 `api` 包里的
  跨模块契约码，`message` 面向调用方开发者；与「M02 运行期故障」共用会让
  前端无法区分「编程错误」与「运行期故障」。

**顺带发现一处契约内部矛盾**（已登记，待一并拍板）：
§1.7 降级清单第 1 行**已经**规定「M06 不可用时写接口拒绝
`TASK_API_DEPENDENCY_MISSING`」，实现里 `ProjectFacadeAdapter.unavailable()`
也正是这么做的。于是同一种「依赖不可用」出现两条规则——
**M06 挂了用一个码，M02 挂了要新开一个码**。为此在 M08 §1.7.1 增加
**方案 D**（与 §1.7 统一，不新增码），并在 M09 §1.7.1 交叉引用。
是否采纳仍需拍板，本轮不改行为。

#### 未做

- 前端构建、浏览器联调、完整 integration 组仍未跑。
- 异步（`@Async` / 线程池）场景的降级收集仍会静默丢失（`DegradationCollector`
  的已知局限，未变）。

### 九十四、完整集成测试组首次跑通：888 条 / 1 失败 → 0 失败（2026-10-28）

前几轮一直把「完整 integration 组未跑」列在「未做」里。本轮跑了：

```bash
mvn -pl Nexora_App test \
    -Dnexora.test.excludedGroups= -Dgroups=integration \
    -Dnexora.test.datasource=local
```

复用本机 `bigdata-major` 容器里的 `nexora_test` 库（**没有**拉镜像、**没有**起容器；
`TestcontainersConfiguration` 在 `nexora.test.datasource=local` 时不生效）。

**首次结果：888 条 / 1 失败。** 唯一失败暴露了一个单测发现不了的缺陷。

#### 缺陷一：降级记录在响应里出现两次

`TaskDegradationIntegrationTest` 的 182 号用例打出的响应里，
`degradations` 有**两条完全相同**的 `project / VISIBLE_SCOPE_UNAVAILABLE`。

根因不是「记了两次」，而是「**报**了两次」：

| 环节 | 行为 |
|---|---|
| `DegradationCollector.merge(declared)` | 返回**整个请求**收集到的记录（不区分依赖） |
| `AccessGuard#degradations()` | **逐个适配器拼接** 3–4 个 `degradations()` |
| 结果 | 每个调过 merge 的适配器都把**同一份**全量记录再报一遍 |

适配器测试只调**一个**适配器，所以永远测不出来——**这是集成测试的价值所在**。

修法：`merge(String dependency, declared)` 按 `dependency` 过滤运行期记录。
「本适配器的降级记录」从此名副其实；7 个适配器传入自己的 `DEPENDENCY`。

#### 缺陷二：详情接口根本没有降级通道

`TaskController#detail` 是 `Result.success(TaskDetailResponse.from(...))`——
**没有**第二个参数。于是契约 §1.7 第 2 / 3 条要求的
「详情 `myRole` = null + 降级」「空标签列表 + 降级」只兑现了**前半**：
降级在适配器里被记录，却**没有通道送到响应**。前端看到空标签区，
无从区分「这个任务没有标签」与「项目模块挂了」——与「403 vs 503」同一类错误。

补 `TaskDetailQueryService#degradations()`（与 `TaskQueryService` 同形状），
控制器带上它。

#### 缺陷三：两条集成用例此前是「假绿」

| 用例 | 为什么是假绿 | 改法 |
|---|---|---|
| 183 标签降级 | 任务**没有标签**时 `labelsOf` **提前返回**，根本不调 M06，桩永不触发 | 先经 `PUT /tasks/{id}/labels` 真挂一个标签 |
| 184 迭代降级 | 看板**不带 `cycleId`** 时 `cycleView` 直接返回 null，`cyclesOf` 不被调用 | 带 `cycleId=999`，并断言降级条数与 impact |
| 182 | 原本如实断言「降级记录未达成」（登记为缺口） | 已达成 ⇒ 升级为契约完整行为，`hasSize(1)` 正是防重复 |

> 183 还纠正了一处**桩类型错误**：原来抛 `NexoraException`，而读路径
> **只捕具体的数据访问异常**（`NexoraException` 是编程错误，应照常 500）。
> 改成 `DataAccessResourceFailureException` 才是 M06 读库失败的真实形态。

#### 验证

- Core 112 条绿（新增 2 条：`每个适配器只合并自己依赖的运行期记录`、
  `拼接多个适配器的降级记录不产生重复`）；
- M07 178 / M08 125 / M09 119 条绿；
- 集成组 **888 条 / 0 失败 / 0 错误 / 0 跳过**（4 分 16 秒）；
  `TaskDegradationIntegrationTest` 6 条绿。
- 变异：去掉 `dependency` 过滤 → Core **2 红**；
  撤掉详情降级通道 → 183 报 `PathNotFoundException: $['degradations']`。

#### 未做（本轮新发现，下一轮）

- **M09 的详情类端点同样不带 `degradations`**（`TestProjectController#detail`
  等 `Result.success(...)` 只有一个参数）。是否要补，取决于 M09 契约 §1.7
  是否对每个端点都要求降级记录——需要逐个端点对照，不擅改。
- **7 个适配器仍然零 `DataAccessException` 捕获**（本轮只统计、未修）：
  M06→M02、M08→M02、M08→M07、M09→M02、M09→M07、M09→M08、
  `Nexora_Resource`→M06。它们的可达性与读写分向需逐个核实。
- 前端构建、浏览器联调仍未跑。

### 九十五、M08 的 M02 适配器补齐调用失败翻译（2026-10-28）

#### 现象（上轮「未做」第 2 条：7 个适配器之一）

`Nexora_Task/infrastructure/OrganizationFacadeAdapter` **零 `DataAccessException` 捕获**：
`requireActiveEmployee` 直接 `facade().findEmployee(...)`，
`findEmployeeQuietly` / `findEmployeeByUserIdQuietly` 直接 `return facade.findXxx(...)`。

可达性已核实：M02 的 `OrganizationQueryFacadeImpl` 只是
`employeeRepository.findByTenantAndId(...).map(...)`，**不做异常翻译**，
读库失败时把 Spring 的数据访问异常原样抛给调用方。
于是「门面在、调用失败」会一路冒到全局处理器变成 **500**，而契约 §1.7 要求
**写 503 / 读降级**。这与九十二 / 九十三轮修 M06 适配器是同一形态。

#### 缺陷二：工时登记把「读不到」翻译成「员工不存在」

比 500 更隐蔽的一处。`TaskWorkLogCommandService#add`：

```java
boolean active = organizationAdapter.findEmployeeQuietly(tenantId, employeeId)
        .map(employee -> !organizationAdapter.isResigned(employee))
        .orElse(false);
workLogPolicy.requireActiveEmployee(active, employeeId);   // → 404
```

`findEmployeeQuietly` 是**读**路径的失败方向。M02 读失败 → 空 → `orElse(false)` →
`TASK_ASSIGNEE_NOT_FOUND`（**404「工时登记人必须是本租户在职员工」**）。
用户会去改一个本来正确的 `employeeId`，而真正的故障在另一个模块——
与九十四轮修掉的「标签读不到被判成标签不属于该项目（400）」是同一类错误：
**不是 500，而是一个看起来合理的 4xx**。

#### M08 与 M07 的形态差别（这决定要不要保留 `findEmployeeQuietly`）

| 模块 | `findEmployeeQuietly` 的调用点 | 结论 |
|---|---|---|
| M07 | 负责人 / 变更记录**姓名解析**（读） | 降级为空是对的，保留 |
| M08 | **唯一**调用点是工时登记的写路径 | 被误用；契约 §3.3 只返回 `assigneeEmployeeId`、**不返回姓名** ⇒ 本模块没有「读员工」场景 ⇒ **删除** |

#### 改动

| 文件 | 改动 |
|---|---|
| `Nexora_Task/infrastructure/OrganizationFacadeAdapter` | 新增 `IMPACT_EMPLOYEE_READ_FAILED`；`degradations()` 改用 `merge(DEPENDENCY, declared)`；新增写路径 `requireEmployee`（失败 503 且保留 `cause`）；`requireActiveEmployee` 委托它；`findEmployeeByUserIdQuietly` 捕获 → 空 + 降级；**删除** `findEmployeeQuietly` |
| `Nexora_Task/application/TaskWorkLogCommandService` | 登记工时的在职校验从读路径 `findEmployeeQuietly().orElse(false)` 改为写路径 `requireEmployee` |
| `Nexora_Task/.../OrganizationFacadeAdapterErrorTranslationTest`（新，14 条） | 写 503 且保留 cause、不存在仍 404、离职仍 404、写路径拒绝**不**产生降级（反向）、读失败降级 `EMPLOYEE_READ_FAILED`、查不到**不算**降级（反向）、入参空短路且不调门面、门面缺席读写分向、装配期与运行期并存、**不夹带别的 dependency**、编程错误不翻译、正常返回不包装 |
| `Nexora_Task/.../TaskWorkLogEmployeeLookupTest`（新，4 条） | 门面抛 → **503**（不是 404）、确实不存在 → 404、已离职 → 404、门面整体缺席 → 503 |
| `docs/modules/Nexora_Task/04-api-contract.md` | §1.7 降级清单 **六种 → 七种**（补 `organization`）；新增 §1.7.4 M02 适配器实现表 + 工时缺陷 + 删除 `findEmployeeQuietly` 的理由；并**更正一处事实**：§1.7.1 称「运行期故障 → 403」，此前实现实为 500 |

#### 待拍板项**未动**

§1.7.1 的「写路径角色解析报 403 而不是 503」仍等 A/B/C/D 拍板。
本轮只做了一件不改方向的事：把**运行期失败**从 500 改成与**装配期**一致的
「降级为空 → 403 + 降级记录」。理由是契约 §1.7.1 描述的现状本来就是 403，
此前实现与之不符——同一件事的两套表现，不是新的产品决策。

#### 验证

- M08 `clean install`：**143 条**（125 + 18）、0 失败/错误/跳过。
- 集成组（`-Dgroups=integration -Dnexora.test.datasource=local`）：
  **888 条 / 0 失败 / 0 错误 / 0 跳过**（3 分 47 秒），与上轮同口径。

变异（每次单独跑、恢复后 `git diff` 确认无残留）：

| 变异 | 结果 |
|---|---|
| `requireEmployee` 去掉 `catch` | **4 红**（适配器 3 + 工时 1） |
| `findEmployeeByUserIdQuietly` 去掉 `catch` | **1 红**（DataAccessException 直接冒泡） |
| `merge(null, declared)`（去掉 dependency 过滤） | **1 红**（夹带了 `project` 的记录） |
| `IMPACT_EMPLOYEE_READ_FAILED` 改成与 `DEPENDENCY_UNAVAILABLE` 同值 | **1 红**（两类影响被吞并） |
| 工时调用点改回「捕获后降级为空」（忠实复刻旧缺陷） | **2 红** |

> 顺带记一个**假变异**：第一次把调用点改成 `.filter(employee -> false)`，测试**全绿**。
> 因为 `requireEmployee` 在门面抛异常时**先抛**，`filter` 根本轮不到。
> 只有复刻「吞掉异常再返回空」才打到缺陷本身——变异必须打在**缺陷机制**上，
> 打在语法表面上会得到一条假绿。

#### 未做（下一轮）

- 剩余 **6 个适配器**仍零 `DataAccessException` 捕获：M06→M02、M08→M07、
  M09→M02、M09→M07、M09→M08、`Nexora_Resource`→M06。
- M09 的详情类端点是否补 `degradations`（需逐端点对照契约）。
- 前端构建、浏览器联调。

### 九十六、M08 的 M07 适配器补齐调用失败翻译（2026-10-29）

#### 现象（上轮「未做」第 2 条的第二个）

`Nexora_Task/infrastructure/RequirementFacadeAdapter` **零 `DataAccessException` 捕获**。
可达性已核实：M07 的 `RequirementQueryFacadeImpl` 只在 `IllegalArgumentException`
上做翻译（第 206 行），**不捕获数据访问异常** ⇒ 读库失败原样抛给调用方。
于是「门面在、调用失败」变成 **500**，而契约 §1.7 第 5 条要求读降级 / 写拒绝。

#### 最隐蔽的一处：`isRequirementWritable` 的返回值是「只读标志位」

```java
// TaskLinkCommandService#replaceRequirements
refs.add(new TaskLinkPolicy.RequirementRef(
        requirementId, snapshot.projectId(),
        requirementAdapter.isRequirementWritable(tenantId, requirementId)));   // ← 塞进「只读」位
...
linkPolicy.requireLinkable(task.projectId(), refs);                            // ← false ⇒ 409
```

失败时返回 `false`，`requireLinkable` 会报 **409「需求只读」**——
用户会去找需求负责人解锁，而真相是需求模块挂了。这与 §1.7.2 判据 2
（`isProjectVisible` 失败必须抛 503）是同一条：**判定入口不能降级**。

#### 假绿：集成用例 180 一直在测「全局处理器」

180 号桩的是 `NexoraException`：

```java
.thenThrow(new NexoraException(TaskApiErrorCode.API_DEPENDENCY_MISSING, "模拟 M07 不可用"));
```

它**不经过**适配器的 `catch`（适配器只捕 `DataAccessException`），而是直接冒到
全局处理器被映射成 503。用例是绿的，但「门面抛数据访问异常」这条分支
**一次都没跑到**——与 183 原来的桩类型错误完全同型。

两处都改：

| 项 | 改前 | 改后 |
|---|---|---|
| 桩类型 | `NexoraException` | `DataAccessResourceFailureException`（真实形态） |
| 断言 | `is5xxServerError()`（500 也算） | `isServiceUnavailable()`（503） |

#### 新增集成用例 186：详情关联需求降级

`requirementsOf` 在 `requirementIds.isEmpty()` 时**提前返回**，桩永不触发——
**183 踩过的同一个坑**。所以用例先真的经 `PUT /tasks/{id}/requirements`
挂上一条需求（顺带证明写路径本身是通的），再让 M07 读失败，
断言 `data.requirements == []` + `degradations` 一条
（`requirement` / `REQUIREMENT_READ_FAILED`）+ 接口仍 **200**。

#### 改动

| 文件 | 改动 |
|---|---|
| `Nexora_Task/infrastructure/RequirementFacadeAdapter` | 新增 `IMPACT_REQUIREMENT_READ_FAILED`；`degradations()` 改用 `merge(DEPENDENCY, declared)`；新增 `callStrict`（只捕 `DataAccessException` → 503 保留 `cause`）；`requireByIds` / `isRequirementWritable` 走 `callStrict`；`findAllByIdsQuietly` 捕获 → 空映射 + 降级；抽出 `index()` 统一滤 `null` |
| `Nexora_Task/.../RequirementFacadeAdapterErrorTranslationTest`（新，11 条） | 写 503 保 cause、`isRequirementWritable` 失败 503 而非 `false`、写路径拒绝**不**记录降级（反向）、读失败降级、查不到**不算**降级（反向）、入参空短路不调门面、门面缺席读写分向、装配期与运行期并存、**不夹带别的 dependency**、编程错误不翻译、正常返回不包装且滤 `null` |
| `Nexora_App/.../TaskDegradationIntegrationTest` | 180 桩类型与断言收紧；新增 186；类注释用例表补 186 |
| `docs/modules/Nexora_Task/04-api-contract.md` | 新增 §1.7.5 M07 适配器实现表 + `isRequirementWritable` 的 409 陷阱 + 180 假绿的记录 |

#### 验证

- M08 `clean install`：**154 条**（143 + 11）、0 失败/错误/跳过。
- 集成组：**889 条 / 0 失败 / 0 错误 / 0 跳过**（3 分 27 秒），888 + 186。

变异（每次单独跑、恢复后确认无残留）：

| 变异 | 结果 |
|---|---|
| `isRequirementWritable` 失败时 `return false`（复刻缺陷机制） | **2 红** |
| `findAllByIdsQuietly` 去掉 `catch` | **1 红** |
| `merge(null, declared)`（去掉 dependency 过滤） | **1 红** |
| `IMPACT_REQUIREMENT_READ_FAILED` 改成与 `DEPENDENCY_UNAVAILABLE` 同值 | **1 红** |
| 撤掉读路径捕获后**重装 M08 再跑集成** | **186 红**（证明它不是假绿） |

#### 未做（下一轮）

- 剩余 **5 个适配器**仍零 `DataAccessException` 捕获：
  M06→M02、M09→M02、M09→M07、M09→M08、`Nexora_Resource`→M06。
- M09 的详情类端点是否补 `degradations`（需逐端点对照契约）。
- 前端构建、浏览器联调。

### 九十七、M09 的 M02 / M07 / M08 适配器补齐调用失败翻译（2026-10-29）

#### 现象（上轮「未做」5 个中的 3 个）

`Nexora_TestCase/infrastructure` 的 `OrganizationFacadeAdapter`（M02）、
`RequirementFacadeAdapter`（M07）、`TaskFacadeAdapter`（M08）此前**零
`DataAccessException` 捕获**。可达性核实：三个上游门面 Impl 均不做数据访问
异常翻译，读库失败原样抛出 ⇒ 运行期 **500**。§1.7.2（M06 适配器，第 93 轮）
已定下同型判据，本轮按同一组判据补齐。

#### 改动

| 文件 | 改动 |
|---|---|
| `OrganizationFacadeAdapter` | `findEmployeeByUserIdQuietly` 捕获 → 空 + `EMPLOYEE_READ_FAILED`；`degradations()` 改 `merge(DEPENDENCY, declared)`；删全仓零调用的 `findEmployeeQuietly` |
| `RequirementFacadeAdapter` | `findQuietly` 捕获 → 空 + `REQUIREMENT_READ_FAILED`；`requireLinkable`（快照 + `isRequirementWritable`）走 `callStrict` → 503 保 `cause`；删全仓零调用的 `titles()` / `isWritable()` |
| `TaskFacadeAdapter` | `findQuietly` 捕获 → 空 + `TASK_READ_FAILED`；`requireLinkable`（`findById` + `isTaskWritable`）走 `callStrict` → 503 保 `cause` |
| 三份 `*ErrorTranslationTest`（新，共 37 条） | 读降级、正常「不存在」不算降级、写 503 保 cause、404/409 有效结果不被吞、门面缺席、装配期与运行期合并、过滤其他 dependency、编程异常不翻译 |

**关键判据（与第 96 轮一致）**：`isRequirementWritable` / `isTaskWritable` 的
返回值会被塞进「只读」位，失败返 `false` 会报 409「只读」——判定入口必须
503 不能降级；桩必须用 `DataAccessResourceFailureException` + 断言具体 503。

**§1.7.1 保持不变**：`TestCaseAccessGuard#roleOf` 经 M02 解析失败仍是
降级记录 + 最终 403（角色退化为 `NONE`）。改成 503 是契约变更（需新增面向
用户的错误码），已登记待拍板，本轮未动。

#### 验证

- M09 `clean install`：**156 条 / 0 失败 / 0 错误 / 0 跳过**（此前 119 + 新增 37）。
- 集成组：**889 条 / 0 失败 / 0 错误 / 0 跳过**（约 3 分 51 秒；本轮首次跑因
  Docker Desktop 未启动、PG 5432 拒连而全量报错，拉起 bigdata-major 后复跑通过）。

变异（撤分支 → 红 → 恢复绿，复刻缺陷机制而非语法表面）：

- 撤 `isRequirementWritable` / `isTaskWritable` 的 `callStrict`（改返 `false`）→ 各红
- 撤读路径捕获 → 红
- `merge` 去掉 dependency 过滤 → 红

#### 未做（下一轮）

- 剩余 **3 个适配器**仍零 `DataAccessException` 捕获：M06→M02、`Nexora_Resource`→M06。
- M09 的详情类端点是否补 `degradations`（需逐端点对照契约）。
- M09 §1.7.1（M02 故障 → 写授权 403）待拍板（方案 A/B/C，见契约）。
- 前端构建、浏览器联调。

### 九十八、M06→M02 与 M11→M06 两个适配器补齐（2026-10-29）

#### 现象（上轮「未做」第 1 条的最后两个）

| 适配器 | 此前的形态 | 后果 |
|---|---|---|
| `Nexora_Project/infrastructure/OrganizationFacadeAdapter` | 只判 Bean 是否存在，**零 `DataAccessException` 捕获** | 运行期故障 → **500** |
| `Nexora_Resource/infrastructure/ProjectFacadeAdapter` | 同上 | 运行期故障 → **500** |

可达性核实：M02 的 `OrganizationQueryFacadeImpl` 只是
`repository.findByTenantAndId(...).map(...)`；M06 的
`ProjectQueryFacadeImpl` / `ProjectVisibilityFacadeImpl` 只在
`IllegalArgumentException` 上翻译——**两者都不捕获数据访问异常**，
读库失败原样抛给调用方。因此「门面在、调用失败」是**可达**的。

#### 缺陷一：M06 的写路径降级会变成「看起来合理的 4xx」

M06 是三处 M02 适配器里**唯一同时有读写两条路径**的（M07/M08/M09 的已在第 95–97 轮修完）：

```java
requireOrganization(...)   // 降级为空 → PROJECT_ORGANIZATION_NOT_FOUND（404「归属企业不存在」）
requireEmployee(...)       // 降级为空 → PROJECT_MEMBER_EMPLOYEE_NOT_FOUND（404「员工不存在」）
requireActiveEmployee(...) // 降级为 false → PROJECT_MEMBER_EMPLOYEE_INACTIVE（409「已离职或已禁用」）
```

三个都是「看起来合理的 4xx」——**比 500 更难排查**，因为用户和排查者
都会相信错误码给出的方向。判据与第 96 轮完全一致：**判定入口不能降级**。

#### 缺陷二：M11 的 `confirmLink` 从**读路径**里捞目标项目

比 M06 更隐蔽的一处。`ResourceQueryService#confirmLink`：

```java
List<ProjectBrief> candidates = assembler.candidates();   // ← 读路径
ProjectBrief target = candidates.stream()
        .filter(project -> project.id() == projectId)
        .findFirst()
        .orElseThrow(() -> new NexoraException(
                ResourceErrorCode.RESOURCE_PROJECT_NOT_FOUND, ...));   // → 400
```

`candidates()` 会调 M06 的 `visibleProjects`。修好适配器后它**降级为空列表**，
于是「项目模块挂了」被翻成 **400「关联的目标项目不存在」**——
用户会去核对一个本来正确的项目 id，或怀疑自己没有权限。

#### 改动

| 文件 | 改动 |
|---|---|
| `Nexora_Project/.../OrganizationFacadeAdapter` | 新增 `IMPACT_ORGANIZATION_READ_FAILED`；`degradations()` 改 `merge(DEPENDENCY, declared)`；新增 `callStrict`（只捕 `DataAccessException` → 503 保 `cause`）；三个 `require*` 走它；五个 `find*Quietly` 捕获 → 空 + 降级 |
| `Nexora_Project/.../OrganizationFacadeAdapterErrorTranslationTest`（新，19 条） | 写 503 保 cause（企业 / 员工 / 在职状态各一条）、写失败**不**记降级（反向）、不存在仍 404 / 不在职仍 409（反向）、五个读路径降级、同名失败只记一条、查不到**不算**降级、门面缺席读写分向、装配期与运行期并存、**不夹带别的依赖**、空账号短路、编程错误不翻译、正常返回不包装 |
| `Nexora_Resource/.../ProjectFacadeAdapter` | 新增 `requireVisibleProject`（写判定，`callStrict` → 503 保 cause）；`visibleProjects` / `projectsByIds` 捕获 → 空 + WARN；抽出 `doVisibleProjects` 保持原逻辑 |
| `Nexora_Resource/domain/ResourceErrorCode` | **新增** `RESOURCE_DEPENDENCY_UNAVAILABLE`（503） |
| `Nexora_Resource/.../ResourceViewAssembler` | 新增 `requireVisibleProject` 委托（把快照映射成 `ProjectBrief`） |
| `Nexora_Resource/.../ResourceQueryService#confirmLink` | 目标项目校验从读路径 `candidates()` 改为写路径 `requireVisibleProject` |
| `Nexora_Resource/.../ProjectFacadeAdapterErrorTranslationTest`（新，11 条） | 写 503 保 cause（可见性查询 / unrestricted 查详情两条分支各一）、不可见返回空（有效业务答案、不白跑 findById）、可见且存在返回快照、无用户短路、两条读路径降级、确实没有可见项目不算降级、unrestricted 走 `findAllByTenant`（空 id 集不能走 `findAllByIds`）、编程错误不翻译 |
| `Nexora_Resource/.../ResourceApplicationLinkedEventPublishTest` | 桩跟随新路径（补 `requireVisibleProject` 与 `currentUserId`）；**新增 1 条**「候选集为空也能确认」 |

> **M11 为什么读路径不给 `degradations`**：本模块的读接口在契约里
> **没有**该字段，前端 `api.ts` 也明确写「一个都不带」，设计 §2.10 规定的表现是
> 「项目名显示 `#12`」。补降级提示属**契约变更**（前端要加渲染位），本轮不做。
> 因此读路径只记 WARN 日志——这与 M06/M07/M08/M09（读接口有该字段）**不同，
> 是契约差异而非遗漏**。

#### 验证

- M06 `clean install`：**157 条 / 0 失败 / 0 错误 / 0 跳过**（138 + 19）。
- M11 `clean install`：**164 条 / 0 失败 / 0 错误 / 0 跳过**（153 + 11 + 1 新用例）。
- 集成组：**889 条 / 0 失败 / 0 错误 / 0 跳过**（3 分 43 秒），与上轮同口径。

变异（每次单独跑、恢复后确认 `git diff` 无残留）：

| 变异 | 结果 |
|---|---|
| M06 `callStrict` 去掉 catch（复刻缺陷机制） | **4 红** |
| M06 读路径绕过 catch | **1 红** |
| M06 `merge(null, declared)`（去掉 dependency 过滤） | **1 红** |
| M11 `callStrict` 去掉 catch | **2 红** |
| M11 读路径绕过 catch | **1 红** |
| M11 `confirmLink` 退回读路径 `candidates()` | **0 红 → 补用例后 1 红** |

> ⚠️ **记一次真实的假绿**：M11 那个变异第一次跑是 **BUILD SUCCESS**。
> 原因：测试给 `candidates()` **和** `requireVisibleProject` 都做了桩，
> 两条路径都能拿到目标项目，退回读路径时用例照样通过。
> 补的用例把**读路径候选集桩成空列表**——只有写路径能成功，
> 于是退回读路径立刻报 400。**桩不能同时满足两条候选路径，否则测不出走的是哪条。**

#### 「7 个适配器」清零

第 94 轮登记的「7 个适配器仍零 `DataAccessException` 捕获」到本轮**全部修完**：

| 轮次 | 适配器 |
|---|---|
| 95 | M08→M02 |
| 96 | M08→M07 |
| 97 | M09→M02 / M09→M07 / M09→M08 |
| 98 | **M06→M02 / M11→M06** |

#### 未做（下一轮）

- M09 的详情类端点是否补 `degradations`（需逐端点对照契约）。
- M09 §1.7.1（M02 故障 → 写授权 403）待拍板（方案 A/B/C，见契约）。
- M11 读接口是否补 `degradations`（**契约变更**，需先拍板）。
- 前端构建、浏览器联调。

### 九十九、M09 降级记录补齐到响应（2026-10-29）

#### 现象（前几轮一直挂着的「M09 详情端点是否补 `degradations`」）

核对结论：**确实没有**。`Nexora_TestCase` 的 web 层有 **35 处 `Result.success(...)`**，
**没有一处**传第二个参数。适配器里的降级记录（§1.7.2 / §1.7.3 两轮刚修完）被记下来了，
却**没有通道送到响应**——前端看到空值，仍无从区分「本来就没有」与「依赖挂了」。

这与第 94 轮修的 M08 `TaskController#detail` 是**同一缺陷形态**：
「降级在适配器里被记录，却到不了响应」。

#### 顺带抓到的真实缺口：`guard.degradations()` 不含 M04

`TestCaseAccessGuard#degradations()` 只汇总四个门面
（project / organization / requirement / task）——**没有 `systemAdapter`**。
而用例摘要的 `priorityLabel` 来自 M04（`SystemFacadeAdapter.priorityLabels`）。

因此「列表只转发 `guard.degradations()`」会让优先级标签降级**完全无声**：
用户看到「优先级显示成 `P1` 原始编码」，而不知道是字典模块挂了。
`TestCaseQueryService#degradations()` 必须**自己合并 M04**。

#### 改动

| 文件 | 改动 |
|---|---|
| `TestCaseQueryService` | 新增 `degradations()`：`guard.degradations()` + **`systemAdapter.degradations()`**（M04 只在列表用，guard 不含它） |
| `TestCaseDetailQueryService` | 新增 `degradations()` 转发 guard |
| `TestCaseVersionQueryService` / `TestCaseChangeLogQueryService` / `TestProjectQueryService` | 各自新增 `degradations()` 转发 guard |
| `TestCaseController` | 详情 + 三个列表端点带降级（4 处） |
| `TestCaseHistoryController` | 版本列表 / 版本详情 / 变更记录带降级（3 处） |
| `TestProjectController` | 列表 / 详情带降级（2 处） |
| `Nexora_App/.../TestCaseDegradationIntegrationTest`（新，8 条） | 详情三类名字各自降级（M02/M07/M08）、版本列表 / 变更记录 / 测试项目列表三个端点的通道、M04 优先级标签降级、无降级时字段缺席 |

**刻意没加的端点**（判据：视图里有没有跨模块解析出来的字段）：
`/tags`（只返回 labelId，不解析名称）、`/links`、`/attachments`（本模块表）、
`/test-suites/**`（套件树只用本模块名称）。

#### 测试过程中踩到的三个坑（都记在用例注释里）

| 坑 | 表现 | 修法 |
|---|---|---|
| `degradations` 无降级时**字段整个缺席** | `JsonPath.read("$.degradations")` 抛 `PathNotFoundException`，被误读成断言失败 | 辅助方法捕获该异常返回空列表 |
| 版本列表**空集合不解析姓名** | `list` 对 `slice.items()` 做 stream，空集合时 `employeeNameOfOperator` 根本不调，桩永不触发 | 先制造一条版本记录 |
| 改**标题**不产生版本 | `VERSION_TRIGGERING_FIELDS` 只有 `steps` / `precondition` / `expectedResult` | 改「前置条件」而非标题 |

> 第 2、3 条是 183「空集合提前返回」的同一个坑，
> 而且**第 3 条在修第 2 条时又踩了一层**——以为「更新就会产生版本」，
> 实际是「只有特定字段的更新才产生版本」。

#### 验证

- M09 `clean install`：**156 条 / 0 失败 / 0 错误 / 0 跳过**。
- 集成组：**897 条 / 0 失败 / 0 错误 / 0 跳过**（3 分 19 秒），889 + 8。

变异（每次单独跑、恢复后确认无残留）：

| 变异 | 结果 |
|---|---|
| 详情端点去掉 `degradations` 参数 | **3 红** |
| `TestCaseQueryService` 不合并 M04，只转发 guard | **1 红** |

#### 未做（下一轮）

- M09 §1.7.1（M02 故障 → 写授权 403）待拍板（方案 A/B/C）。
- M11 读接口是否补 `degradations`（**契约变更**，需先拍板）。
- 前端构建、浏览器联调。

### 一百、O-4 角色详情菜单权限区块门控（2026-10-29）

#### 改动

- `RoleDetailPage` 仅在当前用户同时拥有 `iam:role:manage` 与 `system:menu:view` 时显示「菜单权限」Tab、内容区，并允许请求 M04 菜单树。
- `useMenuTree(enabled)` 将权限条件交给 TanStack Query 的 `enabled`，避免未授权时仍请求 `/system/menus/tree`。
- 更新 IAM 页面契约、API 注释与 O-4 台账。后端权限未改；前端显隐只用于体验控制，后端仍独立校验。
- 新增三种权限组合测试：仅有角色查看（即使有菜单查看仍不可见）、两项所需权限齐全、角色管理存在但缺菜单查看；分别断言 Tab 和请求行为。
- 测试审查发现 spy 调用历史会跨用例累积，已在 `beforeEach` 重置，避免“未调用”断言被前一用例污染。

#### 验证

- 聚焦角色详情用例：**3 条通过**。
- 前端完整测试：**92 个文件 / 757 条通过**。
- `npm run format:check`：通过。
- `npm run lint`：0 错误，3 条既有 Fast Refresh 警告（`badge.tsx`、`button.tsx`、`tabs.tsx`）。
- `npm run build`：TypeScript 与 Vite 生产构建通过；既有主 chunk 大于 500 kB 的警告未处理。
- `git diff --check`：通过。
- 未做浏览器联调；本轮未启动 Vite 开发服务器、Chrome/CDP 或后端服务。

### 一百二十四、M08 预估工时列宽缺陷：10000 存不进库（2026-10-30）

#### 这是本轮最重要的发现

补用例 79–86 时，85（`EstimatedHours(10000)` 允许）在单元测试里**通过**了。但它只证明
**领域层放行**，不知道列宽。真实情况：

```text
select 10000::numeric(6,2);
ERROR:  numeric field overflow
DETAIL:  A field with precision 6, scale 2 must round to an absolute value less than 10^4.
```

`V800` 把 `project.task.estimated_hours` 写成 `numeric(6,2)`（最大 **9999.99**），
而同一张表的 `ck_task_estimated_hours` 允许 `<= 10000`，`EstimatedHours` 的上限也是 10000。
**约束允许的值，列容量装不下** → 用户 `POST /api/v1/tasks` 带 `estimatedHours: 10000`
得到的是 **500**（领域层已放行，库层才炸），不是 400。

#### 改动

- 新增 `V803__task_estimated_hours_precision.sql`：`ALTER COLUMN estimated_hours TYPE numeric(7,2)`。
  **不动 CHECK、不动领域层上限**——三份文档（`01` §4.6 / `02` §2.2.6 / `03` 的 CHECK）
  一致写 10000，没有一处写 9999.99；9999.99 只是 `numeric(6,2)` 的**溢出点**，不是业务规则。
  `V800` 保持原样（迁移不可改）。
- 两条成对的回归守卫：
  - `TaskPersistenceIntegrationTest#预估工时上限可落库` —— 库层存得进、读回 `10000`、标度 2 位；
  - `TaskApiIntegrationTest#预估工时上限可通过接口写入` —— 用户看到 **201** 而不是 500。
- 文档：`03-database-design.md` 新增 §1.3（三个方案的取舍 + 复现命令 + 「为什么必须集成测试」）、
  §1.2 迁移清单补 V803（标题由「三个脚本」改为「四个」）；`01`/`02`/`09-test-plan` §2.6.1 同步；
  代码注释里的 `numeric(6,2)` 全部改为 `numeric(7,2)`（`EstimatedHours`、`CreateTaskRequest`、`TaskEntity`）。

#### 验证（真红 → 真绿，不是「绿在写时」）

| 步骤 | 结果 |
|---|---|
| 加 V803 **之前**跑新用例 | **红**：`numeric field overflow` |
| 加 V803 之后 | **绿**：18 项持久化用例全通过，Flyway 记录 `803 - task estimated hours precision` |
| 把 `nexora_test` 的列临时改回 `numeric(6,2)` | **两条同时红**（API 那条报「创建任务失败：状态=500」） |
| 改回 `numeric(7,2)` | 转绿（`information_schema` 确认 `7,2`） |

#### 同类问题全仓扫描（判据：CHECK 允许值 > 列容量）

| 模块 | 列 | 结论 |
|---|---|---|
| M08 | `estimated_hours` | **已修** |
| M08 | `task_work_log.hours numeric(5,2)` | 够用（CHECK `<= 24`，需 2 位整数，有 3 位） |
| M11 | `cpu_usage_pct numeric(5,2)` | 够用（CHECK `BETWEEN 0 AND 100`，需 3 位，正好 3 位） |
| M11 | `load1/5/15 numeric(8,2)` | 无上界约束，容量 6 位整数足够 |
| M12 | `numeric(20,4)` ×4 | 16 位整数，无风险 |

**全仓只有 M08 这一处**。

#### 集成组结果（904 项）

- 首次跑：**904 项 / 1 失败 / 4 错误**，5 条全部是 `Loki 不可达`
  （`LogApiIntegrationTest`、`LogIngestIntegrationTest`、`LogLokiIntegrationTest`）。
- 根因是**环境**：`nexora-loki` 容器 3 小时前被 OOM 杀掉（`Exited (137)`），
  `curl :3100/ready` 返回 502。**不是代码问题**。
- 处理：`docker start nexora-loki`（重启**既有**容器，未拉镜像、未起新容器），
  `:3100/ready` 恢复 200 后重跑那 3 类 → **26 项全绿**。
- 因此集成组实际为 **904 项全绿**；与本轮改动相关的 M08 部分（API 12 + 持久化 18）单独验证通过。

### 一百八十四、P1 完成：全部列表页筛选区已统一（2026-11-03）

> 承接一百八十三。分三批改完 8 个页面的筛选区，提交 `7698bd0d` / `2941564f` / `85539f93`。

#### 改完的页面与效果

| 页面 | 改前 | 改后 |
|---|---|---|
| 项目 | 3 字段上下堆叠（~100px） | 单行横排（~54px） |
| 服务器 | 4 字段上下堆叠 | 单行横排 |
| **审计日志** | **8 字段两行（250px）** | 主区 3 字段 + 更多筛选（**~150px**，一屏 8→11 条） |
| **需求池** | 两行 + 负责人行 + 提示行（~200px） | 主区 4 字段 + 更多筛选（**~90px**） |
| 任务池 | 两行（~200px） | 主区 4 字段 + 更多筛选（**~90px**） |
| 成员 / 资源 / 应用 / 需求模板 / 任务树 | 字段上下堆叠 | 字段横排（每个 56→32px） |

**用户账号页无需改** —— 它本来就是单行 2 控件。

#### 三个可复用的做法

1. **说明文字不要放进筛选条**：`FilterBar` 的高度上限是 64px，把「默认只显示活跃项目」
   这类规则解释塞进去会顶到 78px。它们是**规则解释**，放在条外一行小字。
2. **单字段说明改 `title`**：任务池的「只能选一个状态（后端只接受单值）」原来各占一整行
   `<p>`，改成 `title` 属性后信息保留、高度归零。
3. **批量替换前先核「次数 == Label 次数」**：`space-y-2` 在别的页面也用于表单/卡片，
   直接全局替换会误伤。五个页面实测 3/3、3/3、2/2、1/1、1/1，才敢批量改。

#### ⚠️ 一个工具缺陷（已修）

`ui_shots.mjs` 两次截图之间改了代码时，`Page.navigate` 到**同一 URL** 会复用页面，
截出来的图与上次**逐字节相同**（md5 一致）—— 「改了没生效」与「截图是旧的」无法区分。
已加 `Network.setCacheDisabled`。

#### P2：`monitor` 总览（✅ 已修，`0c0a3d3b`）

> ⚠️ **这一条我上一版写错了**：原文判断「下半屏空是因为数据量少（5 台服务器），
> 不是布局 bug，不建议机械推进」。项目方直接指出「这还不是 bug？」—— **判断是错的**。

一个叫「总览」的页面，本来就该有「总体健康度 + 最近告警 + 服务器明细」三层。
原来的实现只有「标题 + 四个告警计数色块 + 服务器卡片网格」，
本质是**把服务器列表换个卡片样式当总览** —— 缺的是**信息架构**，不是数据。
「数据少」不能解释「页面空」：空态应该由设计处理，而不是留白。

改动：

| 层 | 内容 |
|---|---|
| 指标卡（4 个） | 服务器数 / 在线率 / 触发中告警 / 待触发告警 |
| 左栏（2/3） | 服务器卡片网格（离线服务器也在，它最需要被看见） |
| 右栏（1/3） | **最近告警列表**（`useAlerts` 取 8 条）—— 原来只有「触发中 9」这个数字，看不到是哪 9 条 |

⚠️ 保留了原有的三处「可能没有值」渲染规则（**无数据 / — / 0 三者必须分开**）：
把「采不到」渲染成 0 会让一台死掉的机器看起来 CPU 空闲。

⚠️ 测试跟着改（设计变更必须回写下游断言）：mock 补 `useAlerts`，
并新增一条「告警区渲染真实告警行」的用例 —— 否则右栏可能永远渲染空态而没人发现。

#### P3：仍然不推进（但理由和上面不同）

| 项 | 真实原因 |
|---|---|
| `system-configs` 单列 | 只有 2 行配置。左侧分组导航需要「配置项分组」这个**数据维度**，现在没有 |
| 表单/详情页 | 99 页里多数是表单，现有间距（`space-y-4` + `p-5`）本身合理 |

⇒ 这两项与 `monitor` 不同：`monitor` 是「有数据但没用上」，这两项是「确实没有那个维度」。

### 一百八十三、UI 布局重构落地：P0 全部 + P1 部分（2026-11-03）

> 用户要求「P0–P3 一次性改完」。本轮**做完了 P0 的全部**和 P1 里**不需要逐页改结构**的部分；
> P1 的筛选区替换、P2 仪表盘重排、P3 表单页**未做**，原因写在最后（如实）。

#### 已落地

| 项 | 内容 | 影响面 |
|---|---|---|
| **侧栏分组** | `src/app/nav-groups.ts`：4 组（我的工作 / 研发交付 / 运维观测 / 平台管理），**按路径前缀推导**，不改 13 个模块的 `navItems` | 全部页面 |
| **分组守卫** | `nav-groups.test.ts` 6 项：每个 navItem 必被命中、不丢项、规则不重叠、`/profile` 不被 `/projects` 吞 | — |
| **AppLayout 重写** | 侧栏 240px + 折叠（状态存 localStorage）+ 顶栏（面包屑 / `⌘K` 跳转 / 通知 / 租户 / 头像）+ `<md` 隐藏侧栏 | 全部页面 |
| **工作台** | 新增 `src/pages/WorkbenchPage.tsx`，`/` 不再重定向到 `/system/tenants` | 落地页 |
| **三个壳组件** | `page-header.tsx`（说明限 1 行）、`filter-bar.tsx`（单行 + 「更多筛选」折叠）、`data-table.tsx` 升级（`width`/`flex`/`align`/`density`/`stickyHeader`） | 新页面 + 后续替换 |
| **标题统一** | 92 处 `text-lg`/`text-xl` → `text-xl font-semibold tracking-tight`（20px） | 92 个页面 |
| **去掉双重 padding** | 13 个页面根容器的 `p-6`（`AppLayout` 已有 `p-5` ⇒ 原来共 44px） | 13 个页面 |

#### ⚠️ 一个刻意的设计取舍

`data-table.tsx` 有 **63 个使用点**。没有把 `table-fixed` 设成默认 ——
`table-fixed` 下没有 `colgroup` 的列会**等宽**，会把现在还算能看的表格一起弄坏。
改成：**传了任意一列 `width`/`flex` 才切到 `table-fixed`**，现有页面零变化。

#### 验证

- `npm run typecheck`：通过
- `npm run lint`：0 错误 / 3 条既有 Fast Refresh 警告
- `npm run test -- --pool=vmThreads`：**128 文件 / 1003 项全绿**（原 127/997，新增分组守卫 6 项）
- 截图对比：`.workbuddy-ai/ui-shots/`（改前）vs `ui-shots-v2/`（改后）
  - `/` 标题从「租户管理」变成「工作台」，有 4 个指标卡 + 两个列表卡
  - `/projects` 侧栏从 60 项平铺变成 4 组（首屏只展开 5 项），顶栏有面包屑，表格撑满
  - `/audit/logs` 有面包屑、标题 20px、表格撑满，无贴边

#### 未做（如实）

| 项 | 为什么没做 |
|---|---|
| **P1 筛选区替换** | `FilterBar` 组件已就绪，但 12 个列表页的筛选区结构各异（`audit/logs` 8 个字段两行、`projects` 卡片内 3 字段、`iam/users` 单行）。逐页替换要读结构 + 改 JSX，**每页都是独立改动**，风险与工作量都在「结构」而不是「样式」 |
| **P2 仪表盘信息层级重排** | 那是产品设计（放哪些卡片、什么优先级），不是布局修复。现状的空白主要是**数据量少**（5 台服务器），加内容需要新接口 |
| **P3 表单/详情页** | 同上，且 `system-configs` 的左侧分组导航需要新的数据维度（配置项分组） |

⇒ 这三项建议按页推进，每页单独提交，便于回滚。

### 一百八十二、UI 布局诊断与重构方案：问题在骨架，不在视觉细节（2026-11-03）

> 用户判断：「整个的页面布局太垃圾了，UI 布局方面是要重新设计」。
> 本轮**只做诊断 + 方案 + 可交互原型**，不改产品代码（按「先记录、最后统一改」）。

#### 做法

起三个进程（后端 8086 / Vite 5173 / headless Chrome 9333），新增
`scripts/qa/ui_shots.mjs` 对 **12 个代表性页面**截图（1440×900），逐张看。
⚠️ Vite 只监听 `::1`，`127.0.0.1:5173` 连不上 —— 必须用 `localhost`。

#### 最要紧的一条

**`frontend/src/App.tsx:84`**：`<Route index element={<Navigate to="/system/tenants" replace />} />`
—— **登录后落地到「租户管理」**，一个平台级管理页。没有工作台，用户无法建立
「我在哪、我要做什么」的认知。这一条单独就能解释「第一眼很垃圾」。

#### 6 类问题（共 13 条，逐条带代码位置）

| 类 | 代表 |
|---|---|
| 全局骨架 | 落地页是租户管理；**60 个导航项平铺在 224px 侧栏**（≈2160px 高）；顶栏 56px 只有右侧 2 个控件；无响应式；有 `--sidebar-*` token 却没有 sidebar 组件 |
| 页面骨架 | 没有 `PageHeader`；筛选区三种形态（100px / **250px** / 单行）；表格宽度策略不统一（projects 留白 200px、iam-users 撑满） |
| 表格 | 列宽靠内容撑（「企业」比「名称」宽）；无排序/固定表头；编码列有**无图例的单字母方块** |
| 仪表盘 | monitor 3 列卡片内容稀疏、**下半屏 2/3 全空** |
| 单列页 | system-configs 2 行表格占满 1240px，下半屏全空 |
| 信息架构 | 60 项无分组（实际有 4 类）；无工作台 |

#### 方案要点

- 侧栏 240px + **4 组折叠**（我的工作 / 研发交付 / 运维观测 / 平台管理）；
  ⚠️ 分组**按路径前缀推导**，不改 13 个模块的 `navItems`（零侵入），
  代价是必须配一条 `nav-group-coverage.test.ts` 守卫（每个 navItem 必被命中）。
- 顶栏：面包屑 + `⌘K` 全局跳转 + 通知 + 用户菜单。
- 三个壳组件：`PageHeader` / `FilterBar`（单行、≤64px）/ `DataTable`（`table-fixed`、撑满、sticky 表头、三态内置）。
- `/` 改为工作台（指标卡 + 我的待办 + 最近访问 + 告警摘要）。
- 分批：**P0 壳**（一次解决 7 条，不碰业务逻辑）→ P1 列表页 → P2 仪表盘 → P3 表单/详情。

产物：[`UI-LAYOUT-REDESIGN.md`](UI-LAYOUT-REDESIGN.md) +
可交互原型 [`prototypes/ui-layout-v2.html`](prototypes/ui-layout-v2.html)。

#### 未做

不改配色/字体/圆角；不改业务逻辑与接口；不做暗色模式与移动端（P0 只保证 1024px 不崩）。

### 一百八十一、O-11 结案：M05 的 12 项拍板 + 挖出 BUG-01（2026-11-03）

> 项目方授权助手代为决定（「你决定就行」）。逐条决策见 [`O-11-DECISION.md`](O-11-DECISION.md)。

#### 现状核对（先查再拍，12 项里 6 项其实已经实现了）

| 已实现 | 空白 | 需文档修正 |
|---|---|---|
| Q1 保留期 180/1095、Q3 分层、Q4 不用 Quartz、Q6 导出双上限、Q7 无 Filter（落库时采 IP）、Q11 不改 Core | Q5 写入指标、Q10 计数器 | Q2 schema、Q8 四道防线、Q12 DENIED 缺口、Q14 租户保留期 |

⚠️ **Q2 推翻了文档自己的建议**：`10-open-questions.md` 建议「落 `core`」，
但 `V503` 早已把审计表移到 `audit` schema —— 现状就是 `audit`，**改成 `core` 才是改已应用迁移**。
文档建议的核心理由（「不用改已应用迁移」）算错了方向。

#### 唯一改了库层的：Q9

`ck_audit_log_time_order` 从 5 分钟放宽到 **24 小时**（`V510` + `V511`）。
理由：该 CHECK 一失败就是「INSERT 失败 → 降级 → **丢一条审计**」，
而 M05 的第一标准是「不丢」。时钟偏差是运维问题，不是数据正确性问题。
5 分钟的判据没消失 —— 它搬到了应用层（改写为 `now()` + WARN），
两者关系必须是「应用层窗口 ≪ 库层窗口」。

#### ⚠️ 落地过程挖出 BUG-01（P1，只记录未修）

V510 之后发现 `audit.audit_log_2026_09` 仍是 5 分钟。我据此写了 V511 判断
「该分区不是从父表继承的」—— **判断错了**：查 `pg_class.relkind` + `pg_inherits` 后确认
**它根本不是分区**，是归档 detach 后留下的独立空表（0 行 / 40 kB）。

再追 `audit.audit_archive_batch`，看到 4 条 `FAILED`，`failure_reason` 是
「批次状态为 **DETACHED**，不允许执行「校验」（要求 EXPORTED）」——
**状态机拒绝被记成了 `FAILED`**，丢掉了「这张表已经 detach」这个不可逆事实。
运维看到 `FAILED` 会去重试归档，而重试必然失败。

⇒ V511 保留（幂等防御性），**但它的注释诊断是错的**；因已应用、改文件会导致
Flyway checksum 不匹配，只能在 `O-11-DECISION.md` 里更正。

#### 未做

- Q5 的 `audit_write_total` 计数器（需改构造函数，影响测试面）；
- Q8 的数据库账号分离（部署阶段）；
- Q13 的 M10 Agent 标识核对（移交）。

### 一百八十、全面测试启动：安全 37 项零缺陷 + 性能挖出 2 个 N+1（2026-11-03）

> 方案任务盘点：只剩 **O-11**（M05 的 12 项产品参数建议值）待拍板，不阻塞测试。
> 用户要求「安全 / 性能 / UI 布局」全面测，**发现问题先记录、最后统一改** ⇒
> 新建 [`QA-FINDINGS-2026-11.md`](QA-FINDINGS-2026-11.md) 作为唯一记录处。

#### 新增两个探测器（`scripts/qa/`，与 `scripts/e2e/` 分开）

| 脚本 | 用途 |
|---|---|
| `security_probe.py` | 认证 / 授权提升 / 凭据泄露 / 注入 / 路径穿越 / 登录防护，6 段 37 项 |
| `perf_probe.py` | 9 个端点的 P50/P95、规模放大比、10×5 并发 |

⚠️ 为什么单独放 `scripts/qa/`：e2e 的「全绿」是**功能正确性**的判据，
探测器的红只是「值得人看一眼」。混在一起会让 e2e 的全绿失去意义。

#### 安全：33 PASS / 4 SKIP / **0 缺陷**

最值得记的一条：数据库查询端点的多语句被**应用层只读检查器**拦掉
（`DATABASE_SQL_NOT_ALLOWED：R2 只允许单条语句（实际 2 条）`），
不是靠数据库权限兜底 —— 这是对的，因为超级用户连接下「靠数据库拒绝 DDL」会失效。

⚠️ **第一版探测器的三处判据本身是错的**，修完才得到这个数字：
1. 用「不存在的用户名」连打 6 次测限流 ⇒ 锁定是按**账号**累加 `failed_attempts`，
   不存在的账号没有那一行 ⇒ 永远 401 ⇒ 差点记成「无限流」；
2. 把 `hasApiKey` 这个**布尔元信息**判成密钥泄露（按关键词判定）；
3. 把「API 响应没有 CSP」判成后端缺陷（后端是纯 API，不托管前端）。

#### 性能：2 个确定的 N+1（P1）

| 编号 | 位置 | 机制 |
|---|---|---|
| **PERF-01** | `ProjectQueryService.toViews()` | 每行 **5 次**查询：企业名 / 员工名（均无缓存）+ 成员 COUNT + 迭代 `findByProject().size()` + 里程碑 `findByProject().size()` |
| **PERF-02** | `RequirementQueryService.page()` | 每行 **3 次**：员工名 + 子需求数 + 评论 total（`projectNames` 是批量的，**做对了**） |

实测：项目列表 100 条 **P50 791ms**，需求列表 100 条 **428ms**；
而服务器/用户列表 100 条只有 **22-24ms** —— 同框架同库同机器，
⇒ 不是框架问题，是这两个列表的实现问题。

⚠️ 两处 `findByProject(...).size()` 是**查出全部实体再取 size**，
即使不做批量，换成 `countByProject` 也能省掉「查全量」。

#### 未做

- 安全高危面（SSRF / 上传 / 命令注入 / 同租户细粒度越权）—— 见 findings §2.4；
- UI 布局审查（需 Vite + headless Chrome）—— 见 findings §四；
- **所有缺陷都只记录、未修**（用户要求最后统一改）。

### 一百七十九、夹具幂等（二）：`cross_tenant` 不再新建租户（2026-11-03）

> 上一轮（一百七十八）只修了服务器，`cross_tenant` 被列为「属独立一轮」。
> 本轮把它做完 —— 它比服务器累积**更严重**：O-68 修复后每个租户还会复制
> **6 个内置角色副本**（平台角色按规则跳过），而 A 侧的企业/项目/需求落在
> 长期存在的租户 1 里，跑 N 次就多 N 份，**且每次都是全绿**。

#### 改了什么

全部换成 **固定 code / name + 先查后建**，`STAMP` 从脚本里**删除**（留着就会有人再用它做名字）：

| 对象 | 幂等键 | 怎么判存在 |
|---|---|---|
| 租户 B | `code = xt-e2e` | `POST /tenants` **本身幂等**（D16：编码已存在且未归档 ⇒ 返回既有），另用 `GET /tenants?keyword=` 记「新建/复用」 |
| 所有者 B | `username = xt-owner` | **先登录** —— 登录成功即证明存在且口令正确 |
| 企业 A / B | `xtorg-a-e2e` / `xtorg-b-e2e` | `GET /organizations?keyword=` |
| 项目 A / B | `XTAE2E` / `XTBE2E` | `GET /projects?organizationId=` |
| 需求 A / B | 标题（服务端生成 code） | `GET /requirements?projectId=` |
| T4b 七类资源 | 各自固定 code / name | 各自列表接口 |

新增三个 helper：`rows_of`（统一裸 `List` 与 `PageResult{records}`）、`find_row`、
`ensure_row`（先查后建 + 计数）。新增 `--expect-reuse` 参数：断言「本轮新建 0 项」。

#### ⚠️ 两个「只有实跑才暴露」的坑

1. **项目编码规则是「字母开头、仅字母数字、2–10 位」** —— 第一版写 `XTA-E2E`（带连字符），
   直接被 `VALIDATION_ERROR` 拦成 400。红因读起来像「建项目失败」，很容易被当成权限问题去查。
2. **建号接口不幂等**（`PlatformTenantUserProvisioningService.provision` 里
   `createUser` 撞唯一键就抛），而**用户没有跨租户列表接口**
   （`/iam/platform/tenants/{id}/users` 只有 POST）⇒ 唯一可用的存在判据是**先登录**。
   登录失败但账号其实存在（被停用/锁定）时，脚本给出**分开的红因**，而不是笼统的「建号失败」。

#### 验证（连跑三次 + 库层对账）

| 轮次 | 脚本 | `platform` / 关键表行数 |
|---|---|---|
| 第 1 次（含修正） | 48 / 0，新建 5 项 | 建出 `xt-e2e` 及其资源 |
| 第 2 次 | 48 / 0，**新建 0 / 复用 15** | 13 张表快照 |
| 第 3 次 `--expect-reuse` | **49 / 0**（多 1 条幂等断言） | **12 张表逐项一致** |

第 3 次与第 2 次 `diff` 的唯一差异：`platform.storage_object` **+1** ——
那一处**做不到复用**（key 由服务端预分配、没有「列出我的对象」的接口）。
脚本把它单独打进 `UNREUSABLE` 打印，**「做不到」和「没做到」必须能分开**。

#### 存量清理（同日完成）

20 个历史 `xt<时间戳>` 租户连同数据一并删除：**8729 行子表 + 20 个租户**
（`iam_role` 120 = 20×6 副本、`iam_role_permission` 8080）。

- **先备份**：`pg_dump -Fc` 整库 → `.workbuddy-ai/backups/nexora_e2e-20261103-before-xt-purge.dump`
  （1.8 MB / 167 张表），并用 `pg_restore -l` 确认可读。
- **删法**：对所有带 `tenant_id` 的 **157 张表**做迭代删除 —— 每轮全表 `DELETE`，
  捕获 `foreign_key_violation` 后下一轮再试，直到一轮删不动（实测 3 轮收敛），
  最后删 `core.tenant`，**全程一个事务**（失败即整体回滚）。
  ⚠️ **没有**用 `session_replication_role = replica` 一把梭：那会跳过全部外键校验，
  留下孤儿行且事后无法发现。
- **删后复检**：目标租户在 157 张表里 **0 行残留**；`tenant_total` 50 → **30**，
  `iam_role` 334 → **214**，`server` 113 → **100**，`iam_permission` **188 未动**。
- **回归**：`cross_tenant` 49/0（新建 0 / 复用 15）、`o68_owner_scope` 17/0、
  `iam_role_deep` 28/0 —— 租户 1 的 5 个用户与权限集完好。

#### 未处理（如实）

- `concurrency` 仍会累积**项目/需求**（`<STAMP>` 命名）—— 不影响心跳，未改。

### 一百七十八、夹具幂等：服务器不再累积（2026-11-03）

> 上一轮清了 107 台存量，但**根因没修** —— 脚本每次跑都新建一台、从不删。
> 用户确认后把建服务器的脚本改成幂等。

#### 改了什么

| 脚本 | 改动 |
|---|---|
| `full_chain` | S8 凭据/服务器改成固定名 `e2e-full-chain-cred` / `e2e-full-chain-srv` + 先查再建；**S9 探测项**同样（目标唯一，第二次跑会 `409 MONITOR_PROBE_TARGET_DUPLICATE`） |
| `concurrency` | `e2e-race-cred` / `e2e-race-srv` 同上；**C1 加前置等待** `wait_no_running_discovery()` |
| `monitor_alert` / `notification` | **本来就是幂等的**（`if servers: 复用`），未动 |

#### ⚠️ 两处「只有跑第二次才暴露」的红

1. **`full_chain` S9 的 409**：第 1 次 160/0 全绿，第 2 次 156/2 —— 探测目标唯一，
   直接 `POST` 就撞 `MONITOR_PROBE_TARGET_DUPLICATE`，**整段中断**，
   连后面「审计里有 `monitor.*`」也跟着级联红。
2. **`concurrency` C1 的 `[409, 409]`**：这是**复用带来的新问题** —— 旧写法每次用新服务器，
   前置天然干净；改成复用后，**上一轮触发的发现还在跑**（走 SSH，最长 120 秒），
   `trigger` 的 `findRunning` 第一道防线把两个请求都挡了 ⇒
   「并发只能成功一个」因此红，**看起来像并发防线坏了**。

#### 验证（连跑，不是单次）

| 脚本 | 结果 |
|---|---|
| `full_chain` | 160/0（新建）→ 156/2（暴露 S9）→ **160/0**（复用） |
| `concurrency` | 36/0（新建）→ 36/1（暴露 C1）→ **38/0** → **38/0** |
| `infra.server` 未删行数 | 3 → 4 → **4** → 5 → **5** |

⇒ **幂等的判据只能是「跑两次数量不变」**。跑一次永远证明不了 —— 这正是本轮
两个红都藏在「第二次」的原因。

#### 未处理（如实）

- `cross_tenant` 每跑一次建一个**新租户**（实测 13 台服务器分属 13 个租户）⇒
  服务器随租户走，改法涉及租户生命周期，属独立一轮
- `concurrency` 仍会累积**项目/需求**（`<STAMP>` 命名）—— 不影响心跳，未改

### 一百七十七、O-70 结案：多版本密钥环 + 可行动的错误消息（2026-11-03）

> 上一轮「心跳失败记 WARN」照出 106 台服务器全部离线的真因：**主密钥换过、旧凭据解不开**。
> 用户拍板「①② 按顺序做」。

#### ① 多版本密钥环

修复前 `AesGcmSecretCipher` 只有**一把**密钥 + **一个**版本号，版本不等直接拒绝：

```java
private final SecretKey masterKey;
private final String keyVersion;
if (!keyVersion.equals(parsed.keyVersion())) throw ...
```

改为「**版本 → 密钥**」的映射：`encrypt` 用当前版本，`decrypt` **按密文头里的版本**取密钥。
配 `nexora.secret.previous-keys.<版本>` 放旧密钥（**只解密**）：

```yaml
nexora:
  secret:
    master-key: ${NEXORA_SECRET_MASTER_KEY}       # 新密钥
    key-version: v2
    previous-keys:
      v1: ${NEXORA_SECRET_MASTER_KEY_V1}           # 旧密钥，只解密
```

- 不配 `previous-keys` 时行为与单密钥**完全一致**（原有 11 项测试全绿）
- 构造时校验「旧密钥版本不得与 `key-version` 同名」—— 同一版本两把密钥会让
  「该用哪把」没有答案，静默取一个等于一半密文解不开

#### ② 错误消息改为可行动

旧消息：「密钥版本不匹配：密文为 v1，当前主密钥为 v2（**旧密钥需保留以便解密**）」
—— 而当时配置里**根本没有地方放旧密钥**，这句指引了一个不存在的配置项。

新消息：列出「已配置的版本」，并指出该配到 `nexora.secret.previous-keys.v1`。

#### 验证

| 项 | 结果 |
|---|---|
| `AesGcmSecretCipherRotationTest` | **4 项** |
| 成对变异 | **4/4**（decrypt 只用当前密钥 → 2 红；忽略 previous-keys → 2 红；去掉同名检查 → 1 红；消息退回旧版 → 1 红） |
| 全仓 `clean install` | **26 项目 / 319 XML / 3364 项 / 0 失败 / 5 跳过** |

**端到端三态**（真起后端三次，用两把**不同**的密钥）：

| 状态 | 旧凭据（v1） | 新凭据（v2） |
|---|---|---|
| 轮换前（v1） | ✅ 成功 | — |
| 轮换后（v2 + `previous-keys.v1`） | ✅ **成功 709ms** | ✅ 成功 |
| 不配 `previous-keys` | ❌ 失败 | ✅ 成功 |

⚠️ 这组端到端证明的不只是「能解」，还证明**配置真的注入了 `Map`**
（`--nexora.secret.previous-keys.v1=...` 生效）—— 那是 Map 绑定最容易**静默失败**的地方，
而单测用的是 `setPreviousKeys(...)`，**绕过了 Spring 的绑定**。

#### 清理 e2e 库的服务器夹具（2026-11-03，用户确认）

库里积了 **110 台**服务器，其中 107 台是历次 e2e 跑出来的夹具（`full_chain` 64 /
`concurrency` 27 / `cross_tenant` 13 / 本轮 O-70 验证 2 / `probe-srv` 1），
全部口令失效或密文解不开 ⇒ 心跳每 60 秒对它们各试一次。

- **备份**：`.workbuddy-ai/e2e-state/backup/server_cleanup_20261103.dump`（89.5 KB，
  含 `server` / `server_credential` / `server_metric_sample` / `server_port` 四张表）
- **保留 3 台**（**不能全删**）：
  - `e2e-web-01`（id=1）—— `m12` ⑬ 段要一台「不可达」的验证降级
  - `e2e-container-01`（id=2）—— `m12` ⑫ 段要它配 cadvisor 桩
  - `e2e-live-002425`（id=108）—— 唯一真能连的（心跳真采集）
- **软删 107 台**（`deleted_at = now()`，可回滚）——
  先确认 `findHeartbeatBatch` **有 `DELETED_AT.isNull()` 过滤**，否则软删等于没做

**效果**：

| 指标 | 清理前 | 清理后 |
|---|---|---|
| SSH 认证尝试 | 36 次 / 150 秒 | **2 次 / 100 秒** |
| 心跳一轮耗时 | ~7 分钟（106 台 × 4 秒） | **< 10 秒** |
| 108 的心跳 | — | `last_seen_at` 正常更新 |

⚠️ **根因没修**：e2e 脚本每跑一次就新建一台服务器、从不删。要根治得让夹具**幂等**
（固定名字 + 存在则复用）或**跑完清理**——那是脚本改造，本轮只清了存量。

#### 未做

- e2e 库里 106 台旧夹具（旧主密钥加密的凭据）**仍解不开** —— 现在有了 previous-keys，
  只差**那把旧密钥**；不知道它就只能重建或删这些夹具
- 本轮端到端造的 5 条夹具（凭据 109/110/111、服务器 109/110）未清理

### 一百七十六、心跳失败的可观测性：只在翻转时记 WARN（2026-11-03）

> 上一轮修完四处缺陷后，`applyFailure` 仍把「采集失败」一律记 **DEBUG** ——
> 一台真的挂了的机器在日志里一个字都没有。

#### 不能简单改 WARN

库里 106 台口令失效的夹具服务器，心跳每 60 秒各试一次 ⇒ **106 条/分钟、
15 万条/天** ⇒ 运维会把日志级别调高 ⇒ **真正的告警被一起淹掉**。

切分点是「**这一轮有没有新信息**」：

| 采集前状态 | 级别 | 理由 |
|---|---|---|
| ONLINE / UNKNOWN | **WARN** | 翻转那一刻有信息；UNKNOWN 也算 —— 新加的机器第一次就连不上不能毫无痕迹 |
| OFFLINE | DEBUG | 上一轮就是这样，没有新信息 |
| 任意（主机密钥变更） | WARN | 安全事件，每次都要记（原有分支） |

判据抽成纯函数 `shouldWarnOnFailure(OnlineStatus)` —— `applyFailure` 是 private
且依赖三个仓储 + 领域对象，直接测要造一整套夹具，而真正要钉住的只是一个三值映射。

#### 验证

| 项 | 结果 |
|---|---|
| `ServerHeartbeatLogLevelTest` | **3 项** |
| 成对变异 | **2/2**（M1 一律 WARN → 「持续失败」红；M2 一律 DEBUG → 两个「翻转」红） |
| M10 全模块 | **200 项** |
| 端到端 · 不刷屏 | 首轮处理 **36 台** ⇒ WARN **0 条**（若一律 WARN 会是 36 条） |
| 端到端 · 翻转会记 | 把一台有凭据的服务器改成 UNKNOWN ⇒ 下一轮 **1 条** WARN |

⚠️ 那条 WARN 顺带揭示了根因，而它在修复前**完全看不到**：

```
WARN 心跳采集失败，服务器转为离线：serverId=3，name=全链服务器 562057723，
     原因=凭据解密失败（密文损坏或主密钥版本不匹配）
```

⇒ 库里 106 台夹具「一直离线」的真正原因是**主密钥轮换过、旧凭据解不开** ——
这是「可见的缺失」的直接收益：**缺失本身可观察之后，原因自己浮出来了**。

### 一百七十五、M10 心跳的四处缺陷 + m12 三阶段全绿（2026-11-03）

> 本轮的目标是「让 m12 能连上一台真的在线的服务器」。结果挖出 **M10 的 SSH
> 采集在真实服务器上从来没成功过** —— 库里 106 台带凭据的服务器**全部 OFFLINE**、
> `server_metric_sample` 长期为空，而单测全绿。

#### 一、四处缺陷（任何一处都足以让心跳永远失败）

| # | 位置 | 形态 | 为什么单测发现不了 |
|---|---|---|---|
| ① | `tenantIdOf` | 用 `TenantContext.requireId()` 取租户 | **请求线程有上下文、后台线程没有** —— 连接测试/执行命令都能过，只有心跳（`@Scheduled`）抛异常 |
| ② | `runCommand` | 用 `channel.isClosed()` 判超时 | 与 `waitFor(CLOSED)` **竞态**：实测 `events=[CLOSED, EOF, EXIT_STATUS]` 同时 `isClosed()==false` ⇒ 已执行完的命令被判超时（504，而 stdout 有 69 字节） |
| ③ | `openSession` | `connect().verify().getSession()` 链式表达式 | `verify` 抛异常时 session 未赋值，try-with-resources 没进 ⇒ 泄漏目标机 sshd 槽位。实测两轮心跳把 `MaxStartups` 从 0 打到 62，到 100 后该主机**拒绝一切连接** |
| ④ | `parsePorts` | 把 `netstat` 的 `tcp6` 与表头当协议 | 违反 `ck_server_port_protocol` ⇒ `DataAccessException`（不是 `NexoraException`，`collectOne` 拦不住）⇒ **中断整轮采集** |

#### 二、修法

- ① `ServerConnectionSpec` 加 `tenantId` 字段（来自服务器行），`tenantIdOf` 改读它
- ② 判据改成 `waitFor` 返回的事件集
- ③ `ConnectFuture` 单独持有，失败路径在 `finally` 里 `session.close(true)`
- ④ 协议归一化（`tcp6→tcp`、`udp6→udp`）+ 表头跳过；**端口写入失败不再中断整轮**
  （端口是附加信息，不该让机器被判离线）

#### 三、m12 三阶段：`main` 21 / `alerts` 4 / `containers` 6 全绿

判据侧四处「假设」被证伪（都是脚本问题，不是产品缺陷）：

- **`mainText` 截断 + 侧栏**：旧实现 `body.innerText.slice(0, 4000)`，侧栏 83 项占
  5000+ 字符 ⇒「在线」在位置 **5774**，永远读不到。改为只取 `<main>` + 20000；
  侧栏断言另用 `body.innerText`
- **写死夹具**：① 写 `e2e-web-01`（id=1，95 台里排最后）、② 写 `servers/1`
  （10.10.10.11 永不可达）⇒ 改成动态找「在线的那台」
- **用页面文本判「已存在」**：③④c 都这么判 ⇒ 目标在分页外 ⇒ 重复 POST ⇒ 409
- **`selectRadix` 旧实现**：容器页 95 个选项里最后一个选不中 ⇒ 换成 m13 的
  「直接派发指针事件 + 验证选中」

#### 四、验证

| 项 | 结果 |
|---|---|
| M10 全模块 | **197 项**（+2） |
| 后端全仓 `clean install` | **26 项目 / 317 XML / 3357 项 / 0 失败 / 5 跳过** |
| 成对变异 | **2/2**（判据改回 `isClosed` → 用例①红；去掉超时判定 → 用例②红） |
| 端到端 | 心跳一轮后 108 变 **ONLINE**、指标入库、端口 14 条 |
| e2e | `m12` **三阶段全绿**；连续跑三轮稳定 |

#### 五、⚠️ 过程中我自己造成的破坏（已恢复）

追缺陷时做了大量连接尝试，把容器 sshd 的 `MaxStartups` 打满
（`77 of 10-100`，且 `ss -tn`/`ps aux` 都是 0 —— **计数器只增不减**），
连命令行 ssh 都连不上。`service ssh restart` 恢复，**没有重启容器**
（容器 `restart=no`、PID 1 是 `tail -f /dev/null`，重启会丢 PG/Redis/rustfs）。

⚠️ 这也说明 ③ 的严重性：**别人的失效凭据能让一台正常服务器对所有人不可用**。

#### 六、未做

- 心跳失败原因仍只记 **DEBUG**（应改 WARN —— 运维看不到「为什么这台一直离线」）
- 心跳串行遍历 106 台 × ~4 秒 = 一轮 7 分钟（性能问题，不是缺陷）
- 库里 106 台历史夹具服务器没清理（每次 e2e 跑都新建一台，从不删）

### 一百七十四、m13 / m17 从「中断」推到全绿：三个新形态（2026-11-02）

#### 起因

上一轮 12 个浏览器脚本里 `m13`（③④ 中断）与 `m17`（④ 中断）没跑完。
本轮按 TDD 推进：先让红因**可诊断**（不是「点击目标不存在」这种），再修。

#### 一、⚠️ 最会骗人的一条：radix 下拉在滚动容器里坐标失效

`m13` 的 ③ 段报「**找不到弹窗按钮『确认创建』**」—— 读起来像**前端缺二次确认**。
查下去真因是：

> `selectRadix` 用**真实鼠标坐标**点选项（`centerOf` → `scrollIntoView` → 读 rect → 派发鼠标事件）。
> 而选项在**滚动容器**里 —— 目标（列表底部的新源）必须 `scrollIntoView` 之后坐标才有效，
> 「先算坐标、再点」在滚动后必然偏 ⇒ **点了但没选中** ⇒ 表单校验不过 ⇒
> 点「创建」**没反应** ⇒ 看起来像缺二次确认。

修法：对目标 option **直接派发指针事件**（绕过坐标），并**验证选中**
（trigger 的文本要变成选项名，否则抛「点了但没选中」）。
⚠️ **「验证选中」是关键** —— 没有它，这个缺陷会一路静默到「点创建没反应」。

#### 二、三个新形态（上一轮的「三种来源」之外）

| # | 形态 | 表现 | 修法 |
|---|---|---|---|
| 6 | **radix 下拉坐标失效** | 点了但没选中 | 派发指针事件 + 验证选中 |
| 7 | **下拉复用列表页查询（只取 20 条）** | `Schema 浏览 / SQL 查询 / 查询历史` 三页的连接下拉都 `useDatabaseConnections(1)` ⇒ 列表按 id 升序、**新建的在最后一页** ⇒ 下拉里看不到 | 新增 `useConnectionOptions()`（`pageSize: 100`） |
| 8 | **堆叠弹窗 DOM 顺序不保证** | `clickInLastDialog` 取「最后一个 dialog」，确认框可能渲染在表单框**之前** | 找不到时**回退到「所有 dialog」** |

⚠️ 第 7 条是**真缺陷**（不是脚本问题）：用户建完连接去 Schema 页，下拉里没有它。

#### 三、`ui-write2` 的诊断增强

console 捕获原先只取第一条参数并截断到 80 字符 —— 而 React 的受控警告
**组件栈在第二个参数**里，于是「哪个组件」永远查不到。
改成命中「受控/非受控」时打印**全部参数**。

#### 验证

| 项 | 结果 |
|---|---|
| `e2e-m13.mjs` | **✅ 全部通过**（① 6 + ② 8 + ③ 2 + ④ 4） |
| `e2e-m17.mjs` | **✅ 全部通过**（①–⑦） |
| `use-database.test.tsx`（新增） | **2 项**（选择器上限 ≠ 列表页大小；且必须更大） |
| 变异 | 上限改回 20 → **红** |
| 前端全量 | **127 文件 / 997 项**（原 126/995） |
| 门禁 | typecheck / format / lint 通过 |
| 进程 | 三个常驻进程已停，5173/8086/9333 **端口已释放** |

#### 未做（如实）

- **`ui-write2` 的 2 条 React「受控/非受控切换」警告仍未定位**：
  React 19 的这条警告**只带 1 个参数**（没有 componentStack）；
  已排除 `ProjectCodeInput`（加了 `?? ""` 兜底后警告仍在）。
  它**不影响功能**（`ui-write2` 功能通过），**不猜着改**。
- `api.get` 在「信封里没有 data」时全局返回 `undefined` —— api-client 层，改动面大，未改。
- 连接数 > 100 时下拉仍会缺（需搜索式选择器，属独立设计）。

### 一百七十三、12 个浏览器脚本首次全量实跑：修 5 处，挖出 1 个真缺陷（2026-11-02）

#### 起因

上一轮的第 1 项（实跑 12 个浏览器脚本）需要起 Vite + Chrome，属禁用项、已获解禁。
本轮起了三个常驻进程（后端 8086 / Vite 5173 / Chrome CDP 9333）+ M12 的 cadvisor 桩（18091），
跑完**全部停掉，四个端口都已释放**。

#### 一、结果

| 脚本 | 结果 |
|---|---|
| `ui-check` | ✅ 登录 + 60+ 导航项（仅 `favicon.ico` 404，无害） |
| `app_sweep` | ✅ **57 个路由 0 问题** |
| `e2e-all` | ✅ **80 条路由全部无问题**（BFS 含页内链接） |
| `ui-main` | ✅ 跑通（`projects/1/*` 是 404 —— 项目 1 不在库里，属数据假设） |
| `ui-sweep` | ✅ 15/15 |
| `ui-write` | ✅ 新需求出现、无异常、无 4xx/5xx |
| `ui-write2` | ✅ 项目 156→157；⚠️ 2 条 React 受控/非受控 console.error |
| `e2e-m11` | ✅ 全部通过 |
| `e2e-m20` | ✅ 全部通过 |
| `e2e-m13` | ⚠️ ①② **8 条全绿**；③④ 中断（规则页源下拉匹配待查） |
| `e2e-m17` | ⚠️ 前 **7 条全绿**；④ Schema 懒加载段中断 |
| `e2e-m12` | ⚠️ ③ 绿；①② 依赖「在线且有采样」的服务器（当前全离线）；③ 网络有 409 |

#### 二、⚠️ 挖出一个**真缺陷**：`useLatestSample` 返回 `undefined`

浏览器 console 抓到：

```
Query data cannot be undefined. ... Affected query key: ["monitor","latest",1]
```

追下去：`/monitor/servers/{id}/latest` 在**没有任何采样**时返回的信封里**没有 `data` 字段**，
而 `api.get` 直接取 `payload.data` ⇒ `undefined` ⇒ React Query 拒绝。

⇒ queryFn 兜底 `?? null`（与类型声明 `LatestSample | null` 一致）。
⚠️ **不把它当错误**：「服务器刚接入、还没采到」是正常状态，报成 error 会让界面显示
「加载失败」而不是「暂无数据」。
补 2 条测试 + 变异（去掉兜底 → 报错文本与浏览器里**逐字一致**）；
浏览器复跑：`e2e-m12` 的「② 网络/异常」**从 ✗ 变 ✓**。

#### 三、修掉的 4 处脚本问题

| # | 问题 | 性质 |
|---|---|---|
| 1 | `ui-sweep` 的 `/tmp/routes.txt` 默认值 —— Git Bash 把 `/tmp` 转成 `G:\tmp` ⇒ `ENOENT` | **坏默认值**（改成不给默认值） |
| 2 | `e2e-m13` 的 `e2e-container-01` 是**未声明的隐藏夹具**（库里不存在）⇒ 下拉选不中 → 表单校验不过 → 点「创建」没反应 → **看起来像前端缺二次确认** | 未声明的夹具 |
| 3 | 新建的行在**最后一页**（`m13`/`m17`）—— 各模块列表普遍 `ID.asc()`（Task 4:1 / Server 3:1 / Notification 6:2 / Monitor 3:3） | 分页假设 |
| 4 | `e2e-m13` 的 `mainText` **截断到 6000 字符** ⇒ 新行落在截断外 ⇒ 判红，而库里已建成（实测 id=52） | 判据被截断 |

> **共同形态**：「脚本的红」有三种来源 —— **真缺陷**（第二节）、**坏默认值**（第 1 条）、
> **未声明的夹具 / 分页假设**（第 2–4 条）。
> **判红之前先问「它假设了什么」，比直接读产品代码快得多。**

#### 验证

- 修好的段都复跑确认：`m13` 的 ①② 从 2 红 → **8 绿**；`m17` 从 2 红 → **7 绿**
- 前端全量 **126 文件 / 995 项**；typecheck / format / lint 通过
- `--list` 判据 11/11；`node --check` 全部通过
- 三个常驻进程 + 桩**已全部停止**，5173/8086/9333/18091 端口已释放

#### 未做（如实）

- `e2e-m13` ③④（规则页源下拉匹配）、`e2e-m17` ④（Schema 懒加载树）、
  `e2e-m12` ①②（依赖在线且有采样的服务器）—— 三段仍中断/红
- `ui-write2` 暴露的 2 条 React「受控/非受控切换」console.error —— **真实前端缺陷，未修**
- `api.get` 在「信封里没有 data」时全局返回 `undefined` —— 未改（api-client 层，改动面大）

### 一百七十二、按顺序清掉 4 项遗留：规模上限接 M04 + 两处硬编码 baseUrl + m21 可重复运行（2026-11-02）

#### 起因

上一轮列了 4 项未做，按顺序推进。第 1 项（实跑 12 个浏览器脚本）需要起 Vite + Chrome，
属**历史约束里的禁用项**，本轮先做第 2–4 项。

#### 一、子树规模上限接 M04（原「待办」）

`maxSubtreeSize` 从「策略的构造参数」改成「**按租户读配置、每次传参**」：

| 改动 | 理由 |
|---|---|
| `TestCaseConfigKeys` 加 `SUITE_MAX_SUBTREE_SIZE`（默认 1000） | 与既有 8 个配置键同一处集中 |
| `TestCaseSettings.suiteMaxSubtreeSize(tenantId)` | 复用既有的 `readInt` 回落链路 |
| `TestSuiteHierarchyPolicy` **删** `maxSubtreeSize` 字段与访问器，`checkMove` 加参数 | ⚠️ 策略是**单例、不知道租户**，持有它会让租户级覆盖失效 |
| `TestSuiteCommandService` 注入 `TestCaseSettings` 并传参 | 命令服务知道 `tenantId` |

⚠️ **顺手抓到一个真实的坑**：`TestCaseSettings.readInt` **不校验值** ——
它只处理「Facade 不存在」与「键未定义」两种缺失。配成 `0` 会让
`movingSubtreeSize > 0` 恒成立 ⇒ **所有移动都被拒**（配置写错变成业务全挂）。
⇒ 在 `suiteMaxSubtreeSize` 里自己兜底（`< 1` 回落默认 + WARN），照
`ArtifactSettings` 的范式。
⚠️ 同类风险在 `suiteMaxDepth` / `stepsMaxCount` 上**同样存在**，但那是既有行为，
本轮只兜住新加的这一项，并在注释里点明（不擅自改既有语义）。

#### 二、两处硬编码 baseUrl

`ui-main.mjs` / `ui-write2.mjs` 都写着 `const BASE = 'http://127.0.0.1:5199'` ——
5199 是早期 dev server 的端口，且 **`127.0.0.1` 对 Vite 不通**（只监听 IPv6）。

⇒ 改成参数 + 默认 `localhost:5173`，并**显式拦住** `127.0.0.1`（`exit 2` + 说明），
与 `m08_task_write.mjs` 同一手法。`ui-write2` 的参数顺序因此变成 `(BASE, TENANT, USER, PASS)`——
旧用法本来也跑不起来，改顺序不破坏能用的用法。

#### 三、`m21` 的 409 **不是环境问题，是脚本不自清理**

上一轮记的是「中止于 `409 BILLING_SUBSCRIPTION_EXISTS` —— 租户 1 已有活跃订阅
（脚本假设干净租户）」。查下去发现更根本：

> **它最后一步就是「取消 → 重新订阅」，必然留下一个活跃订阅** ⇒
> **下一次跑必然 409**。而第一版用 `expect=201`，409 时抛异常**中断整段**，
> 后面 10 个段（出账/用券/开单/支付/退款/用量/取消/重订阅）**全部消失**。

⇒ 与 `full_chain` 的 `expect=200` 是**同一形态**：`expect=` 用在「可能因上次遗留而失败」
的端点上 = **静默丢失覆盖面**。
修法：开头**清场**（取消上一跑遗留的活跃订阅，含 409 版本冲突重试），
脚本变成**可重复运行**。

#### 验证

| 项 | 结果 |
|---|---|
| `TestCaseSettingsTest`（新增） | **6 项**（模块不可用 / 合法值 / **配 0 回落** / 配负数回落 / 恰好 1 生效 / 键未定义） |
| `Nexora_TestCase` 全模块 | **202 项**（原 196，+6） |
| 成对变异 | **2/2**：删掉 `< 1` 兜底 → 红 2；边界写成 `<= 1` → 红 1 |
| `m21_smoke.py` | **31 / 0**，且**连跑两次都 31/0**（清场生效） |
| m21 变异 | 去掉清场 → `409 BILLING_SUBSCRIPTION_EXISTS` 中断（证明清场不是装饰） |
| 两处 baseUrl | `node --check` 通过；传 `127.0.0.1` 时 `exit 2` + 明确提示 |
| 后端全仓 `clean install` | **26 项目 SUCCESS / 316 份 XML / 3353 项 / 0 失败 / 5 跳过**（原 3347，+6 = 新增的 `TestCaseSettingsTest`） |

#### 未做

- **第 1 项「实跑 12 个浏览器脚本」未做** —— 需起 Vite（5173）+ headless Chrome（CDP 9333），
  属历史约束里的禁用项，需要明确解禁后才能跑
- `TestCaseSettings.readInt` 对**其它**配置项仍不校验值（既有行为，本轮不擅改）

### 一百七十一、三项遗留同时收口：M09 用例 43/45 落地 + M12 用例 514 落地 + 12 个浏览器脚本纳管（2026-11-02）

#### 起因

上一轮盘点的三项遗留，本轮同时推进：
① `audit_deep` 的 2 条红（环境准备）；② 12 个浏览器脚本未纳管；
③ M12 用例 514 / M09 用例 43-45（原以为是「待产品口径」）。

#### 一、`audit_deep` 12/2 → 20/0：脚本侧**两处都猜错了**

两条红是环境，但**脚本自己也有错**，只是错法不同：

| 变量 | 后端默认 | 脚本原写法 | 症状 |
|---|---|---|---|
| `NEXORA_AUDIT_RETENTION_ONLINE_DAYS` | **180** | **写死 180** | 后端调成 20 天，脚本仍按 180 算 ⇒ 永远返回 `None` |
| `NEXORA_AUDIT_ARCHIVE_ROOT` | `data/audit-archive`（**相对 cwd**） | **系统 temp** | 两边不是同一目录 ⇒ `400 AUDIT_ARCHIVE_TARGET_INVALID` |

⇒ 两处都改为读**后端同一个变量**。**同一事实不能有两份来源** ——
这是本仓反复踩的同一条（O-24/O-25/O-33 都是）。

另修掉两个隐性错误：
- **「写死上个月分区」**：等到 2027 年 4 月它仍不够老，**会永远红**；改成按保留期真算
- **只按保留期算会 404**：算出 `audit_log_2026_04`，而 Flyway 只预建到 `2026_09`
  ⇒ 交叉 `pg_tables` 确认分区**真的存在**（实测踩到 `PARTITION_MISSING`）

#### 二、12 个浏览器脚本纳管：真正的原因是**三行明文口令**

它们一直留在 `.workbuddy-ai/`（gitignore）——**换台机器就全丢**。
不能迁的原因只有一个：`e2e-m12` / `e2e-m13` / `e2e-m17` 里
`const PASS = "E2eMonitor2026x"`。本目录已纳入版本控制，那三行就是提交凭据。

⇒ 改为读 `NEXORA_E2E_PASSWORD`（**与 Python 脚本同一个变量**），缺失即 `exit 2`。
12 个 mjs + 夹具 `cadvisor-stub.mjs` 迁入，注释里的用法路径同步。

⚠️ **只做静态验证**（`node --check` 19/19 + 缺口令 `exit 2`），**未实跑**（要 Vite + Chrome）。
⚠️ `ui-main` / `ui-write2` 硬编码 `127.0.0.1:5199`（且 `127.0.0.1` 对 Vite 不通）——
已在 README 标注为**已知限制**，本轮不改造。

#### 三、M09 用例 43/45：原以为是「待产品口径」，其实**设计稿早已判定**

`09-test-plan` 一直标 ❌ 并注明「不是测试缺口，是设计意向未落地；属契约变更，
留待决策」。但**设计稿本身就写了判定**：

- 43：「移动到当前父」→ **本稿判定：拒绝** `TEST_SUITE_MOVE_NO_CHANGE`
- 45：「子树规模超上限」→ **本稿判定：拒绝** `TEST_SUITE_TOO_LARGE`

卡的是**流程**（属契约变更），不是口径不明。⇒ 按设计稿判定落地：

| 用例 | 改动 | 判据要点（都不能用便宜的近似替代） |
|---|---|---|
| 43 | 错误码 + `checkMove` 的 ①' 条 + **前端候选排除当前父** | 不能只判 `newParentId != null` —— 根套件「移到根」时两边**都是 null**，漏判会当成合法移动 |
| 45 | 错误码 + 仓储 `subtreeSize`（**节点数含自己**）+ `checkMove` 加参数 + 上限默认 1000 | 不能拿 `subtreeHeight` 当规模 —— 扁平子树高度是 0，用高度判会让「999 个节点的扁平子树」全部通过 |

⚠️ **43 的前端配套是设计稿明确要求的**：「用户看到移动对话框时，当前父是默认选中的
→ 直接提交就会得到这个错误 —— 因此前端应当禁用『当前父』选项」。
⇒ `TestSuiteMoveDialog` 候选里排除当前父 + 根套件时「提升为根」禁用 + 提交按钮禁用。

⚠️ `maxSubtreeSize` 与 `maxDepth` **性质不同**：`maxDepth` 被库层 CHECK 钉死
（改它要先改库层），而 `maxSubtreeSize` 是**纯应用层参数**、库层无约束
⇒ 后续接 M04 两级配置时**优先接它**。

#### 四、M12 用例 514：原以为是「间隔写死」，其实**一处轮询都没有**

`grep refetchInterval` 在 monitor 模块**零命中** ⇒ 不是「间隔写死」，是「根本没有轮询」。

照 M20 的 `pollIntervalMs()` 手法做（`VITE_MONITOR_POLL_MS`，非法值回落、不抛错，
默认 30s、下限 5000ms），`useAlerts` 加 `refetchInterval`。
⚠️ **只给告警加** —— 轮询每一张表等于把「看页面」变成压测。

⚠️ **判据分两半，缺一就是「函数存在但没接线」**：
① 取值（4 项单测）；② **接线** —— 不用「函数被调用过」这种弱判据，
而是**假时钟推进看请求真的发生第二次**（12345ms → 调用 1→2；60s 配置下推进 12s 仍 1 次）。

#### 验证

| 项 | 结果 |
|---|---|
| `TestSuiteHierarchyPolicyTest` | 15 → **21 项** |
| `Nexora_TestCase` 全模块 | **196 项**（原 190） |
| M09 集成（Persistence + Api） | **27 项** |
| 前端 | **126 文件 / 993 项**（原 124/980） |
| 后端全仓 `clean install` | **26 项目 SUCCESS / 315 份 XML / 3347 项 / 0 失败 / 5 跳过**（原 3341，+6 = M09 新增） |
| e2e（配齐环境） | **16 个全绿**（`audit_deep` **20/0**、`full_chain` 159/0、`task_deep` 39/0、`cross_tenant` 50/0、`concurrency` 36/0…） |
| 成对变异 | M09 **2/2**（`likeLeft→likeRight` → 集成红；`!= null` → 根套件用例红）<br>前端 **2/2**（去掉排除当前父 → 红；`rootIsCurrentParent` 恒 false → 红） |

#### ⚠️ 构建踩到一个新坑：`TaskStop` 只杀 shell，**java 子进程存活**

第一次全仓 `clean install` 在 `Nexora_App` 的 **clean 阶段**失败：
`Failed to delete ...Nexora_App-0.0.1-SNAPSHOT.jar`。
查下去是**我自己之前起的后端还在跑**（`java.exe -jar backend/Nexora_App/target/...jar`）——
`TaskStop` 杀掉的是那个后台 **shell**，`java` 是它的子进程，**没有跟着退出**。
⇒ 杀掉进程后 `-pl Nexora_App clean install` 补跑，260 项全绿。
**教训：起过 jar 之后要 `clean` 前，先确认没有 `java.exe -jar .../Nexora_App-*.jar` 存活。**

#### 顺手修的两处

- `concurrency` / `full_chain` 的**幂等分支只 `print info` 不计数** ⇒ 首次 36 项、第二次 35 项。
  改成 `check`，且断的是**幂等的实质**（同一角色**恰好一条**分配）——
  ⚠️ 不用 `check(name, True)`，那等于这条断言不存在。
- `.gitignore` 加 `/data/`：后端归档默认落在 `<repo>/data/audit-archive`，
  那是**运维数据**，提交它等于把审计数据带进仓库。

#### 未做

- 12 个浏览器脚本**未实跑**（需 Vite 5173 + Chrome CDP 9333）
- `ui-main` / `ui-write2` 的硬编码 baseUrl 未改造
- `maxSubtreeSize` 仍用默认 1000，**没有**接 M04 两级配置
- `m21_smoke.py` 仍中止于 `409 BILLING_SUBSCRIPTION_EXISTS`（脚本假设干净租户）

### 一百七十、full_chain 从 122/13 到 159/0：13 条红逐条归因，并挖出两条过期断言（2026-11-02）

#### 起因

上一轮盘点遗留时，`full_chain_smoke.py`（24 段串起 M01–M23）记的是 **122/13**，
README 把 13 条红笼统归成「三类原因叠加」。本轮逐条查红因。

#### 一、13 条红分四类（不是「三类叠加」）

| 类 | 条数 | 具体 |
|---|---|---|
| **过期断言** | 1 | `建 provider → 201` 得 403 —— O-58 后建/改 provider 是**平台级**动作 |
| **夹具缺失** | 1 | `approve` 得 403 `REQUIREMENT_SELF_REVIEW_FORBIDDEN` —— 创建者不能审批自己 |
| **断言把环境写死** | 1 | `Loki 不可达 → 必须带 degradations` —— 而 Loki **已经 Up 2 days**，`degradations=[]` 是正确行为 |
| **环境 + 级联** | 10 | `S5` 的 `503 STORAGE_UNAVAILABLE` → `S11` 拿不到 `storageKey` → `S12` 拿不到 `artifactRef` → `S23` 的 `storage/artifact/deployment` 审计必然缺失 |

⚠️ **「级联」那 10 条最值得记**：第一版 S5 用 `expect=200`，503 时抛异常**中断整段**，
后面 18 个模块的断言**全部消失**，汇总里只看得到一条红 ——
**一条环境缺失掩盖了整条链**。改成「503 时明确 FAIL + 设 `ctx["storageAvailable"]=False`，
后续段据此给出『前置缺失』的红因」，红因才指向**同一个根因**。

#### 二、把对象存储真配上了（此前一直没配，等于 10 条断言从没跑过）

bigdata-major 里有 S3 兼容服务（`:9000`），凭据是 `minioadmin`，且**桶 `nexora-e2e` 已存在**
（说明之前配过，只是本轮启动漏了环境变量）。带上 5 个变量重启后：

```
NEXORA_STORAGE_ENABLED / ENDPOINT / BUCKET / ACCESS_KEY / SECRET_KEY
```

⇒ `full_chain` **122/13 → 159/0**；`cross_tenant` **48/1 → 50/0**；`task_deep` **33/1 → 39/0**。

⚠️ 凭据只走环境变量，**不进仓库**。

#### 三、⚠️⚠️ 配好存储后**露出一个一直红着的断言**（本轮最重要的发现）

`task_deep` 原本红在 `503 STORAGE_UNAVAILABLE`。修好之后，**后面 5 条断言才第一次被执行**，
其中一条是：

```
✗ ⚠️ 响应里**不含** storageKey（设计如此：对象键不向前端暴露）
   实际：{'storageKey': 't1/2026/11/01M6E200A49W0GDH6YY6N72QAA', ...}
```

查契约后判定**断言是错的**，而且错得很有教育意义：

| 证据 | 结论 |
|---|---|
| `Nexora_Task/04-api-contract.md:1361`「✅ **2026-10-31（O-47）：响应<u>新增</u> `storageKey`** —— 三模块（M07/M08/M09）统一口径」 | 响应**该带** |
| `Nexora_Requirement/04-api-contract.md:1261` 的「响应 201」示例里有 `storageKey` | 同上 |
| `Nexora_Task/02-domain-model.md` §12.3 / §7.3 的「不携带 `storageKey`」 | **是事件载荷 / 变更日志的禁令，不是 HTTP 响应** |

那条断言的注释还写着「我第一版断言『读回 storageKey』是**错的**：它把正确的设计判成了缺陷」——
**那句在当时是对的**（`TaskAttachmentResponse` 只有 8 个字段）。**O-47 改了设计，断言没跟着改。**

⇒ **设计变更必须回写所有下游断言**；而「修复生效」与「断言过期」在输出上长得一样（都是红）。

⚠️ 同文件里 `full_chain` 的 S5 断言恰好**相反**（「响应带回 storageKey」）——
两个脚本对同一件事断言相反，**谁都没红到对方**（因为一个被 503 挡在前面）。

#### 四、`audit_deep` 的两条红：一条是 O-68 的后果，一条是数据

1. **`建租户产生审计` 得 403** —— O-68（2026-10-31）把**租户生命周期**动作改成平台级
   （`V303__iam_rename_tenant_lifecycle_permissions.sql`）。这是**修复生效**。
   ⇒ 断言分两步：租户身份建 → **403**（正向守卫）+ 平台管理员建 → 2xx（验审计留痕）。
2. **`创建归档批次` 得 409 `AUDIT_ARCHIVE_NOT_ELIGIBLE`** —— `isArchivable` 要求
   `rangeEnd < now - 180天`，而库里最早的分区 `audit_log_2026_09`（rangeEnd 2026-10-01）
   距现在只有 **32 天** ⇒ 当前数据集下**不存在**可归档分区。这是**合规要求**，不是缺陷。
   ⇒ 顺带修掉一个隐性错误：上一版写死「上个月」分区，**等到 2027 年 4 月它仍不够老**
   （会永远红）；改成按保留期**真算**，并交叉 `pg_tables` 确认分区**真的存在**
   （否则会 404 `PARTITION_MISSING` —— 实测踩到）。

#### 验证

- `full_chain_smoke.py`：**159 / 0**（原 122/13）
- `task_deep_smoke.py`：**39 / 0**（原 33/1）
- `cross_tenant_smoke.py`：**50 / 0**（原 48/1）
- `audit_deep_smoke.py`：**13 / 2**（两条红因均为数据/配置，且都写了「怎么才能验到」）
- 未配对象存储时复验 `full_chain`：**137 / 6**，6 条红因**全部指向同一个根因**，无 `KeyError` 崩溃
- 成对变异 **3 / 3**：approve 改回自审 → 红 2；provider 改回租户身份 → 红 5；
  Loki 判据改回「必须有 degradations」→ 红 1
- ⚠️ 变异过程中**抓到自己一个 bug**：Loki 不可达分支的 `check(..., True, "")` 把条件写死了，
  于是把分支条件改坏也照样绿 ⇒ 改成显式再断 `status == 200 and log_down`

#### 未做

- `audit_deep` 那 2 条要真绿，需要调小 `retention-online-days` 或造更早的分区 —— 属环境准备，本轮只把红因写清。
- 12 个浏览器脚本仍在 `.workbuddy-ai/`（依赖 chrome-profile，未纳管）。
- M12 用例 514、M09 用例 43/45 仍待产品口径。

### 一百六十九、HANDOFF 结案回写 + 抓到「守卫在 CRLF 上恒绿」+ 两个 e2e 脚本收口（2026-11-02）

#### 起因

上一轮盘点「还有多少没做」，结论是**交付已完成，剩 1 条待拍板 + 4 项具体遗留 + 4 类未验 + 1 处过期文档**。
本轮按「成本最低、最能防再误判」的顺序做前三件：过期文档 → e2e 断言 → （M12/M09 用例留后）。

#### 一、HANDOFF.md 的遗留清单已整体过期

§五「遗留清单」写于 2026-10-10，仍挂着两个小标题，而**节内每一条都已结案**：

| 小标题 | 节内点名的编号 | 实际 |
|---|---|---|
| `待你拍板（14 项）` | O-49 / O-50 / O-56 / O-57 / O-14 | 全部 `done` |
| `已发现但未修` | O-33 / O-28 / O-25 / O-19 / O-1 / O-2 | 全部 `done` |

**20/20 全部已结案**，但它读起来像一份待办 —— 照着排期会去干已经干完的事。
上一轮已给 `PENDING-DECISIONS-COST.md` 加过同类守卫，**`HANDOFF.md` 不在范围内**，
所以没被拦住。⇒ **「加了一条守卫」不等于「这一类都守住了」。**

处置（保留原文作历史，只标清状态）：两个标题改为
`~~待你拍板（14 项）~~ 已全部结案（历史存档，2026-11-02 核实）`，表格补「现状」列写结案提交号/日期；
§一 的「M12–M18 未开始 / M21–M23 未开始」更正为「M01–M23 全部交付」，
测试基线换成 2026-11-01 实测（26 项目 / 315 XML / 3341 项；前端 124 文件 / 980 项）；
§四 修掉两处自相矛盾（「M08 前端写操作没点过」「并发完全没测」—— 两处 §三 都已标为已验）。

#### 二、新守卫：章节标题级「待办过期」

**同一个毛病，两份文档的形态不同**：`PENDING-DECISIONS-COST` 坏在**行**（表格里逐条写「仍待拍板」），
`HANDOFF` 坏在**章节标题**（`### 待你拍板（14 项）`）—— 表格行本身只有「事项 / 为什么需要你定」，
不含任何待办措辞，**按行判一条都抓不到**。

判据（`stalePendingSections`）：标题命中 `待你拍板|待拍板|已发现但未修|需要你定`
**且** 标题不含解除标记 `已结案|已全部结案|历史存档|过期|勿当待办`
**且** 节内点名的编号**全部**已结案 ⇒ 报红。
「全部已结案」才红（有一条真未结案就放行），避免逼人删掉真实待办；节范围按标题级别取，子标题不截断父章节。

#### 三、⚠️⚠️ 顺手抓到一个更严重的问题：守卫在 CRLF 文档上**恒绿**

第一版变异的结果是 M1/M2「撤掉解除标记」仍然**绿** —— 期望红。排查发现：

> **JS 正则的 `.` 不匹配 `\r`**，`^#{2,4}\s+(.+)$` 在 CRLF 的行上**一行都匹配不到**
> （`(.+)` 跨不过行尾那个 `\r`）。

而本仓库的换行符是**混的**：

| 文档 | 换行符 |
|---|---|
| `HANDOFF.md` / `OPEN-DECISIONS.md` | **CRLF** |
| `CHECKLIST.md` / `PENDING-DECISIONS-COST.md` / `DECISIONS-NEEDED.md` | LF |

后果不是报错，是**守卫静默恒绿**：`stalePendingSections` 永远返回 `[]`，
而自检用例喂的是 **LF 合成样本** ⇒ **自检也通过**。
**「解析器出错时，症状长得像被测对象没问题」。**

修法：归一化放在**唯一的读入口** `read()`（`replace(/\r\n?/g, "\n")`），
两个纯函数入口也各自归一化 —— 比逐个正则加 `\r?` 可靠（**漏一个就再静默一次**）。
并补一条成对自检：**同一段样本的 CRLF 版与 LF 版必须判得一样**。

> 另核实：其它守卫（`error-message-parity` 等）读的是**源码文件**，按项目约定是 LF，不受影响。
> `doc-status-integrity` 是唯一读 `docs/` 的守卫。

#### 四、e2e 两个脚本的过期断言（O-58 收口）

`m22_smoke.py` 与 `concurrency_smoke.py` 都还按 O-58 **之前**的口径写，会红在**修复生效**上。
先实测确认正确语义（e2e 库，2026-11-02）：

| 身份 | 权限数 | ai 点 | `POST /ai/providers` | `GET /ai/providers` |
|---|---|---|---|---|
| `admin@0` | 188 | 含 `ai:platform:manage` | **201** | 200 |
| `notify@1` | 177 | `ai:view` / `ai:invoke` / `ai:sql:execute` | **403 FORBIDDEN** | 200（**看得到平台建的**） |

改动：
- `m22`：权限断言 **4 个 → 3 个**；建 provider 切平台管理员身份；
  **新增 3 条**（租户建 → 403 / 平台建 → 201 / **平台建的租户读得到** 的成对语义）。
- `concurrency`：C6 同样切平台身份 + 一条「租户建 provider → 403」正向守卫。
- 平台账号由 `NEXORA_E2E_PLATFORM_USER` / `_TENANT` 指定（默认 `admin` / `0`），口令**复用同一把**。

#### 五、C3「并发审批」的红因是**夹具缺失**，不是产品缺陷

`REQUIREMENT_SELF_REVIEW_FORBIDDEN` 禁止审批自己提交的需求 ⇒ 同一账号发两次，
两个都在**业务规则**层被 403 挡住，**根本走不到乐观锁** ——
测出来的是「自审被禁」，不是「并发只能成功一次」。

修法：`NEXORA_E2E_REVIEWER_USER`（默认 `notify223034`）指定一个**同租户、同口令**的第二账号，
脚本**照抄 notify 自己的角色分配**给它（幂等）。

> ⚠️ **绝不能按 code 去 `/iam/roles` 里找 `TENANT_OWNER`**：那份列表**同时**返回平台模板
> （`tenant_id=0`）和本租户副本，且响应里**没有 `tenantId` 字段可区分**
> ⇒ 按 code 取第一个可能绑到**模板角色**，那正是 O-68 的形态（重新引入跨租户）。
> 照抄 `GET /iam/users/{me}/roles` 拿到的 `roleId` 才一定是本租户副本
> （实测绑定结果：`role_id=40` = `TENANT_OWNER` **tenant_id=1**）。
>
> 另：**脚本不建账号** —— 建账号要设口令，而本目录纳入版本控制，任何脚本内口令都等于硬编码。
> 找不到账号时**明确报 FAIL**（红因写着「夹具缺失，不是产品缺陷」），**不静默跳过**。

#### 验证

- `doc-status-integrity`：10 → **12 项**，先红后绿（红点精确报出两个过期章节与行号）；
  `src/guard/` 全目录 **13 文件 / 70 项全绿**；typecheck / format / lint（0 错 3 既有警告）通过。
- 守卫成对变异 **4/4**：M1 撤「待你拍板」节标记 → 红；M2 撤「已发现但未修」节标记 → 红；
  M3 节内混入真未结案的 O-11 → 绿；M4 标题不含待办词 → 绿。
- e2e 实跑（起 8086 跑完即停）：
  - `m22_smoke.py` **28 / 0**（原「中止于过期常量」）；
  - `concurrency_smoke.py` **36 / 0**（原 27 / 3，3 条红逐条消掉）。
- e2e 成对变异 **2/2**：M1 指定不存在的审批人 → 2 条红且红因是「夹具缺失」；
  M2 去掉审批人身份 → C3 退回 `[403,403] REQUIREMENT_SELF_REVIEW_FORBIDDEN`。

#### 未做

- HANDOFF 的 §二 逐模块「联调深度」与 §三 可信度分级**没有重新核实** ——
  那需要逐模块跑一遍，本轮只改「能机械判定为过期」的部分。头部「本文件已整体过期」警示保留。
- M12 用例 514（轮询间隔可配）、M09 用例 43/45（移动到当前父 / 子树超上限）仍待产品口径 —— 未动。
- 12 个浏览器脚本仍在 `.workbuddy-ai/`（依赖 chrome-profile，未纳管）。

### 一百六十八、待决主表「状态可判定」守卫 + 逐条补状态（2026-11-01）

#### 起因

上一轮结尾留了一句「`OPEN-DECISIONS.md` 里另有 12 条既无『已结案』也无『需要你定』」。
本轮去逐条核实，**结论与那句话不同** —— 它们大多**早有结论**，只是：

1. 用词散乱（`已解决` / `已定` / `已修` / `已接线` / `已实现` / `已交付`），没有统一标记；
2. **17 行同时**写着 `✅ 已结案` **和**「需要你定」—— 因为结案记录是**追加在原描述后面**的，
   而原描述里的「需要你定」没人删。

⚠️ 后果是实打实的：用 `grep 需要你定` 找待办（最自然的做法）会把**已经结案**的 12 条
全部捞出来 —— **我上一轮就是这么误判的**。

#### 又挖出一个文档结构缺陷：主表在 O-63 处断裂

写守卫时发现主表只解析到 **14 行**，而实际有 27 行。根因：
`O-63` 那一行被**硬换行成 22 行**（2345–2366），续行**没有 `|` 前缀** ⇒
Markdown 表格在此中断，**O-64 起的 13 行在渲染时掉出表格**。
已把这 22 行用 `<br>` 合并成 1 行（2988 字符，与 O-68 的 5796 同属既有形态），
并校验合并后 `split("|")` 恰为 6 段（4 列）。

#### 改动

**① 守卫（8 → 10 项，`frontend/src/guard/doc-status-integrity.test.ts`）**

| 新增 | 判据 |
|---|---|
| `decisionTableRows()` | **按表头** `\| 编号 \| 事项 \| 现状 \|` 定位主表 —— 本文件有 **5 张不同的表**（首表/索引表/`已实现的选择`/`决策 \| 日期`），混在一起判会把索引行误判成「状态不明」 |
| `rowState()` | `done` = 行内有 ✅ **或** 第一格被 `~~` 划掉；`open` = 含三个固定短语；**两者同时成立 ⇒ `contradictory`**；都不成立 ⇒ `unknown` |
| 「主表每行必须能判定」 | 分别报 `contradictory` 与 `unknown` 两类；防假绿锚点：解析到的行数 > 25 |
| 「判据自检」 | 四个方向喂合成样本：✅→done / `~~`→done / 需要你定→open / **两者都有→contradictory** / 都没有→unknown |

⚠️ 判据刻意保守：**`done` 只认 ✅ 或划掉**，不认「已解决」这类词 ——
否则「某行提一句『与 O-58 已解决同一手法』」就会被判成自己也结案。

**② 文档（`docs/OPEN-DECISIONS.md`）**

- **17 行**的「需要你定」→「**原待定（已结案）**」（保留历史，但 `grep` 不再误导）；
- **O-8 改写**：原文「前后端联调——按你的要求一直没做」**早已过期**。
  实际 `scripts/e2e/` 已纳管 **20 py + 6 mjs + 8 sql**，另有 12 个浏览器脚本在 `.workbuddy-ai/`；
  实测基线「库层探针 6/6 全绿、173 条判定 0 不匹配；HTTP 脚本 9 个全绿」已写进该行，
  并注明**这轮实跑挖出了 O-68**（单元测试永远发现不了的那类）。
- **其它 4 张表里 9 条补状态**：O-2（✅ 已拍板）、O-24 / O-25（✅ 已修复，正文小节早有结论）、
  O-33（✅ 已结案：保留副本）、O-9 / O-10（✅ 已定）、O-12（✅ 已做）、
  **O-13（✅ 已实现 —— 主表原写「需要定」而正文写「已实现」，同一文件两处相反；已核实
  `IamBootstrapInitializer:90` 真的调用了 `refreshPlatformTemplatePermissions()`）**、
  O-11（⚠️ **真待定**：M05 的 12 项建议值仍待正式定）。

**③ `docs/PENDING-DECISIONS-COST.md`**：总览表里有 **2 条旧重复行**
（`| e2e | ① 移入版本控制 | … 16 处明文口令 |`、`| O-33 | ① 删副本 | …`），
上一轮加了已结案行却没删旧行 —— 已删（其中「16 处」这个数字本身也是过期的，实际 13 处）。

#### 验证

- `doc-status-integrity.test.ts`：**10/10 绿**；`src/guard/` 全目录 **13 文件 / 68 项全绿**。
- **成对变异 4/4 符合预期**（`.workbuddy-ai/mutate_row_state.py`）：
  M1 去掉 O-8 的**两条**收尾信号 → **红**；M2 给已结案的 O-59 塞回「需要你定」→ **红**；
  M3 把 O-63 的合并行重新拆开 → **红**（表格断裂，行数不足）；
  M4 真待定的 O-11 保留「需要你定」→ **绿**（不误伤真待办）。
  ⚠️ M1 第一版**只删 ✅、没删 `~~`**，得到 green —— 看着像判据失效，其实是**变异没打在机制上**
  （判据是「✅ **或** 划掉」，划掉本身就表达了已结案）。
- 前端全量：**124 文件 / 980 项全绿**；`typecheck` 通过；`format:check` 通过；
  `lint` 0 错误 / 3 条既有 Fast Refresh 警告。
- **后端全量 `clean install`（第 169 轮基线）**：**26 项目 SUCCESS / 0 FAILURE**，
  surefire **315 份 XML / 3341 项 / 0 失败 / 0 错误 / 5 跳过**，用时 8:45。
  （上一轮基线 305 份 / 3280 项，差额来自 O-68 那批 + 本轮守卫。）
- **e2e 实跑（起后端 8086 + `nexora_e2e`，跑完即停）**：
  - `organization_event_smoke.py` **13/13 全绿** —— 这是**上一轮留下的「未实跑」缺口**，
    E2 的「停用后仍然可读写」硬断言**实跑通过**（原 12 项 + 原 GAP 那一条）；
  - `organization_deep` **18/0**、`pagination_and_size` **29/0**、`iam_role_deep` **28/0**；
  - `cross_tenant` **48/1**（原 **44/4**）—— **O-68 的那 2 条跨租户断言已转绿**，
    唯一剩下的 1 条是 `503 STORAGE_UNAVAILABLE`（本轮没配 `NEXORA_STORAGE_*`，环境原因）。
  - ⚠️ 顺带把 `cross_tenant` 里**过期的 O-58 断言**翻掉：「B（租户所有者）建 provider → 201」
    改为 **403**，并补一条「A 仍**可读** provider 列表 → 200」的**成对**断言
    （只摘平台级那一个点 ≠ 把整个 `ai:` 摘掉）。
  - ⚠️ **启动踩坑**：`NEXORA_SECRET_MASTER_KEY` 必须是**合法 Base64** ——
    随手写的 `local-dev-master-key-...` 会在**启动期**抛「主密钥不是合法的 Base64」并退出。
    另：Git Bash 会把以 `/` 开头的 env 值当路径转换，需 `MSYS_NO_PATHCONV=1`。

#### 未做

- `OPEN-DECISIONS.md` 里仍有 **O-11**（M05 的 12 项建议值）**真的未定** —— 那是产品口径，
  不该由我代定；已标 ⚠️「需要你定」。
- 首表 / 索引表 / `已实现的选择` 表**不在守卫范围内**（守卫只覆盖主表）。
  本轮是**人工逐条**补的，若将来新增条目落在其它表里，仍可能漏 ——
  这是有意的取舍：把守卫扩大到 5 张表需要先给每张表定义语义，成本高于收益。
- **`concurrency_smoke.py` / `m22_smoke.py` 的过期断言未改**：两者都用 `TENANT_OWNER`
  建 provider（O-58 结案后必然 403），`m22:194` 还断言权限集含已改名的 `ai:manage`。
  ⚠️ **必须「常量 + 身份」一起改**（只改常量会在下一处继续 403），属独立一轮；
  具体行号已写进 `scripts/e2e/README.md` 的「坑 2」。

### 一百六十七、待决清单结案同步 + 守卫扩到第三份文档（2026-11-01）

#### 背景

`docs/PENDING-DECISIONS-COST.md` 从 2026-10-26 起就停在
「剩余 **O-58 / O-59 / O-60 / O-61 / O-62 / O-63 + e2e 资产归属** 仍待拍板」，
而这 6 项在 **2026-10-31 / 11-01 已逐条结案**（`OPEN-DECISIONS.md` 主表里都有
`✅ **日期 已结案（采纳①/②）**` 的记录）。

这是 `MEMORY.md` 1.7「**待办清单是最高危的过期文档**」的同一形态：
**权威表是准的，下游没跟着回写**。而它比设计文档更危险 —— 它会被**当指令执行**。

#### 为什么已有的守卫没拦住

`frontend/src/guard/doc-status-integrity.test.ts` 早已存在（2026-10-24 建），但它只覆盖
`CHECKLIST.md` 与 `DECISIONS-NEEDED.md`，**且只读 `OPEN-DECISIONS.md` 的首表**
（「## 零、已拍板」，2026-09-25 那批的历史快照）。O-58~O-62 的结案记录
**只写在主表**，首表里根本没有它们 ⇒ 守卫**看不见**这批的状态。

⇒ 本轮把守卫扩到第三份文档，并补上「主表」这个来源。

#### 改动

**① 守卫（先红后绿，`frontend/src/guard/doc-status-integrity.test.ts`，5 → 8 项）**

| 新增 | 判据 |
|---|---|
| `closedInDecisionTable()` | 主表里「**第一格是 O 编号**」且**同时含「已结案」与日期**的行 ⇒ 记为已结案 |
| 「主表里的结案也能解析到」 | 防假绿：解析数 > 5；**成对锚点**：首表**不该**有 O-58（它 10-31 才结案）、主表**该**有 O-58 与 O-62 |
| 「总览表里已结案的编号必须划掉或标 ✅」 | 扫 `PENDING-DECISIONS-COST.md` 的「一句话总览」表；防假绿锚点：解析到的行数 > 8 |
| 「头部不得把已结案的编号说成仍待拍板」 | 任何含「仍待拍板/仍待决」的行，若点名的编号**全部**已结案 ⇒ 报红 |
| 「判据自检：`stalePendingLines` 真的会报红」 | 喂合成样本，三个方向：全已结案→红 / 混一条真待办→绿 / 无编号→绿 / **代码块内引文→绿** |

⚠️ **两处判据踩坑（都已写进注释）**：
1. **判据写宽会变成造假的推手**：只认「已结案」二字时，某条**仍未结案**的行
   只要提一句「（与 O-58 已结案同一手法）」就会被判成自己也结案，
   进而逼着下游写一句**假的**结案 ⇒ 判据收紧到「已结案 **且** 出现日期」。
2. **引用旧原文必然含「仍待拍板」**：第一版把我自己写的「本文件此前就停在这句话上：」
   判红了 —— 而正确反应会是**删掉历史**（下一个人又踩同一个坑）。
   ⇒ 引入机械边界：**引用原文一律放 fenced code block**，块内不参与判定。
   ⚠️ 且 fence 检测必须**先剥 `>` 前缀**（引用块里的代码块写作 `> ```text`），
   第一版没剥，引文照样被判红。

**② 文档（`docs/PENDING-DECISIONS-COST.md`，99 增 / 8 删）**

- 头部：改为「已全部结案」，并把旧的过期原句**放进代码块**作引文；
- O-58 / O-59 / O-60 / O-61 / O-62 各加「✅ 已结案」块：采纳哪个方案、改在哪、判据在哪、
  **与原建议的偏差**（这几条偏差才是重点：O-58 是「改名不是新增」+ 必须配删除迁移；
  O-59 是「迁移写不出来 ⇒ 改运行时补齐」+ 必须补新租户路径）；
- 「一句话总览」表 5 行改为划掉 + ✅。

**③ O-60 的遗留一并清掉（`scripts/e2e/organization_event_smoke.py`）**

O-60 结案为「停用只挡新开通、不冻结存量」，而该脚本的 E2 仍在按旧口径
把「停用后项目仍可读写」记为 **GAP**。已翻转：

- E2 从 `known_gap(...)` 改为**硬断言**「停用后项目**仍然**可读可写」；
- **删掉 `known_gap()` 这条「登记缺口不算失败」的通道**（唯一使用者就是那一条）；
- 文件头 docstring 与 E3 的说明同步改写（E3 在新口径下**没有「恢复」这回事**，
  保留它是成对不变式：E2 说停用不影响、E3 说启用也不影响）。

**④ `--list` 输出被多行 docstring 撑开（既有缺陷，顺手统一）**

11 个支持 `--list` 的脚本里，只有 `full_chain_smoke.py` 写了 `splitlines()[0]`，
其余 10 个是裸 `{f.__doc__ or ''}` ⇒ 段函数一旦有多行 docstring，列表就被撑开
（实测 `organization_event_smoke.py`：**5 个段打出 8 行**）。已统一 10 处。

#### 验证

- `npm run test -- --pool=vmThreads src/guard/doc-status-integrity.test.ts`：
  **先红 2 项**（报的正是 `O-58、O-59、O-60、O-61、O-62` 与那句「仍待拍板」）→ 改文档后 **8/8 绿**。
- `src/guard/` 全目录：**13 文件 / 66 项全绿**（无连带影响）。
- **成对变异 4/4 符合预期**（`.workbuddy-ai/mutate_doc_guard.py`）：
  M1 总览表把 O-60 改回待拍板 → **红**；M2 头部正文声称仍待拍板 → **红**；
  M3 代码块内贴同样引文 → **绿**；M4 头部声称 `O-70`（真未结案）→ **绿**。
  ⚠️ 变异脚本自身踩了两个坑：`npm` 在 Windows 是 `npm.cmd`；vitest 输出带 ANSI
  颜色码，`test.ts (` 被 `\x1b[2m(` 拆开 ⇒ 「跑没跑」永远判成没跑（第一版 4 个变异全 `NOT-RUN`）。
- **`--list` 判据**：11 个脚本「输出行数 == `@section` 数量」**11/11 全绿**；
  反向变异（把其中一个改回裸 `__doc__`）→ **5 段打出 8 行 = BAD**，还原后 5 行。
- `npm run typecheck` 通过；`format:check` 通过（新增用例已 Prettier）；
  `lint` 0 错误 / 3 条既有 Fast Refresh 警告。

#### 未做

- 未启动后端 / Vite / 浏览器 ⇒ `organization_event_smoke.py` 的口径翻转**只做了静态验证**
  （语法 + `--list` + 逻辑审读），**没有实跑**。下次起 8086 时应补一次 E2 实跑。
- `OPEN-DECISIONS.md` 里仍有若干条（O-4 / O-6 / O-33 / O-45 / O-46 / O-51 / O-52 / O-53 /
  O-54 / O-55 / O-64 / O-65）**既没有「已结案」也没有「需要你定」**的收尾标记 ——
  本轮只处理「已结案却仍被下游当待办」这一类，没去逐条判它们的真实状态。

### 一百六十六、O-68 数据补齐：37 + 4 个存量租户补上自己的角色副本（2026-11-01）

#### 背景

一百六十四 / 一百六十五两轮只修了**代码**，存量数据没动 —— 也就是说
「新租户有副本」而「老租户仍然绑模板」。本轮补齐数据。用户已授权，
且上一轮明确要求「动库前先给备份方案」。

#### ⚠️⚠️ 动手前先发现了一个**更严重**的问题（已单独提交 `f151324`）

一百六十四轮修好 `findByCode → findOwnedByCode` 之后，`ensure` 不再整批跳过，
于是它会把**全部 7 个**内置角色都建出副本 —— **包括 `PLATFORM_ADMIN`**
（`scope = PLATFORM`）。

而 `PLATFORM_ADMIN` 的 `crossModulePrefixes` 覆盖 `tenant:` / `iam:` / `audit:`，
且 `resolvePermissions` 对平台作用域角色**不做**平台级过滤（它本来就该持有全部点）
⇒ 它的租户副本带 **188 个权限点、其中 4 个是平台级**。而 `TENANT_OWNER` 持有
`iam:role:assign` —— 租户所有者只要在角色管理页看到「平台管理员」并绑给自己，
就**重新拿到跨租户能力**。

> 修一个缺陷时，必须先问「它顺带打开了什么」。这条路径在修复前不存在
> （修复前一个副本都不建），所以任何「修复前就有的测试」都不可能覆盖它。

修法：`ensure` 在 `tenantId != PLATFORM_TENANT_ID` 时跳过 `scope == PLATFORM`。
⚠️ `tenantId` 这个判断**不能省**（平台租户 0 自己仍要建模板）——
变异 M2 把它去掉，`setUp` 的前置断言立刻红（模板 7 → 6）。

#### 库的现状（补齐前，两个库都中招）

| 库 | 租户 | 有角色副本的租户 | 绑在模板上的用户 |
|---|---|---|---|
| `nexora_e2e` | 37 | 1（且那 23 个角色**全是 e2e 测试造的**，无一个是内置角色） | 18 |
| `nexora` | 4 | **0** | 3 |

⚠️ `nexora_e2e` 那「1 个有角色的租户」是个陷阱：`E2E_PARENT_*` / `E2E_ROLE_*` / `E2E_TMP_*`
共 23 行，全是历次 e2e 脚本留下的测试角色。**「库里有一个租户有角色」不等于
「内置角色被 provision 过」** —— 判据要看 `code`，不能只看 `tenant_id > 0` 的行数。

#### 备份（先做，且验证可读）

```bash
MSYS_NO_PATHCONV=1 docker exec -e PGPASSWORD=postgres bigdata-major \
  pg_dump -U postgres -Fc -d nexora_e2e -f /tmp/o68_nexora_e2e.dump
MSYS_NO_PATHCONV=1 docker cp bigdata-major:/tmp/o68_nexora_e2e.dump \
  .workbuddy-ai/e2e-state/backup/o68_pre_nexora_e2e_20261101.dump
```

⚠️ **`MSYS_NO_PATHCONV=1` 不能省**：Git Bash 会把 `-f /tmp/x` 的 `/tmp` 转成
`C:/Users/.../AppData/Local/Temp/`，而那是**宿主机**路径 —— `pg_dump` 在容器里
找不到它，报 `could not open output file`。症状很像「容器没有 /tmp 权限」。

两份 dump（`nexora_e2e` 1.4 MB / `nexora` 504 KB）都用
`pg_restore --list | grep -c "TABLE DATA"` 验过（167 / 101 张表有数据），不是空壳。

#### 补齐脚本（单事务，任何一步失败全回滚）

三步，全部幂等（`NOT EXISTS` 守卫）：

1. **建副本**：`core.tenant × 模板角色（scope <> 'PLATFORM'）`，跳过已存在的
2. **复制权限点**：模板权限集 **减去** `split_part(code, ':', 2) = 'platform'` 的点
3. **改绑用户**：`iam_user_role.role_id` 从模板换成本租户同名副本
   —— ⚠️ `iam_user_role.tenant_id` **本来就是用户所属租户**，改绑不动它，
   所以「该绑到哪个租户」不需要推断

结果：

| 库 | 新建角色 | 新复制权限点 | 改绑 |
|---|---|---|---|
| `nexora_e2e` | 222（37 × 6） | 15170（37 × 410） | 17 |
| `nexora` | 24（4 × 6） | 1344（4 × 336） | 2 |

⚠️ 两个库「每租户权限点数」不同（410 vs 336）是**正常的**：复制的是**本库**模板的
权限集，而 `nexora` 库没跑过全部模块的权限点注册。

⚠️ `nexora_test`（233 个租户）**刻意不补** —— 集成测试库每次跑测试自己造数据，
补了也会被覆盖；而且它的夹具本来就该自己 provision。

#### 复核（六项，全部为 0 才算过）

| # | 判据 | `nexora_e2e` | `nexora` |
|---|---|---|---|
| 1 | 缺角色的租户个数（应恰好 6 个） | 0 | 0 |
| 2 | 副本里的平台级点 | 0 | 0 |
| 3 | 绑在模板上的租户用户 | 0 | 0 |
| 4 | `PLATFORM_ADMIN` 的租户副本 | 0 | 0 |
| 5 | 副本权限点总数 | 15170 | 1344 |
| 6 | **副本相对「模板减平台级点」缺失的权限点** | **0** | **0** |

第 6 项是「不丢权限」的判据 —— 只数总数发现不了「少了一个多了一个」，
必须逐点做差集（与 `MEMORY.md` 的「计数断言只能发现数量变了」同型）。

#### 端到端验证：`scripts/e2e/o68_owner_scope_regression.py`（17 项，全绿）

起后端（8086 + `nexora_e2e`）后登录 `notify`（租户 1 的 TENANT_OWNER）：

- 权限点 **181 → 177**，且**不含任何** `模块:platform:动作`
- 成对：仍然持有 `tenant:view` / `iam:role:assign` / `project:view`
- `GET /tenants/2/features` → **404**（改前 200）
- `GET /tenants/999999/features` → **404**（改前 200）
- `POST /tenants` → **403**（改前 201 且真的建出租户）
- `POST /tenants/2/disable` → **403**（改前 200 且真的停用）
  —— ⚠️ 403 比 404 **更好**：改名后连权限都没有了，拦截发生在作用域守卫之前
- `GET /tenants` → `records=1 total=1 ids=['1']`（改前列出全部 37 个）

**反向验证**（证明脚本不是空转）：给模板 `TENANT_OWNER` 临时插一行
`tenant:platform:manage` → 脚本红 2 条、权限数 177 → **178**、精确报出
`['tenant:platform:manage']`；删掉探针后恢复全绿（探针行已核 `count = 0`）。

#### 两个踩到的坑

1. **`nexora-token` 不是 `Authorization: Bearer`**：项目用 Sa-Token，tokenName 是
   `nexora-token`（登录响应的 `tokenName` 字段）。第一版用 Bearer，**每个请求都 401**
   —— 而「403 才算拦住」这类断言会因此**假绿**（401 也不是 200，但不是同一个原因）。
2. **`GET /tenants` 的字段是 `records` 不是 `items`**：第一版按 `items` 取到空列表，
   于是「不含租户 2」**对空集合恒真** → 假绿通过。改成钉住
   `ids == ['1'] and total == 1` 才是真判据（`MEMORY.md`：空集是任何集合的子集）。

#### 一个意外的好消息：模板自己也被洗干净了

补齐时复制的是「模板权限集减平台级点」（410/租户）。但**启动后**再查，
模板 `TENANT_OWNER` 已经是 **177 个点、0 个平台级** —— 与副本完全一致。

原因是 `refreshPlatformTemplatePermissions()` 在启动时用 `resolvePermissions` 重算模板，
而 `TENANT_OWNER` 是 **TENANT 作用域** ⇒ 一百六十四轮那条
「租户作用域角色的前缀放大不得带出 `*:platform:*`」对**模板**同样生效。

⇒ 原计划的「Step 4：手工删模板里的平台级点」**不需要做**，代码已经做了。
⚠️ 但这也意味着：**模板的权限集在每次启动时会被重算** —— 谁若手工给模板加一个
平台级点，下次重启就没了（这是好事，但它是个「静默修复」，值得知道）。

#### 未做

- `nexora_test`（233 个租户）未补，理由见上。
- 前端未做「租户角色看不到建/停用按钮」的真实渲染验证（只过 `typecheck`）。

### 一百六十五、O-68 家族收尾：`tenant:` 下三个跨租户动作改名到平台级（2026-11-01）

#### 背景

一百六十四轮的「未做」里登记了一条：

> `tenant:create` / `tenant:disable` / `tenant:archive` 仍在 `TENANT_COMMON_CROSS`
> 的 `"tenant:"` 前缀覆盖下（它们是**跨租户**动作，但不含 `platform` 段，
> 故不在本轮判据内）。**这是另一个待决问题，本轮不动**。

本轮处理它。先核实「是不是真的越权」，而不是只按命名判断 —— 结果比预期严重。

#### 判据：看**宾语**，不看「有没有 platform 段」

| 编码 | 宾语 | 归属 |
|---|---|---|
| `tenant:view` / `tenant:update` | 本租户自己 | 租户级 |
| `tenant:setting:*` / `tenant:feature:*` / `tenant:member:*` | 本租户的子资源 | 租户级 |
| `tenant:create` | **一个租户整体**（新建一个） | 应为平台级 |
| `tenant:disable` | **一个租户整体**（停用某个） | 应为平台级 |
| `tenant:archive` | **一个租户整体**（归档某个，终态） | 应为平台级 |

租户自己不可能对自己做这三件事。「我自己停用我自己」是订阅取消（M21），
不是租户生命周期。

#### ⚠️⚠️ 核心发现：文档一直是对的，实现是错的，而**没有守卫比对两者**

`Nexora_Tenant/05-permission-matrix.md` §4 的矩阵从交付起就写着：

```
| `tenant:create`  | ✅ | ❌ | ❌ | ❌ |
| `tenant:disable` | ✅ | ❌ | ❌ | ❌ |
| `tenant:archive` | ✅ | ❌ | ❌ | ❌ |
```

而实现里 `TENANT_COMMON_CROSS` 的第一项是前缀 `"tenant:"` —— 前缀是**整模块语义**，
它把这三个点一并放进了 `TENANT_OWNER` / `TENANT_ADMIN`。
**两侧各自都没有任何测试去比对「文档说 ❌」与「前缀放行了」。**

⚠️ 更要紧的是 `POST /tenants` **一次 `TenantScopeGuard` 都没调**：

```java
// 改前：create() 里只有 commandService.createTenant(...)
// disable()/archive() 走 changeStatus → 第 166 行有 requireAccessible(id)
```

创建端点**没有路径 `tenantId`**，守卫无从比对 —— 它需要有一个「目标租户」才能判断
「这是不是别人的」。⇒ 这类端点只能靠**编码归属**来挡，不能靠运行期作用域检查。
实测：持有 `tenant:create` 的租户所有者能真的建出新租户。

#### 改了什么

1. `TenantController` 四处注解改名：
   `tenant:create` → `tenant:platform:create`；`tenant:disable` → `tenant:platform:disable`（`enable` 与 `disable` 两个端点）；`tenant:archive` → `tenant:platform:archive`。
2. **新增迁移** `V303__iam_rename_tenant_lifecycle_permissions.sql`：
   先删 `core.iam_role_permission` 再删 `core.iam_permission`（FK 顺序不能反）。
   ⚠️ 必须有这条 —— 注册是 **upsert-only**，改名后旧行会留在库里，
   `IamPermissionCatalogTest`《每个已注册权限点至少被一个内置角色持有》会一直红，
   角色编辑页也会列出「能勾选但勾了没用」的点（与 V302 / O-58 同一机制）。
3. 前端 `modules/tenant/permissions.ts` 三个常量同步（`typecheck` 通过）。
4. 文档：`05-permission-matrix.md` 新增 **§2.3**（判据 + 改名前发生了什么 + 教训）、
   `04-api-contract.md` §8 对照表、`07-ui-pages.md` 常量示例、`ROADMAP.md` 事故叙述补注。

⚠️ **不需要**改 `TENANT_COMMON_CROSS`：改名后 `tenant:platform:*` 会被
一百六十四轮那条「租户作用域角色的前缀放大不得带出 `*:platform:*`」自动过滤。
**判据已经存在，改名即生效** —— 这是选「改名」而不是「再加一条特判」的核心理由。

#### 守卫：`EndpointPermissionCoverageTest#租户生命周期动作必须是平台级`

放在**跨模块**架构测试里（不是在 M03 或 M01 各写一份），因为判据是
「端点声明的编码归属」——它天然跨模块，而且既有三条守卫都不覆盖它：

| 既有守卫 | 它查什么 | 为什么不够 |
|---|---|---|
| `每个端点都有权限点` | 有没有挂注解 | 不查挂的对不对 |
| `端点的权限点必须可达` | 有没有角色持有 | `tenant:create` 被 `"tenant:"` 前缀覆盖 ⇒ 绿 |
| `权限点命名有模块前缀` | 前缀是不是模块名 | `tenant` 是合法模块名 ⇒ 绿 |

新守卫用**白名单**表达「哪些 `tenant:` 编码允许是租户级」，
白名单里的每条宾语都是「本租户自己」。**不在白名单且不是平台级的 ⇒ 红**。
这样新增 `tenant:delete` 之类会被自动抓到，而不是靠人记得补一条。

⚠️ 白名单也有过期断言（与 `EXEMPT` 同一纪律）：白名单里的编码必须在端点注解里
**真实存在**，否则改名后白名单会静默失效、掩盖住真实越权。

#### 验证

- `EndpointPermissionCoverageTest`：**5 项全绿**（原 4 + 新 1）。
- `modules/Nexora_Tenant clean test`：**50 项全绿**。
- `modules/Nexora_IAM clean test`：**96 项全绿**。
- 前端 `npm run typecheck`：通过。

**成对变异 3 次**：

| 变异 | 预期 | 结果 |
|---|---|---|
| M1 `tenant:platform:create` 改回 `tenant:create` | 红 | ✅ 红 1，且精确指向 `["tenant:create"]`；其余 4 条守卫绿 |
| M2 只改 `@Operation(summary)` 文案 | 绿 | ✅ 5 项全绿 |
| M3 白名单塞入 `tenant:legacy:removed` | 红 | ✅ 红在白名单过期断言上，报 `["tenant:legacy:removed"]` |

⚠️ 踩到一个**旧坑复发**：第一次跑 `-Dtest=EndpointPermissionCoverageTest -Dgroups=integration`
得到 `Tests run: 0` 且 `EXIT=0` —— 这个类标的是 `@Tag("architecture")`，
被 `groups` 过滤掉了，而 `failIfNoSpecifiedTests=false` 让「一条都没跑」也成功。
判据必须是「跑了 N 项」，不是退出码。

#### 未做（仍然是同一件事）

- ⚠️⚠️ **数据补齐仍未做**：库里 36 个存量租户仍然没有角色副本、用户仍然绑在
  `tenant_id = 0` 的模板角色上 ⇒ **存量租户的跨租户越权依然存在**。
  本轮只改了「编码归属」与「新租户的 provision 行为」，**没有动一行库数据**。
- 前端界面未验证「租户角色看不到建/停用按钮」的真实渲染（本轮只过 `typecheck`，
  未启动 Vite）。

### 一百六十四、O-68 修复（代码 + 守卫）：前缀放大不得带出平台级权限点（2026-11-01）

#### 背景

一百六十三轮挖出 O-68：新租户**从来没有**自己的内置角色副本，用户被绑到
`tenant_id = 0` 的模板角色上，于是每个租户所有者都持有 `tenant:platform:manage`，
可跨租户读 / 写 / 停用。本轮按方案①只做**代码 + 守卫**两半，**库数据一律不动**
（数据补齐单独一步，等确认）。

#### 改了什么（三处，不是两处）

1. `BuiltInRoleProvisioner#ensure`：`findByCode` → **`findOwnedByCode`**。
   `findByCode` 的语义是「本租户优先，其次平台模板」，用它判「本租户是否已有这个角色」，
   对**任何**新租户都会命中「模板已存在」⇒ 一个角色都不复制。
2. `TenantProvisioningService#provisionTenantOwner`：同样改为 `findOwnedByCode`。
   取不到自己的副本时**不建**（建角色是 provisioner 的事），只记 WARN ——
   「可见的缺失」好过「静默绑到模板上」。
3. ⚠️⚠️ **只改前两处不够**：`TENANT_COMMON_CROSS` 的第一项就是 `"tenant:"`，
   它会把 `tenant:platform:manage` 一并吞给 `TENANT_OWNER` / `TENANT_ADMIN` ——
   即便租户拿到的是**自己的**副本，仍然越权。因此 `resolvePermissions` 增加一条规则：
   **租户作用域角色的前缀放大不得带出 `*:platform:*` 点**。
   ⚠️ 只拦前缀放大，**不拦显式编码**：若有人把平台级点直接写进租户角色的
   `iamPermissions`，悄悄过滤会让守卫变假绿 —— 显式写错就该红。
4. 判据单点化：新增 `IamPermissionCatalog.isPlatformScoped(code)`，判「**第二段**是
   `platform`」（不是「编码里含 platform」，后者会连 `foo:bar:platform:baz` 一起算进来）。
   实现与守卫**共用**这一个方法 —— 两边各写一份匹配规则，守卫就成了「用错逻辑的测试」。

#### 守卫（新增 2 个类，改 1 个）

- **新增** `BuiltInRoleProvisionerIsolationTest`（**6 项**）：有状态 fake 把
  「可见的」与「自己拥有的」**分开实现**（`findByCode` 回退模板、`findOwnedByCode` 只查本租户）。
  断言：新租户建完 7 个角色都能在本租户名下查到、`tenant_id` 必须是本租户、
  平台模板仍是**另一行**（复制 ≠ 迁移）、重复调用幂等、不覆盖已裁剪副本、租户之间互不干扰。
- **新增** `TenantProvisioningServiceOwnerBindingTest`（**3 项**）：
  「无副本时不绑模板角色」+ 成对「有副本时绑的是副本而非模板」+ 幂等。
  第一项同时断言**不写分配、不发事件、不写审计** —— 漏任何一处都会留下
  「权限已生效但没有任何记录」的状态。
- 改 `TenantRolePlatformScopeTest`（5 → **9 项**）：判据从 `ai:platform:` 扩到 `*:platform:*`；
  「不持有平台级点」改为遍历**全部**租户作用域角色（不再写死 OWNER/ADMIN）；
  新增判据自检（正反两方向钉在具体编码上）、前缀仍能放大出租户级点、
  平台角色不受过滤影响、显式声明不被静默过滤。
- 抽出 `testsupport/FallbackRoleRepository`：桩的语义只有**一处**定义，
  避免「A 用例的桩写对了、B 用例的桩把两者写成同义」。

#### 验证

- `modules/Nexora_IAM clean install`：**96 项 / 0 失败**（原 83，−5 旧判据 +9 扩写 +6 +3）。
- `Nexora_App -Dtest=IamPermissionCatalogTest`（集成）：**34 项全绿** ——
  「平台管理员持有全部已注册权限点」没被过滤误伤。
- `Nexora_App -Dtest="com.nexora.iam.*Test"`（整个 IAM 集成包）：**115 项全绿**。
- ⚠️ **修复顺带打红了一条既有集成用例，且它的夹具把缺陷当成了前提**：
  `BuiltInRoleSyncIntegrationTest#造出老租户副本并裁到两个点` 原先自己
  `roleRepository.save(...)` 插一行 `TENANT_OWNER` 副本，注释写着
  「新建租户没有租户级角色副本 —— `ensureForTenant` 用 `findByCode` 判『已存在』，于是跳过」。
  **那段注释描述的就是 O-68 本身。** 修好后副本真的被建出来 ⇒ 再插入撞
  `uk_iam_role_code (tenant_id, code)`。
  → 夹具改为「取已有副本 → 裁权限」，并把「副本必须存在」变成一条回归锚点
  （`ensure` 若退回 `findByCode`，这里立刻报「租户没有自己的 TENANT_OWNER 副本」）。
  ⚠️ 教训：**当一条测试的夹具需要「先造出缺陷造成的状态」时，它就同时在为那个缺陷背书。**
- 成对变异 **5 次**（每次 `clean` 后跑，避免增量编译留下上一次的字节码）：

| 变异 | 结果 |
| --- | --- |
| M1 `ensure` 改回 `findByCode` | 红 **6**（隔离用例全红），其余两类绿 —— 精准命中、零连带 |
| M2 `provisionTenantOwner` 改回 | 红 **1**，红因打印 `roleId=1`（模板 id） |
| M3 撤掉平台级过滤 | 红 **2**（不持有 + 前缀放大） |
| M4 过滤连平台角色也砍 | 红 **1** **且**跨模块 `IamPermissionCatalogTest` 红 **2** |
| M5 只改日志文案 | **全绿** |

#### ⚠️ 变异暴露的两个假绿（都已修掉，判据记在这里）

1. **M2 第一版红在「桩没打」的 NPE 上**：`save` 未打桩 → 返回 null → `Optional.of(null)`。
   用例确实红了，但看报告的人得不到任何关于缺陷的信息（**为错误的理由变红**）。
   → 改用 `lenient()` 桩（正确实现下用不到，所以不能是严格桩），让断言自己说话。
2. **M4 第一版 M03 全绿**，只有跨模块那条红。根因：`ALL_IAM` 实际等于**全部**已注册权限点
   （名字骗人，不止 `iam:*`），于是 PLATFORM_ADMIN 对目录里每个编码都是「显式声明」，
   用真编码去验「前缀对平台角色仍生效」**根本走不到前缀那条路径**。
   → 改用**目录里没有的**合成编码（`tenant:platform:synthetic`）后才红得起来。
   ⚠️ 教训：**验「某条分支是否生效」时，输入必须落在只有那条分支能命中的地方。**

#### 未做（必须记清楚）

- ⚠️⚠️ **本次修复只对「新租户」生效**。库里 36 个存量租户仍然没有角色副本、
  用户仍然绑在 `tenant_id = 0` 的模板角色上 ⇒ **存量租户的跨租户越权依然存在**。
  数据补齐是独立一步：备份 `nexora_e2e` / `nexora` → 为 36 个租户建副本 →
  把用户从模板角色改绑到本租户角色 → 复核 `core.iam_role` 与 `iam_user_role`。
- `TenantScopeGuard` 的两个条件（会话租户 = 0 或持有 `tenant:platform:manage`）
  本轮**未改**：修复后租户角色不再持有该点，判据即恢复原意。
- `tenant:create` / `tenant:disable` / `tenant:archive` 仍在 `TENANT_COMMON_CROSS`
  的 `"tenant:"` 前缀覆盖下（它们是**跨租户**动作，但不含 `platform` 段，
  故不在本轮判据内）。**这是另一个待决问题，本轮不动**。

### 一百六十三、e2e 全量实跑：探针 6/6 全绿，挖出 O-68（跨租户越权）（2026-11-01）

#### 背景

上一轮把脚本迁进 `scripts/e2e/` 时只验了「可执行性」（语法 / `--list` / 缺口令报错 / 路径），
并登记了「没做全量实跑」。本轮补上：起后端（8086 + `nexora_e2e` + 真实主密钥），
把能跑的都跑一遍。

#### 结果

**库层探针 6/6 全绿**：`m15` 52 / `m16` 25 / `m18` 26 / `m21` 29 / `m22` 24 / `m23` 17
—— **合计 173 条闸门判定，0 不匹配**。这是「库层约束真的在生效」的直接证据，
不需要后端、可反复跑（每个探针开头 `DROP SCHEMA IF EXISTS`）。

**HTTP 脚本**：9 个全绿（`organization_deep` 18 / `organization_event` 12 / `pagination` 29 /
`notification` 31 / `iam_role_deep` 28 / `m15` 36 / `m16` 47 / `m18` 26 / `monitor_alert` 22），
其余 6 个的失败**全部可归因于环境**（对象存储未配、主密钥轮换、无足够老的审计记录、
已有活跃订阅、`ai:platform:manage` 属平台级）—— **只有 2 条指向真缺陷**，见下。

#### ⚠️ 挖出 O-68：新租户从来没有自己的内置角色 ⇒ 每个租户所有者都能跨租户

`cross_tenant_smoke.py` 报「A 读 B 的功能开关 → 200」。追下去的证据链：

| # | 证据 |
|---|---|
| 1 | 租户 1 的 `notify` 登录返回 **181 个权限，含 `tenant:platform:manage`** |
| 2 | `GET /tenants/2/features` → **200**；`PUT /tenants/2/settings/probe.key` → **200 且真写进 `core.tenant_setting` 的 `tenant_id = 2`**（取证后已删该行） |
| 3 | `GET /tenants/999999/features` 也 **200** —— 连不存在的租户都放行 ⇒ `TenantScopeGuard.isPlatform()` 判成了平台级 |
| 4 | `core.iam_role`：**37 个租户只有 1 个有角色行**，其余 36 个是 0 |
| 5 | `notify` 绑的是 **`tenant_id = 0` 的 `TENANT_OWNER`**（平台模板） |

**根因**：`RoleRepositoryImpl#findByCode(tenantId, code)` 的语义是「**本租户优先，其次平台模板**」
（为 D16 的裁剪语义服务，**读路径正确**）。但有两处把它当成「本租户是否已有这个角色」来用 ——
`BuiltInRoleProvisioner#ensure` 与 `TenantProvisioningService` 取所有者角色。
⇒ 新租户永远命中「模板已存在」⇒ **永不复制**；取角色也命中模板 ⇒ **用户绑到模板角色**
⇒ 拿到模板里的平台级权限点。

⚠️ `IamPermissionCatalog` 里 `tenant:platform:manage` 的注释**逐字写着**「只有 PLATFORM_ADMIN 持有……
租户所有者不会拿到 —— 否则等于把跨租户能力发给了每个租户」，**而实现恰好犯了它警告的事**。

⚠️ **为什么现有测试全绿**（这是本轮最值得记的一条）：`TenantScopeGuardTest` 用 mock 的
`PermissionChecker`（恒 false），测的是守卫逻辑本身；`TenantRolePlatformScopeTest` 的判据是
`PLATFORM_ONLY_PREFIX = "ai:platform:"`，**只覆盖 AI 一个模块**；没有任何用例断言
「新租户建完就有自己的角色」。⇒ **两层各自都绿、合起来是断的**。

已登记为 **O-68**（`OPEN-DECISIONS.md`），含两个方案与「数据补齐是不可逆变更，动前先备份」。
**本轮不动代码**：修它要改「存在判断」的语义、扩守卫、并为 36 个租户补角色 + 把用户从模板角色改绑
—— 最后一步是不可逆的数据变更，属需要拍板的范围。

#### 三个坑（都写进 `scripts/e2e/README.md` §七）

1. **`token.txt` 会被踢**：Sa-Token 单端登录，`m21` / `m22` 内部自己登录 ⇒ `token.txt` 立刻失效
   ⇒ 之后 `m15` / `m16` / `m18` 全 401。**单独跑 m15 是 36/36 全绿**，批量跑才红。
2. **`ai:platform:manage` 不是租户权限**：`cross_tenant` / `concurrency` / `m22` 用 `TENANT_OWNER`
   建 provider ⇒ 403。按「权限归属判据」它本就只该给平台管理员，是**脚本断言过期**。
3. **主密钥要固定**：一换，库里已有的 provider 密钥就解不开（`502 AI_PROVIDER_UNAVAILABLE`）。

#### 环境怎么起的（供复现）

```bash
cd backend && source ../.workbuddy-ai/tmp/e2e_env.sh   # 从本地凭据文件取口令与主密钥，不打印
/e/Jdk/jdk21/bin/java -jar Nexora_App/target/Nexora_App-0.0.1-SNAPSHOT.jar   # NEXORA_DB_NAME=nexora_e2e
```

`GET /api/v1/actuator/health` 返 **401** 即就绪（8 秒）。
⚠️ 起之前要 `-pl Nexora_App -am clean package -DskipTests` 重建 jar，否则跑的是旧字节码
（与「变异前必须 `clean install`」同一条理由）。

### 一百六十二、第三批第四条：e2e 资产归属——33 个脚本迁入版本控制（2026-11-01）

#### 背景

第三批的最后一条。这些脚本是**唯一**能证明「前后端真的接上了」的资产
（`HANDOFF` 逐字写着「O-17/18/20/21/23/24/25 **全部是联调发现的**」），
但它们住在 `.workbuddy-ai/e2e/`，而 `.workbuddy-ai/` 被 `.gitignore` 第 25 行忽略 ⇒
**一个文件都没进过版本控制**，换台机器就全丢。

#### 做了什么（四步）

| # | 动作 | 结果 |
|---|---|---|
| 1 | 删明文口令回退值 | **13 个文件 13 处** → 改成「缺失即报错退出」，`--list` 走例外 |
| 2 | 脚本迁到 `scripts/e2e/` | **33 个**（19 `.py` + 6 `.mjs` + 8 `.sql`） |
| 3 | 运行态与凭据迁到 `.workbuddy-ai/e2e-state/` | **7 个**（`token.txt` / `login.json` / `fixtures.json` / `runners.json` / `routes.txt` / `ui-nav-*.log`） |
| 4 | 改 `docs` 引用 + 写 `scripts/e2e/README.md` | **54 行**引用；README 写前置、口令、清单、约定、遗留 |

#### 三个数字：估算 vs 实测（都要按实测改）

| 项 | 原估 | 实测 | 差在哪 |
|---|---|---|---|
| 脚本数 | 24 | **33** | 估算只数了 `.py` / `.mjs`，**漏了 8 个库层探针 `.sql`** |
| 明文口令回退值 | 16 处 | **13 处** | 13 个文件各 1 处；`grep -rln` 与 `grep -rc` 双向核过 |
| `docs` 引用 | 61 处 | **65 行** | 54 行指向目录内脚本（已改），**11 行指向没搬的文件，不能改** |

⚠️ **批量替换必须先看清「带不带斜杠」**。`.workbuddy-ai/e2e/`（带斜杠）只命中目录内脚本；
`.workbuddy-ai/e2e-m11.mjs` 与 `.workbuddy-ai/e2e-credentials.md`（不带斜杠）天然被排除。
若按 `.workbuddy-ai/e2e` 前缀替换，会把 11 处指向**仍在原地**的文件的引用改坏 ——
症状是「替换完看起来都对了，其实一半指向不存在的文件」。

#### 两处原建议没写、但必须做的

1. **运行态与凭据不进 `scripts/e2e/`**，单独放 `.workbuddy-ai/e2e-state/`。
   `.gitignore` 是**能被 `git add -f` 绕过**的守卫；目录在版本控制树之外则绕不过。
   这与「删明文口令」是同一个动机 —— 那 13 处口令之所以安全，靠的正是「文件没进仓库」，
   而**移进仓库的那一天，挡板就没了**。脚本自己的注释早就写着这句（
   「若这些脚本将来要纳入版本控制，必须先把默认值删掉」），本轮就是执行它。
2. **8 个脚本补上绕代理**（`m15` / `m16` / `m18` / `m21` / `m22` + `cicd_*`）。
   它们原来直接调 `urllib.request.urlopen`，而本机 `HTTP_PROXY=127.0.0.1:58812` ⇒
   `127.0.0.1:8086` 也被送进代理，症状是**莫名的 502**（`upstream connect failed`）。
   其余 11 个脚本早就有 `build_opener(ProxyHandler({}))`，这 8 个是漏的。
   ⚠️ 这不是迁移引入的问题，是**迁移时才被验证暴露出来**的既有缺陷。

#### 验证：三组 + 成对变异 2 次

后端 8086 本轮**没有启动**，所以验的是「可执行性」而不是「跑通」：

| 组 | 对象 | 判据 | 结果 |
|---|---|---|---|
| A | 11 个支持 `--list` 的脚本 | 缺口令 + `--list` 必须成功、且输出 ≥2 行 | **11/11 通过** |
| B | 13 个带口令守卫的脚本 | 缺口令必须 `rc=1` + 明确提示 + **不能是 Traceback** | **13/13 通过** |
| C | 6 个读运行态文件的脚本 | 给口令后必须走到 HTTP 阶段（`URLError` 连不上），**不能是 `FileNotFoundError`**（路径没改对），**也不能是代理 502** | **6/6 通过** |

C 组的判据是**收紧过的**：第一版只判「`rc != 0` 或 有 Traceback」，而 6 个脚本当时
**全部以代理 502 失败也照样算过** —— 那是假绿。改成「必须是连不上 8086」之后，
才暴露出上面第 2 条缺陷。

成对变异（2 次，全部按预期）：

| 变异 | 打在哪个缺陷机制上 | 预期 | 实际 |
|---|---|---|---|
| M1 把默认口令塞回 `task_deep_smoke.py` | 口令可回退 | B 组该文件红 | ✅ `FAIL task_deep_smoke.py rc=1` |
| M2 把 `m15` 的 `_OPENER.open` 退回 `urllib.request.urlopen` | 127.0.0.1 被送进代理 | C 组该文件红 | ✅ `FAIL m15_smoke.py 连不上=False 代理=True` |

还原后重跑：**三组全过**，`grep` 无任何口令字面量残留。

#### 遗留（已登记，未解决）

1. **6 个浏览器脚本仍留在 `.workbuddy-ai/`**：`e2e-all.mjs`、`e2e-m11/12/13/17/20.mjs`。
   它们依赖 `.workbuddy-ai/chrome-profile-*` 目录，可移植性差，本轮没动；
   `docs` 里指向它们的 11 行引用**保持原样**（改了才是错的）。
2. ~~**没做全量实跑**~~ → **已在一百六十三轮补做**：库层探针 6/6 全绿（173 条判定），
   HTTP 脚本 9 个全绿，并挖出真缺陷 **O-68**。当时缺的是「后端 8086 + `nexora_e2e` + 主密钥」。

#### 文档

新增 `scripts/e2e/README.md`（前置三条 / 口令 / 运行态目录 / 33 个脚本清单 / 通用参数 /
新增脚本的 5 条约定 / 遗留）；新增 `scripts/e2e/.gitignore`（只挡 `__pycache__`）；
`DECISION-RECOMMENDATIONS.md` 的 e2e 节改成「已执行 + 三个数字的估算 vs 实测」；
`PENDING-DECISIONS-COST.md` 同节加执行结论；`docs` 内 54 行路径改指 `scripts/e2e/`。

⚠️ **顺带修掉一处「文档说仓库里有、其实仓库里没有」**：`.github/workflows/ci.yml` 两处写着
「仓库已有整站巡检脚本（`.workbuddy-ai/e2e/app_sweep.mjs`）」—— 而那个路径**从未被 git 跟踪**，
所以「仓库已有」这句话在 2026-11-01 之前是**假的**。本轮迁入后才成立，两处路径一并改成
`scripts/e2e/app_sweep.mjs`。CI 仍未接入 e2e（缺 PG + 前端 dev server + 无头浏览器的容器化组合），
这一点没变。


⚠️ **历史章节的路径也一起改了**（`PROGRESS` 24 行、`ROADMAP` 17 行）。脚本内容没变、
只是位置变了；不改的话读者会以为文件丢了。这是**唯一一处**有意改动历史记录的地方，特此写明。

### 一百六十一、第三批第三条：O-59 告警预置（2026-11-01）

#### 背景

O-59 的原始形态是「M12 告警能触发、能落库、能在事件流里看到，但**没有任何通知工作流指向它**，
于是 `sendByEvent` 找不到收件人，告警对用户不可见」。第三批三条里这条唯一跨模块（M01 → M20），
也唯一需要**预置数据**（模板 + 工作流），所以按 TDD 拆成「红用例 → 实现 → 转绿 → 成对变异」。

#### 落地内容

| 模块 | 文件 | 内容 |
|---|---|---|
| M01 | `api/TenantQueryFacade.java` | 新增 `List<Long> listActiveOwnerUserIds(long tenantId)` |
| M01 | `application/TenantQueryFacadeImpl.java` | 实现：`findActiveByTenant` → 过滤 `isOwner` → 转数值 → 去重；**非数值账号跳过** |
| M01 | `application/TenantQueryFacadeImplTest.java`（新） | 4 项 |
| M20 | `pom.xml` | 加 `Nexora_Tenant` 依赖（`ObjectProvider` 注入，M01 禁用时仍能启动） |
| M20 | `infrastructure/NotificationBootstrapCatalog.java`（新） | 2 个模板 + 2 个工作流 + 常量（事件码与模板码） |
| M20 | `infrastructure/NotificationBootstrapInitializer.java`（新） | `ApplicationReadyEvent` 遍历租户 + `ensureForTenant(tenantId, ownerUserIds)` |
| M20 | `infrastructure/NotificationTenantCreatedListener.java`（新） | `TenantCreatedEvent` → **同一个** `ensureForTenant` |
| M20 | 两个 `*Test.java`（新） | 7 项 + 2 项 |
| App | `contract/NotificationBootstrapContractTest.java`（新） | 跨层守卫 3 项 |
| App | `notification/NotificationBootstrapIntegrationTest.java`（新） | 真实 PG 集成 3 项 |
| App | `architecture/NotificationArchitectureTest.java` | 白名单加 `com.nexora.tenant.domain.event..`（第二处已核实例外） |

#### 七条判据（每条都对应一个具体缺陷）

1. **「预置」≠「覆盖」**。`SystemBootstrapInitializer` 的类注释已把「每次启动按常量重写」登记为反模式：
   运维改了文案，下次重启被静默抹掉，而**改的人不会想到去查初始化器**。因此 `ensureTemplates` /
   `ensureWorkflows` 的第一句都是 `if (findByXxx().isPresent()) continue;`。
2. **「已存在」就什么都不做，包括不重新启用**。用户停用是**决定**，重启后悄悄恢复等于「用户的操作被系统撤销，
   且全程不报错」。
3. **「可见的缺失」好过「不存在」**。没有所有者时**仍然建**工作流（收件人为空）+ WARN：
   `sendByEvent` 对它返回 `RECIPIENTS_MISSING`，缺失**可观察**；不建的话用户界面上什么都没有，
   连「这里该有什么」都不知道。
4. **跨层的字符串契约必须有跨层的断言**。事件码与模板变量名分别写在 M12 与 M20，
   M12 依赖 M20、反向成环 ⇒ 谁也引用不了谁，**任何一侧写错两边单测都不红**，所以守卫放 `Nexora_App`。
5. **变量那一半没有常量可比**。M12 的 `variablesOf` 是 `private`，抄一份清单到常量只能证明「我抄得对」。
   守卫**真的调一次** `NotificationAlertNotifier.notify(...)`，用 `ArgumentCaptor<Map<String,String>>`
   抓 `sendByEvent` 的 keySet，再与模板里 `\$\{([a-zA-Z][a-zA-Z0-9]*)\}` 扫出的占位符比对（两侧都 `isNotEmpty()` 防空对空）。
6. **不能写成 SQL 迁移**，两条理由：① `recipient_user_ids` 要账号 id，而「租户 → 所有者」是关联表且会变，
   迁移写不出来；② 模板正文全是 `${...}`，而**迁移文件里不得出现「美元符紧跟左花括号」**——
   `V2000` 文件头已写明 Flyway 会当自己的占位符，**解析阶段直接失败**。
7. **模板没有条件分支（`01` D104）⇒ 必须是两个模板**。恢复通知唯一有价值的字段是 `durationMinutes`，
   它只在恢复时有值（触发时是空串，刻意不是 `"0"`：**未知 ≠ 0**）。共用模板则恢复通知要么说「持续 0 分钟」（假的），
   要么把 `RESOLVED` 这个英文枚举名给用户看。

#### 两处与原建议的偏差

- **原建议漏了「新租户」路径**。只有启动初始化的话，启动后新建的租户照旧「告警没人收到」，
  而「下次重启」可能是几周后、且**没有任何信号**提示去重启。补 `NotificationTenantCreatedListener`，
  且**两条路径共用 `ensureForTenant` 同一份实现**——否则「只在新建租户上出现」的缺陷在开发库上永远复现不了。
  监听器用 `@ApplicationModuleListener`（提交后执行），并在 M01 不可用时直接返回：
  **订阅方抛异常会回滚 M01 的事务**。
- **原建议没限定渠道**。只预置 `IN_APP`：其它渠道都要先配 Provider，预置它们会让**每条**告警投递撞 409 ——
  那不是「开箱可用」，是「开箱就报错」。`resolveProviderCode` 对 `IN_APP` 直接返回 `null`，正好闭环。

#### 验证结果

| 范围 | 结果 |
|---|---|
| `modules/Nexora_Tenant` | **50 项 / 0 失败**（基线 46，+4） |
| `modules/Nexora_Notification`（`clean install`） | **343 项 / 0 失败**（基线 334，+9） |
| `NotificationBootstrapContractTest`（App） | **3 项 / 0 失败** |
| `NotificationBootstrapIntegrationTest`（App，真实 PG + Flyway） | **3 项 / 0 失败** |

集成用例的租户号段取 `9_930_001L`（M01 里不存在），避开启动初始化器的遍历；
`@AfterEach` 按**先子后父**删 `notification_delivery` → `notification` → `notification_workflow` → `notification_template`。

#### 成对变异（4 次，3 红 1 绿）

| 变异 | 打在哪个缺陷机制上 | 预期 | 实际 |
|---|---|---|---|
| M1 去掉模板「存在判断」 | 判据 1/2（覆盖 vs 预置） | 用例 221 红 | ✅ **3 项全 ERROR**（`ApplicationContext` 加载失败，`uk_notification_template_code` 重复键） |
| M2 事件码 `fired` → `fire` | 判据 4（跨层契约） | 用例 223 红 | ✅ `expected: "monitor.alert.fired" but was: "monitor.alert.fire"` |
| M3 模板加 `${unknownVariable}` | 判据 5（变量比对） | 用例 224 红 | ✅ 「could not find `unknownVariable`」 |
| **M4（反向对照）只改文案** | 不该生效的改动 | **必须全绿** | ✅ 3 项全绿 |

⚠️ **M1 的红是「应用起不来」而不是「断言失败」，这本身是一条判据**：唯一约束在第二次启动时撞车。
若初始化器吞异常，缺陷会退化成「每次重启刷 ERROR 但应用照跑」——比启动失败**更难发现**。
这是选择 fail-fast 的理由，已写进 `09-test-plan.md`。

#### 本轮抓到的两个假信号（都是工具层，不是产品缺陷）

1. **`install` 的增量编译会让 jar 与源码不一致**。源码与 `.class` 的 mtime 落在同一秒时，
   Maven 判定不用重编译，jar 里还是**上一个变异**的字节码。实测 M3 只改正文，`事件码一致` 也红，
   报 `but was: "monitor.alert.fire"`，而源码与 jar 里都是 `monitor.alert.fired`（`javap` 核过）。
   **修法：每个变异前 `clean install`**。
2. **`-Dtest=A,B` 是逗号分隔**。写成两次 `-Dtest` 只有最后一个生效，看起来「跑了一批、其实只跑了一个类」。

另有一条环境陷阱：`@SpringBootTest(webEnvironment = MOCK)` 的 `ServletTestExecutionListener` 会挂一个假
`RequestAttributes`，让 `CurrentOperatorResolver.inRequestThread()` 返回 true 转而去问 Sa-Token，
抛 `SaTokenContextException`。**生产定时任务没有 request attributes**（走 `anonymous` 分支），
所以用例开头 `RequestContextHolder.resetRequestAttributes()` 才是模拟真实调用方。

#### 文档

`docs/modules/Nexora_Notification/09-test-plan.md`（§3.5，用例 **211–225**）、`02-domain-model.md`
（⭐ 2026-11-01 追加 A–F）、`04-api-contract.md`（§2.4 后「列表里会出现预置项」表）、
`docs/modules/Nexora_Monitor/09-test-plan.md`（用例 436 的**前提变了** + 3 条跨模块守卫）、
`OPEN-DECISIONS.md`、`DECISION-RECOMMENDATIONS.md`。

### 一百六十、第三批前两条：O-67 拆两个 `impact` + O-50 被拦渠道落 `SUPPRESSED` 行（2026-10-31）

#### 背景

`DECISION-RECOMMENDATIONS.md` 的 12 条待决已一次拍完，按「第一批 → 第二批 → 第三批」推进。
前两批见上一轮。本轮做第三批的前两条（都在 M07 / M20，改动集中，可一次验完）。
两条都走 **TDD**：先写红用例 → 实现 → 转绿 → **成对变异**证明用例钉在缺陷机制上。

#### O-67：M07 的两个「截断」来源共用一个 `impact`

| 项 | 内容 |
|---|---|
| 缺陷 | `truncatedDegradation()` 有两个调用点：① 需求树节点数超限；② 可见项目过多。`impact` 与文案都只说②，于是①的场景下**说了没发生的事**（那时并没有「与我相关」的收窄） |
| 改法 | 新增 `TREE_TRUNCATED`：后端 `RequirementHierarchyQueryService#treeDegradations` 发自己的 `impact`；前端 `DEGRADATION_IMPACTS.TREE_TRUNCATED` + `requirement-format.ts` 专属文案 |
| 快照 | `degradation-impact-parity` 8 → **9**，合计 36 → **37** |

⚠️ **文案与原建议不同**：原建议写「用**项目筛选器**收窄」，但需求树页**已经在一个项目内** ——
「按项目筛选」在该页**没有指涉对象**。改为「请逐层展开查看，或用更深一层的子树接口按需加载」。
**判据：对用户说一件没发生的事，比没有提示更糟**（第 153 轮 M09 同源）。

⚠️ **成对断言不能省**：只断言「树发 `TREE_TRUNCATED`」时，若有人把两个常量的**值**写成同一个，
断言会红但**判据方向错**。因此另加 `assertThat(treeImpact).isNotEqualTo(visibleScopeImpact)`。

⚠️ **顺带删掉一处死依赖**：拆开后 `RequirementHierarchyQueryService` 对 `ProjectFacadeAdapter`
**零使用**（它原先只为发这条降级而注入）—— 连字段带构造参数带 import 一起删，
否则正是 O-37 那类「注入了但没人用」。

#### O-50：被偏好拦掉的渠道也要留一行

| 项 | 内容 |
|---|---|
| 缺陷 | 只把被拦渠道计进 `notification.suppressed_count`，**不落投递行** ⇒「用户说没收到」在数据里**查不到是哪个渠道、为什么** |
| 改法 | 单列终态 `DeliveryStatus.SUPPRESSED` + `suppressed_reason`；`NotificationDelivery.suppressed(...)` 工厂；迁移 `V2004` |

**为什么不是「不建行」或「置 `DELIVERED` / `FAILED`」**（`DeliveryStatus` 类注释里有完整对比表）：

| 做法 | 后果 |
|---|---|
| 不建行（旧实现） | 查不到原因 —— 投递日志的意义就是回答这个 |
| 置 `DELIVERED` | **说谎**：一行没发却记「已送达」，且与真的送达在数据上无法区分 |
| 置 `FAILED` | 把**用户自己的选择**记成系统故障，污染失败率与告警 |

⚠️⚠️ **被拦的行不参与状态判定**（`Notification.resolveTarget` 先剔除）。否则：
① 全渠道被拦 → `delivered == 0` → 通知变 `FAILED`，**用户什么也没做错却看到「投递失败」**；
② 部分被拦 → `PARTIAL`，把用户自己的偏好说成「部分失败」。

⚠️ **原因不复用 `outcome_code`**：那是「**供应商**返回了什么」。塞进去会写出
「响应码 = 偏好关闭」这种自相矛盾的记录，并污染「按响应码统计失败率」。

⚠️ **`SUPPRESSED` 只能由「新建」产生，没有任何边迁入**：「没打算投」是**创建时**的决定，
不是投递过程中的一次状态变化。若允许 `PENDING → SUPPRESSED`，等于允许「排队之后被悄悄取消」。

⚠️ **库层必须<u>重定义</u> `ck_notification_delivery_status`**（原约束只允许四个值）——
只改 Java 不改迁移 ⇒ 插 `SUPPRESSED` 行被库层直接拒绝，而所有单元测试（桩仓储）**全绿**。
`ck_..._suppressed_reason` 用**布尔等值** `(status = 'SUPPRESSED') = (suppressed_reason IS NOT NULL)`；
写成单侧 `OR` 只拦「有状态没原因」，漏掉「**有原因没状态**」。

#### 验证

| 项 | 结果 |
|---|---|
| `Nexora_Requirement` | **195 项** / 0 失败（新增 `RequirementTreeTruncationDegradationTest` 4 项） |
| `Nexora_Notification` | **334 项**（基线 323，+11）/ 0 失败（`clean test` 后按 XML 统计 334 testcase） |
| `NotificationPersistenceIntegrationTest`（真实 PG + Flyway） | **50 项** / 0 失败，其中「真插一条」**26 项**（新增 ㉑–㉔）；`V2004` 已应用 |
| 前端 | `requirement` **34 项**、`degradation-impact-parity` **9 项**；`typecheck`/`eslint`/`prettier` 干净 |
| 成对变异 | O-67 **2 次**、O-50 **3 次**，全部按预期红并已还原 |

#### ⚠️ 变异过程中踩到的两个**假信号**（都不是被测对象的问题）

1. **`-Dtest=A+B` 不是 surefire 的分隔符**。配上 `-Dsurefire.failIfNoSpecifiedTests=false`，
   「一条用例都没跑」也 `exit=0` —— 三个变异全都「没红」，看起来像「变异无效」，
   其实是**根本没跑**。修法：变异脚本必须**同时断言「跑了 N 项」**（下限 334）。
2. **`shutil.copy2` 还原时保留了原 mtime**。Maven 增量编译认为 `.class` 还新，
   「还原后」那一次跑的还是**变异后的字节码** ⇒ 报 1 条失败。
   修法：**还原后必须 `clean` 复核**（`clean test` 后 334 项全绿）。

> ⚠️ 共同形态：**「绿」也可能来自「什么都没跑」**。这与 MEMORY 里「旧 jar」那一族同源 ——
> 判据不是看 exit code，而是看**跑了几项**。

#### 未做

- **O-59**（告警预置模板 + 工作流）与 **e2e 资产归属**仍是第三批的剩余两条，各需一轮。

### 一百五十九、12 条待决一次拍板：第一批三条交付 + 第二批六条结案（2026-10-31）

#### 背景

`PENDING-DECISIONS-COST.md` / `DECISION-RECOMMENDATIONS.md` 列了 **12 条待决**，
每条都带两个方案的代价。用户**一次拍完整批**（全部按推荐），执行按
「第一批（安全/功能）→ 第二批（写明即可）→ 第三批（体验与卫生）」推进。
本节记录**前两批**。

#### 第一批：三条「阻塞上线」级

| 编号 | 一句话 | 提交 | 规模 |
|---|---|---|---|
| **O-58** | 租户所有者能改**全平台** AI 模型端点（`ai:manage` 被 `TENANT_COMMON_CROSS` 的 `"ai:"` 前缀发给租户角色） | `82676fd` | 权限点改名 + 一条删旧行的迁移 |
| **O-49** | `notification_provider.credential_ref` 指向一个**不存在的密钥管理** ⇒ 真实 SMTP/Webhook **永远发不出** | `b36ec2d` | 39 files / +1304 −219 |
| **O-47** | 附件 `storageKey`：M07 返回、M08/M09 不返回 ⇒ **M08/M09 的下载按钮点不动** | `be588f0` | 18 files / +455 −58 |

#### O-49 的三条判据（都是「照文档写会写错」的地方）

1. **PG 的 `LIKE` 是<u>整串匹配</u>**：密文形状约束若写 `LIKE 'v%:'`，语义是「以 v 开头**且以冒号结尾**」，
   而真实密文 `v1:<base64>` **永不满足** ⇒ 约束形同不存在。必须 `~ '^v[0-9]+:'`
   （M10 的 V1003 已经踩过同一次）。
2. **`updateByQuery(entity, false, …)` 的 `false` = <u>不忽略 null</u>**：聚合不持有凭据时映射出来是 null，
   若不显式搬回库中现值，「改个端口」就会**静默清空凭据**。守卫：`编辑provider不清掉凭据`。
3. **凭据必须走独立通道**：`ProviderConfig` 的分量被反射守卫钉死为 **2 个**（`settings` + `credentialRef`），
   所以密文单独一列 + 端口三参重载，不能塞进 record；聚合只带 `hasSecret` 布尔。

> ⚠️ **解密失败不能降级成「当作没有凭据」** —— 那会变成匿名裸连而投递「成功」。
> 必须 `unavailable`。

#### O-47 的一条判据

**按钮条件不是「有 key」，而是「`downloadable` / `READY` **且** key 非空」**（决策 D85：不做假按钮）。
未核实时点它必然失败，而失败发生在存储层（404/403），**排查方向完全错**。

> ⚠️ M08 原来拒绝返回 `storageKey` 的理由是「暴露存储布局」—— 这条**在事实层面不成立**：
> key 由 M19 服务端预分配，是 opaque 串。真正的防线在 M19（签发与下载都过租户校验）。

#### 第二批：六条纯文档（零代码）

| 编号 | 结论 | 改了哪几处 |
|---|---|---|
| **O-60** | 停用企业 **不冻结存量数据**（只挡新开通） | M06 `06` §4.1/§4.2.4；M01 `01` §6.3/§8.2 |
| **O-66** | 上传白名单前缀**不得配成根 `/`**（配根 = 全拒，fail-closed） | M10 `00-scope` §3.8；`09-test-plan` §7.2 |
| **O-62** | §42 的 `HTTP requests` / `Application traffic` **第一阶段不采集** | `TRAFFIC-CONTRACT-INVENTORY` §1.1 / §1.3 |
| **O-61** | 「工作台」**第一阶段不做** | `UI-PAGE-INVENTORY` §一 / §八 / 结论总览 |
| **O-5** | M04 的 `/system/i18n`、`/system/file-configs` **从未交付**，从契约正文移出 | M04 `04` §9.2 + §11；`09-test-plan` §7.1 |
| **O-7** | M03 **无缓存 ⇒ 不需要订阅部门事件** | M03 `06` §3.0 + §4（§3.0 与守卫已在更早的 `74a5522` 落地） |

#### 本批发现的**三处「文档自己在撒谎」**

| 位置 | 原话 | 事实 |
|---|---|---|
| `Nexora_Tenant/01` §6.3 | 「`TenantContext` 解析结果缓存在 Redis，键为 `nexora:tenant:{tenantId}`」 | **全仓不存在这个键**，解析每次由令牌直接构造 |
| `Nexora_Project/06` §4.2.4 | 「失效企业可用性缓存 `nexora:project:org:{...}`」 | **全仓不存在这个缓存** ⇒ 订阅无从谈起 |
| `Nexora_IAM/06` §4 | 订阅表里仍列 `DepartmentMovedEvent` / `DepartmentDisabledEvent` | §3.0 已写明**不订阅** ⇒ **同一份文档里两处相反** |

> ⚠️ 共同形态：**「缓存/订阅」这类字眼最容易凭空写出来** —— 写文档时顺手加一句「变更时失效缓存」，
> 而缓存从没建过。判据只有一条：**`grep` 那个键名/事件名，看有没有实现**。

#### 第二批的「判据钉子」（文档型结案必须带一条可复核的判据）

否则「写明不做」就只是写了一句话，下一个人既不知道当时为什么，也无法确认它有没有变。

| 编号 | 将来谁要改它，第一步会让什么变红 |
|---|---|
| O-5 | `grep -rn '"/i18n"\|"/file-configs"\|system/i18n' backend/modules/Nexora_System/src/main/java` **零命中**（⚠️ **别用宽泛的 `grep "i18n"`** —— 会命中菜单的 `i18nKey` 字段，看着像有实现） |
| O-61 | `ui-page-inventory.test.ts` 有一条断言钉死「未实现」清单**恰好** `工作台 / Dashboard`、`Todo`、`Recent Activity` 三项 |
| O-66 | `ServerFilePathPolicyTest#根前缀不匹配非根路径`（有人「顺手修成放行一切」就红） |
| O-7 | `DepartmentScopeCacheGuardTest` 的成对不变式（加缓存不加订阅就红） |
| O-62 | `TRAFFIC-CONTRACT-INVENTORY` §1.3 写明「不要把这两项改成『已实现』——那会让缺口从台账里消失」 |
| O-60 | `OrganizationDisabledEvent` 全仓**零订阅方**（M06 已改为「不订阅」） |

#### 有意**不做**的一件事

**实施文档 §34 不改**。它是**需求清单**（「要做哪些页面」），而「本期交付哪些」是**交付决策**。
把需求文档改成「不做」，下一个读 §34 的人会以为**平台不需要**工作台 —— 而事实是「需要，但这一期不做」。
**需求与交付进度必须分开记。**

#### 验证

本批**没有代码改动**（第二批），故无「红验证」可做；第一批的三条各自的验证与变异记录见
`DECISION-RECOMMENDATIONS.md` §零之二的「落地记录」。前端守卫
（`ui-page-inventory.test.ts` / `api-path-parity.test.ts` 等）**未改动**。


### 一百五十八、O-7 的结论建立在「M03 无缓存」上，而这条前提没有任何守卫（2026-10-31）

#### 起因

本轮做 M02 真实联调时，`organization_deep_smoke.py` 的 **D3 段**把一件事从「读代码的推断」
变成了实测：把部门 B 挂回 A 后，**A 的子树立刻又含 B/C** ⇒ M03/M02 侧**没有缓存、每次实时查**。
这正是 `OPEN-DECISIONS.md` **O-7** 本轮被建议结案（而不是「补缓存 + 接订阅」）的依据。

于是问了一个问题：**如果哪天有人给解析链路加了 `@Cacheable`，谁会红？**
答案：**没有任何测试**。权限会按旧子树静默生效 —— 用户被移出部门后仍可见，且不报错。
（本仓的形态清单里，这类「前提失效但没有守卫」已经出现过多次。）

#### 又抓到一句撒谎的注释 + 一条撒谎的契约

| 位置 | 原文 | 事实 |
|---|---|---|
| `DepartmentSubtreePort` javadoc | 「`DepartmentMovedEvent` / `DepartmentDisabledEvent` 到达时**本模块需失效相关缓存**」 | **既没有缓存、也没有订阅** ⇒ 一句没有指涉对象的承诺 |
| `Nexora_IAM/06-event-contract.md` §3 | 订阅表里列了这两个事件，用途「失效部门级数据范围缓存」 | **零订阅**（去注释后全 M03 零引用） |

这与 O-60（M06 承诺订阅 `OrganizationDisabledEvent` 而零订阅）是**同一形态的第三例**。
区别是：M06 那条要产品定语义（是否冻结项目），而 M03 这条**可以直接结案** ——
没有缓存就没有可失效的东西，订阅只会是空转。

#### 改动

- 新增 `Nexora_IAM/src/test/java/com/nexora/iam/architecture/DepartmentScopeCacheGuardTest.java`（3 项）：

| 用例 | 守什么 |
|---|---|
| 扫描范围非空 | 读不到源码时「没找到缓存」与「没扫到文件」长得一样 ⇒ 钉住 > 50 个文件 + 必须含 `EffectivePermissionResolver` / `DataScopeResolver` |
| **缓存与订阅必须同向** | 有缓存无订阅 → 红（静默越权）；无缓存有订阅 → 红（死订阅） |
| **去注释真的生效** | 端口 javadoc 里提到了这两个事件名，若没剥掉注释，「零订阅」会被数成「有订阅」⇒ 守卫永远绿 |

- `06-event-contract.md` 新增 §3.0：写明**本模块不订阅部门事件**，附四项事实（缓存 / 订阅 / 实测 / 守卫）
  与「若将来加缓存必须同时补订阅」。
- `DepartmentSubtreePort` javadoc 改为如实描述，并写明**此前那句话是假的**（不让下一个人以为已接线）。
- `09-test-plan.md` §4 架构测试表加一行（含「为什么它也算安全规则」与「不覆盖什么」）。

#### 为什么判据是「成对不变式」而不是「永远 0 / 0」

断言「永远不许有缓存」会挡住正当的性能优化。真正要禁的是**两种错配**：

| 缓存 | 部门事件订阅 | 判定 |
|---|---|---|
| 无 | 无 | ✅ 当前状态 |
| 有 | 有 | ✅ 允许 |
| **有** | **无** | ❌ 权限静默陈旧 |
| 无 | **有** | ❌ 死订阅（O-7 原文说的「空转」） |

#### 变异（3 次，方向成对）

| # | 变异 | 期望 | 结果 |
|---|---|---|---|
| ① | `EffectivePermissionResolver` 里加一行含 `Caffeine` 的字段 | 红 | **红**（1 failed） |
| ② | 加一个引用 `DepartmentMovedEvent` 的字段（相当于订阅） | 红 | **红**（1 failed） |
| ③ | 反向对照：**只改 javadoc 措辞** | 绿 | **绿**（3 passed） |

③ 是关键的反向对照：它同时证明了「守卫只看代码、不被注释骗」。

#### 验证

- `modules/Nexora_IAM` 全模块：**78 项通过**（原 75 + 新增 3），`BUILD SUCCESS`，checkstyle 0 违规。
- 变异后 `git diff --stat -- backend/modules/Nexora_IAM/src/main` 为空 ⇒ 三处变异全部还原。

#### 未做 / 边界

- **手写的 `HashMap` 缓存看不见**：守卫只认显式缓存设施（注解 / Caffeine / `CacheManager` / `RedisTemplate`）。
  用 `HashMap` 自己缓存子树时，判据只能是「有没有在部门事件里清它」⇒ 靠 review，已在类注释登记。
- **不保证订阅处理器真的清了缓存**：那是 M02 事件 → M03 处理的联调范围。
- **M06 的部门路径快照**是另一机制（O-37 已修），不归本守卫管。

### 一百五十七、M15 的降级链「接线全对、零测试」：改三处没有一处会红（2026-10-31）

#### 起因

上一轮修完 M14 后，把「impact 常量 → 文案函数 → 页面渲染」这条链在**全部 36 条**上做了一次机械核对：

| 环节 | 判据 | 结果 |
|---|---|---|
| ① 后端发得出 | `degradation-impact-parity.test.ts` | 8 模块 / 36 条，双向一致 |
| ② 前端有文案函数 | 引用 impact 常量的导出函数 | 5 条零散常量形态的都有（`describeRunners…` / `describeRunnerName…` / `describeServerName…` / `describeStorage…` / `describeCadvisor…`） |
| ③ 函数有生产调用方 | 排除测试与注释后的引用 | 5 条全有（Runners / Pipelines / **Targets** / Search / Containers） |
| ④ 有专属文案测试 | `*.test.*` 里的引用 | **4 条有，M15 没有** |

④ 是唯一的缺口。接线本身是对的：`deploymentApi.targets` 用 `getEnvelope`、
页面读 `targets.data?.degradations`、第 182 行渲染 `<Alert>`。但**三处删掉任何一处都不会有测试变红**——
这正是第一百五十三轮的教训（零调用方/零测试的方法，实现再正确也不受保护）。

#### 改动（三个新文件，22 项）

| 文件 | 项 | 守什么 |
|---|---|---|
| `lib/deploy-error-messages.test.ts` | 10 | 命中用 `hint` / `hint` 为 null 的兜底句 / 不认识的 impact → null / 缺省输入 → null / 多条里只取本页那条；`describeDeployError` 的映射、回落、兜底 |
| `api.test.ts` | 8 | **双向**：`targets()` 能读到 `degradations`；其余 6 个读端点必须保持裸数据 |
| `pages/TargetsPage.test.tsx` | 4 | 页面级跨层：提示条出现且行数不变 / 无降级不提示 / 别的 impact 不提示 / 列表从 `data` 解包 |

兜底句「**这不代表服务器不存在**」被单独断言：名称为空与「服务器被删了」在界面上长得一样，
少了这半句，用户会去删目标或重建服务器。

#### ★ 一个必须记下的判据错误（我自己犯的）

变异 ② 是「把 `deploymentApi.targets` 从 `getEnvelope` 退回 `api.get`」，**期望红，结果全绿**。
第一反应是「测试假绿」，但根因是**判据打错了地方**：`TargetsPage.test.tsx` mock 的是
`useTargets` 这个 **hook**，`api.ts` 根本不参与。

所以这不是假绿，而是**页面用例在结构上无法覆盖 api 层**。补了 `api.test.ts` 之后同一条变异
立刻红（2 条失败）。这与第一百五十五轮记的判据是同一件事的两面：
「`api.get` → `getEnvelope` 的类型断裂由 `typecheck` 兜住，不是测试兜住」——
**要测试兜住，只能在契约层直接调 api 函数**。

#### 变异（4 次，方向成对）

| # | 变异 | 期望 | 结果 |
|---|---|---|---|
| ① | 删掉提示条 JSX | 红 | **红**（`getByRole("alert")` 找不到） |
| ② | `targets` 退回 `api.get` | 红 | 页面用例**全绿**（见上，判据错位）→ 补 `api.test.ts` 后**红 2 项** |
| ③ | 文案函数改成「有降级就提示」 | 红 | **红 2 项**（含「别的 impact 不提示」） |
| ④ | 反向对照：改未被断言的列头「环境」→「运行环境」 | 绿 | **绿**（14 项全过） |
| ⑤ | 顺手把环境列表统一成 `getEnvelope` | 红 | **红 1 项**（方向二） |

#### 验证

- `src/modules/deployment`：**6 文件 / 50 项**通过。
- 前端全量：**121 文件 / 963 项**通过。
- `typecheck` 通过（`api.test.ts` 首版把 `target(7)` 写成 `target({id:7})`，vitest 不报、`tsc` 报出 3 处——又一次印证「类型问题只有 tsc 会喊」）。
- `lint` 0 错误 / 3 条既有警告；`format:check` 通过。
- 未启动 Vite、浏览器/CDP 或后端服务。

#### 文档

- `Nexora_Deployment/09-test-plan.md` §八：补三行前端测试项 + 「为什么 `api.test.ts` 不能省」。
- `Nexora_Deployment/07-ui-pages.md` §5.1.1：新增「列表空有三种」表，写明 M15 只有 1 处发降级。

### 一百五十六、104 个前端错误码常量从没被任何守卫看过：`error-message-parity` 只比映射表（2026-10-31）

#### 起因

上一轮修 impact 守卫时注意到一件事：`error-message-parity.test.ts` 号称「守住了前后端错误码」，
但它导入的是 14 份 `XXX_ERROR_MESSAGES` **映射表**，逐条比对文案。于是问了一个问题：
**前端有没有不走映射表的错误码用法？**

有，而且不少。前端把需要「按码分支」的码写成**单码常量**：

```ts
export const TEST_CASE_VERSION_CONFLICT = "TEST_CASE_VERSION_CONFLICT";
export const SERVER_UNREACHABLE = "SERVER_UNREACHABLE";
```

它们不是映射表的键，所以那份守卫**一条都没看过**。而这些常量的用途恰恰是分支判断
（版本冲突要弹「已被他人修改」、`SERVER_UNREACHABLE` 要提示查网络与密钥）。后端一改名，
这些分支**静默失效**：不报错、不告警，只是那句话不再出现，用户看到兜底文案。

#### 判据

**「前端认得」与「后端发得出」必须机械比对**，注释里的「与后端 `XxxErrorCode` 逐字一致」只是承诺
（本仓已被这类注释骗过三次）。

- **前端侧**：只认 `export const NAME = "NAME"`（**名与值相同**）的形态 —— 这正是码常量的写法。
  `REQUIREMENT_PRIORITY_DICTIONARY = "PRIORITY"` 这类「名值不同」的自动排除（它是字典键，不是码）。
  **不需要白名单**，形态本身就是判据。
- **后端侧**：扫 `backend` 下**全部**以 `ErrorCode` 命名的 `.java`（排除 `src/test` 与 `target`），
  取枚举常量构造首参。
- **`*_IMPACT` 排除**：那是降级标识，归 `degradation-impact-parity.test.ts` 管。

#### 一个必须踩过的坑：不能沿用那 14 个文件

`error-message-parity` 用的 14 个文件是「**有前端映射表**的模块」，M09/M10/M11 与 Core 的枚举
**不在里面**，而它们的单码常量照样存在。实测：

| 口径 | 解析出的后端码 |
|---|---|
| 那 14 个文件 | **326** |
| 全量 `*ErrorCode*.java` | **588** |

若按 14 个文件比对，104 条前端常量里有 **22 条**会被判成「后端不存在」
（resource 10 / server 8 / testcase 3 / notification 1，最后那条是 Core 的平台码
`CONFIRMATION_REQUIRED`）—— 全是假红，但**假红的另一面就是真漏**：
M10 Server / M11 Resource **完全没有映射表**，它们全部的错误码识别都只存在于单码常量里，
按旧口径守，这两个模块等于没守。

#### 改动

- 新增 `frontend/src/guard/error-code-constant-parity.test.ts`，4 项：
  1. **扫描范围非空**（`> 500`）—— 正则写错 = 空匹配 = 全绿但没查；
  2. **`*_IMPACT` 过滤精确**（恰好 **5** 条：M12 1 + M13 1 + M14 2 + M15 1）——
     过滤条件写成恒真会把条数静默砍成 0；
  3. **每模块条数快照**：cicd 17 / database 16 / deployment 19 / log 11 / monitor 9 /
     notification 11 / resource 10 / server 8 / testcase 3 = **104**；
  4. **每个前端码常量都能在后端找到**（失败信息直接给出模块 + 常量名）。
- 顺带修正 `frontend/src/modules/testcase/lib/testcase-format.ts` 的**过期注释**：
  原写 `TEST_CASE_NOT_WRITABLE` 表示「容器已归档 / 角色不足」，后端实际是
  **三条归档原因共用一个码**（用例已归档 / 所属 M06 项目已归档 / 所属 M09 测试项目已归档），
  而「角色不足」走的是另一条 `PERMISSION_DENIED`。同时标注该常量**当前零调用方**。

#### 变异对照（3 次）

| # | 变异 | 期望 | 结果 |
|---|---|---|---|
| ① | 后端 `SERVER_UNREACHABLE` 改名 | 红 | **红**（第 4 项，点名 server 模块） |
| ② | 前端常量值写错（名≠值） | 红 | **红**（第 3 项条数快照 —— 它离开了扫描范围，说明「名=值」判据真在起作用） |
| ③ | 后端扫描路径写错 | 红 | **红 2 项**（范围非空 + 比对） |

变异 ② 值得记一笔：它**不是**被第 4 项抓住的，而是被条数快照抓住的。
这说明「名=值」这条形态判据**是可观测的**，不是一句注释里的承诺。

#### 验证

- `npm run test -- --pool=vmThreads src/guard/error-code-constant-parity.test.ts src/modules/testcase`：**65 passed**。
- 全量 `npm run test -- --pool=vmThreads`：**118 文件 / 941 项**通过。
- `npm run typecheck`：通过。
- `npm run lint`：**0 错误**、3 条既有 Fast Refresh 警告。
- `npm run format:check`：通过。
- 未启动 Vite、浏览器/CDP 或后端服务。

#### 收尾时自己踩的一脚

守卫文件的注释里写路径 `backend/**/*ErrorCode*.java`，其中的 `*/` 会**提前闭合块注释**，
我当时插了一个零宽空格绕开 —— 结果 ESLint 的 `no-irregular-whitespace` 报错。
正确写法是别在注释里写那个序列。记下来是因为：**为了让注释「看起来对」而插入不可见字符，
是把一个显示问题换成了一个更难查的问题**。

#### 未做

- **后端有、前端没有**：设计内行为（前端只对需要特殊处理的码建常量），不该因此失败。
- **常量是否真被用到**：「零调用方」是另一个问题，见第一百五十三轮；本守卫只保证**码本身对得上**。

### 一百五十五、后端降级端点从 36 变 40：枚举判据漏了「控制器内联构造」这一形态（2026-10-31）

#### 起因

上一轮用「方法体含 `degradations()`」枚举后端降级端点，得 **36 个**。本轮核对 impact 守卫的
覆盖范围时发现 M13/M14/M15 的控制器**根本不调 `degradations()`**，而是就地写
`Degradation.of("server", "CI_RUNNERS_UNAVAILABLE", "…")`。

改用「含 `Degradation.of(` **或** `degradations()`」重扫：**514 个端点 / 40 个带降级**，
多出来的 4 个全是这种形态 —— `/ci/pipelines`、`/ci/runners`、`/deployment/targets`、`/log/search`。

#### 判据修正（本轮最重要的产出）

| 对象 | 形态一 | 形态二（此前被漏掉） |
|---|---|---|
| 后端**发得出降级** | 服务方法 `degradations()` 转发 | 控制器内联 `Degradation.of(...)` |
| 后端**发得出 impact** | `IMPACT_* = "…"` / `*_IMPACT = "…"` 常量声明 | `Degradation.of` **第二实参的字面量** |

只认一种就会**整模块漏掉**。impact 守卫此前只扫常量声明 ⇒ M13 Log / M14 CI-CD /
M15 Deployment **三个模块完全在守卫视野之外**。

#### 真缺口：`CI_RUNNER_NAME_UNAVAILABLE` 前端一个分支也没有

扩展守卫后**第一版就跑红**，报得精确：

> `Nexora_CICD 会下发这些 impact，而前端 cicd 的清单里没有：CI_RUNNER_NAME_UNAVAILABLE`

核实结果：

- 后端 `CiPipelineController#list` 在 M10 不可用时返回 **200 + 该 impact**，每行 `runnerServerName: null`；
- 前端 `cicdApi.pipelines` 用的是 **`api.get`**（信封在客户端第一层就被丢掉）；
- `ci-error-messages.ts` 里**只有** `CI_RUNNERS_UNAVAILABLE` 一个常量 ——
  而文件注释写着「与后端 `CiRunnerController` 的 impact 逐字一致」，**那句话对，但只覆盖了两个 impact 里的一个**；
- 行内只有 `#id（名称不可用）`：**说结果，不说原因**。用户会以为「这台机器本来就没配名字」。

#### 改动

- **守卫**（`degradation-impact-parity.test.ts`）：新增 `IMPACT_INLINE_LITERAL` 扫描并入
  `parseBackendImpacts`（常量 ∪ 内联字面量）；模块表加 CICD(2) / Deployment(1) / Log(1)，
  合计 32 → **36**，用例 6 → 9。
- **`ci-error-messages.ts`**：新增 `CI_RUNNER_NAME_UNAVAILABLE_IMPACT` + `describeRunnerNameDegradation`。
- **`cicd/api.ts`**：`pipelines` 改 `getEnvelope`。`typecheck` 一次报出 **4 个消费点**
  （`PipelinesPage` + `RunsPage`/`SecretsPage`/`VariablesPage` 的 `.data.records`），
  全部改 `.data.data.records` —— 印证「改这一层必须跑 typecheck」。
- **`PipelinesPage`**：表格**上方**渲染原因提示（`role="status"`），行内后缀保持不变。
- **测试**：新增 `ci-error-messages.test.ts`（9 项）、`PipelinesPage.test.tsx`（4 项，含「列表数据从信封解包」）。
- **文档**：M14 `04` 新增 §四之二（impact 清单 + 两个 impact 为何不能合并）、
  `07` 新增 §3.3.1（第四种状态：M10 不可用不是空，是「名称读不到」）。

#### 验证

- impact 守卫 **9 项绿**；cicd 相关 **64 项绿**；前端全量 **117 文件 / 937 项**
  （原 115 / 921）；`typecheck` / `lint`（0 错误、3 条既有警告）/ `format:check` 全绿。
- 路径守卫的 `getEnvelope` 快照**如设计般拦住**新增的一处（cicd 1→2），已更新为合计 **26**。
- 未启动 Vite、浏览器/CDP 或后端服务。

#### 变异（2 次 2 红）

| 变异 | 结果 |
|---|---|
| ① 移除 `PipelinesPage` 的提示条 JSX | 页面用例 **1 项红**（其余 3 项仍绿 —— 它们本就断言「不出现」） |
| ② 去掉守卫里的内联字面量扫描 | 守卫 **4 项红**（CICD/Deployment/Log 各报「解析结果为 0」+ 合计不等） |

#### 未做 / 需要写明的边界

- **`api.get` → `getEnvelope` 的类型断裂由 `typecheck` 兜住，不是由测试兜住**：
  `api.get<PageResult<Pipeline>>` 时 `.data.data` 编译不过。页面用例喂的是固定信封，
  把 `api.ts` 改回去它**不会红** —— 这一点必须写明，否则会误以为页面用例覆盖了它。
- M15 `DEPLOY_SERVER_NAME_UNAVAILABLE` 与 M13 `LOG_STORAGE_UNAVAILABLE` 现在**进了守卫**
  （后端字面量 ↔ 前端常量已机械比对），但**没有专属文案单测**；它们已有页面级接线用例。
- 两个 impact 同因不同果，未合并成一个 —— 合并会让「选不了执行器」与「名称读不到」共用一句话。

### 一百五十四、路径守卫漏掉 `api.getEnvelope`：25 处调用 0 处被扫（2026-10-31）

#### 起因：机械核对「后端 36 个带降级的端点」↔ 前端调用形态

用脚本枚举后端 **514 个 controller 端点**（其中 **36 个**方法体含 `degradations()`）与前端
**492 处** `api.*` 调用，归一化（模板串插值 → `*`、Java `{x}` → `*`、模块内 `const BASE`
替换、`${toQueryString(...)}` 剥离）后对照，得到 **15 处「后端发了、前端未用 `getEnvelope`」**。

**逐条核实后 15 处全部有据可依，无缺口**（这也是本轮结论之一，写下来免得下次再核一遍）：

| 模块 | 端点 | 为何 `api.get` 也够 |
|---|---|---|
| M06 | `GET /projects/{id}/members` | 成员页是 `ProjectLayout` 的 Tab，外壳详情请求必然先到，提示条已在页头渲染 |
| M07 | `GET /requirements/{id}/comments`、`/attachments`、`/change-logs`、`/custom-fields` | `RequirementDetailPage` 用详情信封渲染 `RequirementDegradationNotice`，子资源都是该页 Tab |
| M07 | `GET /requirement-templates/{id}` | `requirementApi.template(id)` 目前**零调用方**（`use-requirements.ts` 只有 key 定义） |
| M07 | 8 个写端点（submit / start-review / resubmit / start / complete / reopen / approve / reject） | 返回 `RequirementDetailResponse`；写后 `invalidateRequirementViews` 重新拉详情（`getEnvelope`），提示条随之刷新 |
| M08 | `GET /tasks/{id}/change-logs` | `TaskDetailPage` 的 history Tab，详情信封已带提示 |

即**「同一页最多一条降级提示」**这一取舍是成立的（M06/M07/M08 三处都写在 `api.ts` 的注释里）。

#### 缺口：`api-path-parity.test.ts` 只认 `api.get|post|put|patch|delete` + 字面量首参

核对过程中发现**守卫自己漏了一整类调用**，三处漏扫，每一处都让一整类调用静默失效：

1. **`api.getEnvelope(…)` 整类不匹配**。正则 `api\.(get|post|…)\s*(?:<[^>]*>)?\(` 会把
   `api.getEnvelope(` 截成 `get` + `Envelope`，随后要求 `(` 却看到 `E` ⇒ 不匹配。
   实测源码 **25 处 `api.getEnvelope(` 调用、0 处被扫**。而 `getEnvelope` 是**降级通道唯一的入口**
   （M06/M07/M08/M09 的页面级读全靠它）——它漏扫，等于「最要紧的那一半没查」。
2. **`api.upload(…)` 从未被检查**（方法名不在备选里，2 处 multipart 路径）。
3. **首参是裸常量时整类漏掉**（`api.getEnvelope(BASE, …)`，15 处）——只认 `` `…` `` / `"…"` 字面量。

#### 改动（`frontend/src/guard/api-path-parity.test.ts`，4 项 → 7 项）

- `API_METHODS` 表登记 `getEnvelope → GET`、`upload → POST`；方法名正则改成
  `(getEnvelope|upload|get|post|put|patch|delete)\b`（**长名在前 + `\b` 收尾**）。
- 泛型改用 `[^()]*`：`api.getEnvelope<PageResult<X>>(…)` 有两层尖括号，`[^>]*` 会在第一个 `>` 停住。
- 首参新增裸标识符分支：命中模块内 `const NAME = "…"` 才解析，**解析不到就跳过**——
  `import` 进来的常量静态拿不到，把它登记进 `KNOWN_DYNAMIC` 只会制造假绿。
- `FrontendCall` 增加 `api` / `pathSource` 两个字段，把「扫了哪些调用形态」变成**可断言的对象**。
- 新增 3 条用例：`getEnvelope` 每模块处数快照（cicd 1 / deployment 1 / log 1 / monitor 1 /
  project 3 / requirement 5 / task 4 / testcase 9 = **25**）、`upload` ≥ 1、首参为常量 ≥ 11。

#### 验证

- 单文件：**7 项通过**（原 4 项）。
- 前端全量：**115 文件 / 921 项通过**（原 918）。
- `typecheck` 通过；`lint` 0 错误、3 条既有 Fast Refresh 警告；`prettier --check` 通过。
- 未启动 Vite、浏览器/CDP 或后端服务。

#### 变异（三次，每次做「旧守卫 / 新守卫」对照）

| 变异 | 旧守卫 | 新守卫 |
|---|---|---|
| ① `testcase/api.ts` 池视图 `/testcases` → `/testcase`（后端无此路由） | **4 项全绿**（假绿坐实） | 路径一致性 **1 项红** |
| ② `requirement/api.ts` `const BASE = "/requirements"` → `"/requirement"` | 1 项红 | 1 项红 |
| ③ 模板列表 `api.getEnvelope<…>(TEMPLATE_BASE` → `api.get<…>`（降级通道又断） | **4 项全绿** | `getEnvelope` 快照 **1 项红**（requirement 5→4） |

**变异 ② 的对照要单独记一笔：它红的不是我想证明的那条路径。** `BASE` 同时被
`` `${BASE}/${id}` `` 这样的模板串引用，旧守卫靠那条就能发现常量写错；因此「裸常量首参」
这一支在当前代码里**没有可独立观测的变异**，它是防御性的（新增一个只作裸首参使用的常量时才生效）。
注释里已写明这一点，否则下一个人会以为它有独立证据。

#### 未做

- 15 处 `api.get` 保持原样（见上表）：改它们会让同一件事提示两次。
- 写端点的 `degradations` 要取到需给共享客户端加 `api.postEnvelope`；当前靠「写后重新拉详情」覆盖，
  未新增该方法（属于 `api-client` 的能力扩展，需单独评估）。
- `requirementApi.template(id)` 零调用方未删（API 面完整性，不是缺陷）。

#### 本轮新增的判据

- **守卫的「覆盖度」本身要被断言。** `api-path-parity` 此前只有「后端一条路由都没扫到就报错」这条下限，
  没有「某一类调用形态一处都没扫到」的断言 ⇒ 漏掉 25 处调用仍然全绿。
  **凡是靠正则扫描的守卫，都要有一条用例钉住「它认得每一种调用形态」**，否则「扫描范围非空」
  只能证明它扫到了**别的**调用。
- **「核对后无缺口」也是结论，但必须连核对口径一起写下来**，否则下一个人会把同样 15 条再核一遍。

### 一百五十三、「可见项目被截断」从未上报：三个模块的 `truncatedDegradation()` 零调用方（2026-10-31）

#### 起因（先证明判据可靠，不凭记忆）

用户重申推进指令后，先**不猜下一步**，按「后端产出、前端消费」这条链路逐个模块核对降级通道。
`grep 'IMPACT_[A-Z_]* = "'` 在 `backend/modules/*/src/main/java` 下得到 **5 个生产者**
（M06 2 个 / M07 8 个 / M08 11 个 / M09 10 个 / M12 1 个）。
M06–M09 上一轮刚修过文案映射，M12 只有一条且已接完 —— 于是改查「**谁在发**」这一侧，
发现：

| 证据 | 实测 |
|---|---|
| `Nexora_Task` 的 `truncatedDegradation()` | **只有定义处，零调用方** |
| `Nexora_TestCase` 的 `truncatedDegradation()` | 同上 |
| `TaskQueryService#list` 的 Javadoc | 逐字写「可见项目被截断时**额外**追加一条降级记录」—— 实现里没有 |
| `TaskAccessGuard#degradations()` / `TestCaseAccessGuard#degradations()` 的注释 | 都写「由读用例在解析出 `truncated` 之后追加」—— 没有任何读用例追加 |
| 前端 M09 `DEGRADATION_IMPACTS` | **9 个里没有它**（后端会发 10 个） |
| 前端 M08 `task-format.ts` | **有**专属文案与「按项目筛选」按钮 —— 永远命中不到 |

**后果不是「少一条提示」，而是页面上的短列表变成了一句假话**：
用户可见项目超过上限（`VisibleProjects.truncated = true`）时，任务池被收窄成
「与我相关的任务」、用例池只覆盖一部分项目，而界面上**没有任何提示** ——
「只看到一部分」与「系统里就只有这些」完全一样。

#### 改动（先写守卫，让缺陷自己暴露）

1. **新增跨前后端守卫** `frontend/src/guard/degradation-impact-parity.test.ts`（6 项）：
   解析后端 `IMPACT_*` / `*_IMPACT` 两种命名形态的常量，与前端 `DEGRADATION_IMPACTS`
   **双向比对**，外加**每模块条数快照**（Project 2 / Requirement 8 / Task 11 /
   TestCase **10** / Monitor 1）与解析有效性下限（合计 32 条）。
   ⚠️ **它第一版就跑红了**，精确报出 M09 缺 `VISIBLE_SCOPE_TRUNCATED` —— 缺陷不是我想出来的，
   是守卫报出来的。
2. **M09 后端**：新增 `TestCaseAccessGuard#listVisibleProjects()`
   （截断时 `DegradationCollector.record(...)`）+ `projectIdsOf(VisibleProjects)` 助手；
   `TestCaseQueryService#listPool` 改用它（顺带把原来两次 M06 调用合成一次）。
   `visibleProjectIds()` 保持**不记录** —— 项目内列表由 URL 指定项目，没有「被收窄」这回事。
3. **M09 后端 `hint` 改正**：原文「已按「与我相关」过滤」是照 M08 抄的，
   而 M09 **没有**这个动作（用例没有「分配给我」的概念）⇒ 改为「本次结果只覆盖其中一部分项目」。
   **对用户说一件没发生的事，比没有提示更糟。**
4. **M09 前端**：`DEGRADATION_IMPACTS` 9 → 10，`describeDegradations` 补专属文案
   （**刻意不复述**后端那句「与我相关」），池页用例断言页面真的说出「只覆盖其中一部分项目」。
5. **M08 后端**：新增 `TaskAccessGuard#listVisibility()`（截断时记录），
   `TaskQueryService#list` 改用它。**单独开一个入口而不是改 `visibility()`**：
   详情走的是同一条 `visibility()`，而详情页没有「列表被收窄」这回事 ——
   在那里挂这条提示就是假话（用例 259 钉住这条边界）。
6. **M08 的 `hint` 保持原样**：M08 截断时确实 `truncatedToSelf`，说「与我相关」是**对的**。
7. **M07 同款缺口（顺带修的第三个模块）**：`RequirementFacadeAdapter#truncatedDegradation()`
   在本模块**只有一个调用点** `treeDegradations`（条件是**需求树节点数超限**，不是可见项目过多）
   ⇒ 需求池列表截断时同样静默。新增 `RequirementAccessGuard#listVisibility()`，
   `RequirementQueryService#list` 改用它；`projectRequirements` 与详情保持 `visibility()`
   （契约明确「项目内列表不受 `visible-project.limit` 影响」）。

#### 验证

- `Nexora_Task`：**21 个 XML / 231 项全绿**；`Nexora_TestCase`：**19 个 XML / 187 项全绿**；
  `Nexora_Requirement`：**191 项全绿**（187 + 4 新增）
  （数字用 `xml.etree` 数 `testcase` 元素，不用 `tests=` 属性）。
- **全仓后端 `clean install`：26 个项目 SUCCESS（10m12s），305 份 XML / 3280 项 /
  0 失败 / 0 错误 / 5 跳过**（跳过为既有「S3 未配置」）。数字用 `xml.etree` 数
  `testcase` 元素，不用 `tests=` 属性。
- 前端全量：**115 个文件 / 918 项全绿**（新增守卫 6 + 池页 1 + 文案 2）。
- **变异 3 次 3 红**：① 去掉 M09 的 `DegradationCollector.record(...)` → 新增用例
  **恰好 1 项红**（另 3 项本来就断言「不出现」）；② 前端删掉常量 → 守卫精确报缺（这次是
  先写守卫，等于天然变异）；③ 去掉 M07 的 `DegradationCollector.record(...)` → 恰好 1 项红。
  每次都用 `git diff --stat -- src/main` 核对还原干净。
- `typecheck` / `lint`（0 错误，3 条既有 Fast Refresh 警告）/ `build` 全通过。

#### 未做

- **M07 的「两个来源共用一个 `impact`」未改（已登记 O-67）**：补完 `listVisibility()` 后，
  `truncatedDegradation()` 在 M07 有**两个**调用点（需求树节点数超限 / 可见项目过多），
  而 `hint` 与前端文案都只说「可见项目过多 / 已收窄为「与我相关的需求」」
  ⇒ 在**树节点超限**的场景下那句话是假的。拆 `impact` 会同时改动契约、前端常量与
  守卫快照，**留待拍板**（`OPEN-DECISIONS` O-67 给了三个方案）。
- **顺带结案 O-65**（原「`degradations` 记录仍未产生」）：第八十七轮的 `DegradationCollector`
  就是它要的「请求级传递」，第 95–98 轮各适配器已接上；本轮的同一条通道再做了一次变异验证。
  已知局限仍是「`@Async` 线程不继承请求上下文」。
- 未做浏览器联调；未启动 Vite / Chrome / 后端服务 / 新容器。

### 一百五十二、M07 降级文案：8 个 `impact` 只认 2 个，而且一条测试都没有（2026-10-31）

#### 改动

- `frontend/src/modules/requirement/types.ts`：`DEGRADATION_IMPACTS` 由 **2 个补到 8 个**
  （照 `grep 'IMPACT_[A-Z_]* = "'` 实测结果），并写明「这张表必须与后端源码一一对应」。
- `frontend/src/modules/requirement/lib/requirement-format.ts`：补 6 条专属文案
  （`VISIBLE_SCOPE_UNAVAILABLE` / `PROJECT_READ_FAILED` / `PROJECT_ROLE_READ_FAILED` /
  `EMPLOYEE_READ_FAILED` / `PRIORITY_LABEL_READ_FAILED` / `CUSTOM_FIELD_READ_FAILED`）。
- 新增 `lib/requirement-format.test.ts`（**17 项**）、
  `pages/RequirementDetailPage.test.tsx`（**3 项**，页面级接线）。
- 文档：`04-api-contract.md` 新增 §1.7.4（8 个 impact + 18 个端点的四类归属 +
  「端点数 ≠ 缺口数」）；`07-ui-pages.md` §6.2 补「4 类表现」与调用点、
  并登记一处**刻意没改的不一致**；`09-test-plan.md` 新增 §5.3（用例 300–318）。

#### 缺口：6 个 `impact` 落到兜底，把内部标识甩给用户

`describeDegradations` 只认 `VISIBLE_SCOPE_TRUNCATED` 与 `DEPENDENCY_UNAVAILABLE`，
而 M07 的三个适配器（`ProjectFacadeAdapter` / `OrganizationFacadeAdapter` /
`SystemFacadeAdapter`）实发 **8 个**。其余 6 个的输出是：

> 依赖「project」发生了降级（影响标识 PROJECT_READ_FAILED），含义请咨询管理员。

**不报错、不崩溃**，所以没人发现 —— 而这个函数**一条测试都没有**。
这与第 150 轮 M08（2/11）、第 151 轮 M06（4/2）是同一个病，**第四次出现**。
根因都一样：前端照一份过期的清单写映射，而清单没有测试守着。

#### 重要发现：「18 个端点 vs 5 个 `getEnvelope`」不是 13 个缺口

第 151 轮收尾时把 M07 记成「后端 17 / 前端 7，需要一轮」。逐端点核对后
**一个都不缺**：

| 类别 | 端点 | 前端 | 结论 |
|---|---|---|---|
| 页面级读 | 5 个（池 / 详情 / 项目内 / 树 / 模板列表） | `api.getEnvelope` | 5 个页面各渲染一条提示 |
| 子资源 | 4 个（评论 / 附件 / 变更记录 / 自定义字段） | `api.get` | 降级与详情**同源**（同一个 `RequirementAccessGuard#degradations()`） |
| 流转写 | 8 个（submit / start-review / resubmit / approve / reject / start / complete / reopen） | `api.post` | 同上 |
| 未消费 | 1 个（`GET /requirement-templates/{id}`） | 无此方法 | — |

（合计 18：比第 151 轮的「17」多一个，因为树的降级走的是
`hierarchyQueryService.treeDegradations(tree)`，不匹配 `degradations())` 这个 grep。）

判据：**端点数 ≠ 缺口数**。要问的是「这个端点的降级会不会带来页面上**还没有**的信息」，
不是「两个数字是否相等」。第 149 轮 M09 用比大小报出过 25 处假 GAP，这是同一个坑的第二次。

#### 验证（TDD：先红后绿）

- 先写并**确认红**：`requirement-format.test.ts` 10 项（6 个 impact 落兜底 +
  「都不是兜底」+ 去重 + 拼接），`RequirementDetailPage.test.tsx` 3 项。
- 实现后：需求模块 **5 文件 / 全绿**；前端全量 **114 文件 / 910 项全绿**
  （上一轮基线 112 / 890，新增 **20 项**）。
- `typecheck` / `lint`（0 错误、3 条既有 Fast Refresh 警告）/ `format:check` / `build` 全部通过。
- **变异 8 次 8 红**：删两个分支、分支接错常量、丢 `hint`、去掉重、
  页面不渲染、信封当载荷、传 `undefined`。还原后复核全绿。

#### 未做（一处刻意的不一致，需拍板）

- `VISIBLE_SCOPE_UNAVAILABLE`（模块在、这次算可见范围时抛了）与
  `DEPENDENCY_UNAVAILABLE`（模块整体没装配）对用户是**同一件事**：列表可能不完整。
  但 M07 只把后者放进 `unavailable`（`variant="destructive"`），前者走中性；
  **M09 的做法相反**（`TestCaseDegradationNotice` 明确把 `VISIBLE_SCOPE_UNAVAILABLE`
  放进错误级）。两个模块对同一语义给了两种严重程度。
  本轮**只补文案、不动分级**——分级是产品口径，改动会影响已有页面观感，
  需要一次明确拍板。已登记在 `07-ui-pages.md` §6.2。
- 未做浏览器联调；本轮未启动 Vite 开发服务器、Chrome/CDP 或后端服务。

### 一百五十一、M06 降级通道：文档把 `degradations` 画进了 `data`，前端据此论证「放不下」（2026-10-31）

#### 改动

- `frontend/src/modules/project/api.ts`：`list` / `myProjects` / `detail` 三个读接口
  `api.get` → **`api.getEnvelope`**（本模块此前 `getEnvelope` 用量 **0**）；
  文件头新增「哪几个读接口会带 `degradations`」的表。
  `members` **刻意**保持 `api.get`（降级与详情同源，同一页最多一条提示）。
- `types.ts`：`DEGRADATION_IMPACT_LABELS`（4 个键，其中 3 个后端从没发过、
  唯一真实存在的 `ORGANIZATION_READ_FAILED` 反而不在表里）改为
  `DEGRADATION_IMPACTS`（**2 个**，照 `grep 'IMPACT_[A-Z_]* = "'` 取）
  + `DEGRADATION_DEPENDENCIES`；`Degradation.hint` 由 `string` 改 `string | null`
  （后端就是可空的）。
- `lib/project-format.ts`：**删除** `describeNameDegradation`（由「名称为 `null`」反推降级），
  新增 `describeDegradations(degradations)`。两种 `impact` 的措辞**必须不同**：
  「模块没装配上」与「这一次读失败」用户能做的事一样，但管理员要查的东西完全不同。
- `components/ProjectLayout.tsx`：`query.data` → `query.data?.data`；提示文案改由
  `describeDegradations(query.data?.degradations)` 驱动。
- `pages/ProjectListPage.tsx`：`rows` / `total` / `pageSize` 都改取 `.data`，
  新增 `<DegradationNotice>`（渲染在表格 / 空态**之上**，与它们并列）。
- **跨模块消费方同步修 4 处**（见下）：`project/components/ProjectCodeInput.tsx`、
  `requirement/hooks/use-visible-projects.ts`、`task/hooks/use-visible-projects.ts`、
  `resource/components/LinkProjectDialog.tsx`。

#### 根因：文档里的样例 JSON 把 `degradations` 嵌进了 `data`

`04-api-contract.md` §1.6 的样例写成：

```json
"data": { "records": [...], "page": 1, "degradations": [ ... ] }
```

而真实实现是 `Result.success(PageResult.of(...), degradations)` ——
`degradations` 在 **`Result` 顶层**，与 `data` 平级。

前端 `types.ts` 与 `lib/project-format.ts` 都据此写下这句：

> 「本模块的分页响应统一用 Core 的 `PageResult`（`records/page/pageSize/total`），
> **没有承载 `degradations` 的位置**。」

于是四个读接口全部用 `api.get`，降级在客户端第一层被丢掉，
界面只能由「名称为 `null`」**反推**降级 —— 把「企业本来没填名字」与「组织模块挂了」
混为一谈，正是「读不到当没有」。**一个画错的样例 JSON 让整条通道一年没接上。**

而 §1.6 在 2026-10-29 还写着「本节的设计意图（前端必须展示降级提示）**已经在兑现**」
—— 那句话只核对了后端。**「只核一半」的结论会让缺口在文档里看起来已经关闭。**

#### 第二处：`impact` 常量表 4 个键里 3 个不存在

`DEGRADATION_IMPACT_LABELS` 有 `ORGANIZATION_NAME_UNAVAILABLE` /
`EMPLOYEE_NAME_UNAVAILABLE` / `DEPARTMENT_NAME_UNAVAILABLE` / `CUSTOM_FIELD_UNAVAILABLE`。
后端实测只发 **2 个**：`ORGANIZATION_NAME_UNAVAILABLE` 与 `ORGANIZATION_READ_FAILED`
（都在 `OrganizationFacadeAdapter`）—— 后三个是设计期拟的名字，
而唯一真实存在的运行期标识**不在表里**。照表写 `switch` 一条都命中不了，全走兜底。

与第 149 轮 M09、第 150 轮 M08 是同一个病，第三次出现。判据同一条：
**常量以后端源码为准；文档与旧代码只做转述。**

#### 跨模块：改 `getEnvelope` 会静默打断 3 个别的模块

`useProjectList` 被复用：M07 / M08 的 `use-visible-projects`、M11 的
`LinkProjectDialog`、本模块的 `ProjectCodeInput`。它们都写
`query.data?.records ?? []` —— 改成信封后这句**静默得到 `[]`**，
项目选择器永远是空的且**不报错**。

本轮实测 `npm run typecheck` 一次报出 4 个文件 6 处
`Property 'records' does not exist on type 'ApiEnvelope<PageResult<...>>'`。
**这是少见的「类型检查真的挡住了运行期静默错误」的场景** ——
因此改这一层必须跑 typecheck，不能只跑测试（测试只覆盖本模块）。

#### 验证（TDD：先红后绿）

- 先写并**确认红**：`api.test.ts` 3 项（`result.degradations` 是 `undefined`）；
  `project-format.test.ts` 10 项（`describeDegradations is not a function`）；
  `ProjectLayout.test.tsx` 4 项、`ProjectListPage.test.tsx` 4 项。
  **同时**有 2 项一开始就绿（两个页面的「没有降级时不渲染提示条」）——
  它们证明「不是所有情况都该有提示条」，是必要的反向对照。
- 实现后：`project` 模块 **7 文件 / 56 项全绿**；前端全量 **112 文件 / 890 项全绿**
  （上一轮基线 109 / 868，新增 **22 项**）。
- `typecheck` / `lint`（0 错误、3 条既有 Fast Refresh 警告）/ `format:check` / `build` 全部通过。
- **变异 9 次 9 红**：M1 列表退回 `api.get`、M2 详情退回、M3 外壳不渲染、
  M4 信封当载荷、M5 列表页不渲染、M6 列表页统一读 `listQuery`、M7 两条文案合并、
  M8 丢 `hint`、M9 去掉去重。还原后复核全绿。

#### 未做

- `Nexora_Requirement` 后端 17 / 前端 7（**最后一个同型缺口**，需一轮）。
- `GET /projects/{id}/members` 保持 `api.get`（刻意：与详情同源，同一页只提示一次）。
- 未做浏览器联调；本轮未启动 Vite 开发服务器、Chrome/CDP 或后端服务。

### 一百五十、M08 详情降级接线：11 个 `impact` 只认 2 个，其余 9 个把原始标识甩给用户（2026-10-31）

#### 改动

- `frontend/src/modules/task/api.ts`：`detail` 由 `api.get` → **`api.getEnvelope`**；
  文件头那张「哪几个读接口带 `degradations`」的表改正（详情那行从 `❌（控制器未传）`
  改成 `✅ detailQueryService.degradations()`），并删掉「契约说带、实现没带」那段错误结论。
- `hooks/use-task.ts`：文件头「M08 的详情**不带** `degradations`」整段重写（同一句假话）。
- `pages/TaskDetailPage.tsx`：`query.data` → `query.data?.data`（信封当载荷用会直接崩），
  并在页头之下插入 `<TaskDegradationNotice degradations={degradations} />`。
- `types.ts`：`DEGRADATION_IMPACTS` 由 **2 个补到 11 个**（照后端 `grep 'IMPACT_[A-Z_]* = "'`）。
- `lib/task-format.ts`：补 9 个 `impact` 的专属文案分支。
- 文档：`04-api-contract.md` 新增 **§1.7.6**（11 个常量表 + 5 个端点表 + 「两层各自都绿」的复盘）、
  §3.3 补「本接口带 `degradations`」与四个会退化的字段；`07-ui-pages.md` §6.3 从 4 行改成
  「11 个 `impact` / 4 类表现」；`09-test-plan.md` 新增 **§5.3**（用例 249–256 + 4 次变异 + 三个坑）。

#### 缺口一：详情端点——后端第 94 轮就补了，前端注释说没有

`TaskController#detail` 第 94 轮已改成
`Result.success(TaskDetailResponse.from(...), detailQueryService.degradations())`；
而 `task/api.ts` 的注释写着「**不带 `degradations`**（控制器未传）——因此用 `api.get`」。
**后端改了、前端注释没改，注释就成了缺陷的挡箭牌**：降级记录在客户端第一层被丢掉。

后果不是「少一条提示」，而是**页面上的断言变成了假话**：详情的 `myRole`、
`assigneeActive`、`labels`、`requirements` 在 M02 / M06 读失败时会退化成
「看起来正常但其实是空」的值 —— 「我的角色：非成员」与「确实不是成员」在界面上完全一样。

#### 缺口二：`DEGRADATION_IMPACTS` 只有 2 个，后端实发 11 个

其余 9 个全部落到兜底分支，**不报错、不崩溃**，只是把 `impact` 原始标识直接显示给用户
（「依赖「project」发生了降级（影响标识 PROJECT_READ_FAILED），含义请咨询管理员」）。
这与第 149 轮 M09 的「文档常量名一个都没实现」是同一个病：**前端照一份过期的清单写映射**。
修法同一条：常量以后端源码为准，前端注释里写明「这张表必须与 `grep` 结果一一对应」。

#### 验证（TDD：先红后绿）

- 先写并**确认红**：`api.test.ts` 1 项（`result.degradations` 是 `undefined`）；
  `TaskDetailPage.test.tsx` 3 项（`TypeError: Cannot read properties of undefined (reading 'length')`，
  正是 `const task = query.data` 把信封当载荷用）；`task-format.test.ts` 13 项（9 个 `impact` 无文案）。
- 实现后：`task` 模块 **7 文件 / 88 项全绿**（新增 **17 项**）；
  前端全量 **109 文件 / 868 项全绿**（上一轮基线 107 / 851）。
- `typecheck` / `lint`（0 错误、3 条既有 Fast Refresh 警告）/ `format:check` / `build` 全部通过。
- **变异 4 次 4 红**：M1 移除页面那行接线 → 2 红（无降级那条仍绿，符合预期）；
  M2 `query.data?.data` → `query.data` → 3 红；M3 `getEnvelope` → `api.get` → 1 红；
  M4 传 `undefined` → 2 红。还原后复核全绿。

#### 三个坑

1. **`can: () => false` 会让所有条数断言 off-by-one。** 详情页在无查看权限时会渲染
   「你没有查看任务的权限」`<Alert>`，于是 `queryAllByRole("alert")` 恒为 1、
   `getAllByRole("alert")` 恒多 1 —— 报错指向 `length` 而不是缺接线，**极易误判成「降级条没接上」**。
   桩改成 `can: (p) => p === "task:view"`。
2. **「互不相同」不够，还要断言「都不是兜底」。** 兜底文案里带 `dependency` 名，
   11 条兜底彼此也互不相同 ⇒ 只比 `new Set(texts).size` 会假绿。
3. **这条缺陷在 `tsc` 眼里是类型完全正确的。** `useTaskDetail` 的返回类型由
   `queryFn: () => taskApi.detail(...)` 推断；`detail` 写成 `api.get<TaskDetail>` 时
   `query.data` 的类型就是 `TaskDetail`，`task.labels.length` 编译期合法 ——
   `typecheck` 全绿、`lint` 全绿，只有运行到那一行才崩。**类型跟着错误的假设一起错了。**

#### 未做

- **同一缺口剩两个模块**（本轮只做 M08）：`Nexora_Project` 后端 4 处转发 / 前端 `getEnvelope`
  **0 处**（一整轮的量，连 `api.getEnvelope` 都还没引进这个模块）；
  `Nexora_Requirement` 后端 17 / 前端 7。
- `GET /tasks/{id}/change-logs` 仍用 `api.get`（**刻意**：降级与详情同源，同一页最多一条提示）。
- 未做浏览器联调；本轮未启动 Vite 开发服务器、Chrome/CDP 或后端服务。

### 一百四十九、M09 降级通道打通到界面：后端修好了、前端把它丢了（2026-10-31）

#### 改动

- `frontend/src/modules/testcase/api.ts`：**9 个读方法** `api.get` → `api.getEnvelope`
  （池视图 / 项目内 / 测试项目内 / 详情 / 版本列表 / 版本详情 / 变更记录 / 测试项目列表 / 测试项目详情）。
  套件树、标签、链接、附件、`deletion-impact` **保持 `api.get`**（控制器没传 `degradations()`）。
- 新增 `components/TestCaseDegradationNotice.tsx`（`VISIBLE_SCOPE_UNAVAILABLE` 走错误级，其余复用 M06 的中性渲染）。
- `lib/testcase-format.ts` 新增 `describeDegradations`；`types.ts` 新增 `Degradation` 转发 + `DEGRADATION_IMPACTS` / `DEGRADATION_DEPENDENCIES`。
- 接线 4 个页面：池视图 / 项目内列表 / 测试项目详情 / 用例详情。
- 文档：`04-api-contract.md` 新增 §1.7.5 + **修正 §1.7 表的 `impact` 常量名**；`07-ui-pages.md` §6.3 从 4 行补到 6 行；`09-test-plan.md` 新增 §5.4。

#### 缺口是怎么来的（两层各自都绿，合起来是断的）

第 99 轮把 `degradations` 从适配器接到了 **9 个读端点的响应**（§1.7.4），后端测试也覆盖了。
但前端 `api.ts` 一直用 `api.get` —— **它只返回 `data`**，`degradations` 在客户端这一层被丢掉。

结果：**后端已修好、测试全绿、用户看到的仍然是「优先级显示成 `P1`」「负责人显示成 `u-123`」，且没有任何解释。**

`api.ts` 的文件头甚至写着「⚠️ M09 的读接口一个都不带 `degradations`」——
**那句话在第 99 轮之后就不成立了**，而它同时是「所以前端不渲染提示条」的理由。
**一条过期注释可以替一个缺陷站岗很久。**

#### 顺带发现的第二个错：契约表的 `impact` 常量名全是设计期拟的

`04-api-contract.md` §1.7 原表写 `EMPLOYEE_NAME_UNAVAILABLE` / `LABEL_NAME_UNAVAILABLE` /
`REQUIREMENT_TITLE_UNAVAILABLE` / `TASK_TITLE_UNAVAILABLE` —— **一个都没有实现**。
第 95–98 轮按「用户可见影响」重命名成 `EMPLOYEE_READ_FAILED` / `LINK_METADATA_UNRESOLVED` /
`REQUIREMENT_READ_FAILED` / `TASK_READ_FAILED`，落在 §1.7.2 / §1.7.3 的表里。

两份表长期不一致的后果：前端照 §1.7 写 `switch` 会**全部走兜底分支**，
**而且不会报错**（只表现为「提示条文案是通用的」）。
本轮按**后端源码**取常量，并给 `DEGRADATION_IMPACTS` 写了「不要照文档写」的注释。

原表还漏了 **M04 优先级**与 **M06 项目名 / 项目角色** 三项，一并补上。

#### 验证（TDD：先红后绿）

- 先写三类测试并**确认红**：`api.test.ts` 9 项 `expected undefined to deeply equal [...]`（降级被 `api.get` 丢掉）；
  `describeDegradations` 5 项 `is not a function`；组件 5 项模块不存在。
  **同时**有一条一开始就绿：套件树**不该**带降级 —— 它证明「不是所有端点都该切」。
- 实现后：`testcase` 模块 **6 文件 / 59 项全绿**；前端全量 **107 文件 / 851 项全绿**（新增 **23 项**）。
- `typecheck` / `lint`（0 错误、3 条既有 Fast Refresh 警告）/ `format:check` / `build` 全部通过。
- **变异验证**：移除池页那行 `<TestCaseDegradationNotice />` → `TestCasePoolPage.test.tsx` **2 项转红**；
  还原后转绿。这一步证明「页面级用例」不是摆设（组件测试与 api 测试都不会因此变红）。

#### 一条按设计自我否定的实现

`PROJECT_ROLE_READ_FAILED` 我最初给了文案「可操作范围可能偏保守」，与 `07` §6.3 第 2 条冲突。
设计那条的理由更硬：**`allowedActions` 已由后端按状态机 + 角色算出**，
前端再提示「角色读取失败」只会让用户去查一个他无法处理的内部问题；真要写而被拒会给 403。
因此改为**刻意静默**（`sentenceOf` 返回 `null`），并补两条用例把这个「静默」钉住 ——
否则下一个人会以为漏了文案而「顺手补上」。

#### 未做

- **同一缺口在其他模块仍存在**（本轮只做 M09）：`Nexora_Project` 后端 4 处转发 / 前端 `getEnvelope` **0 处**；
  `Nexora_Requirement` 后端 17 / 前端 7。两者需各自一轮。
- `Nexora_Task` 的**详情**端点也是同型：`TaskController#detail` 第 94 轮就带了 `degradations`，
  而 `task/api.ts` 仍写「**不带 `degradations`**（控制器未传）」并用 `api.get` —— 注释与代码矛盾。
  **（已由第一百五十轮修完；该轮还发现 `DEGRADATION_IMPACTS` 只认 2 个、后端实发 11 个。）**
- 前端页面只覆盖了 4 个主页面；版本 / 变更记录面板的降级**没有单独提示**（与详情同源，避免噪音）。
- 未做浏览器联调；本轮未启动 Vite 开发服务器、Chrome/CDP 或后端服务。

### 一百四十八、M01 租户枚举守卫：「两种键形状互补」与 `COMMENT ON` 伪装成谓词（2026-10-31）

#### 改动

- 新增 `Nexora_Tenant/src/test/java/com/nexora/tenant/domain/model/TenantEnumConsistencyTest.java`（**9 项**）。
- `docs/modules/Nexora_Tenant/09-test-plan.md` 新增 §2.5（9 项表 + 三条必测判据 + 两处单侧登记 + 32 次变异表 + 四个坑）。
- 本模块 **8 条唯一命名 `CHECK`** 逐条被引用（`grep` 反向核过，全部命中）。

#### 最值钱的一条：两种「键」的形状恰好互补

| 列 | 正则 | 要什么 | 不要什么 |
|---|---|---|---|
| `setting_key` | `^[a-z][a-z0-9]*(\.[a-z][a-z0-9]*)+$` | 命名空间，**必须**带 `.` | **不许** `-` |
| `feature_key` | `^[a-z][a-z0-9-]*$` | 一段短横线名 | **不许** `.` |

只测「合法值能过」等于没测 —— 两个正则**互换**后合法值照样全过。
用例同时断言「另一个键的合法值在这个键上非法」，两个方向都钉住。

#### 另一条：`expired_at` 与 `status` 正交，只能用「库层没有约束」来钉

不硬造一条 `CHECK (expired_at IS NULL OR ...)` 的镜像（那是测试自己编的规则）。
做法是：**所有 CHECK 体里都不出现 `expired_at`**，再用领域用例证明
「过期不改 `status`、但让 `isAccessible()` 变 `false`」。
变异 **L17** 真的往库层加一条引用 `expired_at` 的 CHECK，测试立刻红 —— 这才是「不编假守卫」的正向证明。

#### 验证

- `TenantEnumConsistencyTest`：**9 项 / 0 失败**（首跑 11 处编译错误 + 2 处断言失败，见下）。
- **变异 32 次 32 红**；首轮 **29 红 + 1 假绿**（L13），补断言后全红，另加 L20 反向对照。
  迁移与领域类均字节级还原，`git diff --stat -- backend/modules/Nexora_Tenant/src/main` 为空。
- 模块全量：**46 条 / 0 失败 / 0 错误**；5 份 XML / **46 个 `testcase` 元素**（与 console 一致）。
- 未跑集成组 —— 改动只有单元测试与文档。

#### 本轮的假红：`COMMENT ON COLUMN ... IS` 伪装成谓词

迁移第 30 行是 `COMMENT ON COLUMN core.tenant.expired_at IS '到期时间…与 status 正交…'`。
对全文做 `doesNotContainPattern("expired_at\\s+(IS|<=|>=|<|>)")` 会命中这里的 `expired_at IS`
⇒ **假红**。这与 M15 的「必须剥 `--` 行注释」是同一族陷阱，只是这次伪装成 **SQL 的 `COMMENT ON` 语句**
而不是注释。修法：**只在 CHECK 体里找**，且 CHECK 体必须括号配对截取
（正则 `CHECK\s*\(([^)]*)\)` 遇到 `CHECK (a IN ('x','y') AND b <> '')` 会在第一个 `)` 处截断）。

#### 本轮的假绿：`[\s\S]*?` 会跨语句借用邻居的干净片段

断言 `CREATE INDEX idx_tenant_member_user[\s\S]*?WHERE status = 'ACTIVE';`，
只改坏**第一条**索引（追加 `OR TRUE` 退化成全量索引）时测试**仍绿** ——
惰性通配一路吞过分号，匹配到**第二条**索引（`idx_tenant_member_tenant_type`）的干净
`WHERE status = 'ACTIVE';` 才算命中。改成 `[^;]*?`（不许出现分号）后两条索引各自独立被钉住。

> **判据：断言的搜索域太宽，等于没断言。** 这是「`contains(片段)` 挡不住追加谓词」（M19）、
> 「解析成功 ≠ 语义正确」（M16）之后的第三种同族形态 —— 前两种是**字面量**太短，
> 这一种是**通配符**太长。三种都要把断言截到**句法边界**。

#### 首跑的两个非守卫问题

1. **状态转换要发领域事件，事件带 `tenantId`**：`create` 出来的聚合 `id` 为 `null`，
   直接 `disable/activate/archive` 会在 `requireId()` 抛 `IllegalStateException`
   ——报的是 **Error 不是 Failure**，容易误读成「断言写错」。必须先 `assignId(1L)`（`renew` 不发事件，不需要）。
2. **`isExpired()` 用的是 `Instant.now()`**：写死 `NOW = Instant.parse("2026-10-31T00:00:00Z")` 后，
   `renew(NOW.plusSeconds(3600))` 会随真实时间流逝变成「仍在过去」⇒ 某天之后**假红**。常量取 `Instant.now()`。

另外 11 处编译错误全是 API 面事实：`Tenant` / `TenantMember` 是**类**不是 record ⇒ `getStatus()` 不是 `status()`；
「可用」叫 `isAccessible()`（`ACTIVE && !isExpired()`）不是 `isUsable()`。

#### 未做（剩余清单更新，**以本节为准**）

**枚举一致性守卫已全部清零**：`find backend -name "*EnumConsistencyTest.java" -not -path "*/target/*"`
共 **22 个文件 / 22 个模块**（`Nexora_CICD` 的类名是 `CiEnumConsistencyTest`）。
本轮补完最后一个 `Nexora_Tenant`（8 条唯一命名 CHECK）。

### 一百四十七、M16 制品枚举守卫：「类型 × 六个可空列」的载荷矩阵与两处「不可删 vs 软删」的索引差异（2026-10-31）

#### 改动

- 新增 `Nexora_Artifact/src/test/java/com/nexora/artifact/domain/model/ArtifactEnumConsistencyTest.java`（**12 项**）。
- `docs/modules/Nexora_Artifact/09-test-plan.md` 新增 §1.1（12 项表 + 载荷矩阵判据 + 三处单侧登记 + 28 次变异表 + 三个坑）。
- 本模块 **12 条唯一命名 `CHECK`** 逐条被引用（`grep` 反向核过）。

#### 最值钱的一条：`ck_artifact_payload_shape` 是「2 类型 × 6 个可空列」

`FILE` 要求「有文件类型 + 有存储键 + 四个 OCI 列**全空**」，`OCI` 恰好相反。
写成**单向**只挡住一半 —— 「FILE 记录带一个孤立 `oci_registry`」能落库，
而那个字段**永远不会被清理**（`02` §3.3 不变式 4）。

用例把 SQL 的两个分支解析成 `Clause(kind, required, forbidden)`
（`IS NOT NULL` → 必填集，`IS NULL` → 必空集），再在 **2 × 2⁶ = 128 格**上与
「领域层可产出的行」逐格比对。**镜像从被测文本解析，不手抄**（M18 的教训）。
另外再跑一遍真实四条路径（FILE 合法 / 缺类型 / 缺键 / 带 OCI / OCI 带键），
把「理论上可产出」和「实际跑得通」都钉住。

#### 另一条：两处唯一索引**刻意不同形**

| 索引 | 形状 | 为什么 |
|---|---|---|
| `uk_artifact_repo_name` | **普通**唯一索引 | 仓库**不可删**（只停用）⇒ 没有 `deleted_at` 可过滤 |
| `uk_artifact_version` | **部分**唯一索引 | 制品软删后要**释放版本号** ⇒ 必须带 `WHERE deleted_at IS NULL` |

两条一起断言，才能防「顺手统一写法」把其中一个改错。

#### 三处如实登记（不编假守卫）

- `expired`（是否过期）是**派生值**（`created_at` + 保留期），库里没有列 ——
  反过来断言迁移里**不含** `'EXPIRED'`。
- `source_run_id` 指向 M14，跨模块不建外键。
- 配置上限（保留期 / 单文件大小）库层只有硬上限，配置层只能收紧 —— 领域层单侧。

#### 验证

- `ArtifactEnumConsistencyTest`：**12 项 / 0 失败**（首跑即绿）。
- **变异 28 次 28 红**；首轮 **27 红 + 1 假绿**（第 11 条，见下），补断言后全红。
  迁移字节级还原，`git diff --stat -- src/main` 为空。
- 模块全量：**39 条 / 0 失败**；4 份 XML / **39 个 `testcase` 元素**（与 console 一致）。
- 未跑集成组 —— 改动只有单元测试与文档。

#### 本轮的假绿：解析器只认得两种子句，`OR TRUE` 它看不见

变异 11 把 `AND oci_tag IS NULL` 改成 `AND oci_tag IS NULL OR TRUE`
（语义上**放行一切**），测试**全绿** —— 因为解析器只认 `IS NULL` / `IS NOT NULL`，
它照旧读到「oci_tag 必须为空」，镜像与领域层就「一致」了。

修法：解析前断言每个分支**不含 ` OR `**（分支必须是纯合取）。

> **判据：解析成功 ≠ 语义正确。** 解析器能识别的语法**之外**的东西，必须**显式禁止**，
> 而不是「没识别到就当不存在」。这与 `MEMORY.md` 里「解析成功≠语义正确，
> 每处仍各自断言」是同一条纪律，只是这次它表现为**假绿**而不是假红。

#### 未做（剩余清单更新，**以本节为准**）

本轮补完 **M16 Artifact**。已做 **21 个**模块的枚举守卫。未补 **1 个共 8 条**：

| 模块 | 唯一命名 CHECK | 风险 |
|---|---|---|
| `Nexora_Tenant` | 8 | 最低 |

下一站建议 **M01 Tenant**（做完即清零）。

### 一百四十六、M18 报表枚举守卫：「类型 × 载荷」矩阵的镜像必须从 SQL 解析，不能手抄（2026-10-31）

#### 改动

- 新增 `Nexora_Report/src/test/java/com/nexora/report/domain/model/ReportEnumConsistencyTest.java`（**10 项**）。
- `docs/modules/Nexora_Report/09-test-plan.md` 新增 §1.6（10 项表 + 矩阵判据 + 三处单侧登记 + 27 次变异表 + 三个坑）。
- 本模块 **12 条唯一命名 `CHECK`** 逐条被引用（`grep` 反向核过）。

#### 最值钱的一条：矩阵的镜像**必须从 SQL 解析**

`ck_report_chart_type_payload` 是 4 个 `OR` 分支覆盖 **8 种类型 × 维度数 × 度量数**的搭配表。
两个方向的错**都静默**：

- **漏一种类型** ⇒ 那种类型的图表**永远插不进去**（合法配置报 500）；
- **放宽一格** ⇒ 用户配出「饼图 + 两个度量」，前端只能画一个，另一个**静默丢掉**。

用例把 SQL 块解析成 `Branch(类型集合, 维度区间, 度量区间)`（括号配对 + 顶层分组 +
三条正则），再与 `ChartType#requirePayload` 在 **8 × 5 × 7 = 280 格**上逐格比对。

> **判据：镜像必须从被测文本解析出来，不能手抄。** 手抄的镜像与库层各改各的 ——
> 变异打在库层上时镜像不会跟着变，测出来是**全绿**。
> 这与「测试里复制一份生产逻辑」是同一个反模式，只是更隐蔽：它看起来像交叉验证。

#### 另两条

1. **名字形状在三张表上逐字相同**：`dataset` / `chart` / `dashboard` 三条
   `ck_*_name_shape` 是同一条规则的三个落点。任何一处被单独改动，都会让
   「同一个名字在一张表能存、另一张表存不进」。比较必须用**括号配对后的表达式**，
   整块比永远不相等（各自的约束名与行尾逗号不同）。
2. **校验时刻 ⟺ 列快照**：`changeSql` / `changeConnection` 必须**同时清空**两者 ——
   只清一半会让界面拿旧列快照渲染新 SQL。

#### 三处如实登记（不编假守卫）

| 位置 | 现状 | 方向 |
|---|---|---|
| `metrics` 里的 `aggregate` | JSONB 内部字段，库层只能数个数 | 应用层单侧（`AggregateType` 五个取值） |
| 看板 `items` 的 `x + w ≤ 12` / `chartId` 不重复 | 逐元素判断，`CHECK` 表达不了 | 应用层单侧；库层只管「是数组且 ≤24」 |
| `SqlText` 的 NUL | PG 的 `text` 存不进 `chr(0)` | 领域层单侧（库层无从表达） |

#### 验证

- `ReportEnumConsistencyTest`：**10 项 / 0 失败**（首跑即绿）。
- **变异 27 次 27 红**；首轮 **15 红 + 1 假绿 + 1 次构建失败**，补齐后全红。
  迁移字节级还原，`git diff --stat -- src/main` 为空。
- 模块全量：**30 条 / 0 失败**；3 份 XML / **30 个 `testcase` 元素**（与 console 一致）。
- 未跑集成组 —— 改动只有单元测试与文档。

#### 本轮的假绿：穷举的取值域没有越过边界

第一版矩阵只枚举 `dims 0–3 / metrics 0–5`（正好是领域层的合法范围）。
变异 12 把库层 `LINE` 分支的度量上界从 **5 放宽到 6**，测试**全绿** —— 因为 6 根本不在
枚举范围内，这个放宽观察不到。

修法：取值域改成 **领域层上界 +1**（`0–4 / 0–6`），规模从 192 格变 280 格。

> **判据：穷举的取值域要覆盖「被测规则可能被放宽到的边界」，而不是「合法范围」。
> 只在合法范围内穷举，等于只验证了「合法的还是合法」。**

另有一次「构建失败」：变异 17 把 `value = value.trim();` 删空，留下 8 个空格的行尾空白，
**checkstyle 先失败**、没有 `Tests run` 行，脚本报「未解析到结果」。
变异脚本必须用**保留语句**的写法（`value = value;`），否则测的不是测试而是 checkstyle。

#### 五个坑

1. **矩阵镜像不能手抄**（见上）。
2. **穷举的取值域要越过边界**（见上）。
3. **`statementEnd` 要取「`;` 与下一个 `CONSTRAINT` 的近者」**：`CREATE TABLE` 里最后一条
   `CHECK` 的 `;` 是整条建表语句的结尾，直接截到 `;` 会把 `)` 也吞进来。
4. **三处逐字相同要比「括号配对后的表达式」**，不能比整块。
5. **变异删空一行会先撞 checkstyle 的行尾空白**：构建在 checkstyle 阶段失败、没有
   `Tests run` 行，脚本报「未解析到结果」而不是「红」。

#### 未做（剩余清单更新，**以本节为准**）

本轮补完 **M18 Report**。已做 **20 个**模块的枚举守卫。未补 **2 个共 20 条**：

| 模块 | 唯一命名 CHECK | 风险 |
|---|---|---|
| `Nexora_Artifact` | 12 | 低 |
| `Nexora_Tenant` | 8 | 最低 |

下一站建议 **M16 Artifact**。

### 一百四十五、M19 存储枚举守卫：一条 `CHECK` 被重写过，取「第一次定义」会让结论完全反过来（2026-10-31）

#### 改动

- 新增 `Nexora_Storage/src/test/java/com/nexora/storage/domain/model/StorageEnumConsistencyTest.java`（**15 项**）。
- `docs/modules/Nexora_Storage/09-test-plan.md` 新增 §6.1（15 项表 + 三条必测判据 + 两处单侧登记 + 28 次变异表 + 四个坑）。
- 本模块 **12 条唯一命名 `CHECK`** 逐条被引用（`grep` 反向核过）。

#### 最值钱的一条：`ck_storage_object_ready_shape` 有**两个版本，语义相反**

V1900 写成**双向等值** `(status = 'READY') = (三证据齐备)`。已核实的对象被标记 `DELETED` 后：
左边变 `false`、右边三证据**仍为真** ⇒ `false = true` ⇒ 违反约束 ⇒ **任何已核实的对象都删不掉**。
V1901 改成三分支形状 + 一个正交分支（`DROP` 后 `ADD`，迁移只能新增）。

用例 7 把**同一行**同时喂给两个版本的镜像：新约束 `true`、旧约束 `false` ——
一行数据就证明了这条迁移是必需的。用例 6 还断言「旧写法仍留在 V1900 里」（历史事实），
并断言**当前生效的定义里已经没有它**。

> **判据升级**：「取最后一次定义」不只是 `lastIndexOf` 的写法问题 ——
> 还要能**证明旧定义为什么错**，否则「为什么不能用第一个」只是一句口头约定。

#### 另两条判据

1. **正交分支不能省 —— 一条约束只管一个维度。** 没有 `status NOT IN (...)`，
   `status = 'UNKNOWN'` 会让 `ready_shape` 与 `status` 同时命中，而 PostgreSQL 报哪一条**不确定**：
   报出 `ready_shape` 会让人去查形状，真正的问题是状态取值。
2. **`ck_storage_object_key_tenant` 是租户隔离的库层保证**：
   `split_part(object_key, '/', 1) = 't' || tenant_id`。没有它，「往别人的前缀里登记附件」
   是一件**不报错**的事。领域层那条在 `ObjectKeyPolicy.requireMatches`，两层都要有、且不是重复。

#### 两处如实登记（不编假守卫）

- `ContentType`：库层只有 `varchar(255)`、**没有 `CHECK`** ⇒ 领域层单侧（只校验长度、
  **不做白名单**；「防执行」靠 `Content-Disposition` 隔离，不靠拒绝）。
- `markAbsent` 不记失败时刻：库里**没有**这一列，事件的 `failedAt` 由发布时刻承担。

#### 验证

- `StorageEnumConsistencyTest`：**15 项 / 0 失败**（首跑即绿，本轮探针一次写对）。
- **变异 28 次 28 红**；首轮 **27 红 + 1 假绿**（第 17 条，见下），补断言后全红。
  迁移全部字节级还原，`git diff --stat -- src/main` 为空。
- 模块全量：**161 条 / 0 失败 / 5 跳过**（5 条是 S3 集成用例，未配置端点，既有）；
  13 份 XML / **161 个 `testcase` 元素**（与 console 的 `Tests run: 161` 一致）。
- 未跑集成组 —— 改动只有单元测试与文档。

#### 本轮的假绿：`contains` 挡不住「追加谓词」

变异 17 把孤儿索引的部分谓词从 `WHERE status = 'PENDING'` 改成
`WHERE status = 'PENDING' OR TRUE`（等于**退化成全量索引**），测试**全绿** ——
因为断言写的是 `contains("WHERE status = 'PENDING'")`，**追加内容不改变子串是否存在**。

修法：断言带上**行尾分号**（`WHERE status = 'PENDING';`）。

> **判据：`contains(片段)` 只能证明「片段在」，证明不了「片段是完整的」。
> 断言一条语句/谓词时，把它截到**句法边界**（分号、右括号、行尾）再比。**
> 与 M11 的「被别的规则兜住的拒绝」同族：**都是「断言太弱，变异穿过去了」**。

#### 五个坑

1. **取块必须取最后一次定义**：本模块是全仓唯一「同一条 `CHECK` 被两个迁移各定义一次」的地方，
   而两个版本语义**相反**。
2. **必须剥 `--` 注释**：V1901 的文件头注释里**完整抄了一遍 V1900 的旧写法**。不剥的话
   `doesNotContain("= (size IS NOT NULL")` 会**假红**，「断言旧写法还在」会**假绿**。
3. **`restore(...)` 不校验业务形状**：它能造出库层会拒的行（`PENDING` + `size`/`etag`）。
   这是设计，但意味着**探针必须走领域方法**；用例 9 显式钉住这个行为，
   否则将来有人给 `restore` 加校验，其余用例会静默失效。
4. **与 M11 相反：本模块用 `name()` 是对的**。`StorageStatus` 库层存 `'READY'`（大写），
   M11 的 `ContainerState` 存 `'running'`（小写）必须用 `code()`。
   **同一个写法在不同模块结论相反**，判据只能是「迁移文件里写的到底是什么」。
5. **`contains(片段)` 挡不住「追加谓词」**：变异 17 把部分索引谓词改成 `... OR TRUE`
   （等于退化成全量索引），测试全绿。断言要截到**句法边界**（本例是行尾分号）。

#### 未做（剩余清单更新，**以本节为准**）

本轮补完 **M19 Storage**。已做 **19 个**模块的枚举守卫。未补 **3 个共 32 条**：

| 模块 | 唯一命名 CHECK | 风险 |
|---|---|---|
| `Nexora_Report` | 12 | 低 |
| `Nexora_Artifact` | 12 | 低 |
| `Nexora_Tenant` | 8 | 最低 |

下一站建议 **M18 Report**。

### 一百四十四、M11 资源枚举守卫：枚举名与存储码不同字面量、归一是「归一」不是「不对称」（2026-10-31）

#### 改动

- 新增 `Nexora_Resource/src/test/java/com/nexora/resource/domain/model/ResourceEnumConsistencyTest.java`（**15 项**）。
- `docs/modules/Nexora_Resource/09-test-plan.md` 新增 §6.1（15 项表 + 三条必测判据 + 两处单侧登记 + 24 次变异表 + 三个坑）。
- 本模块 **14 条唯一命名 `CHECK`** 逐条被引用（`grep` 反向核过）。

#### 三条最值钱的判据

1. **枚举名与存储码不是同一个字面量 —— 必须用 `code()`。**
   `ContainerState.RUNNING` 对应库层 `'running'`（Docker 原样）。用 `Enum#name()` 比会**全红**。
   用例反过来把陷阱本身钉住：`names()` 里**有** `RUNNING` 且**没有** `running`。
   ⚠️ 这与 M19 `StorageStatus`（库层存 `'READY'`，`name()` 就对）**结论相反** ——
   判据只能是「迁移文件里写的到底是什么」，不能跨模块照抄。
2. **`ContainerId` / `ImageId` 先归一再校验 —— 这是归一，不是不对称。**
   大写输入领域层接受、库层正则（只认小写）拒绝，因为**落库的是归一后的值**。
   探针必须断言「**归一后**的值满足库层正则」；拿原始入参去比会把正确实现判成 500 风险。
3. **复合外键 `(tenant_id, server_id)` 是租户隔离的库层保证。**
   单列 `FOREIGN KEY (server_id)` 挡不住「租户 A 的资源指向租户 B 的服务器」——
   那种坏数据**能存进去**，而按 `tenant_id` 过滤**永远查不出来**。
   七张表逐个断言复合形态，并反向断言**不存在**单列形态。

#### 两处如实登记（不编假守卫）

- `RunCommandOutcome.FailureKind` 只有 `COMMENT` 里的清单，库层**没有** `CHECK` ⇒ 领域层单侧。
- `ResourceApplication#confirmedBy` 是纯审计字段，库层只有 `IS NOT NULL`；用例断言形状块里
  **不含** `confirmed_by` —— 它进了不变式会让「取消关联」被「谁确认的」挡住。

#### 验证

- `ResourceEnumConsistencyTest`：**15 项 / 0 失败**。
- **变异 24 次 24 红**；首轮 **23 红 + 1 假绿**（第 20 条，见下），补齐探针后全红。
  迁移全部字节级还原，`git diff --stat -- src/main` 为空。
- 模块全量：**179 条 / 0 失败**；14 份 XML / **179 个 `testcase` 元素**（与 console 的
  `Tests run: 179` 一致）。
- 未跑集成组 —— 改动只有单元测试与文档。

#### 本轮唯一的假绿：「长度对但前缀错」是独立的一格

变异 20 把 `ImageId` 的前缀校验改成 `if (false)`，测试**全绿**。原因不是断言写错，而是
**探针选错了输入**：裸 `hex`（64 位）与 `"md5:" + hex`（68 位）在 `substring(7)` 之后都**不是**
64 位，于是被**下游的长度校验**兜住 —— 拒绝发生了，但不是因为前缀校验。

只有 `"abcdefg" + hex`（7+64=71 位，第 8 位起正好 64 个 hex）才能穿过长度校验。
补上这一格后第 20 条立刻变红。

> **判据：一条「必须拒绝」的断言，要问「它还能被哪条别的规则拒掉」——
> 被别的规则兜住的拒绝，证明不了这条规则存在。**

#### 三个坑

1. **`siteKey` 的顺序无关性只能靠真实现证明**：`NginxConfigParser.siteKey` 用 `TreeSet` 排序后
   做 SHA-256；改成 `LinkedHashSet` 后，`nginx -T` 里 `server_name` 换个顺序就产生**假 `CHANGED`**
   —— 每轮发现都报「站点被改了」。
2. **`DiffableResource` 的 `keyFields` 不含 `displayName`**：只改显示名**不会**产生 `CHANGED` 行
   （期望 3 条实际 2 条）。要让它真的出现，必须改参与 `keyFields` 的字段。
3. **变异脚本的「未生效」必须与「全绿」分开报**：目标串命中 0 次时若照常去跑，会得到
   「测试没红」的结论而去改本来没问题的测试。本轮 `ContainerState` 那条目标串就命中 0 次
   （源码里两个常量之间夹着注释），预检拦下后改成单行替换才对。

#### 未做（剩余清单更新，**以本节为准**）

本轮补完 **M11 Resource**。已做 **18 个**模块的枚举守卫。未补 **4 个共 45 条**：

| 模块 | 唯一命名 CHECK | 风险 |
|---|---|---|
| `Nexora_Storage` | 12 | 中（`ready_shape` 被 V1901 重写过） |
| `Nexora_Report` | 12 | 低 |
| `Nexora_Artifact` | 12 | 低 |
| `Nexora_Tenant` | 8 | 最低 |

下一站建议 **M19 Storage**。

### 一百四十三、M22 AI 枚举守卫：两处「双条件」必须是布尔等值，不是单向 OR（2026-10-31）

#### 改动

- 新增 `Nexora_AI/src/test/java/com/nexora/ai/domain/model/AiEnumConsistencyTest.java`（**19 项**）。
- `docs/modules/Nexora_AI/09-test-plan.md` 新增 §7.1（19 项表 + 两条必测判据 + 单侧登记 + 30 次变异表 + 两个探针坑）。
- 本模块 **18 条唯一命名 `CHECK`** 逐条被引用（`grep` 反向核过）。

#### 两条最值钱的判据

1. **双条件写成布尔等值 `(A) = (B)`，不是单向 `OR`。**
   `ck_ai_invocation_error` 是 `(status = 'FAILED') = (error_code IS NOT NULL)`，
   `ck_ai_proposal_rows` 是 `(status = 'EXECUTED') = (executed_rows IS NOT NULL)`。
   若退化成 `status <> 'FAILED' OR error_code IS NOT NULL`，只挡住「失败没原因」这一半，
   **「成功却带错误码」照样落库** —— 界面同时显示「成功」与一条失败原因。
   用例断言块里是 `=` 形态且不含 ` OR `，并用 `AiInvocation#isConsistent()` 在**四象限**上
   逐格比对真值（该判据目前只有本测试在用，它是库层约束的领域侧镜像）。
2. **空数组判据要选对函数。** `array_length(arr,1)` 对空数组返回 `NULL`，`CHECK` 只在 `FALSE`
   时判违反 ⇒ 空数组**静默通过**（M20 的真实事故）；`jsonb_array_length` 返回 **0**，
   配 `> 0` 才生效。用例用 `doesNotContainPattern("(?<!jsonb_)array_length\\(")` 防止有人
   「顺手统一写法」把闸门改回失效版本。

#### 两处如实登记（不编假守卫）

- `FindingKind` 住在 JSONB 数组里，库层只能校验「是数组且非空」，管不了元素种类 ⇒ 只有领域层能拦。
- `AiAnalysis` 的 `MAX_FINDINGS = 20` 是**应用层单侧**（库层没有对应 `CHECK`）。

#### 验证

- `AiEnumConsistencyTest`：**19 项 / 0 失败**。
- **变异 30 次 30 红**，首轮即全红（18 次打在迁移、12 次打在领域层）。迁移全部字节级还原，
  `git diff --stat -- src/main` 为空。
- 模块全量：**73 条 / 0 失败**；5 份 XML / **73 个 `testcase` 元素**（与 console 的
  `Tests run: 73` 一致）。
- 未跑集成组 —— 改动只有单元测试与文档。

#### 两个坑（都是探针错）

1. **`restore(...)` 不校验**：边界探针若用 `AiProvider.restore` / `AiInvocation.restore` 构造，
   永远不会抛异常。**读路径工厂绕过校验，探针必须走 `create` / `succeeded` / `failed`。**
2. **`jsonb_array_length` 里含 `array_length` 子串**：`doesNotContain("array_length(findings")`
   对正确实现也报红，要加负向先行断言。

#### 未做（剩余清单更新，**以本节为准**）

本轮补完 **M22 AI**。已做 **17 个**模块的枚举守卫。未补 **5 个共 59 条**：

| 模块 | 唯一命名 CHECK | 风险 |
|---|---|---|
| `Nexora_Resource` | 14 | 中（资源规格与状态） |
| `Nexora_Storage` | 13 | 低 |
| `Nexora_Report` | 12 | 低 |
| `Nexora_Artifact` | 12 | 低 |
| `Nexora_Tenant` | 8 | 最低 |

下一站建议 **M11 Resource**。

### 一百四十二、M15 部署枚举守卫：`failed_stage IS NOT NULL` 与「注释满足断言」的假红（2026-10-31）

#### 改动

- 新增 `Nexora_Deployment/src/test/java/com/nexora/deployment/domain/model/DeploymentEnumConsistencyTest.java`（**21 项**）。
- `docs/modules/Nexora_Deployment/09-test-plan.md` 新增 §7.1（21 项表 + 三条必测判据 + 剥注释纪律 + 两处单侧登记 + 34 次变异表 + 三个坑）。
- 本模块 **22 条唯一命名 `CHECK`** 逐条被引用（`grep` 反向核过）。

#### 三条最值钱的判据

1. **`ck_deploy_release_failed_stage` 里的 `failed_stage IS NOT NULL` 是必测项。**
   `CHECK` 只在表达式为 `FALSE` 时判违反；`failed_stage` 为 `NULL` 时 `failed_stage IN (...)` 求值是
   `NULL`，`NULL OR false` 还是 `NULL` ⇒ **整条约束通过**。「FAILED 但没写失败阶段」这种矛盾行
   因此能落库，界面渲染成「失败了，但不知道在哪一步」。迁移里已经显式补了那一句，
   用例 15 把「这一句存在」当成断言 —— 删掉它立刻红。这与 M20 的
   `array_length(channels,1)` 对空数组返回 `NULL` 是**同一族**：**聚合/集合函数在 CHECK 里，
   先问「对空/NULL 输入返回什么」**。
2. **`ck_deploy_release_approval_shape` 的 `CANCELLED` 分支一个列都不能约束。**
   取消可能来自 `PENDING_APPROVAL`（没批过，审批列全空）也可能来自 `APPROVED`（NORMAL 免审批
   后取消，审批列都有值）。写成「必须为空」会误拒 NORMAL 环境的取消。用例断言这一支的子句是
   **空集对空集**（放行组合数 `2^2 = 4`），并把两个来源的 `CANCELLED` 行都送进放行检查。
3. **并发闸门谓词必须 == `ReleaseStatus.isActive()`。** 宽了误拒合法发布（409），窄了并发。

#### ⚠️ 本轮最重要的方法论：解析器必须剥注释

首跑 5 失败 2 错误。其中 5 条是同一个原因：`ck_deploy_release_failed_stage` 上方的注释里
**正好写着**「`failed_stage IS NOT NULL` 这一句不能省」，而注释夹在 `finish_shape` 与
`failed_stage` 两个 `CONSTRAINT` 之间 —— 按「截到下一个 `CONSTRAINT`」取块时，
`finish_shape` 的块把这段注释吞了进来，于是解析出「PENDING_APPROVAL 必填 `failed_stage`」
这种根本不存在的规则，五条用例同时**假红**。

修法：`read()` 里先剥掉所有 `--` 行注释。这条纪律是**双向**的：

- 不剥 ⇒ 解析器会读到注释里的「规则」，产生**假红**（本轮）；
- 不剥 ⇒ 「断言某段文字存在」会被注释里的同段文字满足，产生**假绿**（M10/M14 都差点踩）。

另 2 条错误是**探针错**：`parseOrNull(" running ")` 用的是小写枚举名 —— 枚举名永远大写，
实现没有问题。

#### 验证

- `DeploymentEnumConsistencyTest`：**21 项 / 0 失败**。
- **变异 34 次 34 红**，首轮即全红（无假绿）。27 次打在迁移、7 次打在领域层；
  迁移全部字节级还原，`git diff --stat -- src/main` 为空。
- 模块全量：**65 条 / 0 失败**；5 份 XML / **65 个 `testcase` 元素**（与 console 的
  `Tests run: 65` 一致）。
- 未跑集成组 —— 改动只有单元测试与文档。

#### 三个坑

1. **`stage IN (...)` 会命中 `failed_stage IN (...)`** —— 变异目标串第一次命中 2 次。
   词边界不够（`failed_stage` 里含 `stage`），要带缩进 `        stage IN` 才能唯一化。
2. **枚举 `parseOrNull` 大小写敏感**：探针写成小写会抛 400，那不是实现错。
3. **循环变量不是 effectively final**：600 组穷举里 `() -> 目标(retries, interval)` 编译失败，
   必须在循环体内复制到 `final int`。

#### 未做（剩余清单更新，**以本节为准**）

本轮补完 **M15 Deployment**。已做 **15 个**模块的枚举守卫（Server52/CICD47/Task45/TestCase44/
Billing40/Requirement38/Notification34/Monitor34/Project31/Log28/Organization15/IAM15/Audit15/
System13/Deployment22）。未补 **7 个共 99 条**：

| 模块 | 唯一命名 CHECK | 风险 |
|---|---|---|
| `Nexora_AI` | 18 | 中（含配置形状与额度约束） |
| `Nexora_Resource` | 14 | 中（资源规格与状态） |
| `Nexora_Storage` | 13 | 低 |
| `Nexora_Report` | 12 | 低 |
| `Nexora_Artifact` | 12 | 低 |
| `Nexora_Tenant` | 8 | 最低 |

下一站建议 **M22 AI**。

### 一百四十一、M17 数据库枚举守卫：密文前缀必须是正则（V1003 的本地对照）（2026-10-30）

#### 改动

- 新增 `Nexora_Database/src/test/java/com/nexora/database/domain/model/DatabaseEnumConsistencyTest.java`（**18 项**）。
- `docs/modules/Nexora_Database/09-test-plan.md` 新增 §6.1（18 项表 + 密文前缀 + 三分支穷举 + 字节边界 + 单侧登记 + 变异表）。
- 本模块 **27 条唯一命名 `CHECK`** 逐条被引用（`grep` 反向核过）。

#### 最值钱：密文前缀必须是正则，不是 `LIKE`

`V1000`（M10）曾写 `CHECK (encrypted_secret LIKE 'v%:')`。PG 的 `LIKE` 是**整串匹配**，
语义是「以 `v` 开头**且以 `:` 结尾**」——真实密文 `v1:<base64>` 末尾是 base64 字符，
**永远不满足** ⇒ 任何凭据都插不进去，凭据功能从交付起就是坏的。`V1700` 写成
`~ '^v[0-9]+:'`，并把这段历史写在了约束旁边。

用例 10 四条断言：① 块里**不含** `LIKE`、含 `^v[0-9]+:`；② 真实密文形态**放行**；
③ `ciphertext.endsWith(":")` 为 **false**（把旧写法的成因钉死）；
④ 领域层同样拒绝明文密码（**两层都要有**）。

#### 第二：历史状态形状是**三分支**

5 个状态分 3 组：`REJECTED`（必有规则号、必无计数）/ `SUCCEEDED+TRUNCATED`（必无规则号、
必有行数与耗时且非负）/ `TIMEOUT+FAILED`（必无规则号、必无行数，**耗时可有**）。
穷举 `2^3`，断言放行数恰好 `2^可选列数`（前两组各 1，后两组各 **2**），
再把五个工厂产出的行**逐个与解析出的子句比对**。
⚠️ 「超时可带耗时」是刻意的：超时是「在**第 N ms** 中止」，抹掉它会让排查失去唯一线索。

#### 第三：SQL 上限按**字节**，边界要凑准

库层 `octet_length(sql_text) <= 65536` ↔ `SqlText` 的 `getBytes(UTF_8).length`。
第一次写 `"中".repeat(65536/3)` 断言 65536 字节，实际是 **65535**——**整数除法把边界挪走了 1**。
改成 `repeat(21845) + "a"` 才恰好 65536；另补 `"中".repeat(21846)`（65538 字节、21846 字符）
证明「按字符数判定会放行」。

#### ⚠️ 一处「库层单侧 + 上游兜住」：空白 SQL

`SqlText` 只判 `null` 与字节数 ⇒ `new SqlText("   ")` **能构造出来**，而库层
`btrim(sql_text) <> ''` 会拒 ⇒ 若真走到库层就是 **500**。上游 `ReadOnlySqlValidator`
把空/空白归到「单语句」违规，路径上安全。用例 15 因此同时断言：库层有那条 CHECK、
领域层**不**校验空白（钉住现状）、**校验器必须拒空白**（这条才是真守卫）。

#### ⚠️ 两处「库层单侧」：`tenant_id > 0` 与 `version >= 0`

租户来自上下文、`version` 由仓储维护，请求体里都没有 ⇒ `0` 不可达（同 M14 判据）。
用例 8/11/16 用 `accepts(...) == true` 钉住「领域层不校验」的现状。

#### 验证

- `DatabaseEnumConsistencyTest`：**18 条 / 0 失败**。
- `Nexora_Database` 全量单测：**191 条 / 0 失败**；9 份 XML / **191 个 `testcase` 元素**（与 console 一致）。
- 变异 **24 次，24 红**（15 次迁移 + 9 次领域层），全部定向还原，`src/main` 与 `V1700` diff 为空。
- 解析陷阱：三分支按 `\s+OR\s+\(` 切且状态锚点要同时支持 `status = 'X'` 与 `status IN (...)`；
  唯一索引断言用 `containsPattern` **整行**匹配（只 `contains("WHERE deleted_at")` 会被别的索引满足）。

#### 未做（剩余清单更新，**以本节为准**）

本轮补完 **M17 Database**。已做 **15 个**模块的枚举守卫：
`Server`(52)、`CICD`(47)、`Task`(45)、`TestCase`(44)、`Billing`(40)、`Requirement`(38)、
`Notification`(34)、`Monitor`(34)、`Project`(31)、`Log`(28)、**`Database`(27)**、
`Organization`(15)、`IAM`(15)、`Audit`(15)、`System`(13)。

**未补 7 个（合计 99 条唯一命名 `CHECK`）**：

| 模块 | 编号 | 命名 CHECK |
|---|---|---|
| `Nexora_Deployment` | M15 | 22 |
| `Nexora_AI` | M22 | 18 |
| `Nexora_Resource` | M11 | 14 |
| `Nexora_Storage` | M19 | 13 |
| `Nexora_Report` | M18 | 12 |
| `Nexora_Artifact` | M16 | 12 |
| `Nexora_Tenant` | M01 | 8 |

下一站建议 **M15 Deployment（22 条）** 或 **M22 AI（18 条）**。

### 一百四十、M12 监控枚举守卫：计数断言抓不到「换了哪一列」（2026-10-30）

#### 改动

- 新增 `Nexora_Monitor/src/test/java/com/nexora/monitor/domain/model/MonitorEnumConsistencyTest.java`（**21 项**）。
- `docs/modules/Nexora_Monitor/09-test-plan.md` 新增 §6.1（21 项表 + 空桶单向复盘 + 四分支穷举 + 单侧登记 + 变异表 + 假绿复盘）。
- 本模块 **34 条唯一命名 `CHECK`** 逐条被引用（`grep` 反向核过）。

#### 最值钱：`ck_rollup_empty_bucket` 是**单向**的（设计稿原稿写反了）

`03-database-design` 原稿写成**双向等值** `(sample_count = 0) = (三个值全 NULL)`，
它会禁掉 **「采了 3 次但一次也没读到」** 这个**合法**状态 —— 而那正是
**「采不到」与「心跳没跑」唯一的区别**（本模块最重要的一条：**未知 ≠ 否**）。
迁移写成单向 `sample_count > 0 OR 三个值全 NULL`。

用例 3 三条断言缺一不可：① 库层块**不含** `sample_count = 0`；② `MetricBucket(0,null,null,null,3)`
**被接受**；③ `MetricBucket(0,1,null,null,0)` 被拒。只测第 ③ 条时，改回双向**照样全绿**（变异 1）。

#### 第二：桶对齐必须用 `epoch` 取模

`extract(minute/hour …)` 被 PG 标 `IMMUTABLE`（`CHECK` 不拒绝它），但结果**依赖会话时区** ⇒
同一行「从一个连接插得进去、从另一个连接插不进去」，而两边都不报「约束有问题」。
用例 1 断言块里只有 `extract(epoch …)`、三个档位的模数分别等于 `Granularity.seconds()`。

#### 第三：四分支穷举 + 真实状态机

`ck_alert_state_shape` 四分支 → `Clause(required, forbidden)` → 穷举 `2^3`，断言放行数
**恰好 `2^可选列数`**（OK/PENDING/FIRING 各 1，**RESOLVED 2**：它刻意不约束 `first_breach_at`）
→ 再走真实 `transitionTo` 把告警驱到四态，断言产出行落在放行集合里，最后断言回 OK 时三个时刻全清空。

> ⚠️ 我在这里写错过一次：先断言「合法边 **7** 条」，实际 **8** 条
> （2 条自反 + 6 条跨状态）。穷举断言同时验证了「代码」与「我记忆里的规则」。

#### ★ 首轮 20/21：一条假绿，暴露「计数断言」的盲区

变异 9 把 `ck_rule_source_fields` 的 METRIC 分支从 `probe_id IS NULL` 改成 `IS NOT NULL`
（即「两种字段都填」被允许）—— **全绿**：

- 放行组合数仍是 **1**（`2^0`），**计数断言看不出「必填列换了一个」**；
- 领域层的字段集合是写死的常量断言，与解析出的子句**没有交叉**。

修法：把领域层**真实产出**的字段集合与解析出的子句比对（`assertRuleAccepted`：
`present ⊇ required` 且 `present ∩ forbidden = ∅`）。修好后变异 9 与**反向对照** 22
（PROBE 分支不再要求 `probe_id`）各 1 红。

> **判据：计数类断言只能发现「放行的数量变了」，发现不了「换了哪一列」。**
> 形状约束的守卫必须**两侧对齐**：库层解析出的子句 ↔ 领域层真实产出的那一行。

#### 四处「库层管不了」或**刻意单侧**（如实登记）

| 事 | 为什么库层管不了 | 落点 |
|---|---|---|
| `channels` 元素**去重** | PG 不许在 `CHECK` 里写子查询 | `AlertRule.normalizeChannels`（用例 13 反向断言） |
| `dimension` 与 `metric_kind` 的「该有就有」 | `''` 是合法值 | `MetricRollup#dimensionMatchesKind`（用例 6） |
| `consecutive_breaches` 是**持久证据** | 不能由当前状态推出 | 领域层读写（用例 15/18） |
| 沉默期上限 **10080** 分钟 | 库层只有 `>= 0` | `Alert.MAX_SILENCE_MINUTES`（用例 14 反向断言库层无上限） |

#### 验证

- `MonitorEnumConsistencyTest`：**21 条 / 0 失败**。
- `Nexora_Monitor` 全量单测：**192 条 / 0 失败**；16 份 XML / **192 个 `testcase` 元素**（与 console 一致）。
- 变异 **22 次，22 红**（首轮 20/21，变异 9 修断言后转红；另补反向对照 22）。
- 22 次变异全部定向还原，`src/main` 与 `V1200` diff 为空。未跑集成组（改动只有单元测试）。
- 解析陷阱：`ck_alert_state` / `ck_alert_state_shape`、`ck_rule_source` / `ck_rule_source_fields`
  两组**前缀重叠**（`_` 是词字符 ⇒ `\b` 不误命中）；多分支按 `\s+OR\s+\(` 切（不能按 `\nOR `，
  缩进不固定）；本模块有**两种拒绝异常**（聚合 `NexoraException` / record `IllegalArgumentException`），
  `accepts()` 两者都算拒绝但**其他异常必须冒出来**，否则 NPE 被吞成「拒绝」= 假绿。

#### 未做（**⚠️ 本段清单已被第一百四十一轮取代，见那一节的表**）

本轮补完 **M12 Monitor**。已做 **14 个**模块的枚举守卫：
`Server`(52)、`CICD`(47)、`Task`(45)、`TestCase`(44)、`Billing`(40)、`Requirement`(38)、
`Notification`(34)、**`Monitor`(34)**、`Project`(31)、`Log`(28)、`Organization`(15)、`IAM`(15)、
`Audit`(15)、`System`(13)。

**未补 8 个（合计 126 条唯一命名 `CHECK`）**：

| 模块 | 编号 | 命名 CHECK |
|---|---|---|
| `Nexora_Database` | M17 | 27 |
| `Nexora_Deployment` | M15 | 22 |
| `Nexora_AI` | M22 | 18 |
| `Nexora_Resource` | M11 | 14 |
| `Nexora_Storage` | M19 | 13 |
| `Nexora_Report` | M18 | 12 |
| `Nexora_Artifact` | M16 | 12 |
| `Nexora_Tenant` | M01 | 8 |

下一站建议 **M17 Database（27 条）** 或 **M15 Deployment（22 条）**；
`Nexora_Tenant`(8) / `Nexora_Artifact`(12) / `Nexora_Report`(12) 风险最低，可放最后。

### 一百三十九、M20 通知枚举守卫：`V2000` 的「渠道非空」对空数组**完全不生效**（2026-10-30）

#### 改动

- 新增 `Nexora_Notification/src/test/java/com/nexora/notification/domain/model/NotificationEnumConsistencyTest.java`（**18 项**）。
- `docs/modules/Nexora_Notification/09-test-plan.md` 新增 §6.1（18 项对照表 + `V2001` 复盘 + 双条件穷举 + 四处单侧登记 + 变异表 + 解析陷阱）。
- 本模块 **34 条唯一命名 `CHECK`** 逐条被引用（`grep` 反向核过，没有漏网）。

#### 最值钱：`array_length` 对空数组返回 `NULL`，而 `CHECK` 把 `NULL` 当通过

`V2000` 写的是 `CHECK (array_length(channels, 1) >= 1)`。PostgreSQL 的 `array_length`
对**空数组**返回 **`NULL`**（不是 `0`），而 **`CHECK` 只在表达式为 `FALSE` 时才判违反** ——
`NULL` 是「未知」，**视为通过**。于是「启用了但一个渠道都没有」的工作流能建出来，
通知**静默地发不出去**：没有投递行、没有报错、也没有任何告警。

`V2001` 换成 `cardinality(channels) >= 1`（对空数组返回 `0`）。用例 6 因此断言
该约束名在迁移里**有两次定义**、**第一次**用 `array_length`、**最后一次**用 `cardinality`
且**不含** `array_length` —— 只取一次定义会拿到没修好的那一版。

> ⚠️ 另一条 `channels <@ ARRAY['EMAIL',...]` **也拦不住空数组**：空集是任何集合的子集。
> 判据：**任何用聚合函数结果做 `CHECK` 的写法，都要先问「它对空输入返回什么」**。

#### 第二值钱：双条件由两条**逆否**约束拼出来

`status <> 'DELIVERED' OR delivered_at IS NOT NULL` 与 `status = 'DELIVERED' OR delivered_at IS NULL`
合起来才是「有值 ⟺ 已送达」。少任何一条都能写进「已送达却没时刻」或「待投递却有时刻」。
用例 4 穷举 `4 状态 × 2 时刻`，断言 `库层放行 == (hasDeliveredAt == (status == DELIVERED))`，
再走**真实状态机**（`claim`/`succeed`/`fail`）验证产出行落在放行集合里。
**每条约束单独看只谈一个状态，没有一条能单独保证双条件** —— 只测其中一条等于没测。

#### 第三：三条正则必须与 `CodePatterns` **逐字相同**（`contains` 证明不了）

`CodePatterns` 的 javadoc 声称库层用的是「逐字相同」的正则，因此断言写成
`isEqualTo("^" + CodePatterns.DOTTED + "$")`。用 `contains(SEGMENT)` 的话，把点分正则的
`(\.段)+$` 改成 `(\.段)*$`（允许单段）**仍然绿** —— 而那正是「模板码 `task` 能建、
事件码 `task` 建不了」的漂移。15 个探针逐条断言「领域层接受 == 库层正则接受」。

#### 四处「库层管不了」或**刻意单侧**（如实登记）

| 事 | 为什么库层管不了 | 落点 |
|---|---|---|
| 渠道数组**元素去重** | PG 不许在 `CHECK` 里写子查询 | 领域层去重；用例 7 是**单侧**，并反向断言「库层若开始去重就改双向」 |
| 工作流**收件人非空** | 加 `CHECK` 会让**既有部署**迁移失败，或静默停用已交付能力 | `V2002` **只在注释里登记**；用例 18 断言约束名不存在 + 迁移里有登记 |
| Provider 不得配 `IN_APP`、`WEBHOOK` 必须 https | 库层 `channel` 是**四渠道通用枚举**（同一枚举服务三张表） | 领域层更严 = **400**（用例 12 显式钉住方向） |
| jsonb「存在键」运算**大小写敏感** | 库层没法表达「归一后比较」 | 领域层归一 = 更严（用例 9 第二段） |

#### 验证

- `NotificationEnumConsistencyTest`：**18 条 / 0 失败**。
- `Nexora_Notification` 全量单测：**319 条 / 0 失败**；23 份 XML / **319 个 `testcase` 元素**（与 console 一致）。
- 变异 **19 次，19 红**（`V2001` 改回 `array_length`、双条件断一条、渠道/禁词清单各少一个、
  三条正则各改坏一处、`jsonb` 形状改 `array`、`!~` 改 `~`、4000→2000、`FAILED` 只要求试过 1 次、
  `V2002` 补上非空、`FORBIDDEN_KEYS` 少 `token`、长度 256→128、`requiresProvider` 取反、
  `claim` 不递增、`requireSuppressedCount` 放过负数、`succeed` 不写时刻）。
- 首轮 **17/19**：变异 3 与 5 用 `\n` 拼多行源码，而迁移文件是 **CRLF** ⇒ 命中 0 次，
  脚本按「**变异未生效**」退出。补成 `\r\n` 后各 1 红。
  **判据：变异脚本必须把「未生效」与「全绿」分开报** —— 否则一次拼错的行尾会让整轮结论
  看起来是「这两条规则测不到」，从而去改本来没问题的测试。
  顺带纠正：`git` 的「`LF` will be replaced by `CRLF`」warning **不代表工作区现在是 `LF`**，
  判据用 `b'\r\n' in bytes` 实测。
- 变异脚本改为 **python + `cmd /c mvnw.cmd`**：本机 `bash` 指向 WSL，被安全策略拦（`wsl.exe` 在黑名单里），
  `subprocess` 调 `bash` 直接失败。批量变异仍**后台跑**，结束必查 `git diff --stat -- src/main`。
- 19 次变异全部定向还原，`src/main` 与三个迁移文件 diff 为空。未跑集成组（改动只有单元测试）。

#### 未做（**⚠️ 本段清单已被第一百四十轮取代，见那一节的表**）

本轮补完 **M20 Notification**。已做 **13 个**模块的枚举守卫：
`Server`(52)、`CICD`(47)、`Task`(45)、`TestCase`(44)、`Billing`(40)、`Requirement`(38)、
**`Notification`(34)**、`Project`(31)、`Log`(28)、`Organization`(15)、`IAM`(15)、`Audit`(15)、`System`(13)。

> ⚠️ **口径更正**：此前把 Notification 记成 35 条，实际是 **34 条唯一命名 `CHECK`** ——
> 旧数把 `ck_notification_workflow_channels_not_empty`（被 `V2001` `DROP` 后重建）算了两次。
> 数 `CHECK` 时要去重，否则「多一条」会让人以为有守卫没写。

**未补 9 个（合计 160 条命名 `CHECK`）**：

| 模块 | 编号 | 命名 CHECK |
|---|---|---|
| `Nexora_Monitor` | M12 | 34 |
| `Nexora_Database` | M17 | 27 |
| `Nexora_Deployment` | M15 | 22 |
| `Nexora_AI` | M22 | 18 |
| `Nexora_Resource` | M11 | 14 |
| `Nexora_Storage` | M19 | 13 |
| `Nexora_Report` | M18 | 12 |
| `Nexora_Artifact` | M16 | 12 |
| `Nexora_Tenant` | M01 | 8 |

下一站建议 **M12 Monitor（34 条）** 或 **M17 Database（27 条）**；
`Nexora_Tenant`(8) / `Nexora_Artifact`(12) / `Nexora_Report`(12) 风险最低，可放最后。

### 一百三十八、M14 CI/CD 枚举守卫：五态矩阵穷举 + 两处假绿暴露的探针缺口（2026-10-30）

#### 改动

- 新增 `Nexora_CICD/src/test/.../domain/model/CiEnumConsistencyTest.java`（**21 项**）。
- `docs/modules/Nexora_CICD/09-test-plan.md` 新增 §6.1（21 项对照表 + 五态矩阵 + 三处「库层管不了」+ 变异表 + 两处假绿复盘）。

#### 为什么这组最值钱：`ck_ci_run_status_shape` 是本模块唯一的跨三列条件约束

`started_at` / `finished_at` / `failed_step_name` 的「必有 / 必空」按 `status` 分成五条分支。
漂移的后果**不是报错**——少一条 `IS NULL` 会让「成功的 run 带着失败步名」这种矛盾行能写进去，
而界面照常渲染、告警照常发。

用例 5 的做法：解析成 `Clause(required, forbidden)` → 穷举 `2^3 = 8` 种组合 →
断言每种状态放行的组合数**恰好 `2^可选列数`**（PENDING/RUNNING/SUCCEEDED/FAILED 各 1、
**CANCELLED 2**）→ 再走**真实状态机**（不是 `restore`，它不校验形状）把 run 驱到每个状态，
断言产出的非空列落在放行集合里。

> **我自己在这里写错过一次**：以为 `PENDING → CANCELLED` 是「两个时间都没有」，
> 但 `markCancelled` 会置 `finishedAt`，库层也要求 `finished_at IS NOT NULL`。
> **「可空」的是 `started_at`**（未启动前可取消）。穷举断言把它抓出来了。

#### ★ 一条交叉断言：`isActive()` 必须与并发闸门同谓词

`uk_ci_run_active` 是「同一 pipeline 至多一个活跃 run」的**库层**闸门，`isActive()` 是
**应用层**的同一概念。两者分叉 = 闸门漏或误拒。用例 3 因此把索引的 `WHERE status IN (...)`
解析出来与 `isActive()` 的集合**直接比较**——这条断言在本轮变异 17 里生效。

#### ★ `CronExpression` 的 `@JsonValue` 是刻意的

单值 record 默认序列化成 `{"value": ...}`，进 `triggers` jsonb 会变成
`{"schedule":{"cron":{"value":"0 2 * * *"}}}`，而 `04` §3.1 的目标形状是裸字符串。
去掉 `@JsonValue` **不会编译报错**，只会让前端与 `TriggerService` 读不到 cron。
用例 15 同时断言序列化形状与**读回相等**（`@JsonCreator` 配对）。

#### ⚠️ 首轮 16/18：两处假绿暴露了探针缺口（**本轮最有价值的自我修正**）

| 变异 | 首轮 | 为什么没红 | 修法 |
|---|---|---|---|
| 8 checkout 键名允许小写开头 | **0 红** | 探针 `"git_token"` **整串**都含小写，把首字符规则从 `[A-Z]` 放宽到 `[A-Za-z]` 也过不了——测不出这条规则 | 补 `"aTOKEN"`（首字符小写、其余合法） |
| 10 `CiPipeline` YAML 上限 65536→32768 | **0 红** | 只测了「超限被拒」；接受侧没测，而边界用例用的是 `PipelineRevision` 的**另一个** 65536 常量 | 补 `填充到(limit)` 必须被接受 |

> **判据：探针必须打在「这条规则」上，而不是「这条规则的邻近现象」上。**
> `"git_token"` 违反的是「只能含大写/数字/下划线」，不是「首字符必须大写」——
> 用它测首字符规则，两条规则会互相掩护。
> 这与 M10 变异 9（`HostAddress` 只测超限、没测恰好等于上限）是**同一族**：
> **边界的接受侧不测，收窄永远全绿。**

#### ⚠️ 一条运维教训：批量变异必须后台跑

前台跑 18 次变异被 900s 超时杀掉，**留下两处未还原的变异文件**
（`CiShapes` 的 4096→2048、`V1400` 的 `^v[0-9]+:`→`^v[0-9]*:`），
导致下一批变异里「密文前缀」用例**每条都红**——看起来像测试坏了，实际是环境脏了。
另：`re.subn` 替换**全部**匹配，`V1400` 注释里也写着 `'^v[0-9]+:'`，一并被改。
**结论：批量变异一律后台跑，结束必查 `git diff --stat -- src/main`。**

#### 验证

- 变异 **18 次，18 红**（16 次首轮即红 + 2 次修探针后转红；4 次是迁移变异）。
- `Nexora_CICD` **117 条** / 0 失败（96 + 新增 21）；9 份 XML / **117 个 `testcase` 元素**（与 console 一致）。
- 全部变异已定向还原，`src/main` 的 `git diff --stat` 为空（含 `V1400` 的字节级还原）。
- 未跑集成组（改动只有单元测试）。

#### 如实登记（未改代码）

- **单侧守卫**：`ci_run_log.step_name` 没有 CHECK ⇒「`RUN_META` 必空 / `STEP_*` 必填」只在
  领域层（`RunLogKind#requiresStepName` + `RunLogSegment` 构造器，用例 18 穷举 4 kind × 3 形态）。
- **库层表达不了**：「同键的 variable 与 secret 不能并存」（`CI_SECRET_KEY_CONFLICT`）跨两张表。
- **五个聚合不校验 `tenantId`**：它来自租户上下文、请求体里没有它，因此 `0` 不可达；
  库层 `tenant_id > 0` 是兜底。只有两个 append-only 记录（`PipelineRevision` / `RunLogSegment`）
  在领域层校验（它们由服务直接构造）。用例 21 用 `doesNotThrowAnyException` 钉住现状。
- **刻意不对称（方向安全）**：`btrim` 只去空格 ⇒ `"\t"` 库层放行、领域（`isBlank`）拒绝 = 400；
  `Character.isWhitespace` 含 Unicode 空白而库层 `\s` 只含 ASCII；`char_length` 数字符而
  Java `length()` 数 UTF-16 单元（含 emoji 时领域更严）。

### 一百三十七、M10 服务器枚举守卫：`V1003` 是一个「守卫本该拦住」的真实事故（2026-10-30）

#### 改动

- 新增 `Nexora_Server/src/test/.../domain/model/ServerEnumConsistencyTest.java`（**18 项**）。
- `docs/modules/Nexora_Server/09-test-plan.md` 新增 §2.4.1（18 项对照表 + `V1003` 事故复盘 + 三处解析陷阱 + 变异表）。

#### 为什么这组最值钱：`V1003` 修的是一个「凭据功能从交付起就是坏的」缺陷

`V1000` 把密文前缀写成 `CHECK (encrypted_secret LIKE 'v%:')`。PostgreSQL 的 `LIKE`
是**整串匹配**，因此它的语义是「以 `v` 开头**且以 `:` 结尾**」——而真实密文 `v1:<base64>`
末尾是 base64 字符，**永远不满足**。后果是**任何凭据都插不进去**：创建、轮换、
以及所有依赖凭据的功能全部在第一次写库时报约束违反。

它编译通过、迁移通过、读代码也像对的。**当时没有任何一条测试会红。**
`V1003` 把它改成 `~ '^v[0-9]+:'`（`~` 是包含匹配，但正则自带 `^` 锚点，等价于前缀匹配）。

用例 5 `密文前缀与密钥格式一致` 做三件事：

1. 断言取到的是 `V1003` **重建后**的定义（`doesNotContain("LIKE")`、`contains("^v[0-9]+:")`）；
2. 把 `SecretFormat.encode` 的**真实产物**拿去与库层正则比对（`find()` 而非 `matches()`）；
3. **额外证明旧写法会拒绝它**——`assertThat(ciphertext.endsWith(":")).isFalse()`。

第 3 条把 `V1003` 的成因钉死：日后若有人把判定改回 `LIKE`，这条会明确指出「真实密文末尾不是冒号」。

#### ★ 三处解析陷阱，本模块**全部踩到**

| 陷阱 | 现象 | 解法 |
|---|---|---|
| 同一约束定义多次 | `V1003` `DROP` 后重建 `ck_server_credential_secret_prefix` | 按版本顺序扫**全部**迁移，取**最后一次**定义 |
| 约束名**前缀重叠** | `ck_server_port_range` 是 `ck_server_port_range_...` 的前缀 | 词边界 `CONSTRAINT\s+<name>\b` |
| `DROP` / `COMMENT ON` 干扰 | `V1003` 两者都有，「最后一次出现」落到 `COMMENT ON CONSTRAINT` 上，块里根本没有 `CHECK` | 负向断言 `(?<!ON\s)(?<!DROP\s)CONSTRAINT\s+<name>\b` |

第三个是**本轮新发现的**：前两个解法叠加后仍会失败，因为 `COMMENT ON CONSTRAINT <name>`
里同样有 `CONSTRAINT <name>`，且它出现在 `ADD CONSTRAINT` **之后**。

#### ★ 同名约束落在两张表

`ck_server_port_range` 在 `infra.server` 与 `infra.server_port` 各定义一次。取「最后一次」
只能看到后者，于是「服务器端口」与「监听端口」可能用两套范围而**没有任何测试会红**。
用例 7 用 `blocks()` 取**全部**并逐块断言都含 `port BETWEEN 1 AND 65535`。

> ⚠️ **不能直接比两块原始文本**：块会一直截到下一个 `CONSTRAINT `，第二块会带上后面
> 一大段注释，两段必然不等。比**判定本身**才对。

#### ★ 边界必须两侧都测（本轮最有价值的自我修正）

用例 11 第一版只测了「超限被拒」。变异把 `HostAddress.MAX_LENGTH` 从 253 **收窄**到 250，
**仍然全绿**——而那是「合法输入被 400」的反向漂移，与放宽一样是缺陷。
修正为两侧都测（`点分主机名(limit)` 必须被接受、`点分主机名(limit+1)` 必须被拒）。

补的辅助方法本身也有坑：不能用 `"a".repeat(253)`，那是**单个 253 字符的标签**，
违反「标签 ≤ 63」，会因**另一个原因**被拒绝，把长度边界测成假绿。
`点分主机名()` 按 63 分段拼接，保证「唯一失败原因就是总长度」。

#### 刻意不对称，方向写明

- `ck_metric_proc_running_le_total` 是**库层独有**的跨列约束，领域层**故意不补**。
  它的存在意义就是「解析器把两个字段取反时大声报错」；领域层补一条会把这种
  解析器缺陷**静默吞掉**（恰好是本轮在 M06/M13 反复遇到的「假绿」形态）。
- 分组名 64 **只有 DTO 拦**（聚合层用 `ServerName`，上限 128）。用例 10 把
  **DTO 注解的 max 与库层 CHECK 的数字**对齐，并**反向断言**「聚合层构造 65 字符分组名
  不抛」——若哪天有人给聚合层补了校验，这条会红，提示把断言改成「抛」。
- 三个 jsonb 列必须是**数组**（`ck_metric_{disk,io,net}_is_array`）：它们是跨模块契约，
  M12 要 `jsonb_array_elements` 展开。写成对象**不会报错**，只会让 M12 静默返回空数组。
  用例 16 拿 `HostMetricsParser.parse` 的真实产物序列化后断言 `readTree(...).isArray()`。

#### 验证

- 变异 **12 次，12 红**（含一处 `Nexora_Core` 侧变异，`-pl` 必须写成
  `Nexora_Core,modules/Nexora_Server`，否则用的是本地仓库里的旧 jar）：

  | # | 变异 | 红 |
  |---|---|---|
  | 1 | `CredentialType.requiresFingerprint` 指向 `PASSWORD` | 2 |
  | 2 | `CredentialStatus.isTerminal` 指向 `ACTIVE` | 1 |
  | 3 | `ServerEnvironment.isProduction` 取反 | 1 |
  | 4 | `OnlineStatus.isProbed` 指向 `UNKNOWN` | 1 |
  | 5 | `SecretFormat` 不再校验版本号是数字（**Core 侧**） | 1 |
  | 6 | `SshUser` 不再拒绝 `-` 前缀 | 1 |
  | 7 | `SshPort` 上界 65535→65534 | 1 |
  | 8 | `ServerTag` 颜色只收 `#RRGGBB` | 1 |
  | 9 | `HostAddress` 长度 253→250 | 1（**修测试前是 0**） |
  | 10 | `CommandText` 哈希只算 31 字节 | 1 |
  | 11 | `V1003` 版本号 `+`→`*`（允许零位数字） | 1 |
  | 12 | `V1004` 的 disk 数组形状改成 object | 1 |

- 变异 10 的教训：第一版写成 `Character.toUpperCase(Character.forDigit(...))`，
  **括号配对被破坏导致编译失败**——「变异编译不过」≠「测试报红」，会被误读成通过。
  改写为 `Arrays.copyOf(hash, 31)`（哈希只算 31 字节 → 62 位十六进制），
  才是「静默产出错误长度」的缺陷机制。
- `Nexora_Server` **193 条** / 0 失败（175 + 新增 18）；16 份 XML / **193 个 `testcase` 元素**（与 console 一致）。
- 全部变异已定向还原，`src/main` 的 `git diff --stat` 为空（含 `Nexora_Core` 与两个迁移文件的字节级还原）。
- 未跑集成组（改动只有单元测试）。

#### 未做（**⚠️ 本段清单已被第一百三十九轮取代，见那一节的表**）

本轮补完 **M10 Server**。**用「实际有没有守卫测试」重新核了一遍**（此前几轮的清单是按
`CHECK` 数量排的，没核「这个模块是不是已经有守卫」）：

```bash
find backend -name "*EnumConsistencyTest.java"          # 已有 12 个
grep -c "CONSTRAINT ck_\w* CHECK" 各模块迁移/*.sql       # 各模块的命名 CHECK 数
```

**已有守卫的 12 个模块**（按 `CHECK` 数降序）：
`Server`(52)、`CICD`(47)、`Task`(45)、`TestCase`(44)、`Billing`(40)、`Requirement`(38)、
`Project`(31)、`Log`(28)、`Organization`(15)、`IAM`(15)、`Audit`(15)、`System`(13)。

**未补的 10 个模块（合计 195 条命名 `CHECK`）**：

| 模块 | 编号 | 命名 CHECK |
|---|---|---|
| `Nexora_Notification` | M20 | 35 |
| `Nexora_Monitor` | M12 | 34 |
| `Nexora_Database` | M17 | 27 |
| `Nexora_Deployment` | M15 | 22 |
| `Nexora_AI` | M22 | 18 |
| `Nexora_Resource` | M11 | 14 |
| `Nexora_Storage` | M19 | 13 |
| `Nexora_Report` | M18 | 12 |
| `Nexora_Artifact` | M16 | 12 |
| `Nexora_Tenant` | M01 | 8 |

> ⚠️ **旧清单有一处事实错误**（已在第一百三十七轮改正）：此前把 `Nexora_Task`(45) 列为「未补」，
> 但 `TaskEnumConsistencyTest` **早已存在**。判据错在「按 `CHECK` 数排优先级」时把
> 「数量多」当成了「没做过」——`find` 一下就知道。这正是「关键词/统计未命中 ≠ 缺功能」。

下一站建议 **M20 Notification（35 条）** 或 **M12 Monitor（34 条）**；
`Nexora_Tenant`(8) / `Nexora_Artifact`(12) / `Nexora_Report`(12) 风险最低，可放最后。

> ⚠️ **编号自查（2026-10-30，本轮发现并改正）**：此前若干轮把「CI/CD = M16」「Billing = M15」
> 记错了。以实施文档 §9 的表为准：**M14 CI/CD、M15 Deployment、M16 Artifact、M17 Database、
> M18 Report、M19 Storage、M20 Notification、M21 Billing、M22 AI、M23 Plugin**。
> 各模块 `09-test-plan.md` 的首行标题与之一致（已逐个核对 23 份）。

### 一百三十六、M13 日志枚举守卫：三条「形状」约束的漂移不报错（2026-10-30）

#### 改动

- 新增 `Nexora_Log/src/test/.../domain/model/LogEnumConsistencyTest.java`（**15 项**，编号 G1–G15）。
- `docs/modules/Nexora_Log/09-test-plan.md` 新增 §6.1（G1–G15 + 变异表 + 前缀重叠坑 + 两处「不编假守卫」+ 三处观察）。

#### 为什么这组值得写

V1300 有**三条「形状」约束**，漂移的后果**不是报错**：
`ck_log_source_shape` 漂了表现为「采回来的东西不对」，`ck_log_rule_shape` 漂了表现为
「规则永远不响」或「每轮都命中」。没有异常、没有日志、没有状态码。

最值钱的一条（G5）：把 `ck_log_source_shape` 解析成「每个 kind 恰好一个非空列」，
再穷举 `3 kind × 8 个子集 = 24 组合`，与 `LogSource.requireShape` 逐一比对。
「两个都填」与「都不填」是最危险的两类，且它们**都不报错**。

G11 换了个口径：不比「原始入参」，而比**领域层决定写入的值**——
因为 `requirePatternShape` 会把空白 pattern 归一成 `null`，拿原始入参比会得到假红。

#### ★ 本轮新踩到的解析坑：约束名**前缀重叠**

`ck_log_alert_state` 是 `ck_log_alert_state_shape` 的**前缀**。原先的
`sql.lastIndexOf("CONSTRAINT " + name)` 会取到**后者**，于是守卫对着「形状约束」去找
`IN (...)`，报出「解析器需要更新」——一个**指向错误方向**的失败（看起来像解析器坏了，
实际是取错了约束）。修法：约束名按**词边界**匹配（`CONSTRAINT\s+<name>\b`）再取最后一次。

> 这与 M05 的「同名约束定义两次」是**两个不同的坑**：那个靠「取最后一次」解决，
> 这个靠「词边界」解决。凡是 `_shape` / `_format` / `_length` 后缀族都要防后者。

#### 验证

- 变异 14 次，**14 红**：`requireShape` 的 DOCKER 分支放宽、单元名/容器名长度收窄、
  日志路径不再扫控制字符、采集间隔下限 30→15、`markSuccess` 不清 `lastFailureKind`、
  `VOLUME` 允许带 pattern、阈值上限减半、渠道不再拒绝重复、`resolve` 不记 `resolvedAt`、
  `enterFiring` 不清 `resolvedAt`、`ConditionKind` 多加 `INFO`、
  **迁移** `V1300` 删 `'CRITICAL'`、**迁移** `V1300` 间隔下限改 60。
- 两条变异各红 2 条（`resolve` → G14+G15；`ConditionKind` → G2+G11），其余 13 条保持绿。
- `Nexora_Log` **73 条** / 0 失败（58 + 新增 15）。
- 全部变异已定向还原，`src/main` 的 `git diff --stat` 为空（含两个迁移文件的字节级还原）。
- 未跑集成组（改动只有单元测试）。

#### 如实登记（未改代码）

- **不编假守卫**：`channels` 元素不重复（库层管不了，领域构造器是唯一防线，G13 已覆盖）；
  `last_failure_kind` 取值集合（库层只有 `varchar(32)`，**没有可比对象**，不写「自己跟自己比」的空转用例）。
- **三处观察**：`SourceCursor` 构造器不校验双向失败形状（调用方要么走 `markSuccess`/`markFailure`，
  要么走 `restore` 只读已满足约束的行）；`markFailure(null, …)` 会写出矛盾组合（5 个调用点全传
  `LogFailureKind.name()`，加 `requireNonNull` 属推测性防御）；`LogPath` 用 `String.length()`
  （UTF-16 单元）而库层 `length()` 数**字符**，含 emoji 时领域层**更严**（400 而非 500），方向安全。

#### 未做（**⚠️ 本段清单已被第一百三十七轮取代，见那一节的表**）

本轮（一百三十五 / 一百三十六）补完 **M06 Project** 与 **M13 Log**，
连同此前已完成的 M02 / M03 / M04 / M05 / M21，共 **7 个模块**已有枚举守卫。

> ⚠️ 本段当时按「`CHECK` 数量」排的清单**有一处事实错误**：把 `Nexora_Task`(45)
> 列为未补，而 `TaskEnumConsistencyTest` 早已存在。**准确清单见第一百三十七轮。**

### 一百三十五、M06 项目枚举守卫：`~` 是包含匹配，`matches()` 是整串匹配（2026-10-30）

#### 改动

- 新增 `Nexora_Project/src/test/.../domain/model/ProjectEnumConsistencyTest.java`（**16 项**）。
- `docs/modules/Nexora_Project/09-test-plan.md` 新增 §2.7（用例 82–97 + 变异表 + 两个判据坑）。

#### 覆盖的六条「同一规则两处表达」

项目编码 / 标签编码（与项目编码**大小写相反**）/ 标签颜色 / 文档链接协议白名单 /
三条「状态 ⇔ 时间戳」双向条件（归档、迭代关闭、里程碑完成、成员离开）/
成员离开原因的**豁免式**约束（`ACTIVE` 时豁免 `left_reason`）。

两条额外的结构性断言：
- `ProjectRole` 的**等级两两不同**——新增一个与既有角色同级的角色，
  「至少负责人」会把它一起放行（越权）且不报错；
- `CycleStatus` 的**终态集合**必须等于 `ck_project_cycle_closed_consistency` 放行的状态，
  否则「关闭」与「终态」是两件事。

#### ★ 本轮新踩到的判据坑

`ck_project_doc_link_url_scheme` 写的是 `~* '^https?://'`，**没有结尾 `$`**。
PostgreSQL 的 `~` 是**包含匹配**（search），对应 Java 的 `find()`；用 `matches()`
会把 `http://example.com/a` 判成「库层拒绝」，**结论正好相反**。
其余约束的正则都自带 `^...$`，两种调用等价——所以这个坑只在「前缀白名单」这类正则上暴露。

第二个坑：**探针等价必须先扣掉归一**。`ProjectCode` / `LabelColor` 构造时归一
（去空白 + 转大写），库层看到的是归一后的值。把 `"nex"` 放进探针列表会得到假红。
归一本身用另一条断言单独钉住。

#### 验证

- 变异 16 次，**16 红**（14 处领域层 + 2 处迁移）：
  四条正则/白名单各一处、`readOnly()` 与 `terminal()` 指错状态、两处双向条件取反、
  `ProjectRole` 等级撞车、里程碑 `reopen` 改成拒绝、`ViewLayout` 多加 `GANTT`、
  离开原因校验反向、`DepartmentRef` 不再拒绝空白路径、排序校验方向取反、
  **迁移** `V602` 删 `'TABLE'`、**迁移** `V600` 删 `'DISABLED'`。
- 三处变异各红 2 条（`readOnly` / `terminal` / 离开原因），其余 14 条保持绿。
- `Nexora_Project` **173 条** / 0 失败（157 + 新增 16）。
- 全部变异已定向还原，`src/main` 的 `git diff --stat` 为空（含两个迁移文件的字节级还原）。
- 未跑集成组（改动只有单元测试）。

#### 如实登记（未改代码）

标签表的 `sort_order >= 0` **只有领域层校验**（库层无对应 `CONSTRAINT`），
方向安全（400 而不是 500）；用例显式断言「迁移里确实没有这条约束」，
以免将来有人误以为它是双向的。

### 一百三十四、M05 枚举守卫：脱敏掩码在 Java 与 SQL 里各写一遍（2026-10-30）

#### 改动

- 新增 `Nexora_Audit/src/test/.../domain/model/AuditEnumConsistencyTest.java`（**12 项**）。
- `09-test-plan.md` 新增 §2.7（含变异表与两个解析坑）。
- **未改任何生产代码** —— 本轮只补守卫。

#### 最值钱的一条：脱敏掩码的跨文件一致性

`SensitiveValueRedactor.MASK`（`***REDACTED***`）被嵌进 `V502` 正则的负向先行断言里。
两者一旦漂移：应用层把 `password=Abc123!` 脱敏成新掩码，库层只认旧掩码 →
**每条已正确脱敏的记录都被拒绝** → 插入失败 → 降级 → 审计被丢弃。
表现为「脱敏越有效，审计丢得越多」，且只有真实数据库能发现——这正是 `V502` 当初的由来。

用例做三件事：取到 `V502`（而不是 `V500`）的版本、把正则里的 `\*` 还原后与 `MASK`
逐字符比对、再跑一次 `redact()` 确认 `MASK` 真的是脱敏产物而不是别的常量。

#### 两个解析坑

- **又一个「同一约束定义两次」**：`ck_audit_log_detail_no_secret` 在 `V500` 定义过，
  `V502` 又 `DROP` 后重建。按文件名取会拿到旧版，**恰好测不到掩码那条**。
- **库层正则被拆成两段相邻字符串字面量**（PostgreSQL 会拼接）：
  ```sql
  OR detail !~* '\m(password|...|credential)'
               '\s*[:=]\s*(?!\*\*\*REDACTED\*\*\*(?:\s|$))\S+'
  ```
  只取第一段会得到半条正则，掩码那条永远比不到。解析器改为「从运算符起收集全部
  相邻字面量并拼接」。这是首次遇到跨行字符串拼接，`REGEX_LITERAL` 的
  `'([^']*)'` 单次匹配不够用。

#### 三条「豁免集合」守卫

归档批次的三条约束都是豁免式写法。豁免集合多一个 = 那个状态可以跳过闸门
（`DETACHED` 却没有 `target_uri` = 数据既不在库里也不在任何地方）。
进一步断言两个豁免集合**只差 `VERIFIED` 一个**——校验和是 `VERIFIED` 的准入条件，
导出目标是 `DETACHED` 的准入条件，两道闸门不能合并也不能乱序。

#### 一条守护「刻意不对称」的守卫

库层 `ck_audit_archive_batch_partition_format` 放行 `audit_log` 与 `audit_log_default`，
而 `ArchivePartitionName` **刻意只接受** `audit_log_YYYY_MM`。`02-domain-model` 已说明这是
设计决定（库层要允许运维记录搬运过程，应用层归档流程不接受 DEFAULT 分区）。
用例把这个不对称钉住：若有人「顺手」放宽值对象，就等于允许归档 DEFAULT 分区。

#### 验证

- 变异 8 次，**8 红**：`MASK` → `***HIDDEN***`、`INVALID_VALUE` → `unknown.bad`、
  操作人判定漏掉 `ANONYMOUS`、分区名正则放宽、UA 上限 512→1024、
  `V501` 校验和豁免加 `VERIFIED`、`V501` 导出目标豁免删 `VERIFIED`、
  `V502` 去掉负向先行断言。
- 第 1–3 条（纯枚举集合）在任何变异下保持绿——分工正确。
- `Nexora_Audit` **92 条** / 0 失败（80 + 新增 12）。
- 全部变异已定向还原，`src/main` 的 `git diff` 为空（字节级）。
- 未跑集成组（改动只有单元测试）。

#### 如实登记的观察（未改代码）

`AuditArchiveBatchRepositoryImpl#toDomain` 用 `ArchivePartitionName.of(...)` 反序列化。
若运维直接用 SQL 记下 `partition_name = 'audit_log_default'` 的批次，应用层**读不出来**
（值对象拒绝它）。这是设计不对称的已知代价；处理方式应由运维走正确分区，
或另开需求放宽读取侧——**不擅自改**，因为放宽值对象会连带允许归档 DEFAULT 分区。

#### 未做

- 剩余 14 个模块的枚举守卫仍未补（已做 M02/M03/M04/M05/M15）。

### 一百三十三、M15 枚举守卫：终态集合与「一条规则五个子句」（2026-10-30）

#### 改动

- 新增 `Nexora_Billing/src/test/.../domain/model/BillingEnumConsistencyTest.java`（**16 项**）。
  `V2100` 有 40 条 `CHECK`，其中 7 个枚举、5 处正则、3 条业务规则在领域层各写了一遍。
- `09-test-plan.md` 新增 §1.4（含变异表与观察登记）。
- **未改任何生产代码** —— 本模块的规则都由构造路径维持，没有可达的 500 路径。

#### 两条值得记的手法

**① 终态要按「集合」比，而不是按单个值。**
`ck_billing_subscription_terminal` 把状态分两组：`CANCELLED`/`EXPIRED` 各自必须有对应时间戳，
其余三个两个时间戳都为空。用例同时断言三件事：库层终态组 == `isTerminal()` 的集合、
`isTerminal()` == `allowedTargets().isEmpty()`（终态 = 没有出口）、库层非终态组 == 终态集合的补集。
第三条最容易漏——漏一个状态就有一类行既不在终态组、也不受「时间戳为空」约束。
`InvoiceStatus` **没有** `isTerminal()`，直接按「没有出口」推导，不给生产代码加方法。

**② 「一条规则五个子句」要逐个机制对，不能只比一个数字。**
`ck_billing_invoice_amounts` 要求三者非负 + `discount <= subtotal` + `total = subtotal - discount`。
领域层是三段机制：`Money` 构造器拒绝负数（类型级）、`Money#minus` 减出负数即抛
（顺带保证恒等式）、`MoneyMath#total` 是唯一算法。用例逐个对上，并显式断言
「折扣 10001 > 小计 10000」被拒——否则「倒找钱」这条只是纸面约束。

#### 如实登记、未改代码的观察

`Invoice` / `Payment` / `Refund` / `Subscription` 的构造器**不校验**金额恒等式与时间戳双向条件，
只有 `copy()` 系列方法维持。与 M02 `Employee` 的区别：这里**没有可达的 500 路径**
（所有变更都经 `copy()`，`restore()` 只读库里已满足约束的行）。
按「无回归覆盖先上提 + 冻结台账 + 守卫」的纪律，不加推测性不变式，只记录：
**将来若出现批量导入或补录路径，须先补构造器校验。**

#### 验证

- 变异 10 次，**10 红**：`isTerminal()` 加 `PAST_DUE`、`PAID` 能到 `VOID`、
  币种正则放宽、`HARD_MAX_TRIAL_DAYS` 90→91、`PercentBp.FULL` 10000→9999、
  三个编码正则各收紧一位、`ck_billing_plan_currency` 改小写、`ck_billing_coupon_type` 加 `'BOGUS'`。
- 其中 8 处是领域层、2 处是迁移文件（验证 SQL 方向也活着）。
- 观察到**分工正确**：`订阅状态与库层一致` 在「`isTerminal()` 加 `PAST_DUE`」时保持绿——
  它只比枚举取值集合，与终态判定无关。
- `Nexora_Billing` **80 条** / 0 失败（64 + 新增 16）。
- 全部变异已定向还原，`src/main/java` 与 `src/main/resources` 的 `git diff` 均为空（字节级）。
- 未跑集成组（改动只有单元测试）。

#### 未做

- 剩余 15 个模块的枚举守卫仍未补（已做 M02/M03/M04/M15）。

### 一百三十二、M02 离职日期的双向条件：领域层漏了一半（2026-10-30）

#### 改动

- 新增 `Nexora_Organization/src/test/.../domain/model/OrganizationEnumConsistencyTest.java`（**10 项**）。
  覆盖 6 个状态枚举 + `ck_organization_code_format` / `ck_department_path_format` 的探针等价，
  外加 `ck_department_level` 的偏移量守卫。
- **修一个真缺口**：`Employee` 构造器补 `assertResignedAtMatchesStatus()`。
- `09-test-plan.md` 新增 §2.6。

#### 真缺口：库层是双向等价，领域层只做了一半

`V200` 的约束是

```sql
CONSTRAINT ck_employee_resigned_at
    CHECK ((status = 'RESIGNED') = (resigned_at IS NOT NULL))
```

**这是等价，不是单向蕴含**。反方向同样被强制：非离职状态不得带离职日期。
只按「离职必须有日期」理解，会漏掉一类脏数据——员工复职时忘了清 `resigned_at`，
报表里出现「在职但有离职日期」的人，这种行不会报错，只会让统计口径悄悄错掉。

领域层 `resign()` 覆盖了正向（`Objects.requireNonNull(resignedAt)`），
但**反向没有任何人管**：构造器只做 `Objects.requireNonNull` 赋值。
`rehydrate` 与将来的批量导入都经过构造器，都能造出 `ACTIVE + resignedAt != null`
的员工，然后被库层拒绝——用户拿到 **500** 而不是 400。

这与 M08 的 `estimated_hours numeric(6,2)` 是同一族：**领域层允许、库层拒绝 = 500**。
区别是那次是「容量不够」，这次是「规则只写了一半」。

#### 两次测试自身的错误（都先跑红了才发现）

- **`MaterializedPaths.depth("/1/")` 返回 0，不是 1**。我最初断言它等于库层的
  `level >= 1` 下界，跑出 `expected: 1 but was: 0`。核查后确认**代码是对的、测试是错的**：
  `depth()` 是 0 基（数边的条数），`Department.level` 是 1 基（`levelFor(null) = 1`）。
  改成断言**偏移量**（`depth("/1/") + 1 == 库层下界`）后才有意义——它盯的正是
  「有人把 level 改成直接取 depth()」这个漂移，那会让根部门变成 0 级 → 建根部门 500。
- **变异时把 `Employee` 的 javadoc 开头误删了**（`old_string` 多吃了一行），
  导致结构损坏。用 `git diff` 逐行核对后修复，再重做变异。教训：变异编辑也要回读结果。

#### 验证

- 变异 5 次，**5 红**且一一对应：`resigned` 判定改成 `resignedAt != null`（恒等式永真）、
  `OrganizationCode` `{1,31}`→`{2,31}`、`V200` 删 `'PENDING'`、
  `ck_department_level` `>= 1`→`>= 2`、`ck_department_path_format` 去掉尾斜杠。
- `Nexora_Organization` 单元 **155 条** / 0 失败（145 + 新增 10）。
- 集成组 **63 条** / 0 失败（`OrganizationApiIntegrationTest` 28、仓储 25、订阅 1、
  其余树/企业/员工/部门/团队/岗位仓储类）。**这是本轮唯一需要跑集成的一次**——
  改了领域不变式，必须证明既有数据写入路径不被破坏。
- 全部变异已定向还原，`src/main/resources` 的 `git diff` 为空（字节级）。

#### 未做

- 剩余 16 个模块的枚举守卫仍未补（已做 M03/M04/M02）。
- `DepartmentCode` / `PositionCode` / `TeamCode` / `EmployeeNo` 的
  `^[A-Za-z0-9_-]{1,32}$` 在库层**没有对应 CHECK**（只有 `varchar(32)` 管长度）。
  领域层更严，不会造成 500，因此不加守卫，仅记录。

### 一百三十一、M03/M04 枚举守卫：取「最后一次定义」才不是假绿（2026-10-30）

#### 改动

- 新增 `Nexora_IAM/src/test/.../domain/model/IamEnumConsistencyTest.java`（**10 项**）。
  覆盖 `ck_iam_user_status` / `ck_iam_role_scope` / `ck_iam_role_status` /
  `ck_iam_user_role_scope_type`（`RoleScope` 的**第二处落列**）/ `ck_iam_user_role_data_scope`，
  以及三条正则约束（`Username` / `RoleCode` / `PermissionCode`）的**探针等价**比对。
  核心一条是 `DataScopeType#requiresValue()` 的集合 == `ck_iam_user_role_scope_value` 的 `NOT IN` 列表。
- 新增 `Nexora_System/src/test/.../domain/model/SystemEnumConsistencyTest.java`（**11 项**）。
  覆盖 `MenuType` / `ConfigValueType` / `FieldType` 与六个值对象正则。
  三条跨文件规则：`requiresPermission()` ↔ `ck_sys_menu_permission_required` 的豁免类、
  `externalName()` ↔ `ck_sys_custom_field_type` 的大小写桥接、
  `SystemConfig#VAULT_PREFIX` ↔ `ck_sys_config_sensitive_not_plaintext` 的 `LIKE 'vault://%'`。
- `09-test-plan.md` 两模块各新增一节（IAM §2.7、System §2.6），含变异表与陷阱说明。
- **未改任何生产代码**（本轮两次疑似漂移核实后都是误报，见下）。

#### 核实掉的两个误报

- `UserStatus` 上一轮 grep 只见 `ACTIVE, DISABLED`，疑为缺 `LOCKED`。实际**有** `LOCKED`，
  是 grep 漏抓。不是缺陷。
- `V300` 的 `ck_iam_menu_type` 看起来正对应 M04 的 `MenuType`，实际它所在的
  `core.iam_menu` **已被 `V301` `DROP TABLE` 删除**，菜单权威来源是 `core.sys_menu`（`V400`）。
  照着写会得到**永远绿的空转守卫**。已在 IAM 测试里留一条用例把这件事钉住。

#### 本轮唯一的新方法论：同一个约束可能被定义过两次

`ck_sys_config_key_format` 在 `V401` 是 `^[a-z][a-z0-9.]{2,127}$`（不含连字符），
`V404` 又 `DROP` 后重建为 `^[a-z][a-z0-9.-]{2,127}$`。**按文件名取约束会拿到旧版**，
结论要么冤枉生产代码、要么在真漂移时仍然全绿。
测试改为按版本顺序扫全部迁移、取最后一次定义（`latestBlock` 用 `lastIndexOf` 而不是 `indexOf`，
因为同一文件里 `DROP CONSTRAINT X` 出现在 `ADD CONSTRAINT X` 之前）。

**并加了反向对照**：只改 `V401` 的旧正则 → **0 红**；改 `V404` 的生效定义 → 2 红。
只改旧定义而测试不动，才说明取到的是新版。这是本轮唯一新增的验证手法，
此前几轮的变异都是「改坏 → 报红」，没有「改坏不该生效的地方 → 保持绿」这一半。

#### 验证

- 变异 13 次：IAM 6 次（`requiresValue` 去掉 `DEPARTMENT`、三个正则各改一处、
  `V300` 删 `'LOCKED'`、`V300` 的 `ck_iam_role_scope` 删 `'PLATFORM'`）→ **6 红**；
  M04 6 次（`externalName`→`name()`、`requiresPermission`→`== BUTTON`、
  `ConfigKey` `{2,127}`→`{3,127}`、`VAULT_PREFIX`→`"vault:/"`、`V403` 删 `'multi_select'`、
  `V404` 去 `-`）→ **7 红**；另 1 次反向对照 → **0 红**。
- IAM 侧观察到**守卫独立性**：`V300` 的 `ck_iam_role_scope` 删 `'PLATFORM'` 只红
  `角色作用域` 一条，`分配作用域` 不红（它读 `ck_iam_user_role_scope_type`）。
  两条都红反而说明有一条是假的。
- `Nexora_IAM`：9 份 XML / **75 条** / 0 失败（65 + 新增 10）。
- `Nexora_System`：5 份 XML / **32 条** / 0 失败（21 + 新增 11）。
- 全部变异已**定向还原**，`git diff` 对两模块为空（字节级）。

#### 顺手发现的既有不一致（未改）

- `FieldType` 的 Javadoc 写「12 种」，实际枚举 **13 个**（`V403` 的 CHECK 也是 13 个）。
  代码与库层一致，只是文档数字过时。
- `ck_sys_module_name_format`（`module_name ~ '^[a-z][a-z0-9-]{1,63}$'`）**在领域层没有对应校验**——
  `ModuleRegistration` 只判非空。模块是代码注册的、非用户输入，风险低，未动。

#### 未做

- 剩余 18 个模块的枚举守卫仍未补（本轮完成 M03/M04 两个）。
- 未启动 Vite、浏览器/CDP 或后端服务；未跑集成组（本轮改动只有单元测试）。

### 一百三十、M09 套件移动的子树重写（用例 48–50）（2026-10-30）

#### 为什么补这条

M09 的套件树**支持移动**（M07/M08 的树只增不迁），而「一次移动 = 整棵子树重写」是
本模块最容易悄悄改坏数据的地方。核实发现：`TestCasePersistenceIntegrationTest`
里**没有任何移动相关用例**（`grep -i move` 零命中），而实现早就有了
（`TestSuiteCommandService#move` → `TestSuiteRepositoryImpl#updatePathPrefix`）。

#### 改动

新增 `TestCasePersistenceIntegrationTest#批量重写子树路径与深度`，**直击那段批量 SQL**
（原生 `jdbcTemplate`，不是实体字段赋值）：

| 用例 | 断言 |
|---|---|
| 48 | 后代 `path` = 新前缀 + 自身 id + `/` |
| 49 | 后代 `depth` 按 `depthDelta` 重算 |
| 50 | `affectedCount` = 1（只有 1 个后代） |
| 48b | **被移动节点自身不被批量更新**（`excludeId` 生效） |
| 48c | 旧父、新父、兄弟都不被波及 |

树形：`R1 → A → A1`、`R2 → B`，把 `A` 移到 `B` 下（`newDepth = 2`，`delta = +1`）。
另补 `subtreeHeight(A) == 1`（策略据此判断移动后是否超深）。

#### 变异验证（两处，各 1 红，且都不影响编译）

| 变异 | 打红 |
|---|---|
| `AND id <> ?` → `AND id <> ? - 1`（永不排除自身） | `affectedCount` 1 → **2** |
| `depth = depth + ?` → `depth = depth + (? * 0)` | `depth` 3 → **2** |

这正是这段 SQL 的危险之处：**移动照样「成功」**，只是树结构或深度被悄悄改坏，
没有任何异常、没有日志、编译也通过。

#### 踩到的坑（值得记住）

第一次跑 `-pl modules/Nexora_TestCase,Nexora_App` 时 **17 条全部 ERROR**，
报 `FlywayValidateException: Detected applied migration not resolved locally: 803`。

根因不是代码：**`-pl` 没带 `Nexora_Task`**，App 用的是本地仓库里**没有 V803** 的旧 jar，
而测试库已应用了 V803 → 校验失败。
加上 `modules/Nexora_Task` 后一次通过。
**判据：`-pl` 必须包含所有被改动过的上游模块，否则用的是旧 jar**（这条在记忆里已有，
这次是它第二次咬人）。

#### 验证

- 聚焦：`TestCasePersistenceIntegrationTest` **17 项通过**（16 + 1）。
- 生产代码 `git status -- src/main` 零差异。

#### 全 reactor 新基线（2026-10-30 收尾）

`mvn clean install`：**26 个项目全部 SUCCESS**，9m24s。
本次 clean 后的 Surefire 报告合计：**283 份 XML / 2943 条 / 0 失败 / 0 错误 / 5 跳过**
（跳过是 S3 未配置的既有项）。
上一基线（2026-10-28）是 262 份 / 2675 条 —— 增加 21 份、268 条。
**后续报全仓数字须以本行为准，且需重跑才算最新。**

### 一百二十九、M07 枚举守卫：四眼原则的跨文件一致性（2026-10-30）

#### 动机：全仓扫描发现 20 个模块缺这道守卫

对 22 个模块逐个统计「库层 `IN (...)` 约束数」与「是否有枚举守卫测试」：

| 有守卫 | 无守卫 |
|---|---|
| M08 `TaskEnumConsistencyTest`、M09 `TestCaseEnumConsistencyTest` | 其余 **20 个**（M06/M07/M10/M11/M12/M13/M17/M19/M20… 合计 100+ 处 `IN` 约束） |

不是每处 `IN` 都对应 Java 枚举（有些是 M04 字典 code），但**每处「枚举落列」都是同一个风险**：
给枚举加值忘了改 SQL → 编译通过、单测全绿 → 第一次真实写入时 500。

本轮先补 M07（与 M08/M09 最同型，且它的四眼原则让这条守卫价值最高）。

#### 改动

- **新增 `RequirementEnumConsistencyTest`（9 项）**。5 条枚举 ↔ CHECK 比对 +
  4 条行为钉住（终态、只读、`isPostDraft`）。
- **★ 142 是核心**：`requiresApprovalStamp()` 的集合必须等于
  `ck_requirement_approved_required` 的 `NOT IN` 列表，且恰好
  `{APPROVED, IN_PROGRESS, DONE}`。库层与领域层表达同一条四眼规则，
  **两边一旦漂移，四眼原则静默失效**：

  | 漂移方向 | 后果 |
  |---|---|
  | 库层多一个状态、枚举没跟 | 该状态可经**未经批准**的路径进入，库层也不拦 |
  | 枚举多一个状态、库层没跟 | 领域层要求批准时间但库层不校验，某条写路径漏填就进库 |

  两种漂移都**不会让任何编译或单测失败**。
- **141 补「第二处落列」**：`RequirementType` 同时落在主表 `requirement_type` 与
  模板表 `default_type` 上。只测主表会漏掉模板 —— 用模板建需求时才 500。

#### 变异验证（2 红，且证明「各读各的文件」）

| 变异 | 打红 |
|---|---|
| `V700` 的 `ck_requirement_type` 去掉 `'SUBTASK'` | 137（需求类型与库层一致） |
| `V700` 的 `ck_requirement_approved_required` 加上 `'REVIEWING'` | 142（四眼原则与库层一致） |

⚠️ **141（模板）没有跟着红** —— 它读 `V702`。这正好证明每条守卫**各读各的文件**，
不会被同模块另一个文件「顺带满足」。`V700` 字节级还原，`src/main` 零差异。

#### 验证

- 聚焦：`RequirementEnumConsistencyTest` **9 项通过**。
- 模块全量：`-pl modules/Nexora_Requirement test` **187 项 / 0 失败**（178 + 9）。

#### 未做

- 剩余 19 个模块的枚举守卫（机械但量大）。**优先级建议**：
  先做「库层 CHECK 与领域规则表达同一条业务规则」的模块（四眼/额度/状态机），
  再做纯枚举列。纯枚举列的漂移通常会被现有集成测试的默认值写入路径覆盖到，
  而「同一条规则两处表达」的漂移不会被任何集成测试发现。

### 一百二十八、M09 用例编码与枚举一致性守卫（2026-10-30）

#### 改动

- **新增 `TestCaseCodePolicyTest`（18 项）**，覆盖用例 67–70。此前 `TestCaseCodePolicy`
  与 `TestCaseCode` **零测试引用**。
  - **69 读迁移文件**取 `V901` 的 `CHECK (code ~ '^TC[0-9]{6,12}$')`，与
    `TestCaseCode.pattern()` 比对 —— 抄副本只能测「我抄得对」；
  - **70 双重断言**：结构上 `next(long tenantId)` 没有 `projectId` 参数；
    行为上同一序号 + 不同租户 → 完全相同的编码文本；
  - 另补：`next(t) == TestCaseCode.of(seq)`（类注释的**硬约束 ②**：格式化只在一处，
    策略里再写一份 `String.format` 编译器不会发现）、`of(1000000)` 不截断、
    13 位拒绝、**`of(0)` 拒绝**（`%06d` 会生成 `TC000000`，格式完全合法，
    放行就产生一条「序号 0」的用例而序列表里没有这个号）。
- **新增 `TestCaseEnumConsistencyTest`（9 项）**，覆盖用例 73–78。与 M08 同型：
  读 `V900`/`V901`/`V903` 解析 `IN (...)` 与 `Enum#name()` 比对。
  - **「若存在」两处命名与计划不同**：计划的 `TestCaseChangeType` 实际是 `ChangeType`
    （库层约束存在，7 值含 `VERSION`）；计划的 `AttachmentKind` 实际是 `UploadStatus`。
  - 另补：`isTerminal()` 与 `isEditable()` 是**两个独立判断**（`DEPRECATED` 不是终态但可编辑）、
    `isEffective()` 只有 `ACTIVE`、`requiresStepsToActivate()` 只有 `ACTIVE`。

#### 重要发现：用例 43/45 是「设计意向未落地」，不是测试缺口

测试计划的 §2.3 写着 43（移到当前父 → `TEST_SUITE_MOVE_NO_CHANGE`）与
45（子树规模上限 → `TEST_SUITE_TOO_LARGE`），并注明「本稿判定：拒绝」。
**核实结果：这两个错误码只存在于测试计划里** —— `TestCaseErrorCode` 没有，
`04-api-contract.md` 也没有。**功能从未实现。**

补它们需要：新增两个错误码 + 改 API 契约 + 改命令服务行为（拒绝一次本该幂等的移动、
加一次子树计数查询）—— 属于**契约变更，不是补测试**。本轮**不动**，
已在测试计划 §2.3 如实登记，避免下次有人照着表去写一个永远红的用例。

另两处计划与实现的**命名分歧**（不是缺陷，但会误导）：
- 计划的 `SuiteTreePolicy` 实际叫 **`TestSuiteHierarchyPolicy`**（已有
  `TestSuiteHierarchyPolicyTest`，41/42/44/46/47/51/52/53/54 都已覆盖）；
- 用例 52 写的错误码 `TEST_SUITE_NAME_CONFLICT` 实际是 **`TEST_SUITE_NAME_DUPLICATED`**。

#### 变异验证

| 变异 | 打红 |
|---|---|
| `TestCaseCode` 正则 `{6,12}` → `{6,}` | `超十二位被拒`、`非法编码被拒`(13 位)、`与库层正则逐字一致` |
| `of(seq)` 的 `seq <= 0` → `seq < 0` | `非正序号被拒`(`0`) |
| `V901` 库层正则 `{6,12}` → `{6,16}` | `与库层正则逐字一致` |
| `V901` 的 `ck_test_case_status` 去掉 `'DEPRECATED'` | `用例状态与库层一致` |
| `TERMINAL` 加上 `DEPRECATED` | `终态只有归档`、`终态与可编辑是两个判断` |

两轮共 **7 红**；恢复后 `git status -- src/main` **零差异**（两处迁移都字节级还原）。

#### 验证

- 聚焦：`TestCaseCodePolicyTest` **18 项**、`TestCaseEnumConsistencyTest` **9 项**。
- 模块全量：`-pl modules/Nexora_TestCase test` **183 项 / 0 失败**（156 + 18 + 9）。

#### 未做

- 用例 43/45（契约变更，待决策，见上）。
- 用例 48/49/50（子树 path/depth 重写、`affectedCount`）需集成测试，`SuitePathTest`
  只覆盖纯函数路径推导。

### 一百二十七、M08 工时规则用例 93–95（2026-10-30）

#### 改动

- **新增 `TaskWorkLogPolicyTest`（14 项）**。此前该类只作为**协作者**出现在
  `TaskWorkLogEmployeeLookupTest`（`new TaskWorkLogPolicy(new BigDecimal("24"))`），
  **自身零直接测试**。
- **这三条只能在领域层测**：「日期不能晚于今天」**没有库层兜底** ——
  CHECK 里写 `CURRENT_DATE` 会变成非 IMMUTABLE 表达式，`pg_dump` 恢复时失败
  （`03-database-design.md` §5.3 Q10）。**本类就是唯一防线**，漏了就是脏数据进库且无人报错。
  `today` 由调用方传入（纯函数）正是为了让「明天/今天/昨天」可确定性断言、不跨零点偶发失败。
- 除 93–95 外补 5 组：
  - **93b** 后天/明年同样被拒（防「只判 +1 天」）；
  - **94b** 昨天允许（补录是正常需求；写成「必须等于今天」会误伤）；
  - **95b** 在职允许（与 95 成对，否则取反也全绿）；
  - **配置上限真的生效**：策略 8 小时 → 工时 9 被拒、8 放行。
    若 `requireValid` 忘了读 `maxHoursPerEntry`（直接和常量 24 比），只有这条会红；
  - **构造期拒绝越界配置**（`0`/负/`24.01`/`30`）：配 0 等于「任何工时都不合法」，
    配 30 与库层 CHECK 的 24 脱钩，失败会推迟到插入时变成 500。

#### 变异验证（3 处同时打坏，共 5 红）

| 变异 | 打红 |
|---|---|
| `isAfter(today)` → `!isBefore(today)` | `今天允许`、`上限闭边界`、`配置上限生效` |
| `compareTo(maxHoursPerEntry)` → `compareTo(DEFAULT_MAX_HOURS_PER_ENTRY)` | `配置上限生效` |
| `if (!employeeActive)` → `if (employeeActive)` | `不在职被拒`、`在职允许` |

⚠️ **连带污染值得记住**：第一条把日期判断改错后，所有用 `TODAY` 的用例一起红，
看起来像「配置上限没生效」，实际是日期错了 —— **读失败信息要读到错误码，不能只看用例名**。

#### 验证

- 聚焦：`TaskWorkLogPolicyTest` **14 项通过**。
- 模块全量：`-pl modules/Nexora_Task test` **227 项 / 0 失败**（213 + 14）。
- 生产代码 `git status -- src/main` 零差异。

#### M08 单元测试现状

用例 1–95 的**单元测试已全部有落点**：`TaskStatusPolicyTest`(12)、`TaskPathTest`(12)、
`TaskHierarchyPolicyTest`(19)、`TaskAccessPolicyTest`(17)、`TaskCodePolicyTest`(7)、
`TaskEnumConsistencyTest`(15)、`WorkHoursTest`(18)、`EstimatedHoursTest`(19)、
`TaskLinkPolicyTest`(13)、`TaskWorkLogPolicyTest`(14)。
下一轮转向 M09 的 `SuiteTreePolicyTest`（41–54）与 `TestCaseCodePolicyTest`（67–72）。

### 一百二十六、M08 枚举 ↔ 库层 CHECK 一致性守卫（2026-10-30）

#### 改动

- **新增 `TaskEnumConsistencyTest`（15 项）**，覆盖用例 71–78。
  71–73 是 `TaskType.isIssue()` / `supportsVerification()` 的行为断言；
  **74–78 是「枚举取值集合 == 库层 CHECK 的 `IN` 列表」的跨文件守卫**。
- **74–78 读迁移文件解析，不抄副本**：`getResourceAsStream("/db/migration/task/V800…")`
  读原文 → 按约束名截出 `IN (...)`（截到下一个 `CONSTRAINT` 为止，否则会吃进后面约束的 `IN`）
  → 提取 `'XXX'` 与 `Enum#name()` 集合比对。
  把 `('TASK','BUG',…)` 抄进测试只能测「枚举 == 我抄的那份副本」——**迁移改了、副本没改，照样全绿**。
- **只比集合不比顺序**：`IN (...)` 是集合语义。
- 另补 73b：`supportsVerification()` **恰好一个 true**。若哪天有人让 `INCIDENT` 也返回 true，
  领域层会放行 `REOPENED`/`VERIFIED` 而库层 `ck_task_verified_only_for_bug` 拒绝 → 500。

#### 这条守卫值钱在哪

给枚举加一个值、忘了改 SQL：**编译通过、单测全绿**，直到第一次真实插入才被
`ck_task_type` 拒绝 —— 而那是 500 不是 400。反方向（删 SQL 的值）同理。
这是 `00-scope` §5 坑 #5「Java 类型 ↔ 列类型不匹配」在 M08 的落点
（M08 无 jsonb 列，同族问题落在枚举列与数值列上）。

#### 变异验证（三处同时打坏，各打各的）

| 变异 | 打红 |
|---|---|
| `V800` 的 `ck_task_type` 去掉 `'INCIDENT'` | 74（集合不符） |
| `TaskType.isIssue()` → `this != BUG` | 71（BUG 判成非 Issue）、72（TASK 判成 Issue） |
| `TaskType.supportsVerification()` → `this == BUG \|\| this == INCIDENT` | 73（INCIDENT）、73b（恰好一个） |

共 **5 红**。恢复后 `git status -- backend/modules/Nexora_Task/src/main/` **零差异** ——
`V800` 必须**字节级**还原，否则 Flyway 下次启动报 `checksum mismatch`。

#### 验证

- 聚焦：`TaskEnumConsistencyTest` **15 项通过**。
- 模块全量：`-pl modules/Nexora_Task test` **213 项 / 0 失败**（198 + 15）。

#### 未做

- 同批剩余：`TaskWorkLogPolicyTest`（93–95）、`SuiteTreePolicyTest`（TestCase 41–54）、
  `TestCaseCodePolicyTest`（TestCase 67–72）。
- **M09 可能有同型守卫缺口**：`TestCase` 的枚举若也对应 `ck_test_case_*` 的 `IN` 列表，
  值得照此形态补一份（下一轮核实）。

### 一百二十五、M08 工时值对象用例 79–86（2026-10-30）

#### 改动

- **新增 `WorkHoursTest`（18 项）与 `EstimatedHoursTest`（19 项）**。两者此前
  **零测试引用**（`grep -rl` 在 `src/test` 下无命中），用例 79–86 一直是「文档写了、代码没测」。
- 除 79–86 外各补 4 组同源风险点：
  - **归一在校验之前**：`0.004` 归零后被拒、`24.004` 归一后等于上限被接受、`24.005` 归一后超限被拒。
    顺序反过来这三条结论全变；「先校验原始值」会让 `0.004` 溜进库再被 CHECK 拒绝 → 500；
  - **精度 `HALF_UP`**：`1.005 → 1.01`。写成 `DOWN` 会与库层 `numeric` 的舍入不一致；
  - **`EstimatedHours` 下限是闭区间**：`0` = 「不需要工作量」，`null` = 「未填写」，不能混为一谈；
  - **`EstimatedHours(-0.004)` 归零后被接受**（记录现状，不是背书）：落库是 `0.00`，不产生脏数据，
    故不改实现，只钉住行为，防止将来「顺手调换顺序」被当成重构。

#### 变异验证（3 次，生产代码无净改动）

| 变异 | 打红 |
|---|---|
| `WorkHours`：`<= 0` → `< 0` 且 `> MAX` → `>= MAX` | 4 红（`0` 放行、`24` 被拒、`0.004`、`24.004`） |
| `WorkHours`：`HALF_UP` → `DOWN` | 3 红（`1.005`/`1.009` 少进位、`24.005` 绕过上限） |
| `EstimatedHours`：`MIN < 0` → `<= 0` | 3 红（`0` 被误拒，连带 2 条） |

#### 验证

- 聚焦：`WorkHoursTest` 18 + `EstimatedHoursTest` 19 = **37 项通过**。
- 模块全量：`-pl modules/Nexora_Task test` **198 项 / 0 失败**（161 + 37）。

#### 未做

- 同批剩余候选：`TaskEnumConsistencyTest`（71–78）、`TaskWorkLogPolicyTest`（93–95）、
  `SuiteTreePolicyTest`（TestCase 41–54）、`TestCaseCodePolicyTest`（67–72）。
- 用例 74–78 要求「枚举 ↔ 库层 CHECK 逐字比对」（读迁移文件解析）。这是**跨文件一致性守卫**，
  不是单测能覆盖的，需单独设计（解析 SQL 的 `IN` 列表），留待下轮。

### 一百二十三、M08 任务编码策略用例 67–70（2026-10-30）

#### 改动

- **新增 `TaskCodePolicyTest`（7 项）**。动机不是「补覆盖率」，而是 `TaskCodePolicy` **零测试引用** ——
  `grep -rln TaskCodePolicy backend/modules/Nexora_Task/src` 只命中 `main`，用例 67–70 一直是
  「文档写了、代码没测」。
- 覆盖 67（`1 → TASK000001`）、68（`123456` 不补不截）、69（`1000000 → TASK1000000`，7 位**不截断**）、
  70（`1 / 999999 / 1000000 / 999999999999` 四个宽度都匹配 `^TASK[0-9]{6,12}$` 且 ≤ `TaskCode.MAX_LENGTH`）。
- 另补 3 条测试计划未列但同源的风险点：
  - **超 12 位被拒**：`1000000000000` 必须抛 `TASK_CODE_INVALID`（`NexoraException.getErrorCode()`），
    不是静默截断 —— 截断会让两个不同序号生成同一编码，唯一约束到插入时才炸，报的还是指错方向的「编码冲突」；
  - **租户标识原样透传**：端口收到 `tenantId == 42`。串号**不违反任何约束**（编码允许跨租户重复），
    只表现为「A 租户的编号出现在 B 租户」，不测就永远发现不了；
  - **端口为空**：构造即 `NullPointerException`，不留到运行期。
- 测试计划 §2.4 补「落点 + 变异验证」两张表，§8 类清单标 ✅；生产代码 `TaskCodePolicy` **无净改动**。

#### 变异验证（3 次，全部命中后定向回改，`git diff` 为空）

| 变异 | 打红 |
|---|---|
| `SEQUENCE_WIDTH 6 → 5` + `nextTaskSeq(tenantId) → nextTaskSeq(tenantId + 1)` | 67、70c、70（3 红） |
| 仅 `.substring(0, 6)`（宽度已回改 6） | 69、70b（2 红） |
| 两者同时存在 | 5 红（67/70/70c 抛 `StringIndexOutOfBounds`，69/70b 断言失败） |

⚠️ 第二个变异是本轮最有价值的一条：**截断顺手把「超 12 位拒绝」也静默吞掉了** ——
13 位序号被截成 6 位后「格式合法」，`超十二位被拒` 随之变红。若只测 69 不测 70b，
会误以为截断只影响「一个边界」。

#### 验证

- 聚焦：`TaskCodePolicyTest` **7 项通过**。
- 模块全量：`-pl modules/Nexora_Task test` **161 项 / 0 失败 / 0 错误**。
- 生产代码恢复后 `git diff --stat` 对 `TaskCodePolicy.java` 为空。

#### 未做

- 同批候选缺口（均已确认「有实现、缺测试」）：`TaskEnumConsistencyTest`（71–78）、
  `TaskHoursTest`（79–86）、`TaskWorkLogPolicyTest`（93–95）。

#### 顺带澄清一个读数陷阱

模块全量输出里 `TaskAccessPolicyTest` 与 `TaskHierarchyPolicyTest` 都打印
`Tests run: 0`，**看着像测试没执行**。核对 `target/surefire-reports` 后确认是虚警：

| 类 | 控制台 | XML `tests=` |
|---|---|---|
| `TaskAccessPolicyTest` | `Tests run: 0` | **17** |
| `TaskHierarchyPolicyTest` | `Tests run: 0` | **19** |

原因：这两个类把用例放在 `@Nested` 内部类里（配 `@ParameterizedTest`），Surefire 把子类的用例
**并进外层类那一个 XML**，而控制台那行只报外层类**自身**的方法数 —— 所以是 0。
`grep -c "@Test"` 也只有 10 / 19，同样数不准（`@ParameterizedTest` 一条会展开成多例）。
**判据只能是 XML 的 `tests=` 属性**，控制台行与源码注解计数都会低估。

### 一百二十二、M12 错误码契约守卫 + M17 权限守卫（2026-10-30）

#### 改动

- **新增 `MonitorErrorCodeTest`**（M12 用例 478/479）：把 `04` §四 的 20 行契约**逐字抄成一张表**（`LinkedHashMap`，顺序与文档一致），断言：
  - `values()` 恰好是那 20 个码（`containsExactlyElementsOf`，多一个/少一个都红）；
  - 枚举名与 `code()` **逐字一致**（防 `X("Y", …)` 这种复制粘贴错码 —— 编译通过、前端文案静默错位）；
  - 「码 → HTTP 状态」整表相等，并按 404（4 个）/409（4 个）归纳一次，让「状态选取原则」可读；
  - 不定义 `MONITOR_CONFIRMATION_REQUIRED`（复用平台码，`MEMORY.md` 4.5）；
  - 每条 `message()` 非空（空消息会渲染成空白提示）。
- **补 M17 的 1017/1018**：`IamPermissionCatalogTest` 新增 `数据库权限点恰好三个`、`数据库高危点恰好两个`。⚠️ 这两条的测试计划**早已写着落点是 `IamPermissionCatalogTest`**，但该文件里没有对应方法，全仓也搜不到 `database:connection:manage` 的测试引用 —— 「文档承诺 ≠ 已覆盖」，本轮补齐。

#### 验证

- `MonitorErrorCodeTest`：**5 项通过**；`Nexora_Monitor` 模块全量 **171 项通过**。
- `IamPermissionCatalogTest`（真库）：**34 项通过**（32 + 2）。
- 变异验证（5 次，各自命中后恢复）：
  - `MONITOR_ALERT_STATE_INVALID` 的 409 改 400 → 只有 `httpStatusMatchesContract` 红；
  - `MONITOR_PROBE_INTERVAL_INVALID` 的码串改成 `…_TIMEOUT_…` → 478 + `enumNameMatchesCode` + 479 三条红；
  - 加第 21 个码 → 478 + 479 红；
  - `database:connection:view` 标成高危 + `database:query:execute` 改名 → 1017 与 1018 同时红。
- **TDD 说明（如实）**：这 7 条都是**契约守卫**，实现早已符合契约，因此首次运行即绿 —— 红是由**变异**证明的（仓库既有纪律），不是「先红后绿」。真正的红→绿仍要靠变异。
- **测试库残留再次出现**：改名变异在 `core.iam_permission` 留下 `database:query:run`（Flyway 不自动清），删行后才转绿；`high_risk` 标志则由启动时的目录 upsert 自动纠正。
- 未启动 Vite、浏览器/CDP 或新容器（复用 `bigdata-major` 的 PG）。

#### 未做

- M12 用例 514（轮询间隔可配）仍待产品口径，未实现。
- 其余模块的权限守卫（storage/resource/project/testcase/task/server/requirement/report/plugin/billing/ai）尚未逐条核对「测试计划承诺 vs 实际存在」——M17 这一例说明**这类虚假落点可能不止一处**。

### 一百二十一、M12 权限目录守卫与枚举闭集补齐（2026-10-30）

#### 改动

- **补真缺口（M12 的 472/475/476）**：`IamPermissionCatalogTest` 里有一段注释明确写着「monitor 当时**没有自己的守卫** —— 全部守卫全绿，抓到 `monitor:view` 被顶替的是集成测试」。本轮按该文件既有的「每模块一段」模式补三条：
  - `监控权限点恰好四个`（`view` / `probe:manage` / `rule:manage` / `alert:handle`）；
  - `监控高危点恰好两个`（`probe:manage` / `rule:manage`，并注明 `alert:handle` **刻意不是**高危）；
  - `不存在四段的监控权限点`。
- **补真缺口（M12 的 481–484）**：`MonitorDomainInvariantsTest` 只有 `Comparator` 的闭集断言，四个枚举都没有基数断言。补四条 `containsExactly`：`AlertState` 4 个（OK/PENDING/FIRING/RESOLVED）、`ProbeKind` 3 个、`Granularity` 3 个（不含 RAW）、`AlertSeverity` 2 个。
- **文档落点**：M12 测试计划 471–476、480–485、491 逐条补落点；M23（Plugin）2316–2325 补落点（这些用例**早已**由 `PluginApiIntegrationTest` 覆盖，只是落点列空着 —— 逐条核对 `@DisplayName` 后回填）。

#### 验证

- `IamPermissionCatalogTest`（真库集成）：**32 项通过**（原 29 + 3）。
- `MonitorDomainInvariantsTest`：**46 项通过**（原 42 + 4）。
- 变异验证：
  - 把 `monitor:alert:handle` 改名 → `监控权限点恰好四个` 红（连带 `平台管理员持有全部权限点`，因为库里有旧行）；
  - 把 `monitor:view` 标成 highRisk → `监控高危点恰好两个` 红；
  - 交换 `AlertState` 的 FIRING/RESOLVED 声明顺序 → `alertStateClosedSet` 红（报「same elements but not in the same order」）。
- **472 无法做「加四段点」的红验证**：加一个 `monitor:probe:cursor:manage` 会让 `PermissionCode` 在构造期拒绝，Spring 上下文起不来（32 条全 ERROR）⇒ 该守卫是**双保险**，真正挡住四段点的是编码约束。已如实写进测试计划。
- **测试库污染的处理**：改名变异在 `nexora_test` 的 `core.iam_permission` 留下 `monitor:alert:ack` 行（Flyway 不会自动清），导致恢复后仍红；用 psql 删掉该行及其 `core.iam_role_permission` 授予后转绿。⚠️ 教训：**改动权限点名的变异必须在测试库里清残留**，否则「恢复生产代码」不等于「恢复绿」。
- 未启动 Vite、浏览器/CDP 或新容器（复用 `bigdata-major` 的 PG）。

#### 未做

- M12 的 478/479（错误码恰好 20 个 + HTTP 状态逐条）与 494 等其余守卫项仍空着，未在本轮核实。
- M12 用例 514（轮询间隔可配）仍待产品口径。

### 一百二十、TD-14 守卫补「组件同源」（2026-10-30）

#### 改动

- `src/guard/time-range-single-home.test.ts` 原有三条只钉住**五个纯函数**（audit 转发同一对象 + 全仓不得再定义）—— 一个**复制粘贴的 `TimeRangePicker` 组件**能全部通过：它不定义那五个函数，只是 import 几个工具函数。补两条：
  - audit（`AuditFilterBar.tsx`）与 log（`SearchPage.tsx`）两个消费方都从 `@/components/time-range/time-range-picker` import（带 `existsSync` 非空守卫，防路径写错恒真）；
  - 除共享层外，全仓不得出现 `function TimeRangePicker` 定义。
- 更新 M13 测试计划用例 798/799（798 的实现早已存在，只是落点列空着）。

#### 验证

- 聚焦守卫：**5 项通过**。
- 变异验证：在 `modules/log/components/` 复制一份 picker 并把 `SearchPage` 的 import 改过去 → 新增两条**同时红**；恢复（还原 import + 删除临时文件/目录）后 `git diff` 只剩守卫文件本身。
- 全量前端：**104 个文件 / 825 项通过**；`typecheck`、`format:check` 通过；`lint` 0 错误 + 3 条既有 Fast Refresh 警告。
- 未启动 Vite、浏览器/CDP、后端服务或容器。

#### 未做

- M13 前端用例已全部有落点；`514` 属 M12 且待产品口径（轮询间隔），仍未实现。

### 一百一十九、M13 规则页告警状态三联（2026-10-30）

#### 改动

- `RulesPage.test.tsx` 增加用例 793（该文件累计 6 项）：造三条规则（`alert=null` / `FIRING` 命中 5 次 / `RESOLVED` 带 `resolvedAt`），断言列表「告警状态」列是三句**互不相同**的话。
- 更新 M13 测试计划用例 793。**至此 M13 前端用例除 514（M12 的轮询间隔，待产品口径）外全部落地。**

#### 验证

- 聚焦测试：`RulesPage.test.tsx` **6 项**通过。
- 变异验证：让 `RESOLVED` 落进「从未触发」分支 → 793 红；恢复后绿。
- 全量前端：**104 个文件 / 823 项通过**；`typecheck`、`format:check` 通过；`lint` 0 错误 + 3 条既有 Fast Refresh 警告。
- 未启动 Vite、浏览器/CDP、后端服务或容器。

#### 未做

- M13 前端已无剩余用例；后续可做的只有「真实浏览器 e2e 点侧栏」与本轮登记的产品口径待决项。

### 一百一十八、M13 源页游标三联、采集信息条与表单不变式（2026-10-30）

#### 改动

- 新增 `frontend/src/modules/log/pages/SourcesPage.test.tsx` 六项回归（该文件原有 2 项，累计 8 项）：
  - 785 游标摘要**三联**：造三条源（`cursor=null` / `lastSuccessAt=null` + 4 次失败 / 有成功且 0 失败），断言页面上是三句**不同的话**（含失败分类中文）；
  - 786 「立即采集」信息条：连点 8 次（成功 + 七种 `failureKind`），逐条断言含该类的「然后做什么」片段，并断言**不弹二次确认**（采集是动作、不是高危配置）；
  - 789 编辑时「类型」下拉禁用 + 值为原类型 + 「类型不可修改，请新建一条并停用旧的。」；服务器下拉同样禁用并说明；
  - 790 表单按 `kind` **恰好显示一个**配置字段（`FILE`/`SYSTEMD`/`DOCKER` 各切一次，另两个 `queryByLabelText` 为空）；
  - 791 走完「新建 → 创建 → 确认创建」，断言 `mutateAsync` 收到**逐字**请求体（`confirmed: true`、另两个配置字段 `null`）；另断言 428（`CONFIRMATION_REQUIRED`）时确认框显示 `message（code）`。
- 新增 `frontend/src/modules/log/hooks/use-log.test.ts`（3 项）：把 `useMutation`/`useQuery` 换成捕获配置的桩，直调 `onSuccess` 断言失效范围 —— 采集/源增改失效 `[...logKeys.all, "sources"]`、规则增改失效 `"rules"`、四次调用**没有一次**失效整个模块；并钉住「上限缓存 30 分钟」「检索结果不自动重取、参数为 `null` 时不发请求」。这是用例 787 的落点：页面级测试只能看到信息条，看不到失效链路。
- 更新 M13 测试计划用例 785–787、789–791。

#### 验证

- 聚焦测试：`SourcesPage.test.tsx` **8 项**、`use-log.test.ts` **3 项**通过。
- 变异验证（7 次，各自命中后恢复）：
  - `describeCursor` 的失败分支短路 → 785 与 788 同时红（788 也依赖连续失败文案）；
  - `describeFailureKind` 删掉 `TIMEOUT` 分支 → 786 红；
  - 编辑态「类型」`disabled` 恒 `false` → 789 红；
  - `FILE` 字段判据改成 `kind !== "DOCKER"` → 790 红；
  - 创建时 `payloadOf(form, true)` 改 `false` → 791 红；
  - `ConfirmDialog` 的 `error` 传 `undefined` → 791（428）红；
  - 采集的失效 key 改成 `"rules"` → 787 红。
- 全量前端：**104 个文件 / 822 项通过**；`typecheck`、`format:check`、`build` 通过；`lint` 0 错误 + 3 条既有 Fast Refresh 警告。
- 未启动 Vite、浏览器/CDP、后端服务或容器。

#### 未做

- M13 剩余前端用例：793（规则页告警状态三联）。

### 一百一十七、M13 检索页筛选、上下文展开与源列表降级（2026-10-30）

#### 改动

- **行为补齐（`07` §3.2）**：源下拉此前只渲染 `source.name`，缺「（类型）」——同名不同类型的源无法区分；改为「名称（类型）」，类型走既有的 `formatSourceKind`（系统单元 / 日志文件 / 容器日志），已停用源仍带「（已停用）」。
- **行为补齐（`07` §3.8）**：源列表查询失败时页面此前完全无反应（两个下拉空着、像「一台服务器都没有」）——改为 `sources.isError` 时两个下拉 `disabled` + 一行提示「源列表读取失败 —— 服务器与日志源下拉暂不可用，可直接用时间范围 + 关键字检索」。**检索按钮不受影响**：时间与关键字不依赖源列表，不能因为「下拉没数据」把整页变成错误页。
- `SearchPage.test.tsx` 增加 6 项回归：
  - 773 服务器下拉按 `serverName` 去重、缺名退回 `#id`；源下拉「名称（类型）」+（已停用）；直调 `useQuery` 的 `queryFn` 证明底层是 `logApi.sources(null, {page:1,pageSize:100})`；
  - 774 预设初值 `1h`、检索窗口跨度 ≈1 小时，切 `24h` 后 ≈24 小时（比差值，不比绝对时刻）；
  - 776 label 由「关键字（包含）」变「关键字（正则）」且 placeholder 换成正则示例，请求带 `regex: true`；
  - 777 毫秒时间、源 badge、原文逐字相等且类名含 `whitespace-pre-wrap`；
  - 783 源列表 `isError` → 两下拉禁用 + 提示，检索仍以 `enabled=true` 发出；
  - 784 上下文展开请求体**精确**只有 `sourceId`/`from`/`to`/`limit`/`direction`，`from`/`to` = 命中时刻 ∓5 分钟，展开区有「± 5 分钟的时间窗」说明。
- 更新 M13 测试计划用例 773/774/776/777/783/784。

#### 验证

- 聚焦页面测试：**1 个文件 / 13 项通过**。
- 变异验证（6 次，各自命中目标用例后恢复）：去掉源下拉的类型 → 773 红；`DEFAULT_PRESET` 改 `24h` → 774 红；label 写死「包含」→ 776 红；`formatLogTime` 去掉毫秒 → 777 红；`sourcesFailed` 恒 `false` → 783 红；检索按钮加 `|| sourcesFailed` → 783 红（证明「检索仍可用」被钉住）；±5 分钟改 ±10 分钟 → 784 红；`limit` 改 50 → 784 红；删掉时间窗说明小字 → 784 红。
- 全量前端：**103 个文件 / 813 项通过**；`typecheck` 通过；`lint` 0 错误 + 3 条既有 Fast Refresh 警告；`format:check` 通过；`build` 通过（仅既有大 chunk 警告）。
- 过程记录：`format:check` 报出的 5 个文件（`module-registry.ts`、`log-error-messages.ts`、`RulesPage.tsx`、`SourcesPage.tsx`、`ProbesPage.tsx`）是此前 `git checkout --` 在 `core.autocrlf=true` 下写回 CRLF 造成的 stat-dirty；用 prettier 归一化回 LF 后 `git diff --numstat` 为空，证明内容未变。
- 未启动 Vite、浏览器/CDP、后端服务或容器。

#### 未做

- M13 剩余前端用例：785–787、789–791、793。

### 一百一十六、M13 加载更多与实时跟随回归（2026-10-30）

#### 改动

- **行为对齐**：`SearchPage` 的「加载更多」此前在 `hasMore=false` 时仍渲染（只是禁用），与 `09` 用例 780 及 `07` §3.1 底部示意（`[加载更多]（hasMore）`）不符 —— 改为按 `hasMore` 渲染，保留「（没有更多了）」提示。
- 在 `SearchPage.test.tsx` 增加 4 项回归：末页不渲染按钮；点加载更多时 `nextFrom` 原样作为 `to`（`direction=BACKWARD`）并在追加后按钮消失；实时跟随用 `FORWARD` + 最后一行时间戳轮询、**卸载后推进 9 秒不再发请求**（假时钟）；跟随中即使已追加新行也不渲染「加载更多」，暂停后按钮回来。
- 更新 M13 测试计划用例 780/781/782。

#### 验证

- 聚焦页面测试：**1 个文件 / 7 项通过**。
- 变异验证（4 次，各自 1 红后恢复）：按钮改回「总是渲染」→ 780 两条红；去掉 `window.clearInterval` → 781 红；去掉底部条的 `!following` 门控 → 782 红；把跟随的 `direction` 改成 `BACKWARD` → 781 红。
- 过程修正：782 初版是假绿（跟随时 `followLines` 为空，底部条因「没有行」不渲染，掩盖了门控）—— 改为先让跟随真的追加一行再断言。
- `npm --prefix frontend run typecheck`、`format:check`：通过。
- 未启动 Vite、浏览器/CDP、后端服务或容器。

#### 未做

- M13 前端用例 773/774/776/777、783–787、789–791、793 仍未覆盖。

### 一百一十五、M13 规则页条件联动、工作流提示与权限回归（2026-10-30）

#### 改动

- 新增 `frontend/src/modules/log/pages/RulesPage.test.tsx` 五项页面回归：条件类型联动（`KEYWORD` 关键字 / `REGEX` 正则表达式 / `VOLUME` 完全隐藏 pattern 输入）；`REGEX` 填 `(` 时前端先拦住（显示编译提示、不进二次确认、不发创建请求）；M20 工作流提示常驻且「创建」仍可用（提示不阻断）；无 `log:rule:manage` 时新建/编辑不渲染、列表仍可查看；有权限时两者都在。
- 更新 M13 测试计划用例 794/795/796；生产页面未修改。
- 变异验证（4 次，各自 1 红后恢复）：让 `VOLUME` 也渲染 pattern → 794 红；把 `REGEX` 标签固定为「关键字」→ 794 红；删掉 M20 提示 → 795 红；把「新建规则」门控改成 `log:view` → 796 红。

#### 验证

- 聚焦页面测试：**1 个文件 / 5 项通过**。
- `npm --prefix frontend run typecheck`、`format:check`：通过。
- 未启动 Vite、浏览器/CDP、后端服务或容器。

#### 未做

- M13 前端用例 773/774/776/777、780–787、789–791、793 仍未覆盖。

### 一百一十四、M13 检索页超限拦截修复与「两种空」回归（2026-10-30）

#### 改动

- **修复缺陷**：`SearchPage` 此前只由共享 `TimeRangePicker` 显示超限文案，**点「检索」仍会发请求**（与 `07-ui-pages` §3.2「提交前按 `maxSpanHours` 校验」不符）。按 audit 的 D86 同一手法补上两道防线：`rangeInvalid` 时禁用「检索」按钮，`applySearch` 内再守一次（回车键也走该函数）。
- 新增 `frontend/src/modules/log/pages/SearchPage.test.tsx` 三项页面回归：超限时不发请求（`useLogSearch` 仍收到 `null`、`enabled=false`）且显示跨度与上限文案；降级空结果显示「未取得日志（见上方说明）」并带 `LOG_STORAGE_UNAVAILABLE` 提示；无降级空结果显示「这个范围内没有匹配的日志」，两者互斥。
- 更新 M13 测试计划用例 775/778。

#### 验证

- 聚焦页面测试：**1 个文件 / 3 项通过**。
- 变异验证（3 次，各自 1 红后恢复）：去掉按钮 `disabled` → 775 红；去掉 `applySearch` 守卫 → 775 红且报出「`useLogSearch` 收到非空参数、enabled=true」（即请求真的发了）；把两句空态合成一句 → 778 降级分支红、非降级分支仍绿（证明必须两条断言都在）。
- `npm --prefix frontend run typecheck`、`format:check`：通过。
- 未启动 Vite、浏览器/CDP、后端服务或容器。

#### 未做

- M13 前端用例 773/774/776/777、780–787、789–791、793–796 仍未覆盖。

### 一百一十三、M13 日志源页权限与「只停用不删除」回归（2026-10-30）

#### 改动

- 新增 `frontend/src/modules/log/pages/SourcesPage.test.tsx` 两项页面回归：有 `log:source:manage` 时新建源/编辑/立即采集可见，且全页没有「删除」按钮并显示「源只停用、不删除」；仅有 `log:view` 时三者都不渲染，列表与游标摘要仍可查看。
- 更新 M13 测试计划用例 788/792；生产页面未修改。
- 变异验证：把「新建源」的门控改成 `log:view` → 792 变红；在操作列插入「删除」按钮 → 788 变红；恢复后两项转绿。

#### 验证

- 聚焦页面测试：**1 个文件 / 2 项通过**。
- `npm --prefix frontend run typecheck`、`format:check`：通过。
- 未启动 Vite、浏览器/CDP、后端服务或容器。

#### 未做

- M13 前端用例 773–778、780–787、789–791、793–796 仍未覆盖。

### 一百一十二、M13 日志降级/错误文案与菜单可见性回归（2026-10-30）

#### 改动

- `frontend/src/modules/log/lib/log-display.test.ts` 增加 5 项：`describeStorageDegradation` 只认 `LOG_STORAGE_UNAVAILABLE`（其它 `impact` 返回 `null`）、命中用后端 `hint`、`hint=null` 时给「空结果不代表没有日志」兜底；`describeLogError` 有映射时给可操作文案、无映射时回落后端 `message`、非 `Error` 时给通用兜底句。
- `frontend/src/modules/log/module.test.ts` 增加用例 800：三个侧栏入口都映射 `log:view`，缺该权限时一项都不显示，有权限时全部保留。
- 更新 M13 测试计划用例 779/797/800；生产代码未修改。
- 变异验证：降级函数改成「取第一条」→ 779 变红；去掉错误回落后端 `message` → 797 变红；把 `/logs` 映射改成 `log:source:manage` → 800 变红；恢复后全部转绿。

#### 验证

- 聚焦测试：**2 个文件 / 21 项通过**。
- `npm --prefix frontend run typecheck`、`format:check`：通过。
- 未启动 Vite、浏览器/CDP、后端服务或容器。

#### 未做

- M13 前端用例 773–778、780–796 仍未覆盖；本轮只补 779/797/800。

### 一百一十一、M12 监控菜单权限可见性回归（2026-10-30）

#### 改动

- 在 `frontend/src/modules/monitor/module.test.ts` 增加用例 512：钉住五个侧栏入口都映射 `monitor:view`；缺该权限时过滤结果为空（一个入口都不显示），有该权限时五项全部保留。
- 更新 M12 测试计划用例 512；模块描述符与 `NAV_PERMISSIONS` 未修改。
- 变异验证：把 `/monitor` 的映射改成 `monitor:probe:manage` → 用例变红（菜单映射漂移会被抓住）；恢复后转绿。

#### 验证

- 聚焦模块测试：**1 个文件 / 7 项通过**。
- `npm --prefix frontend run typecheck`、`format:check`：通过。
- 未启动 Vite、浏览器/CDP、后端服务或容器。

#### 未做

- 用例 514（轮询间隔可配）仍属未定产品规则（见一百零九），未实现。

### 一百一十、M12 探测结果与空列表呈现回归（2026-10-30）

#### 改动

- 在 `frontend/src/modules/monitor/pages/ProbesPage.test.tsx` 增加三项回归：成功探测经结果条展示「探测成功：120 ms · HTTP 200」；后端 `200 + success=false` 仍按结果条展示「探测失败：CONNECT_REFUSED」而非错误；空列表显示引导文案且不渲染空表格。
- 更新 M12 测试计划用例 509/511，并补登记用例 510（`monitor-display.test.ts` 既有覆盖，无映射码回落后端 `message`）；生产页面未修改。
- 变异验证：把 `success=false` 改走错误状态 → 用例 509 变红；移除 `emptyText` → 用例 511 变红；恢复后两项转绿，生产文件无残留差异。

#### 验证

- 聚焦页面测试：**1 个文件 / 5 项通过**（含既有 502 权限项）。
- `npm --prefix frontend run typecheck`、`format:check`：通过。
- 未启动 Vite、浏览器/CDP、后端服务或容器。

#### 未做

- 用例 512 与 514 仍未覆盖；514 属未定产品规则（见一百零九）。

### 一百零九、M12 指标清单与速率单位取自端点回归（2026-10-30）

#### 改动

- 在 `frontend/src/modules/monitor/pages/ServerMetricsPage.test.tsx` 增加 ECharts 边界捕获与两项页面回归：用前端不认识的指标 `GPU_UTIL` 证明下拉选项与查询 `kind` 均来自 `metric-kinds` 端点；用回显 `aggregation=COUNTER`、`unit=B/s` 的响应断言 y 轴单位是 `B/s`、平均序列按响应值绘制，并显示「计数器的值是速率」提示。
- 更新 M12 测试计划用例 507/508；生产页面与图表组件未修改。
- 变异验证：把指标清单改成前端硬编码白名单 → 用例 507 变红（选项缺失）；把图表单位写死为 `%` → 用例 508 变红（`expected '%' to be 'B/s'`）；恢复后两项转绿，生产文件无残留差异。

#### 验证

- 聚焦页面测试：**1 个文件 / 4 项通过**（含既有 500/501）。
- `npm --prefix frontend run typecheck`：通过。
- 未启动 Vite、浏览器/CDP、后端服务或容器。

#### 未做

- 用例 509/511/512 仍未覆盖；用例 514（轮询间隔可配）在 `07-ui-pages` 中未规定刷新范围与默认间隔，属未定产品规则，本轮不擅自实现。

### 一百零八、M12 探测项管理权限按钮显隐回归（2026-10-30）

#### 改动

- 新增 `frontend/src/modules/monitor/pages/ProbesPage.test.tsx` 页面级回归，使用真实 `ProbesPage` 与权限上下文；验证有 `monitor:probe:manage` 时新建、编辑、立即探测按钮可见，仅有 `monitor:view` 时三者均不渲染，同时探测记录链接仍可见。
- 对应 `07-ui-pages.md` §4.1 的明确契约，更新 M12 测试计划用例 502；生产页面与权限实现未修改。

#### 验证

- 聚焦页面测试：**1 个文件 / 2 项通过**。
- 前端完整测试：**100 个文件 / 779 项通过**；stderr 有两条既有 jsdom navigation 未实现提示，退出码为 0。
- `npm --prefix frontend run typecheck`、`format:check`：通过。
- `npm --prefix frontend run lint`：0 错误，3 条既有 Fast Refresh 警告（`badge.tsx`、`button.tsx`、`tabs.tsx`）。
- `git diff --check`：通过。
- 未启动 Vite、浏览器/CDP、后端服务或容器。

#### 未做

- 本轮仅补 M12 用例 502；其他未覆盖页面与探测结果展示测试仍需逐项对照 09-test-plan。

### 一百零七、M12 服务器指标页内标签路由稳定回归（2026-10-30）

#### 改动

- 在 `frontend/src/modules/monitor/pages/ServerMetricsPage.test.tsx` 新增页面回归：依次激活「网络」与「流量 / 连接」，断言 active tab 改变、pathname 始终为 `/monitor/servers/42`，且页面只挂载一次、未卸载。
- 更新 M12 测试计划用例 501；生产页面与路由实现未修改。

#### 验证

- 聚焦页面测试：**1 个文件 / 2 项通过**（含用例 500）。
- `npm --prefix frontend run typecheck`、`format:check`：通过。
- 前端完整测试：**99 个文件 / 777 项通过**；stderr 有两条 jsdom navigation 未实现提示，退出码为 0。
- `npm --prefix frontend run typecheck`、`format:check`：通过。
- `npm --prefix frontend run lint`：0 错误，3 条既有 Fast Refresh 警告（`badge.tsx`、`button.tsx`、`tabs.tsx`）。
- `npm --prefix frontend run build`：TypeScript 与 Vite 生产构建通过；既有大 chunk 警告未处理。
- `git diff --check`：通过。
- 未做浏览器联调；未启动 Vite、Chrome/CDP、后端服务或容器。

#### 未做

- M12 其余未覆盖页面与探测结果展示测试仍需逐项对照 09-test-plan；本轮只补用例 501。

### 一百零六、M12 服务器指标时间范围请求参数回归（2026-10-30）

#### 改动

- 新增 `frontend/src/modules/monitor/pages/ServerMetricsPage.test.tsx`：渲染真实页面，通过查询 hook 精确验证 `serverId` 与时间范围；切换到 7 天、再切回 24 小时，分别断言 `from`/`to` 跨度、`maxPoints = 500` 和指标类型。
- 更新 M12 测试计划用例 500；生产页面行为未修改。

#### 验证

- 聚焦页面测试：**1 个文件 / 1 项通过**。
- 前端完整测试：**99 个文件 / 776 项通过**；stderr 有两条 jsdom navigation 未实现提示，退出码为 0。
- `npm --prefix frontend run typecheck`、`format:check`：通过。
- `npm --prefix frontend run lint`：0 错误，3 条既有 Fast Refresh 警告（`badge.tsx`、`button.tsx`、`tabs.tsx`）。
- `npm --prefix frontend run build`：TypeScript 与 Vite 生产构建通过；既有大 chunk 警告未处理。
- `git diff --check`：通过。
- 未做浏览器联调；未启动 Vite、Chrome/CDP、后端服务或容器。

#### 未做

- M12 其余未覆盖页面与探测结果展示测试仍需逐项对照 09-test-plan；本轮只完成用例 500。

### 一百零五、M12 探测详情可用率页面回归（2026-10-30）

#### 改动

- 新增 `frontend/src/modules/monitor/pages/ProbeDetailPage.test.tsx`，覆盖用当前页 20 条记录中的 7 条成功计算为 35%，同时验证页面明确标注「当前页」口径；接口总量设为 40，防止误把当前页比例描述为全量比例。
- 覆盖无记录时显示空态且不显示 `0%`；更新 M12 测试计划用例 513。生产页面行为未修改。

#### 验证

- 聚焦页面测试：**1 个文件 / 2 项通过**。
- 前端完整测试：**98 个文件 / 775 项通过**；进程有两条 jsdom navigation 提示，退出码为 0。
- `npm --prefix frontend run typecheck`、`format:check`：通过。
- `npm --prefix frontend run lint`：0 错误，3 条既有 Fast Refresh 警告（`badge.tsx`、`button.tsx`、`tabs.tsx`）。
- `npm --prefix frontend run build`：TypeScript 与 Vite 生产构建通过；既有主 chunk 大于 500 kB 的警告未处理。
- `git diff --check`：通过。
- 未做浏览器联调；本轮未启动 Vite 开发服务器、Chrome/CDP 或后端服务。

#### 未做

- M12 其余未覆盖页面与探测结果展示测试仍需逐项对照 09-test-plan；本轮只完成探测详情可用率。

### 一百零四、M12 指标曲线空数据空态回归（2026-10-30）

#### 改动

- 在现有 `frontend/src/modules/monitor/components/MetricSeriesChart.test.tsx` 新增空序列回归：`points = []` 时显示完整空态文案，且不初始化 ECharts、不调用 `setOption`。
- 更新 M12 测试计划用例 499；生产组件行为未修改。

#### 验证

- 聚焦组件测试：**1 个文件 / 2 项通过**。
- 前端完整测试：**97 个文件 / 773 项通过**；进程有两条 jsdom navigation 提示，退出码为 0。
- `npm --prefix frontend run typecheck`、`format:check`：通过。
- `npm --prefix frontend run lint`：0 错误，3 条既有 Fast Refresh 警告（`badge.tsx`、`button.tsx`、`tabs.tsx`）。
- `npm --prefix frontend run build`：TypeScript 与 Vite 生产构建通过；既有主 chunk 大于 500 kB 的警告未处理。
- `git diff --check`：通过。
- 未做浏览器联调；本轮未启动 Vite 开发服务器、Chrome/CDP 或后端服务。

#### 未做

- M12 其余未覆盖页面与探测结果展示测试仍需逐项对照 09-test-plan；本轮只完成曲线空列表空态。

### 一百零三、M12 总览页空值呈现回归（2026-10-30）

#### 改动

- 新增 `frontend/src/modules/monitor/pages/OverviewPage.test.tsx`，mock 总览查询 hook、渲染真实页面；验证 `metrics[KIND] = null` 和缺失键显示「—」、真实 `0` 显示「0」，并验证 `sampledAt = null` 显示「无数据」。
- 更新 M12 测试计划用例 496；生产页面行为未修改。

#### 验证

- `npm --prefix frontend run test -- --pool=vmThreads src/modules/monitor/pages/OverviewPage.test.tsx`：2 项通过。
- `npm --prefix frontend run test -- --pool=vmThreads`：97 个文件、772 项测试通过；stderr 有两条 jsdom 导航未实现提示，进程退出码为 0。
- `npm --prefix frontend run typecheck`：通过。
- `npm --prefix frontend run format:check`：通过。
- `npm --prefix frontend run lint`：0 错误、3 条既有 Fast Refresh 警告（`badge.tsx`、`button.tsx`、`tabs.tsx`）。
- 未启动 Vite、浏览器/CDP 或后端服务。

#### 未做

- M12 其余未覆盖页面与 API / 探测结果展示测试仍需逐项对照 09-test-plan；本轮仅完成总览页空值呈现。

### 一百零二、M12 指标曲线空值断点回归（2026-10-30）

#### 改动

- 新增 `frontend/src/modules/monitor/components/MetricSeriesChart.test.tsx`，在 `echarts.init().setOption()` 边界检查平均值序列；测试数据包含正数、`null` 与真实 `0`，断言结果为 `[15, null, 0]` 且 `connectNulls = false`。
- 更新 M12 测试计划用例 497/498，分别关联 null 断点与不可补零判据。生产图表行为未修改。
- 该组件测试只验证传给 ECharts 的 option，不验证 Canvas 像素或浏览器布局。

#### 验证

- `npm --prefix frontend run test -- --pool=vmThreads src/modules/monitor/components/MetricSeriesChart.test.tsx`：1 项通过。
- `npm --prefix frontend run test -- --pool=vmThreads`：96 个文件、770 项测试通过；stderr 有两条 jsdom 导航未实现提示，进程退出码为 0。
- `npm --prefix frontend run typecheck`：通过。
- `npm --prefix frontend run format:check`：通过。
- `npm --prefix frontend run lint`：0 错误、3 条既有 Fast Refresh 警告（`badge.tsx`、`button.tsx`、`tabs.tsx`）。
- 未启动 Vite、浏览器/CDP 或后端服务。

#### 未做

- M12 其余未覆盖的页面与图表测试仍需逐项对照 09-test-plan；本轮只覆盖用例 497/498。

### 一百零一、M12 告警页 Vitest 回归（2026-10-30）

#### 改动

- 新增 `frontend/src/modules/monitor/pages/AlertsPage.test.tsx`，4 项页面回归覆盖状态与级别过滤、筛选变化回到第 1 页、确认与静默分别提交各自 mutation、静默需在独立对话框确认时长、缺少权限时按钮仍可见且禁用并带原生 `title` 说明。
- 筛选测试仅替换 Radix Select 交互为原生 select；列表表格、权限上下文与确认/静默对话框均使用真实组件。mutation 的调用参数与交互前不调用均有精确断言。
- `09-test-plan.md` 用例 503–506 已链接到 `AlertsPage.test.tsx`；测试判据与生产行为未改。

#### 验证

- `npm --prefix frontend run test -- --pool=vmThreads src/modules/monitor/pages/AlertsPage.test.tsx`：**4 条通过**。
- `npm --prefix frontend run test -- --pool=vmThreads`：**95 个文件、769 项测试通过**；stderr 有两条 jsdom 导航未实现提示，进程退出码为 0。
- `npm --prefix frontend run typecheck`：通过。
- `npm --prefix frontend run format:check`：通过；新增测试已用 Prettier 格式化。
- `npm --prefix frontend run lint`：0 错误、3 条既有 Fast Refresh 警告（`badge.tsx`、`button.tsx`、`tabs.tsx`）。
- Vitest 默认 worker 在 `src/test/setup.ts` 注册 `afterEach` 时失败，导致既有 `ContainersPage.test.tsx` 也在 0 tests 阶段失败；同一既有用例在 `vmThreads` 下 6 条通过。本轮以兼容 worker 验证，不改全局 Vitest 配置。
- 未启动 Vite、浏览器/CDP 或后端服务。

#### 未做

- M12 其余页面级 Vitest 覆盖仍未全部落地；本次只覆盖告警页。

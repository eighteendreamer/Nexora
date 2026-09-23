# Nexora_Task 权限矩阵

> 依据：实施文档 §13（M03 权限命名）、§15（M05 的高危操作清单）、§56（数据隔离）
> 同层：`01-module-design.md`（决策）、`04-api-contract.md`（§12 接口对照）、
> `06-event-contract.md`、`09-test-plan.md`（§12 测试清单的归位）
> 上游：`Nexora_Requirement/05-permission-matrix.md`（**格式基准**）、`Nexora_Project/05-permission-matrix.md`
> 状态：设计稿。**必须在编码前定**——权限点漏登记是**静默失败**
> （00-scope §六：「`05-permission-matrix.md` 要在编码前定，否则权限点会漏登记」）

---

## 1. 与 M03 的分工（**先划清，再定义权限点**）

M08 **不实现权限判定**，只**声明权限点**并**消费 M03 的判定结果**。

| # | 谁 | 做什么 | M08 碰吗 |
|---|---|---|---|
| 1 | **M03** | 维护 `iam_permission` 表与内置角色模板（`IamPermissionCatalog`） | ❌ |
| 2 | **M03** | 扫描 `@RequiresPermission` 注解，**启动时幂等同步**权限点进 `iam_permission` | ❌ |
| 3 | **M03** | `PermissionCheckerImpl`：判定「当前用户是否持有权限点」 | ❌ |
| 4 | **M03** | `PermissionDeniedEvent` 的唯一埋点（`PermissionCheckerImpl.require`） | ❌ |
| 5 | **M03** | 从请求头解析租户（`TenantContextInterceptor`） | ❌ |
| 6 | **M06** | **可见性判定**（`ProjectVisibilityFacade`）与**项目角色**（`ProjectQueryFacade.projectRoleOf`） | ❌ |
| 7 | **M06** | 治理者规则（数据范围 `ALL` = 项目内隐式 `OWNER`，决策 D78） | ❌ |
| 8 | **M03** | 数据范围解析（`IamQueryFacade.resolveDataScope`） | ❌（**M08 连它都不直接用**——见下） |
| 9 | **M08** | **声明 15 个权限点** + 在 35 个端点上标 `@RequiresPermission` | ✅ |
| 10 | **M08** | **项目角色要求的判定**（`≥ MEMBER` / `≥ OWNER`）——调用 M06 拿到角色后**自己比等级** | ✅ |
| 11 | **M08** | **内控层**（四眼原则、状态机前置条件） | ✅ |
| 12 | **M08** | **`allowedActions` 的计算**（五层判定的交集） | ✅ |

### 1.1 M08 与 M07 的一处**重要差异**：M08 不直接消费数据范围

| 模块 | 数据范围怎么用 |
|---|---|
| **M07** | 调 `IamQueryFacade.resolveDataScope` → 拿到 `DataScopeSnapshot` → **自己拼 SQL 条件**（`project_id IN (...)` / 部门路径 / `SELF` 的 `created_by` 或 `owner`） |
| **M08** | **完全不碰数据范围** → 调 `ProjectVisibilityFacade.visibleProjects` → 拿到**已经算好的可见项目集合** → 拼 `project_id IN (...)` |

**为什么 M08 能少这一层**：任务的可见性**就是**项目的可见性
（`01-module-design.md` §4.2）。项目可见性的计算里已经包含了数据范围、部门路径、
项目成员、治理者规则——**M08 不需要把它们再算一遍**。

> **这是本模块相对 M07 的一处结构简化。**
> M07 是第一个「既依赖项目、又有自己的数据范围翻译」的模块，
> 因此它必须处理「`SELF` 范围下 `owner_employee_id` 还是 `created_by_employee_id`」
> 这类问题。**M08 没有这类问题**——因为任务没有「草稿」这个只有创建者可见的状态
> （`01-module-design.md` §4.3：任务必然属于一个项目）。
>
> **收益**：M08 少一条自己翻译数据范围的路径，就少一类越权。
> **代价**：M08 的可见性**完全**受制于 M06 的正确性——但这本来就是设计意图
> （AGENTS.md：同一规则只能有一个可信实现）。

### 1.2 为什么 M08 **不自行拼条件**（除了 `project_id IN (...)`）

M08 唯一自己拼的条件是 `project_id IN (可见项目 id 列表)`（或 `unrestricted` 时**不加条件**）。
**其它一律不拼**：

| ✗ 不要拼 | 为什么 |
|---|---|
| `assignee_employee_id = 当前用户` | 那是 `SELF` 范围的语义，而**它已经在项目可见性里体现过了**。再拼一次 = 把「能看项目」收窄成「只能看自己的任务」——**静默漏读** |
| `created_by_employee_id = 当前用户` | 同上 |
| 部门路径前缀 | 同上（部门维度在项目可见性里） |
| `organization_id = ?` | M08 **不建** `organization_id`（`01-module-design.md` §5.2） |

### 1.3 与 M06 必须一致的四处

| # | 必须一致的东西 | 为什么 |
|---|---|---|
| 1 | 项目角色的**等级顺序**（`VIEWER(1) < MEMBER(2) < OWNER(3)`） | M08 的「≥ MEMBER」判定要与 M06 的 `ProjectRoleGuard` 用同一套顺序。**顺序不一致会让「在项目页能改、在任务页不能改」** |
| 2 | 治理者的**判定来源**（数据范围 `ALL`） | M08 **不自己判**——用 M06 返回的 `governor` 标记（O-25 的修复） |
| 3 | `projectRoleOf` 返回 **`String`**（不是枚举） | M06 的决策 D61：「M08 因为 M06 加了一个角色值而编译失败」是不必要的耦合。**M08 必须处理未知值**（安全方向：当作 `VIEWER`） |
| 4 | 「项目可写」的判定（归档） | 用 `ProjectQueryFacade.isProjectWritable`，**不自己查 M06 的表** |

---

## 2. 企业上下文恒为 `0`

**与 M07 逐字同源**：M03 的 `OrganizationContextInterceptor` 只覆盖
`^/api/v1/organizations/(\d+)(/|$)`，而 M08 的路径是 `/api/v1/tasks/**` 与
`/api/v1/projects/*/tasks/**` → **`OrganizationContext.get()` 恒为 `0`**。

| 事实 | 结论 |
|---|---|
| `PermissionCheckerImpl.hasPermission` 会读 `OrganizationContext.get()` | 企业级（`ORG_*`）角色**不参与**任务接口的权限判定 |
| M08 的接口**不接收** `organizationId` 参数 | 同上 |
| M08 的接口**不返回** `organizationId` | 同上 |

**三条备选路径**（与 M07 的 §2 同构，供评审选择）：

| 方案 | 做法 | 代价 |
|---|---|---|
| **A（本稿采用）** | 接受现状：`ORG_*` 角色对任务接口无效 | 企业管理员看不到任务（**但这是「项目成员」这一维度的正确行为**——任务属于项目，不属于企业） |
| B | 让 `OrganizationContextInterceptor` 也覆盖 `/api/v1/projects/*/tasks/**` | 需要从路径或项目反查企业 → 多一次查询，且**任务本来就不该按企业授权** |
| C | 给任务接口加 `organizationId` 参数 | 引入第二个真相来源（`01-module-design.md` §5.2 已否决） |

**登记为 D63 待评审**（与 M07 的 D74 同类）。

---

## 3. 权限点定义（**15 个，三段命名**）

### 3.1 命名的硬约束：**最多三段**

`PermissionCode` 的正则（`PermissionCode.java` 第 26–27 行）：

```java
private static final Pattern PATTERN =
        Pattern.compile("^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*){1,2}$");
```

| 约束 | 值 | 来源 |
|---|---|---|
| 段数 | **2–3 段**（`{1,2}` 表示冒号后再有 1–2 段） | 正则 |
| 最长 | **96** 字符 | `MAX_LENGTH = 96` |
| 库层 | `core.iam_permission` 的 `ck_iam_permission_code_format` | `V300__iam_core_tables.sql` 第 80 行 |
| 不支持通配符 | 决策 D15（通配符会让「是否被授予」不可静态枚举） | `PermissionCode` 的 Javadoc |

> **★ 四段无法注册。** `task:worklog:hours:manage` 会**在启动时**抛
> `IAM_PERMISSION_CODE_INVALID`——这是**好事**（启动即失败），
> 但代价是**整个应用起不来**。因此 M08 的权限点**全部**控制在三段以内。

**M08 的 15 个权限点，逐条核对段数与长度**：

| # | 权限点 | 段数 | 长度 | 说明 |
|---|---|---|---|---|
| 1 | `task:view` | 2 | 9 | 查看任务列表 / 详情 / 评论 / 附件 / 变更记录 / 工时 / 自定义字段 |
| 2 | `task:create` | 2 | 11 | 创建任务或缺陷 |
| 3 | `task:update` | 2 | 11 | 修改基本信息、`start`、`submit-review`、`complete`、`request-changes`、改类型 |
| 4 | `task:assign` | 2 | 11 | 分配 / 变更 / 取消负责人 |
| 5 | `task:move` | 2 | 9 | 移动层级（改父，**会批量改后代路径**） |
| 6 | `task:cancel` | 2 | 11 | 取消任务（终态） |
| 7 | `task:reopen` | 2 | 11 | 重新打开（Bug） |
| 8 | `task:verify` | 2 | 11 | 确认修复（Bug，**四眼原则**） |
| 9 | `task:comment` | 2 | 12 | 添加评论 |
| 10 | `task:comment:delete` | **3** | 19 | 删除评论（**含他人评论**） |
| 11 | `task:attachment` | 2 | 15 | 登记 / 更新附件元数据 |
| 12 | `task:attachment:delete` | **3** | 22 | 删除附件 |
| 13 | `task:link:manage` | **3** | 16 | 关联 / 解除关联需求；挂 / 摘标签 |
| 14 | `task:worklog` | 2 | 12 | 登记 / 修改 / 删除工时明细 |
| 15 | `task:custom-field:manage` | **3** | 25 | 写任务级自定义字段取值 |

**最长的是 `task:custom-field:manage`（25 字符），远低于 96 的上限。**
**四个三段权限点**（#10 / #12 / #13 / #15）——**没有四段**。

### 3.2 为什么是这 15 个（设计依据）

| 权限点 | 为什么**独立**（而不是合并进别的） |
|---|---|
| `task:view` | 读与写的分离是全平台的基本约定 |
| `task:create` | 与 `update` 分离：能建不能改（实习生录任务）是常见配置 |
| `task:update` | 核心的「改」能力 |
| `task:assign` | **与 `update` 分离**：「改标题」与「换人」是两件不同的事；且负责人变更会**触发通知**（M19），影响面不同 |
| `task:move` | **与 `update` 分离**：它**批量改后代路径**，是唯一会「一次改动影响多行」的操作 |
| `task:cancel` | **与 `update` 分离**：取消是**终态**（不可逆）。能改不能取消是常见的分级 |
| `task:reopen` | **与 `update` 分离**：重新打开会**清空 `completedAt`**，且它是「否定一次完成」，语义特殊 |
| `task:verify` | **与 `update` 分离**：它是 Bug 的**外部验收**，且受四眼原则约束。能修不能验收是 Bug 流程的核心分工 |
| `task:comment` | 与 `view` 分离（能看不能评） |
| `task:comment:delete` | **与 `comment` 分离**：否则每个能评论的人都能删**别人的**评论 |
| `task:attachment` | 与 `update` 分离：附件有独立的体积上限与外部存储语义 |
| `task:attachment:delete` | **与 `attachment` 分离**：删除会让外部对象键失效 |
| `task:link:manage` | **一个点管两组关联**（需求 + 标签）：它们都是「挂/摘」语义，且**权限人群相同**（都是「整理任务的人」）。**分成两个点会让角色配置多一倍的勾选项，而实际没人会只给一个** |
| `task:worklog` | **一个点管增删改**：与 M07 的 `attachment` 同理——工时明细是一个整体概念，「能记不能改」的配置没有实际场景 |
| `task:custom-field:manage` | **与 `update` 分离**：自定义字段的取值受 M04 的校验，且它是**租户级配置**的消费方 |

### 3.3 刻意**不定义**的权限点

| 不定义 | 为什么 |
|---|---|
| `task:worklog:view` | 工时是任务详情的组成部分（与评论、附件同理）。**能看任务就能看工时**。登记为 D15 待评审（若租户认为工时敏感，需要的是「更细的数据范围」，而不是「看不到任务的详情却看得到工时」） |
| `task:list` / `task:pool` | 「列表」不是独立能力——`task:view` 覆盖它 |
| `task:board` / `task:tree` | 视图不是权限。**能看任务就能看它的各种视图**（否则「看不到看板但看得到列表」是没有意义的状态） |
| `task:transition` | 状态流转**按动作**拆成 5 个点（`update` 覆盖 4 个、`cancel`/`reopen`/`verify` 各 1 个），**不做「一个点管全部流转」**——那会让「只能开始不能完成」无法表达 |
| `task:delete` | **没有删除任务的接口**（`04-api-contract.md` §3.8）→ 不需要权限点 |
| `task:export` | 导出归 M13（§45） |
| `task:clone` | §18 未列 |
| **`issue:*`** | **Issue 不是独立资源**（`01-module-design.md` §4.1）→ **没有独立权限点**。缺陷列表用 `task:view`（`04-api-contract.md` §5.2） |
| `task:platform:*` | M08 **没有跨租户需求**（`04-api-contract.md` §11 第 9 条） |
| `task:template:manage` | §18 未列「任务模板」（`01-module-design.md` §15.1） |
| `task:dependency:manage` | §18 未列任务依赖（`01-module-design.md` §15.2） |
| `task:type:manage` | 改类型用 `task:update`（`04-api-contract.md` §3.5）。**它虽高危，但「高危」与「独立权限点」是两件事**（§3.4） |

### 3.4 **权限点的风险等级 ≠ 动作的风险等级**（**M07 已澄清，M08 沿用**）

| 概念 | 定义 | 例子 |
|---|---|---|
| **权限点的风险等级** | 授予这个权限点本身有多危险（`IamPermissionCatalog.PermissionPoint.highRisk`）→ **授予与使用均需二次确认** | `iam:role:assign`、`iam:user:reset-password`、`iam:platform:manage` |
| **动作的风险等级** | 执行这个动作有多危险 → **动作需要二次确认** | `task.cancel`、`task.move`、`task.type.change`、`task.attachment.delete`、`task.worklog.delete` |

**M08 的 15 个权限点，`highRisk` 全部为 `false`。**

| 为什么不设高危权限点 | 理由 |
|---|---|
| 权限点的 `highRisk` 语义是「**授予这个权限点**本身就是高危操作」（例如 `iam:role:assign` 授予角色 = 提权） | M08 的权限点都是**业务能力**，授予它们不构成提权（持有 `task:cancel` 只能取消任务，不能改权限） |
| 动作的高危由**接口的二次确认**表达（`04-api-contract.md` §1.8） | 两者分开后，「给某人 `task:cancel`」是一次普通的角色配置，而「取消这个任务」需要二次确认 |

> **★ 这条区分的实际影响**：M08 在 `IamPermissionCatalog` 里注册 15 个权限点时，
> `highRisk` **全部写 `false`**。**不要因为 `task:cancel` 的动作高危就把它标成高危权限点**——
> 那会让「配置角色」这个动作莫名其妙地要求二次确认。

---

## 4. 角色 × 权限点矩阵

### 4.1 完整矩阵（7 个内置角色 × 15 个权限点）

| 权限点 | `PLATFORM_ADMIN` | `TENANT_OWNER` | `TENANT_ADMIN` | `TENANT_MEMBER` | `ORG_OWNER` | `ORG_ADMIN` | `ORG_MEMBER` |
|---|---|---|---|---|---|---|---|
| `task:view` | ✅ | ✅ | ✅ | **✅** | ❌ | ❌ | ❌ |
| `task:create` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `task:update` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `task:assign` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `task:move` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `task:cancel` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `task:reopen` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `task:verify` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `task:comment` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `task:comment:delete` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `task:attachment` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `task:attachment:delete` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `task:link:manage` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `task:worklog` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| `task:custom-field:manage` | ✅ | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ |
| **持有数** | **15** | **15** | **15** | **1** | **0** | **0** | **0** |

**实现方式**（`05-permission-matrix.md` §8.1 会精确到行）：

| 角色 | 怎么拿到这 15 个 |
|---|---|
| `PLATFORM_ADMIN` | `crossModulePrefixes` 追加 `"task:"` → 按前缀匹配拿到全部 15 个 |
| `TENANT_OWNER` | `TENANT_COMMON_CROSS` 追加 `"task:"` → 同上 |
| `TENANT_ADMIN` | 同 `TENANT_OWNER`（共用 `TENANT_COMMON_CROSS`） |
| `TENANT_MEMBER` | `crossModulePrefixes` **追加 `"task:view"`**（**只加这一个，不加 `"task:"`**） |
| `ORG_OWNER` / `ORG_ADMIN` / `ORG_MEMBER` | **不动**（企业级角色不参与任务接口的权限判定，§2） |

### 4.2 `TENANT_OWNER` 与 `TENANT_ADMIN` 完全相同的 15 个权限点——这正常吗？

**正常。** M06 与 M07 都是同样的形态：

```text
TENANT_OWNER 与 TENANT_ADMIN 的差异只有一项：audit:log:export（数据外带能力）
```

`IamPermissionCatalog` 的注释原文：「抽出来是为了让『共有什么』只有一处定义：
OWNER 与 ADMIN 的差异只有 `audit:log:export`……若把共有部分各写一遍，
下次调整共有项时极易只改一处——那正是 AGENTS.md 禁止的『同一规则两套实现』」。

**M08 的 `task:` 走 `TENANT_COMMON_CROSS`（两者共用）** → 它们对任务的能力相同。
**这是刻意的**：任务管理是**日常研发管理**，不是「数据外带」，
因此不需要按责任层级区分。

### 4.3 `TENANT_MEMBER` 只有 `task:view` —— 够用吗？

| 问题 | 回答 |
|---|---|
| 普通成员能看到任务吗？ | **能**（`task:view`） |
| 能看到**哪些**任务？ | 由**三层收窄**决定：① 数据范围（M03 → M06）② 项目可见性（M06）③ 项目角色（M06） |
| 能评论吗？ | **不能**（默认）。这是刻意的：**默认指向更严**（§4.4） |
| 想让他能评论怎么办？ | 租户自建角色并勾上 `task:comment` |

### 4.4 为什么 `TENANT_MEMBER` 的默认值指向**更严**（**O-13 的教训**）

`docs/CHECKLIST.md` O-13 与 `IamPermissionCatalog` 的注释：

> 内置角色的默认权限点**不随升级刷新**（`BuiltInRoleProvisioner` 刻意「已存在则跳过」）

**因此 M08 加进 `TENANT_MEMBER` 的每一个权限点，发出去就改不回来。**

| 方向 | 后果 |
|---|---|
| **更严（本稿）**：只给 `task:view` | 租户觉得不够 → **可以自己放宽**（建自定义角色） |
| 更宽：给 `task:` 全部 | 租户觉得太松 → **改不回来**（默认模板已复制到每个租户名下） |

**这条判断与 M06 的 D73、M07 的 §4.5.4 逐字同源。**

### 4.5 `ORG_*` 为什么全是 ❌（**静默失败的说明**）

| 事实 | 后果 |
|---|---|
| `ORG_*` 的 `crossModulePrefixes` 是 `ORG_LEVEL_CROSS = List.of("organization:")` | 它们**只**拿到 `organization:*` 权限点 |
| M03 的 `PermissionCheckerImpl.hasPermission` 读 `OrganizationContext.get()` | 而 `/api/v1/tasks/**` 下它恒为 `0` → 企业级角色**根本不会被判定** |
| **因此**：企业管理员**看不到任何任务**，且**不报错**（菜单不显示、接口 403） |

**这是正确行为，不是缺陷**：任务的授权维度是「项目成员」，不是「企业成员」。
企业管理员要管任务，应当**被加进项目**（成为 `OWNER`/`MEMBER`）。
**登记为 D63 待评审**（§2 的三个方案）。

> **★ 「静默失败」的意思**：`ORG_ADMIN` 登录后**看不到任务菜单**——
> 用户不会认为「这是权限设计」，只会认为「系统有问题」。
> **对价**：`05-permission-matrix.md` 的这份表 + `09-test-plan.md` §4.2 的
> 「每个权限点至少被一个内置角色持有」断言，让这个状态是**被记录的**而不是被猜的。

### 4.6 推荐的数据范围配置（**给运维的落地建议**）

内置角色只解决「有没有权限点」，**「能看多少」由数据范围决定**（M03 的概念，M06 执行）。

| 角色 | 推荐数据范围 | 理由 |
|---|---|---|
| `TENANT_OWNER` | `ALL` | 治理者：全部项目可见（**项目内隐式 `OWNER`**，M06-D78） |
| `TENANT_ADMIN` | `ALL` | 同上 |
| `TENANT_MEMBER` | `DEPARTMENT_AND_SUB` 或 `SELF` | **指向更严**：普通成员只应看到自己部门（或自己参与）的项目 |
| `ORG_OWNER` / `ORG_ADMIN` | `ORGANIZATION` | 对任务接口**无效**（§4.5） |
| `ORG_MEMBER` | `SELF` | 同上 |

> **`SELF` 范围在 M08 的语义**：M06 把 `SELF` 翻译成「我是成员的项目」
> （M06 的 `ProjectVisibilityResolver`）。**M08 不关心它怎么翻译**——
> 拿到的就是「可见项目 id 列表」（§1.1）。

---

## 5. 落地为 `@RequiresPermission`（**35 行全量对照**）

### 5.1 注解的形态

```java
@RequiresPermission(value = "task:update")
```

**`logical` 参数不使用**（M08 没有「多权限点任一/全部」的场景——
`task:link:manage` 一个点管两组关联，正是为了避开它）。

### 5.2 全量对照表（**35 个端点**）

| # | 方法与路径 | 注解 | 类级还是方法级 |
|---|---|---|---|
| 1 | `POST /api/v1/tasks` | `@RequiresPermission("task:create")` | 方法级 |
| 2 | `GET /api/v1/tasks` | `@RequiresPermission("task:view")` | 方法级 |
| 3 | `GET /api/v1/tasks/{taskId}` | `@RequiresPermission("task:view")` | 方法级 |
| 4 | `PATCH /api/v1/tasks/{taskId}` | `@RequiresPermission("task:update")` | 方法级 |
| 5 | `POST /api/v1/tasks/{taskId}/type` | `@RequiresPermission("task:update")` | 方法级 |
| 6 | `PUT /api/v1/tasks/{taskId}/assignee` | `@RequiresPermission("task:assign")` | 方法级 |
| 7 | `PUT /api/v1/tasks/{taskId}/parent` | `@RequiresPermission("task:move")` | 方法级 |
| 8 | `POST /api/v1/tasks/{taskId}/start` | `@RequiresPermission("task:update")` | 方法级 |
| 9 | `POST /api/v1/tasks/{taskId}/submit-review` | `@RequiresPermission("task:update")` | 方法级 |
| 10 | `POST /api/v1/tasks/{taskId}/complete` | `@RequiresPermission("task:update")` | 方法级 |
| 11 | `POST /api/v1/tasks/{taskId}/request-changes` | `@RequiresPermission("task:update")` | 方法级 |
| 12 | `POST /api/v1/tasks/{taskId}/cancel` | `@RequiresPermission("task:cancel")` | 方法级 |
| 13 | `POST /api/v1/tasks/{taskId}/reopen` | `@RequiresPermission("task:reopen")` | 方法级 |
| 14 | `POST /api/v1/tasks/{taskId}/verify` | `@RequiresPermission("task:verify")` | 方法级 |
| 15 | `GET /api/v1/projects/{projectId}/tasks` | `@RequiresPermission("task:view")` | 方法级 |
| 16 | `GET /api/v1/projects/{projectId}/issues` | `@RequiresPermission("task:view")` | 方法级 |
| 17 | `GET /api/v1/projects/{projectId}/tasks/tree` | `@RequiresPermission("task:view")` | 方法级 |
| 18 | `GET /api/v1/projects/{projectId}/tasks/board` | `@RequiresPermission("task:view")` | 方法级 |
| 19 | `GET /api/v1/tasks/{taskId}/comments` | `@RequiresPermission("task:view")` | 方法级 |
| 20 | `POST /api/v1/tasks/{taskId}/comments` | `@RequiresPermission("task:comment")` | 方法级 |
| 21 | `DELETE /api/v1/tasks/{taskId}/comments/{commentId}` | `@RequiresPermission("task:comment:delete")` | 方法级 |
| 22 | `GET /api/v1/tasks/{taskId}/attachments` | `@RequiresPermission("task:view")` | 方法级 |
| 23 | `POST /api/v1/tasks/{taskId}/attachments` | `@RequiresPermission("task:attachment")` | 方法级 |
| 24 | `DELETE /api/v1/tasks/{taskId}/attachments/{attachmentId}` | `@RequiresPermission("task:attachment:delete")` | 方法级 |
| 25 | `GET /api/v1/tasks/{taskId}/requirements` | `@RequiresPermission("task:view")` | 方法级 |
| 26 | `PUT /api/v1/tasks/{taskId}/requirements` | `@RequiresPermission("task:link:manage")` | 方法级 |
| 27 | `GET /api/v1/tasks/{taskId}/labels` | `@RequiresPermission("task:view")` | 方法级 |
| 28 | `PUT /api/v1/tasks/{taskId}/labels` | `@RequiresPermission("task:link:manage")` | 方法级 |
| 29 | `GET /api/v1/tasks/{taskId}/work-logs` | `@RequiresPermission("task:view")` | 方法级 |
| 30 | `POST /api/v1/tasks/{taskId}/work-logs` | `@RequiresPermission("task:worklog")` | 方法级 |
| 31 | `PATCH /api/v1/tasks/{taskId}/work-logs/{workLogId}` | `@RequiresPermission("task:worklog")` | 方法级 |
| 32 | `DELETE /api/v1/tasks/{taskId}/work-logs/{workLogId}` | `@RequiresPermission("task:worklog")` | 方法级 |
| 33 | `GET /api/v1/tasks/{taskId}/change-logs` | `@RequiresPermission("task:view")` | 方法级 |
| 34 | `GET /api/v1/tasks/{taskId}/custom-fields` | `@RequiresPermission("task:view")` | 方法级 |
| 35 | `PUT /api/v1/tasks/{taskId}/custom-fields` | `@RequiresPermission("task:custom-field:manage")` | 方法级 |

### 5.3 类级还是方法级：**全部用方法级**

| 方案 | 为什么不用 |
|---|---|
| 类级 `@RequiresPermission("task:view")` + 方法级覆盖 | M08 的 35 个端点里有 **15 个是 `task:view`**，20 个是别的。类级只能省 15 行，而代价是「读代码时要先看类级再看方法级才能确定这个端点的权限点」——**可读性损失 > 收益** |

### 5.4 四个易错点

| # | 易错点 | 后果 |
|---|---|---|
| 1 | **`GET /api/v1/projects/{projectId}/issues` 漏标** | 缺陷列表对**任何登录用户**开放。**不报错**——因为它「看起来像 M06 的路径」 |
| 2 | **`POST /api/v1/tasks/{taskId}/verify` 误用 `task:update`** | 「能改的人就能验收」→ 四眼原则的分工失效 |
| 3 | **`PUT .../requirements` 与 `PUT .../labels` 误用 `task:update`** | 关联管理变成「能改任务就能改关联」，而 `task:link:manage` 就没人用了（**权限点有定义但无人使用**） |
| 4 | **`task:comment:delete` 误写成 `task:comment`** | 每个能评论的人都能删**别人的**评论（`02-domain-model.md` 的软删除理由会被绕过） |

> **这四个易错点全部会被 `09-test-plan.md` §4.2 的架构测试覆盖**：
> 扫描所有 `@RequestMapping` 方法，断言「方法数 == 带 `@RequiresPermission` 的方法数」
> （**无遗漏**）+ 「注解值都在 15 个权限点里」（**无拼写错误**）。

---

## 6. 五层判定与**不可调换的顺序**

### 6.1 读操作的判定（3 层）

```text
① 权限点（@RequiresPermission → M03 的 PermissionChecker）
② 可见性（任务所属项目是否可见 → M06 的 ProjectVisibilityFacade）
③ 项目角色（≥ VIEWER → M06 的 ProjectQueryFacade.projectRoleOf + 本地比等级）
```

> **③ 对读操作的要求是「≥ VIEWER」**：只要是项目成员（含观察者）就能看任务。
> 而**可见性（②）已经覆盖了「非成员但项目可见」的情况**（例如治理者）。
> **因此 ③ 在 M08 的读路径上实际上不构成额外限制**——它存在的意义是
> **让「读」与「写」用同一套判定骨架**（写是 `≥ MEMBER`）。

### 6.2 写操作的判定（7 步，**顺序不可调换**）

```text
① 登录态（M03 的拦截器，未登录 401）
② 权限点（@RequiresPermission，不通过 403）
③ 可见性（isProjectVisible；不可见 → TASK_NOT_FOUND，**不是 403**）
④ 项目只读（isProjectWritable；已归档 → TASK_PROJECT_ARCHIVED）
⑤ 项目角色（≥ MEMBER，或 governor）
⑥ 状态机 + 额外前置条件（TaskStatusPolicy）
⑦ 内控（四眼原则等）
```

### 6.3 顺序不可调换的**四个理由**

| # | 顺序 | 调换的后果 |
|---|---|---|
| 1 | **权限点（②）在可见性（③）之前** | 反过来会让「没权限的人」与「看不到的人」都得到 `TASK_NOT_FOUND`——**用户无法区分「我该找管理员开权限」与「这个任务不在我的范围」** |
| 2 | **可见性（③）在项目角色（⑤）之前** | 反过来会对「看不到这个项目的人」返回 `TASK_PERMISSION_DENIED`——**泄露了「这个任务存在」这一事实**（O-25 的反面：不该泄露的信息被泄露了） |
| 3 | **项目只读（④）在状态机（⑥）之前** | 反过来会对**归档项目**下的任务返回「状态流转非法」——**用户会去查状态机，而真正的原因是项目归档了**（O-27 的同类问题：错误指向错误的字段） |
| 4 | **状态机（⑥）在持久化之前** | 反过来会**先改数据再报错**（M05 的教训；`02-domain-model.md` §3.4 的 8 步顺序） |

### 6.4 治理者（`governor`）

| 层 | 治理者是否豁免 |
|---|---|
| ② 权限点 | **不豁免**（治理者也必须持有权限点） |
| ③ 可见性 | 治理者的数据范围是 `ALL` → **可见性判定必然通过**（M06 的 `VisibleProjects.all()`） |
| ④ 项目只读 | **不豁免**（归档是项目级冻结） |
| ⑤ 项目角色 | **豁免**（治理者视为隐式 `OWNER`，M06 决策 D78） |
| ⑥ 状态机 | **不豁免** |
| ⑦ 四眼原则 | **不豁免**（`01-module-design.md` §4.4.4） |

**治理者的判定来源**：**不自己判**——用 M06 返回的 `governor` 标记（O-25 的修复）。

> **★ O-25 的教训必须写在这里**：O-25 的根因是「后端允许、界面挡住」，
> 而它之所以发生，是因为**前端拿不到「你是治理者」这个事实**。
> M06 已修（项目详情返回 `governor`），**M08 的任务详情也必须返回它**
> （`04-api-contract.md` §3.3）。
> **`09-test-plan.md` §3.11 的核心断言**：「后端 `allowedActions` 里的每个动作，
> 前端对应按钮**必须可点**」——这条断言的**根因检查**就是「`governor` 有没有传对」。

### 6.5 内控层：四眼原则（M08 唯一的纯内控规则）

| 项 | 值 |
|---|---|
| 触发 | `POST /api/v1/tasks/{taskId}/verify` |
| 规则 | `verifiedByEmployeeId ≠ assigneeEmployeeId` |
| 失败 | `TASK_VERIFY_SAME_AS_ASSIGNEE`（409） |
| 治理者豁免 | **否** |
| 可配置 | `nexora.task.verification.require-distinct-verifier`，默认 `true` |

**为什么它属于「内控」而不是「权限」**：它是**职责分离**（segregation of duties），
不是「谁能做什么」。一个人**可以**持有 `task:verify`，但**不能**对自己修的东西行使它。

**配置项默认 `true` 的理由**（O-13 的教训再次适用）：
「默认更严」——租户觉得太严可以关掉配置（配置**可以**改），
而**权限点的默认值改不回来**。

### 6.6 一个必须写下的边界：**`allowedActions` 不是权限判定**

`allowedActions` 是**给前端渲染用的**（`04-api-contract.md` §3.3）。
**后端不信任它**——每个写请求仍然**独立**走完 §6.2 的 7 步。

```text
前端：allowedActions 里有 "cancel" → 渲染「取消」按钮
后端：收到 POST /cancel → 重新走 7 步 → 可能仍然拒绝
      （因为两次请求之间状态变了、角色变了、项目被归档了……）
```

**这不是冗余，是必须的**：`allowedActions` 是一个**快照**，
而快照与真实状态之间**必然**有时间差。

---

## 7. 数据范围由 M06 决定（**M08 不消费 `DataScopeSnapshot`**）

### 7.1 三种分支的映射（`01-module-design.md` §4.2.3）

| `VisibleProjects` | M08 的 SQL 条件 | 响应 |
|---|---|---|
| `unrestricted = true` | **不加项目条件** | 正常 |
| `unrestricted = false, truncated = false` | `project_id IN (:projectIds)` | 正常 |
| `unrestricted = false, truncated = true` | `project_id IN (:projectIds)` | **额外带 `degradations`**（可见范围被截断） |

### 7.2 三条不可违反的规则

| # | 规则 | 违反的后果 |
|---|---|---|
| 1 | **M06 不可用时，任务池返回空列表**（**不是「全部」**） | 一次跨模块故障会让**每个租户看到别人的任务**——这不是降级，是**越权** |
| 2 | **写操作时 M06 不可用 → fail-closed（拒绝）** | 放行的代价是「数据被改错且无法回滚」；拒绝的代价只是「暂时不能写」 |
| 3 | **`projectIds` 为空列表时返回空结果，不返回全部** | 空列表的含义是「没有可见项目」，不是「不过滤」 |

### 7.3 一个坑：`unrestricted` 与「`projectIds` 为空」的区分

```text
unrestricted = true,  projectIds = []      → 不加条件（全租户可见）
unrestricted = false, projectIds = []      → 必须返回空结果（一个项目都不可见）
```

**两者的 SQL 不同**（前者无 `WHERE project_id`，后者是 `WHERE project_id IN ()` → 空集）。
**若把两者都实现成「不加条件」，第二个场景会泄露全租户的任务。**

> `VisibleProjects` 提供了两个静态工厂（`all()` / `none()`），
> **`none()` 刻意不叫 `unrestricted()`**——就是为了避免调用方误用。
> M08 的实现必须**显式判断 `unrestricted`**，不能只看 `projectIds.isEmpty()`。
> `09-test-plan.md` §3.4 会**专门测这两个场景**。

---

## 8. M03 的必做改动（**三处，精确到行**）

### 8.1 `IamPermissionCatalog` 的三处

**文件**：`backend/modules/Nexora_IAM/src/main/java/com/nexora/iam/infrastructure/IamPermissionCatalog.java`

| # | 位置 | 改动 | 不改的后果 |
|---|---|---|---|
| 1 | 第 98–106 行的 `TENANT_COMMON_CROSS` | 在 `"requirement:"` 之后追加 `"task:"` | `TENANT_OWNER` / `TENANT_ADMIN` 进不去任务页，且**不报错**（菜单不显示、接口 403） |
| 2 | 第 139–148 行的 `PLATFORM_ADMIN.crossModulePrefixes` | 在 `"requirement:"` 之后追加 `"task:"` | 平台管理员缺 `task:*` → **守卫测试直接红**（`IamPermissionCatalogTest` 断言「平台管理员持有全部已注册权限点」）——**这是三处里唯一会主动报错的一处** |
| 3 | 第 183 行的 `TENANT_MEMBER.crossModulePrefixes` | 在 `"requirement:view"` 之后追加 `"task:view"`（**只加这一个**） | 普通成员默认看不到任务（**静默**） |

**改动后的预期形态**：

```java
// 第 1 处
private static final List<String> TENANT_COMMON_CROSS =
        List.of("tenant:", "organization:", "system:config:", "system:dictionary:",
                "system:custom-field:", "system:menu:view", "audit:log:view",
                "project:",
                "requirement:",
                // M08 Nexora_Task 交付时新增（Nexora_Task/05-permission-matrix.md §8.1）：
                // 不加这一项，TENANT_OWNER / TENANT_ADMIN 进不去任务页且**不报错**
                "task:");

// 第 2 处（PLATFORM_ADMIN）
List.of("tenant:", "organization:", "iam:", "system:", "audit:",
        "project:", "requirement:",
        // M08：同上，这是三处改动里**唯一会主动报错**的一处
        "task:")

// 第 3 处（TENANT_MEMBER）
List.of("project:view", "project:member:view", "requirement:view",
        // M08：普通成员默认**只读**（决策 D73 / 01-module-design.md §4.10）。
        // 放宽是租户可以自己做的，收紧会让已用起来的租户突然失去能力
        "task:view")
```

> **三处改动与 M06（`project:`）、M07（`requirement:`）的交付改动逐字同构**——
> 这是「新增模块必须同步这里」的**第三次执行**。
> **建议**：M09 交付时会做**第四次**。若某次重构要把这 15 个权限点的默认授权
> 收敛成一份声明式配置，那是平台级重构，不是 M08 的事（登记为跨模块待办）。

### 8.2 `iam_permission` 表（**不需要手写迁移**）

**权限点由 M03 的启动初始化器扫描 `@RequiresPermission` 自动收集**，
`IamPermissionCatalog.PERMISSION_POINTS` 只列 **`iam:*`** 的权限点（本模块的）。
**M08 的 15 个 `task:*` 权限点不写进 `PERMISSION_POINTS`**——
它们由注解扫描收集（`IamPermissionCatalog` 的类注释原文：
「其它模块的权限点（`tenant:*` / `organization:*` 等）不在此列，由启动初始化器扫描
`@RequiresPermission` 注解自动收集」）。

**因此 M08 不需要任何 `iam` 的迁移脚本。**

### 8.3 **不需要**改 `iam_permission` 的 CHECK

`ck_iam_permission_code_format` 的正则与 `PermissionCode` 的正则一致
（`^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*){1,2}$`），
M08 的 15 个权限点**全部满足**（§3.1 逐条核对）→ **不需要改 CHECK**。

---

## 9. 高危操作与二次确认

### 9.1 六个高危动作（与 `01-module-design.md` §10.2 一致）

| # | 审计动作 | 端点 | 二次确认 | 为什么高危 |
|---|---|---|---|---|
| 1 | `task.type.change` | `POST /tasks/{taskId}/type` | **是** | 改变**可达状态集合** |
| 2 | `task.move` | `PUT /tasks/{taskId}/parent` | **是** | **一次改动影响整棵子树** |
| 3 | `task.status.cancel` | `POST /tasks/{taskId}/cancel` | **是** | **终态，不可逆** |
| 4 | `task.comment.delete` | `DELETE /tasks/{taskId}/comments/{commentId}` | **否** | 软删除，可追溯（`deletedAt` 保留） |
| 5 | `task.attachment.delete` | `DELETE /tasks/{taskId}/attachments/{attachmentId}` | **是** | **物理删除**元数据，且外部对象键失效 |
| 6 | `task.worklog.delete` | `DELETE /tasks/{taskId}/work-logs/{workLogId}` | **是** | 工时是 M13 报表的输入，删掉**不可追溯** |

**5 个要求二次确认，1 个（删除评论）不要求。**

### 9.2 实现方式（**复用 Core，不自己实现**）

```java
CommandSupport.requireConfirmed(command.confirmed(), "取消任务");
// 未确认 → ErrorCode.CONFIRMATION_REQUIRED（HTTP 428）
// 消息："取消任务属高危操作，需二次确认"
```

**Core 的 `CommandSupport` 的 Javadoc 原文**：「二次确认的拒绝语义
（错误码 `CONFIRMATION_REQUIRED`）必须全平台一致。它是一道安全闸门，
各模块各写一份，闸门就会随抄写次数逐渐走样（例如某一份被改成默认放行），
而这类缺陷不会在任何单模块测试里暴露。」

### 9.3 一个必须写下的边界：**二次确认不是权限**

| 概念 | 回答的问题 | 失败码 |
|---|---|---|
| 权限点 | 「你能不能用这个功能」 | 403 |
| 项目角色 | 「在这个项目里你是谁」 | 403（`TASK_PERMISSION_DENIED`） |
| **二次确认** | 「你是否明确知道自己在做什么」 | **428**（`CONFIRMATION_REQUIRED`） |

**一个持有 `task:cancel` 的人，仍然需要 `confirmed: true`。**
反之，一个没有 `task:cancel` 的人，**带不带 `confirmed` 都是 403**——
因为**权限点在二次确认之前判定**（§6.2 的 ② 在 ⑦ 之前）。

---

## 10. 权限拒绝的审计（**M08 不得重复实现**）

### 10.1 事实基线

| 事实 | 位置 |
|---|---|
| `PermissionDeniedEvent` 的**唯一埋点**在 M03 | `PermissionCheckerImpl.require` |
| M08 **不发布**任何「权限拒绝」事件 | — |
| M08 **不写**任何「权限拒绝」的审计 | — |

**理由**（M07 的同节判断）：
若 M08 也写一份「权限拒绝」的审计，同一次拒绝会在审计表里出现**两条**
（M03 一条 + M08 一条），而两条的字段口径可能不同 →
**审计表里出现两种口径**，这正是 `CommandSupport` 的 Javadoc 要避免的。

### 10.2 内控层的拒绝**要不要**审计？

| 拒绝类型 | 谁负责审计 | M08 做什么 |
|---|---|---|
| 权限点不足（403） | **M03** | 什么都不做 |
| 项目角色不足（403） | **M06** 的 `ProjectAccessGuard` | 什么都不做 |
| **四眼原则不满足**（409） | **M08**（这是 M08 独有的内控规则） | 写 `task.status.verify` 的**失败**审计？**不** —— 见下 |

**四眼原则的拒绝也**不写审计****：

1. 它**不是**「有人做了坏事」，而是「一次不合规的尝试被拦下」
2. 写审计需要 `CommandSupport.audit`，而它要求「**持久化之后**」调用
   （`CommandSupport` 的 Javadoc 原文：「调用点必须位于持久化**之后**，否则会出现
   『审计说改了、实际没改』」）。四眼拒绝时**没有持久化** → 不该写审计
3. M03 已经记录了「这次请求被拒绝」（`PermissionDeniedEvent` 不覆盖它，
   但**访问日志**覆盖了 409）

**登记为 D64 待评审**（若合规要求「所有内控拒绝都要留痕」，则需平台级方案，
而不是 M08 单独加）。

---

## 11. 前端权限与菜单

### 11.1 前端只做**展示层显隐**，不是安全边界

```text
前端：Can / RequirePermission / ProjectRoleGuard → 隐藏按钮
后端：@RequiresPermission + 五层判定 → 真正的拦截
```

**隐藏按钮只是体验优化。** `05-permission-matrix.md` 的这份表 + `09-test-plan.md` §4.2
的架构测试，是**后端**的保证。

### 11.2 M08 的权限点常量（`frontend/src/modules/task/permissions.ts`）

```ts
export const TASK_PERMISSIONS = {
  VIEW: "task:view",
  CREATE: "task:create",
  UPDATE: "task:update",
  ASSIGN: "task:assign",
  MOVE: "task:move",
  CANCEL: "task:cancel",
  REOPEN: "task:reopen",
  VERIFY: "task:verify",
  COMMENT: "task:comment",
  COMMENT_DELETE: "task:comment:delete",
  ATTACHMENT: "task:attachment",
  ATTACHMENT_DELETE: "task:attachment:delete",
  LINK_MANAGE: "task:link:manage",
  WORKLOG: "task:worklog",
  CUSTOM_FIELD_MANAGE: "task:custom-field:manage",
} as const;
```

**15 个常量与后端 §3.1 的 15 个权限点一一对应**。
`09-test-plan.md` §5.3 会加一条**契约测试**（前端常量的数量与拼写 == 后端文档的清单）。

### 11.3 三层判定（**与 M07 同构**）

```text
① 权限点（Can / RequirePermission）      → 「你能不能用这个功能」
② 项目角色（≥ MEMBER）+ governor         → 「在这个项目里你是谁」
③ 状态（allowedActions）                  → 「现在这个状态允许做什么」
```

**三层都是 AND 关系**。**第 ③ 层的来源是后端的 `allowedActions`**——
前端**不维护状态机副本**（`01-module-design.md` §4.4.5）。

### 11.4 角色等级比较的**跨模块待办**（**第三次登记**）

`frontend/src/modules/requirement/permissions.ts` 的注释原文：

> **登记为跨模块待办**：M08/M09 也需要同一套等级比较，届时一并上提。

**M08 的处理**：**与 M07 完全一致**——从 `@/modules/project/permissions` 导入
（`PROJECT_ROLE_LEVELS` / `roleAtLeast` / `roleAtLeastOrGovernor`），
**不复制一份**（复制会立刻产生「两处各写一份、后端加角色时必然分叉」的问题）。

**并把待办再挂一轮**（`07-ui-pages.md` §7.3 会写）：

```text
登记为跨模块待办（第二次）：
  M07 交付时已登记，M08 再次确认未上提（硬约束：不改其它模块的文件）。
  上提目标：@/app/permissions/role-levels.ts
  触发条件：下一次「允许改其它模块文件」的交付（或 M09 交付后一并做）。
  代价（继续不上提）：M06 的 permissions.ts 被 M07/M08 依赖，
                    而它一旦重命名导出，两个模块同时编译失败。
```

### 11.5 菜单与 Tab

| 贡献 | 值 | 说明 |
|---|---|---|
| `navItems` | `{ to: "/tasks", label: "任务", icon: … }` | 任务池（跨项目） |
| `projectTabs` | `{ path: "board", label: "看板", permission: "task:view", order: **5** }` 与 `{ path: "issues", label: "缺陷", permission: "task:view", order: **25** }` | **order 用 M06 预留的值**（`project-tabs.ts:11-12` 的注释原文），**不改 M06 的文件** |
| `projectRoutes` | `board` 与 `issues` 两条子路由（`element` 内含 `RequirePermission`） | `ProjectSubRoute` **没有 `order`**（`module-registry.ts` 的设计） |

---

## 12. 测试清单

### 12.1 自动化测试（**26 条**）

**本清单是权限矩阵的验收标准。`09-test-plan.md` 的编号是执行顺序的编号，
若两份清单不一致，以本清单为准。**

| # | 用例 | 层 | 断言 |
|---|---|---|---|
| 1 | 15 个权限点全部匹配 `PermissionCode` 正则 | 单元 | 逐个构造 `PermissionCode` 不抛异常 |
| 2 | 15 个权限点的**段数 ≤ 3** | 单元 | 逐个断言 `value.split(":").length <= 3` |
| 3 | 15 个权限点的长度 ≤ 96 | 单元 | 逐个断言 `value.length() <= 96` |
| 4 | 前端常量的数量 == 15 | 契约 | 读 `permissions.ts`，断言 `Object.keys(TASK_PERMISSIONS).length === 15` |
| 5 | 前端常量的拼写与后端文档一致 | 契约 | 逐条比对 §3.1 的清单 |
| 6 | **每个权限点至少被一个内置角色持有** | 架构 | 遍历 15 个权限点，断言在 7 个内置角色的授权里**至少出现一次**（00-scope §5 坑 #6） |
| 7 | `PLATFORM_ADMIN` 持有全部 15 个 `task:*` | 单元 | `IamPermissionCatalogTest` 的既有守卫（**这是三处改动里唯一会主动报错的**） |
| 8 | `TENANT_OWNER` / `TENANT_ADMIN` 持有全部 15 个 | 单元 | 通过 `TENANT_COMMON_CROSS` 的 `"task:"` 前缀 |
| 9 | `TENANT_MEMBER` 持有**恰好 1 个**（`task:view`） | 单元 | 断言 `task:create` / `task:update` / `task:cancel` **不**被持有 |
| 10 | `ORG_*` 持有 **0 个** `task:*` | 单元 | 逐个断言 |
| 11 | **每个 `@RequestMapping` 方法都有 `@RequiresPermission`** | 架构 | 扫描 M08 的 Controller，断言「方法数 == 带注解的方法数」（**无遗漏**） |
| 12 | 注解值都在 15 个权限点里 | 架构 | 扫描全部 `@RequiresPermission` 的值，断言集合 == §3.1 的清单（**无拼写错误**） |
| 13 | 注解的**数量分布**与 §5.2 一致 | 架构 | 断言「`task:view` 被用 15 次」等（**防止「改了权限点但没改测试」**） |
| 14 | `task:verify` **没有**被误用成 `task:update` | 架构 | 断言 `verify` 端点上的注解值是 `task:verify` |
| 15 | `GET /projects/{projectId}/issues` **有** `task:view` 注解 | 架构 | 防止 §5.4 易错点 1 |
| 16 | 无 `task:view` 权限时，任务池返回 **403** | 集成 | 用只持有 `project:view` 的角色 |
| 17 | 无 `task:create` 时创建返回 **403** | 集成 | |
| 18 | `TENANT_MEMBER` 能读任务列表（200）、**不能**创建（403） | 集成 | §4.4 的「默认更严」的端到端验证 |
| 19 | `TENANT_MEMBER` 不能评论（403） | 集成 | |
| 20 | 非项目成员（但项目可见）能读任务（200） | 集成 | ③ 层的「≥ VIEWER」 |
| 21 | 非项目成员（但项目可见）**不能**写任务（403） | 集成 | ⑤ 层的「≥ MEMBER」 |
| 22 | **治理者**（数据范围 `ALL`）能写任务，且详情返回 `governor: true` | 集成 | **O-25 的核心断言** |
| 23 | **治理者的 `allowedActions` 非空**（在状态允许时） | 集成 | **O-25 的正面验证**：后端放行 ⇒ `allowedActions` 里有它 |
| 24 | 四眼原则：`verify` 时 `verifiedBy == assignee` → **409** | 集成 | 断言错误码是 `TASK_VERIFY_SAME_AS_ASSIGNEE`（不是别的） |
| 25 | 四眼原则：**治理者不豁免** | 集成 | 治理者自己修自己验 → 409 |
| 26 | 归档项目下所有写操作返回 **409 `TASK_PROJECT_ARCHIVED`** | 集成 | ④ 层 |

### 12.2 手工验证（**8 条**）

| # | 场景 | 期望 |
|---|---|---|
| 1 | `ORG_ADMIN` 登录 | **看不到「任务」菜单**（§4.5 的静默失败——确认它是「按设计」而不是「坏了」） |
| 2 | `TENANT_MEMBER` 登录 | 看得到「任务」菜单与项目内的「看板」「缺陷」Tab；**所有写按钮不可见** |
| 3 | `TENANT_OWNER` 登录 | 全部按钮可见；取消任务时弹出二次确认 |
| 4 | 治理者（数据范围 `ALL` 的普通员工）登录 | **写按钮可见**（O-25 的验收）；操作后审计里有 `GOVERNOR` 的 `asRole` |
| 5 | 取消已取消的任务 | 得到「任务当前状态为 CANCELLED，不能…」的可读消息 |
| 6 | 非 Bug 任务上尝试「确认修复」 | 得到「该任务类型没有验证环节」类的可读消息（**不是**通用的「状态流转非法」） |
| 7 | 移除某成员后查看他负责的任务 | 详情显示「负责人已不在项目内」（`assigneeActive: false`） |
| 8 | 删除 M06 的某个标签后查看挂该标签的任务 | 显示「标签已删除」（`deleted: true`） |

---

## 13. 待评审确认（D63 起）

| # | 事项 | 本稿的倾向 |
|---|---|---|
| **D63** | `ORG_*` 角色对任务接口无效（企业上下文恒为 0） | 接受现状（§2 方案 A） |
| **D64** | 四眼原则的拒绝**不写审计** | 接受（§10.2）；若合规要求留痕，走平台级方案 |
| **D65** | `task:link:manage` 一个点管两组关联（需求 + 标签） | 采用（§3.2） |
| **D66** | `task:worklog` 一个点管增删改 | 采用 |
| **D67** | `TENANT_MEMBER` 默认只有 `task:view`（不能评论） | 采用（§4.4，O-13 的教训） |
| **D68** | 15 个权限点的 `highRisk` 全部为 `false` | 采用（§3.4） |
| **D69** | 全部用**方法级** `@RequiresPermission`（不用类级） | 采用（§5.3） |
| **D70** | 角色等级比较**继续不上提**（第三次登记待办） | 采用（§11.4） |
| **D71** | 前端 Tab 的 `order` 用 M06 预留值（`board`=5 / `issues`=25） | 采用 |
| **D72** | 「任务池」`GET /api/v1/tasks` 是否需要一个独立权限点 | **不需要**（`task:view` 覆盖，§3.3） |
| **D73** | 是否有「只读的工时」场景（例如 HR 看工时但不能看任务） | **没有**（§3.3 的 `task:worklog:view` 讨论）；若需要，应当用「更细的数据范围」而非拆权限点 |

---

## 14. 需查证事项

| # | 需查证 | 核对结论（**核对日期 2026-09-24**） |
|---|---|---|
| **Q1** | `PermissionCode` 的正则与 `MAX_LENGTH`？ | ✅ **已核对**。`PermissionCode.java` 第 23–27 行：`MAX_LENGTH = 96`；`Pattern.compile("^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*){1,2}$")` —— **2–3 段** |
| **Q2** | 库层 `ck_iam_permission_code_format` 与正则一致吗？ | ✅ **已核对**。`V300__iam_core_tables.sql` 第 72 行建 `core.iam_permission`，第 80 行是该 CHECK；`IamPermissionCatalog` 第 76–78 行的注释原文：「权限点编码受控为最多三段（`PermissionCode` 的正则与 `core.iam_permission` 的 `ck_iam_permission_code_format` 一致），四段无法注册」 |
| **Q3** | `TENANT_COMMON_CROSS` 现在有哪些项？ | ✅ **已核对**。第 98–106 行：`"tenant:"`, `"organization:"`, `"system:config:"`, `"system:dictionary:"`, `"system:custom-field:"`, `"system:menu:view"`, `"audit:log:view"`, `"project:"`, `"requirement:"` —— **无 `"task:"`** |
| **Q4** | `PLATFORM_ADMIN.crossModulePrefixes` 现在有哪些项？ | ✅ **已核对**。第 139–148 行：`"tenant:"`, `"organization:"`, `"iam:"`, `"system:"`, `"audit:"`, `"project:"`, `"requirement:"` —— **无 `"task:"`** |
| **Q5** | `TENANT_MEMBER.crossModulePrefixes` 现在有哪些项？ | ✅ **已核对**。第 183 行：`List.of("project:view", "project:member:view", "requirement:view")` —— **无 `"task:view"`** |
| **Q6** | `PermissionPoint` 的 `highRisk` 语义？ | ✅ **已核对**。`IamPermissionCatalog` 第 28 行注释：「是否高危（**授予与使用均需二次确认**）」 |
| **Q7** | `IamPermissionCatalogTest` 是否真的断言「平台管理员持有全部已注册权限点」？ | ✅ **已核对**（通过 `IamPermissionCatalog` 第 145–148 行的注释原文：「M06：平台管理员必须持有全部已注册权限点，**漏一个守卫测试直接红**」）。**测试类名与具体断言需要在编码前打开确认**（登记为编码前检查项） |
| **Q8** | M07 交付时是否真的改了这三处？ | ✅ **已核对**。三处都有 M07 的注释（第 101–106 行、第 147 行、第 181–183 行），且 `PLATFORM_ADMIN` 的注释写明「M07：同上，这是三处改动里**唯一会主动报错**的一处」 |
| **Q9** | `PermissionDeniedEvent` 的埋点在哪？ | ✅ **已核对**（M07 的 `05-permission-matrix.md` §10 已确认）：`PermissionCheckerImpl.require`。**M08 不重复实现** |
| **Q10** | `ProjectQueryFacade.projectRoleOf` 对治理者返回什么？ | ✅ **已核对**。`Optional.empty()`。Javadoc 原文：「数据范围为 `ALL` 的用户在**项目内等同 OWNER**，但他未必是成员，因此本方法对他返回空……本门面只回答『成员表里是什么』，不回答『他能做什么』」 |
| **Q11** | M06 是否已有 `governor` 标记？ | ✅ **已核对**（`docs/OPEN-DECISIONS.md` O-25）：已按方案 A 修复，`GET /api/v1/projects/{id}` 新增 `governor: boolean`，前端新增 `roleAtLeastOrGovernor`，**9 处门禁点全接上** |
| **Q12** | M07 是否登记了「角色等级比较上提」的待办？ | ✅ **已核对**。`frontend/src/modules/requirement/permissions.ts` 第 65–79 行的注释原文：「**登记为跨模块待办**：M08/M09 也需要同一套等级比较，届时一并上提」 |
| **Q13** | M06 是否为 M08 预留了 Tab order？ | ✅ **已核对**。`frontend/src/modules/project/project-tabs.ts` 第 11–12 行：「给 M07 的 `requirements`(20) 与 **M08 的 `board`(5) / `issues`(25)** 留位——它们交付时**不需要改本文件**」 |
| **Q14** | `ModuleGuardInterceptor` 的写方法判定？ | ✅ **已核对**。`isWriteRequest` 只放行 `GET`/`HEAD`/`OPTIONS`/`TRACE`，**其余全是写**（含 `PUT` / `PATCH`） |

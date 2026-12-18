# Nexora_TestCase API 契约

> **执行控制面增补（2026-12-18）**：`TestProvider` 的主应用侧唯一实现为配置化 `HttpTestProvider`，真正的 Runner/Agent 在独立执行服务中运行。主应用不执行脚本；下列 execute/cancel/Webhook 只负责控制面与结果归一化。

## 执行控制面摘要

- `POST /api/v1/test-runs/{runId}/execute`：需要 `testcase:run:execute`，调用外部执行服务并记录 Provider/外部运行 ID。
- `POST /api/v1/test-runs/{runId}/cancel`：需要 `testcase:run:execute`，请求外部服务取消并更新本地状态。
- `POST /api/v1/test-runs/webhooks/{providerCode}`：无登录态，使用 `X-Nexora-Timestamp` 与 `X-Nexora-Signature`；签名窗口、租户、Provider、外部运行 ID 和事件 ID 均校验。
- Webhook 事件按 `tenant_id + event_id` 幂等；明细必须属于当前执行轮次，结果统一映射到 `TestRunItemResult`。
- 执行状态包括 `QUEUED/RUNNING/IN_PROGRESS/COMPLETED/FAILED/CANCELLED/TIMED_OUT`；测试项目报告按全部轮次明细聚合，重复执行按明细分别计数。



> 依据：实施文档 §44（API 规范）、§45（返回与分页规范）、§13（M03 权限命名）、
> §56（数据隔离）、§15（M05 的高危操作清单）、§19（M09 TestCase）
> 同层：`01-module-design.md`（决策）、`02-domain-model.md`（不变式）、
> `03-database-design.md`（库层约束）、`05-permission-matrix.md`（权限点）、
> `06-event-contract.md`（事件）
> 上游：`Nexora_Task/04-api-contract.md`（**格式基准**）
> 状态：设计稿。**这是编码的直接输入**

---

## 1. 通用约定

### 1.1 响应体

**统一用 Core 的 `Result<T>`**（`com.nexora.core.common.response.Result`）：

```java
public record Result<T>(
        String code,
        String message,
        T data,
        String traceId,
        @JsonInclude(NON_EMPTY) List<Degradation> degradations) { ... }
```

| 字段 | 说明 |
|---|---|
| `code` | `"SUCCESS"` 表示成功；失败时为模块错误码（如 `"TEST_CASE_NOT_FOUND"`） |
| `message` | 可读消息。**失败时前端必须展示它**（用户拿着它去排障） |
| `data` | 载荷。**成功时可为 `null`**（如删除） |
| `traceId` | 链路标识 |
| `degradations` | 降级列表。**无降级时该字段不序列化**（`@JsonInclude(NON_EMPTY)`） |

> **✅ O-16 已落地**（2026-09-26）：`Result.failure` 支持带 `data`，
> `NexoraException → GlobalExceptionHandler` 已打通。
> **因此本模块可以直接在「操作被拒」时返回当前状态**（M09 的两处用途见 §4.4 / §8）。

### 1.2 分页

**两种形状，按场景区分**（不是二选一）—— 直接按 M08 §1.2 更正后的结论写：

| 场景 | 线上字段 | 类型 | M09 的例 |
|---|---|---|---|
| **普通分页列表** | `records` / `page` / `pageSize` / `total` | `PageResult<T>`（`core.common.response`） | 测试项目列表 §3.2、套件列表 §3.4、用例列表 §4.2、版本列表 §9.2、变更记录 §10.1 |
| **嵌套在其它资源下的集合** | `items`（+ 外层自己的字段） | 各接口自定义 | **用例详情的步骤** §4.5（不是分页，是内嵌集合） |

**为什么是 `PageResult` 而不是 `PageSlice`**（`00-scope.md` §4.1 的结论，已核实）：

- `PageSlice<T>(items, total, pageNumber, pageSize)` 是**应用层内部类型**
  —— 全仓库 **没有任何 `Result<PageSlice<...>>`**
- `PageResult<T>(records, page, pageSize, total)` 才是**上线类型**，
  对应实施文档 §45 的示例与前端 `lib/api-client.ts` 的 `PageResult<T>`
- **M07 的 D60 判反了**（见 `Nexora_Task/04-api-contract.md` §1.2 的更正）

| 约定 | 值 |
|---|---|
| 列表反序列化用 `records` | **不要写成 `items`** |
| 内嵌集合（步骤）用 `items` | 它**没有分页语义** |
| 请求参数 | `page`（**1-based**）、`pageSize`（**注意：不是 `pageNumber` 或 `size`**） |
| `pageSize` 上限 | **100**（配置项 `nexora.testcase.list.max-page-size`） |
| `pageSize <= 0` | **400**（`TEST_CASE_PAGE_SIZE_INVALID`）—— **不提供「-1 = 全量」** |
| `total` | 满足条件的**总数**（不是本页条数） |

### 1.3 URL 前缀与 HTTP 方法

| 前缀 | 含义 | 权限判定 |
|---|---|---|
| `/api/v1/test-projects/**` | **测试项目**（跨 M06 项目的单资源操作） | 权限点 + 可见性（经 `project_id`） |
| `/api/v1/test-suites/**` | **测试套件**（树操作） | 同上 |
| `/api/v1/test-cases/**` | **用例主体**（详情、更新、流转、步骤、标签、链接、附件） | 同上 |
| `/api/v1/projects/{projectId}/testcases/**` | **项目内视图**（按项目列的列表） | 同上（`projectId` 也进路径） |
| `/api/v1/testcases/**` | **池视图**（跨项目的用例列表，「我负责的用例」） | 同上 |

**「模块前缀」与实际路径的关系**：

- **单资源操作**用**模块前缀**（`/test-cases/{id}`）—— 因为 id 全局唯一，不必带项目
- **列表与创建**用**项目内前缀**（`/projects/{projectId}/testcases`）—— 因为「哪个项目」是参数的一部分

> **这与 M08 的双前缀结构同构**（`/tasks/**` 与 `/projects/{id}/tasks/**`），
> 但**路径名不同**：M08 用 `/tasks`，M09 用 `/test-cases`
>（**连字符**，与 M08 的 `/tasks/tree` 一致；不用 `/testcases` 这个连写形式，
> 因为它与模块短名 `testcase` 混淆）。

### 1.4 项目内路径与 `ModuleGuardInterceptor` 的双路径注册

`ModuleGuardInterceptor.isWriteRequest` **只放行 `GET` / `HEAD` / `OPTIONS` / `TRACE`**
—— 即 **`PUT` 也算写**。

M09 的**整体替换**类接口（步骤 §4.5、标签 §7.2、链接 §7.4）**都是 `PUT`**，
因此**必须**在模块守卫里注册为「写路径」。

**双路径注册清单**（编码时逐条对照，`09-test-plan.md` §4 会断言全部注册）：

| 路径前缀 | 用途 |
|---|---|
| `/api/v1/test-projects/**` | 测试项目 |
| `/api/v1/test-suites/**` | 套件 |
| `/api/v1/test-cases/**` | 用例主体 |
| `/api/v1/projects/**/testcases/**` | 项目内用例视图 |
| `/api/v1/testcases/**` | 池视图 |

> ⚠️ **M08 踩过的坑**：「契约里的路由没注册」（`00-scope.md` §5 坑 #7）。
> **M09 的守卫测试必须逐条断言上表的每条前缀都注册进了 `ModuleGuardInterceptor`。**

### 1.5 **不接受客户端排序**

与 M07/M08 同（M06 决策 D62 的延续）：

| 资源 | 固定排序 |
|---|---|
| 测试项目列表 | `name ASC` |
| 套件列表 | `parent_id ASC, sort_order ASC, name ASC` |
| 用例列表 | `updated_at DESC`（**最近改过的在前**） |
| 用例池 | `updated_at DESC` |
| 版本列表 | `version_no DESC`（最新在前） |
| 变更记录 | `created_at DESC` |
| 步骤 | `step_no ASC`（**这是语义顺序，不可改**） |
| 附件 | `created_at DESC` |
| 链接 | `sort_order ASC, id ASC` |

**理由**：开放 `sortBy` 参数会让「任意列排序」成为攻击面（无索引的列排序 → 慢查询），
且**排序规则的唯一实现应该在服务端**（硬约束 2）。

### 1.6 时间与日期格式

| 类型 | 格式 | 例 |
|---|---|---|
| 时间戳 | ISO-8601 带时区 | `2026-09-27T10:15:30Z` |
| 日期 | ISO-8601 date | `2026-09-27` |

**统一用 `Instant`（时间）/ `LocalDate`（日期），序列化为 ISO-8601 字符串。**

### 1.7 降级响应（`degradations`）

M09 依赖 M02（员工姓名）、M04（优先级标签）、M06（可见性 / 标签 / 项目名 / 项目角色）、
M07（需求标题）、M08（任务标题）。**任一不可用时的表现**：

| 依赖 | 影响 | `impact` 常量 | 前端表现 |
|---|---|---|---|
| M02 | 创建人 / 负责人**姓名无法解析** | `EMPLOYEE_READ_FAILED` | 中性提示：「人员姓名暂时无法显示，当前显示的是用户标识」 |
| M04 | 优先级标签**无法解析** | `PRIORITY_LABEL_READ_FAILED` | 中性提示：「优先级名称暂时无法显示，当前显示的是原始编码」（`P1` 这类） |
| M06 | **可见性判定失败 → 整个列表降级为 403 或空**（**不是降级，是拒绝**） | `VISIBLE_SCOPE_UNAVAILABLE` | **错误级**提示：「可见项目范围暂时不可用，当前列表可能不完整」 |
| M06 | 标签 `labelId` **无法解析成名字** | `LINK_METADATA_UNRESOLVED` | 中性提示：「标签名称暂时无法显示」 |
| M06 | 项目名**无法解析** | `PROJECT_READ_FAILED` | 中性提示：「项目名称暂时无法显示」 |
| M06 | 项目角色**无法解析** | `PROJECT_ROLE_READ_FAILED` | 中性提示：「可操作范围可能偏保守」（§1.7.1 待拍板） |
| M07 | 关联需求的**标题无法解析** | `REQUIREMENT_READ_FAILED` | 中性提示：「关联需求标题暂时无法显示」 |
| M08 | 关联任务的**标题无法解析** | `TASK_READ_FAILED` | 中性提示：「关联任务的标题暂时无法显示」 |

> ⚠️ **本表的 `impact` 常量名在 2026-10-31 修正过**。原文写的是
> `EMPLOYEE_NAME_UNAVAILABLE` / `LABEL_NAME_UNAVAILABLE` /
> `REQUIREMENT_TITLE_UNAVAILABLE` / `TASK_TITLE_UNAVAILABLE` ——
> 那是**设计期拟的名字，一个都没有实现**。第 95–98 轮补齐适配器时按
> 「用户可见影响」重新命名（`*_READ_FAILED` / `*_UNRESOLVED`），落在 §1.7.2 / §1.7.3 的表里。
> 两份表长期不一致的后果：前端照本表写 `switch` 会**全部走兜底分支**，
> 而且不会报错（只表现为「提示条文案是通用的」）。
> **判据：`impact` 常量以后端适配器源码为准，文档只做转述。**
>
> 本表同时补了原文漏掉的两项：**M04 优先级标签**（用例列表的 `priorityLabel`
> 来自 M04，§1.7.4 专门强调过 `TestCaseQueryService` 必须自己合并 M04）
> 和 **M06 项目名 / 项目角色**。


> ⚠️ **第 2 行的区分必须写清（否则会被实现成静默降级）**：
> **M06 不可用时「可见性判定」不可降级** —— 拿不到可见项目集合就无法证明
> 用户能看哪些用例。**正确行为是 fail-closed**（返回 403 或空列表 + 一条降级标记），
> **而不是**「放开看全部」。
>
> **这与 §1.7 的上表第 1/3/4/5 行性质不同**：
> 那四项是**展示层缺数据**（名字是数字），**可以降级**；
> 可见性是**安全边界**，**不可降级**。
> **落到 `02-domain-model.md` §10 的 `TestCaseWritabilityPolicy` 与 `09-test-plan.md` §3.8。**

**降级响应的形态**（与 M06/M07/M08 同）：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": { ... },
  "traceId": "...",
  "degradations": [
    {
      "dependency": "requirement",
      "impact": "REQUIREMENT_TITLE_UNAVAILABLE",
      "hint": "需求模块当前不可用，关联需求标题暂时无法显示"
    }
  ]
}
```

#### 1.7.1 待决策：写路径的项目角色解析失败，当前报 403 而不是 503（2026-10-28 登记）

**现象**（M07 已实测并修复，M08 / M09 同形态）：写操作的项目角色要先由
「当前用户 → 员工标识」（M02 `findEmployeeByUserId`）解析，再问 M06「该员工在项目里是什么角色」。
该解析走的是**读路径**方法（`findEmployeeByUserIdQuietly`），M02 **运行期故障**时降级为空 →
角色退化为 `NONE` → 抛 `TESTCASE_PROJECT_ROLE_INSUFFICIENT`（**403**）。

**为什么这一轮不改**：M09 的 `TestCaseErrorCode`（面向 HTTP 的内部码）里
**没有**任何 `*_UNAVAILABLE`；可用的 503 码是 `api` 包里的
`TESTCASE_API_DEPENDENCY_MISSING`。新增一个面向用户的「组织模块不可用」码是
**契约变更**（前端要处理新码、`05-permission-matrix.md` 的权限真值表要同步），
不属于「实现补齐」，需要先拍板。

> ⚠️ **2026-10-28 补充**：`TESTCASE_API_DEPENDENCY_MISSING` 的 HTTP 状态确实是 **503**
> （§2.2 已写明），因此「能不能用它」不是状态码问题，而是**语义边界**问题——
> 它是跨模块契约码，`message` 面向调用方开发者（「调用参数非法……或依赖模块不可用」），
> 与「M02 运行期故障」共用会让前端无法区分「编程错误」与「运行期故障」。
> **且 §1.7 第 1 行已经规定「M06 不可用时写接口拒绝 `TESTCASE_API_DEPENDENCY_MISSING`」**，
> 于是同一种「依赖不可用」出现了两条规则（M06 用一个码、M02 要新开一个码）。
> 拍板时请一并决定是否统一，见 `Nexora_Task/04-api-contract.md` §1.7.1 的方案 D。

**三个候选**：

| 方案 | 做法 | 代价 |
|---|---|---|
| A | 新增 `TESTCASE_ORGANIZATION_UNAVAILABLE`（503），写路径改用 `require*` 版本 | 新增错误码 + 前端映射 + 契约同步 |
| B | 维持 403，但在 `message` 里区分「依赖不可用」 | 前端无法按码分流；403 语义仍被污染 |
| C | 把「用户 → 员工」的解析上提到 Core，由平台统一给出 503 | 跨模块新机制，影响所有模块 |

> **M07 已按 A 落地**（`REQUIREMENT_ORGANIZATION_UNAVAILABLE` 早已存在，无需新增码），
> 其边界与判据见 `Nexora_Requirement/04-api-contract.md` §1.7.3。
> 判据同一条：**只有门面抛出才算不可用**；返回空 `Optional` 是有效答案（仍是 403）。

#### 1.7.2 M06 适配器的实现补齐表（2026-10-28，commit `2f6f0d7`）

**「不可用」有两种**，此前只处理了第一种：门面 Bean **缺失**（装配期），
以及门面存在但**调用抛 `DataAccessException`**（运行期）。
M06 的 `ProjectQueryFacadeImpl` / `ProjectVisibilityFacadeImpl` **不做**异常翻译，
读库失败时把 Spring 的数据访问异常原样抛出——因此第二种是**可达**的。
此前它一路冒到全局处理器变成 **500**，与本节开头「而不是 500」相反。

| 方法 | 调用失败时 | 降级 `impact` |
|---|---|---|
| `requireVisibleProject` / `requireWritableProject` / `requireLabelsOf` / `requireLabelsInProject` | 抛 503（`TESTCASE_API_DEPENDENCY_MISSING`）并**保留 `cause`** | 不记录（写请求整体失败，响应无 `data`） |
| `isProjectVisible` | **抛 503** | 不记录 |
| `findProjectQuietly` / `isProjectWritable` | 空 / `false` | `PROJECT_READ_FAILED` |
| `findLabelsQuietly` / `labelNames` | 空 `Optional` / 空映射 | `LINK_METADATA_UNRESOLVED` |
| `projectRoleOf` | 空 | `PROJECT_ROLE_READ_FAILED` |
| `projectNames` | 空映射（**不是半截映射**） | `PROJECT_READ_FAILED` |
| `visibleProjects` | `none()`（**不是 `all()`**） | `VISIBLE_SCOPE_UNAVAILABLE` |

**与 M08 同一组判据**（详见 `Nexora_Task/04-api-contract.md` §1.7.2）：
`impact` 必须按用户可见影响区分；`isProjectVisible` 是判定入口、失败抛 503
（否则被 `TestCaseAccessGuard#requireVisibleTestCase` 翻译成
404「用例不存在或无权访问」）；读不到 ≠ 确实没有（`findLabelsQuietly` 返回
`Optional`），而写路径必须用严格版本 `requireLabelsOf`。

#### 1.7.3 M02 / M07 / M08 适配器的实现补齐表（2026-10-29，第九十七轮）

§1.7.2 只补了 M06 适配器。M02 / M07 / M08 三个适配器此前同样**零
`DataAccessException` 捕获**——可达性核实：M02 / M07 / M08 的门面 Impl
都不做数据访问异常翻译，读库失败原样抛给调用方 ⇒ **500**。

| 适配器 | 调用失败时 | 降级 `impact` |
|---|---|---|
| `OrganizationFacadeAdapter`（M02） | `findEmployeeByUserIdQuietly` 捕获 → 空 `Optional` | `EMPLOYEE_READ_FAILED` |
| `RequirementFacadeAdapter`（M07） | `findQuietly` 捕获 → 空 | `REQUIREMENT_READ_FAILED` |
| `RequirementFacadeAdapter`（M07） | `requireLinkable`（快照 + `isRequirementWritable`）走 `callStrict` → 503 保 `cause` | 不记录（写请求整体失败） |
| `TaskFacadeAdapter`（M08） | `findQuietly` 捕获 → 空 | `TASK_READ_FAILED` |
| `TaskFacadeAdapter`（M08） | `requireLinkable`（`findById` + `isTaskWritable`）走 `callStrict` → 503 保 `cause` | 不记录（写请求整体失败） |

判据与 §1.7.2 一致：**判定入口不能降级**——`isRequirementWritable` /
`isTaskWritable` 的返回值会被 `TestCaseLinkPolicy` 塞进「只读」位，失败返回
`false` 会报 409「需求 / 任务只读」，让用户去找负责人解锁而真相是模块挂了。
`degradations()` 一律用 `merge(DEPENDENCY, declared)` 只合并自身依赖的记录。

**§1.7.1 不变**：`TestCaseAccessGuard#roleOf` 经 M02 解析角色失败仍走
`EMPLOYEE_READ_FAILED` 降级 + 最终 403，未改成 503——那是契约变更，仍待拍板。

新增单元测试三份（`OrganizationFacadeAdapterErrorTranslationTest` /
`RequirementFacadeAdapterErrorTranslationTest` / `TaskFacadeAdapterErrorTranslationTest`），
桩一律用 `DataAccessResourceFailureException`（适配器只捕 `DataAccessException`，
桩 `NexoraException` 会绕过 catch 走全局处理器——M07 第 96 轮 180 号假绿同型）。

#### 1.7.4 降级记录到响应的通道（2026-10-29，第九十九轮）

**本节 §1.7 的表格此前只兑现了一半**：适配器确实记录了降级（§1.7.2 / §1.7.3），
但 **web 层 35 处 `Result.success(...)` 没有一处传第二个参数** ——
降级被记下来却**没有通道送到响应**。前端看到空值，仍无从区分
「本来就没有」与「依赖挂了」。这与第 94 轮修的 M08 `TaskController#detail`
是同一缺陷形态。

| 端点 | 转发来源 | 对应 §1.7 行 |
|---|---|---|
| `GET /test-cases/{id}` | `TestCaseDetailQueryService#degradations` | 1 / 4 / 5（M02 / M07 / M08） |
| `GET /test-cases/{id}/versions` | `TestCaseVersionQueryService#degradations` | 1（M02） |
| `GET /test-cases/{id}/versions/{no}` | 同上 | 1（M02） |
| `GET /test-cases/{id}/change-logs` | `TestCaseChangeLogQueryService#degradations` | 1（M02） |
| `GET /projects/{id}/test-projects` | `TestProjectQueryService#degradations` | 1（M02） |
| `GET /test-projects/{id}` | 同上 | 1（M02） |
| `GET /testcases`、`/projects/{id}/testcases`、`/test-projects/{id}/test-cases` | `TestCaseQueryService#degradations` | 1 / 3（M02 / M04） |

**⚠️ `TestCaseQueryService` 必须自己合并 M04**：
`TestCaseAccessGuard#degradations()` 只汇总四个门面
（project / organization / requirement / task），**不含 M04**——
guard 不需要 M04 做任何判定。而用例摘要的 `priorityLabel` 来自 M04，
若列表只转发 guard，优先级标签降级时响应里不会有任何提示，
用户看到「优先级显示成 `P1` 原始编码」却不知道为什么。

**⚠️ 哪些读端点不需要**（判据：视图里有没有跨模块解析出来的字段）：

| 端点 | 为什么不需要 |
|---|---|
| `GET /test-cases/{id}/tags` | 只返回 `labelId` 列表，**不解析名称** |
| `GET /test-cases/{id}/links` | 用例自己的外部链接表，**不跨模块** |
| `GET /test-cases/{id}/attachments` | 同模块表 |
| `GET /test-suites/**` | 套件树只用本模块的名称 |

**⚠️ `degradations` 无降级时字段整个缺席**（`Result` 的既定契约），
不是空数组。写断言时不能用 `JsonPath.read("$.degradations")` 直接读，
`PathNotFoundException` 会被误读成失败。

#### 1.7.5 前端侧的通道（2026-10-31，第一百四十九轮）

§1.7.4 只把降级送到了**响应**。前端 `api.ts` 仍用 `api.get`，而它**只返回 `data`** ——
`degradations` 在客户端这一层被丢掉。于是出现一个很坏的组合：
**后端已经修好、测试也覆盖了，用户看到的仍然是「优先级显示成 `P1`」且没有任何解释。**

| 改动 | 内容 |
|---|---|
| 9 个读方法 | `api.get` → `api.getEnvelope`（池视图 / 项目内 / 测试项目内 / 详情 / 版本列表 / 版本详情 / 变更记录 / 测试项目列表 / 测试项目详情） |
| 保持 `api.get` | 套件树、标签、链接、附件、`deletion-impact` —— 控制器**没有**传 `degradations()` |
| 新组件 | `components/TestCaseDegradationNotice.tsx`：`VISIBLE_SCOPE_UNAVAILABLE` 走**错误级**，其余交给 M06 的 `DegradationNotice` 做中性渲染 |
| 新函数 | `lib/testcase-format.ts#describeDegradations`：按 `impact` 给**专属文案**（不直接显示后端 `hint` —— 那是写给开发者的） |
| 接线页面 | 池视图 / 项目内列表 / 测试项目详情 / 用例详情，共 4 页 |

**判据（两个方向都要断言，`api.test.ts`）**：

1. 控制器**真的传了** `degradations()` 的端点必须用 `getEnvelope` —— 否则提示条永远为空，**且不报错**；
2. 控制器**没传**的端点必须继续用 `api.get` —— 「顺手统一成 getEnvelope」会让调用方多一层 `.data`，
   还暗示这里有降级。

**降级条必须与空态并列渲染**：M06 不可用时列表是「空列表 + `degradations`」，
只渲染空态会让用户以为用例丢了（§1.7 开头那条 fail-closed 的语义在这里落地）。
`TestCasePoolPage.test.tsx` 用一条用例同时断言「出现错误级提示」**且**「空态仍在」。

#### 1.7.6 「可见项目被截断」此前**从未**被上报（2026-10-31，第一百五十三轮）

**这不是「少一条提示」，而是「页面上的短列表变成了一句假话」。**

`ProjectVisibilityFacade` 的 `VisibleProjects.truncated = true` 表示
「可见项目数超过上限，集合不完整」，契约要求调用方**必须降级**、不能当完整集合用。
本模块的降级物 `ProjectFacadeAdapter#truncatedDegradation()` 早就写好了 ——
**零调用方**：

| 证据 | 实测 |
|---|---|
| `truncatedDegradation()` 的调用方 | `grep` 在 `Nexora_TestCase/src/main/java` 下**只有定义处** |
| `TestCaseAccessGuard#degradations()` 的注释 | 写着「由读用例在解析出 `truncated` 之后追加」—— **没有任何读用例追加** |
| 池视图（`GET /api/v1/testcases`） | 用 `guard.visibleProjectIds()` 拿到**部分**集合做 `IN` 过滤，`truncated` 标志被**丢弃** |
| 前端 `DEGRADATION_IMPACTS` | **连常量都没有**（9 个里没有它），即使后端发了也只会走 `default` 分支 |

**后果**：用户可见项目超过上限时，池视图只返回其中一部分项目的用例，
界面上没有任何提示 —— 「只看到一部分」与「系统里只有这些用例」**完全一样**。

**修法**（两个入口分开，理由见下）：

| 入口 | 用在哪 | 是否记录截断降级 |
|---|---|---|
| `TestCaseAccessGuard#listVisibleProjects()` | 池视图（`listPool`） | ✅ 是 |
| `TestCaseAccessGuard#visibleProjectIds()` | 项目内列表（`listByProject` / `listByTestProject`） | ❌ 否 |

**为什么不放在 `visibleProjects()` 里**：项目内列表由 URL 指定项目、已经过
`requireProjectReadable`，**不存在「列表被收窄」这回事** —— 在那里挂一条
「本次结果只覆盖一部分项目」就是一句假话。这与会话里反复出现的判据一致：
**「这个降级会不会带来页面上还没有的信息」**。

**⚠️ 同时改正 `hint`**：原文写「已按「与我相关」过滤」—— 那是照 M08 抄的
（M08 在截断时确实把可见性收窄成 `TaskVisibility.truncatedToSelf`）。
**本模块没有这个动作**（用例没有「分配给我」的概念），照抄会让用户以为
「看不到的用例都是别人的」，从而**漏测**。现改为
「可见项目过多，本次结果只覆盖其中一部分项目，列表可能不完整。请按项目筛选后查看完整用例。」

**前端同步**：`DEGRADATION_IMPACTS` 补 `VISIBLE_SCOPE_TRUNCATED`（9 → 10），
`describeDegradations` 给专属文案（**不复述**后端那句「与我相关」），
并在 `TestCasePoolPage.test.tsx` 里断言页面真的说出「只覆盖其中一部分项目」。

**防复发**：新增跨前后端守卫 `frontend/src/guard/degradation-impact-parity.test.ts`
（详见 §1.7.7）。

#### 1.7.7 `impact` 清单的守卫（2026-10-31，第一百五十三轮）

同一类缺陷（**前端照一份过期的 `impact` 清单写文案映射**）在 M09 / M08 / M06 / M07
上各出现过一次，共四次。四次都是手工补清单，**补完之后仍然没有任何东西阻止第五次** ——
各模块的单测只断言「给定这 N 个 impact 时有 N 条不同文案」，
它不知道后端明天会不会发第 N+1 个。

`frontend/src/guard/degradation-impact-parity.test.ts` 补的就是这一环：

| 断言 | 内容 |
|---|---|
| 解析有效性 | 每个模块至少解析出 1 条；五模块合计 **32** 条（防「正则失效 ⇒ 无差异可报 ⇒ 假绿」） |
| 双向一致 | 后端发了前端不认得 ⇒ 红（那一类降级只能显示兜底句）；前端认得后端从不发 ⇒ 红（死分支） |
| 数量快照 | 每模块条数钉住（Project 2 / Requirement 8 / Task 11 / TestCase **10** / Monitor 1）—— 两侧同时缩水时双向比对是绿的，只有快照能发现 |

**判据：`impact` 以后端源码 `grep` 为准**（两种命名形态都要认：
`IMPACT_XXX = "…"` 前缀式与 `CADVISOR_UNAVAILABLE_IMPACT = "…"` 后缀式，
只认一种会漏掉整个模块），文档与旧代码只做转述。

### 1.8 二次确认

**六个高危动作**（`01-module-design.md` §10.2）要求请求体带 `confirmed: true`：

| 动作 | 端点 |
|---|---|
| 删除测试项目 | `DELETE /api/v1/test-projects/{id}` |
| 移动套件 | `POST /api/v1/test-suites/{id}/move` |
| **删除套件** | `DELETE /api/v1/test-suites/{id}` |
| 归档用例 | `POST /api/v1/test-cases/{id}/archive` |
| 删除附件 | `DELETE /api/v1/test-cases/{id}/attachments/{attachmentId}` |

**`confirmed` 不为 `true` → 428**（`CONFIRMATION_REQUIRED`），**实现走 `CommandSupport`**。

> ⚠️ **`CommandSupport.requireConfirmed` 收的是包装类型 `Boolean`**（O-31 的修复）。
> **不要**在传参前自行 `Boolean.TRUE.equals(...)` 归一 ——
> 那会让「字段缺失」与「传了 `false`」都变成「未确认」，
> 但**「未传」应该是 428，「传了 `false`」应该是 400**（客户端明确拒绝了）。
> 两态合并后**闸门会随抄写次数走样**（`CommandSupport` 的 Javadoc 原文）。

### 1.9 模块禁用

`nexora.modules.testcase` 被禁用时，写请求返回 **503**（`MODULE_DISABLED`），
读请求返回 **503**（与 M08 同：M08 的实现是读写都不放行）。

**依据**：`ModuleGuardInterceptor` 的既有行为，**M09 不另行定义**。

### 1.10 路径参数命名（**必须用描述性命名**）

| ✅ 用 | ❌ 不要用 |
|---|---|
| `{testCaseId}` | `{id}` |
| `{testSuiteId}` | `{id}` |
| `{testProjectId}` | `{id}` |
| `{projectId}` | `{pid}` |
| `{attachmentId}` / `{linkId}` | `{id}` |

**理由**（照抄 M08 §1.10）：路径里出现两个 `{id}` 时，
调用方**无法从文档判断哪个是哪个**。**描述性命名是契约的一部分。**

### 1.11 **不使用** `organizationId` 参数

与 M07/M08 同：企业维度由项目视角传递，
**不提供按企业筛选用例的能力** —— 它需要「查企业下的全部项目」，
而那是**平台级**的能力（应用独立路径，不是给现有接口加参数）。

### 1.12 **不提供**幂等键

与 M07/M08 同：`POST` 的重复提交由**业务规则**防（如「同一项目下测试项目名唯一」，§3.1）。

---

## 2. 错误码

### 2.1 `TestCaseErrorCode`（`com.nexora.testcase.domain`，`implements NexoraError`）

**HTTP 层与领域层共用**，message **给用户看**。

#### 2.1.1 资源不存在 / 不可见

| code | HTTP | message |
|---|---|---|
| `TEST_CASE_NOT_FOUND` | 404 | 「测试用例不存在，或你没有权限查看它」 |
| `TEST_PROJECT_NOT_FOUND` | 404 | 「测试项目不存在，或你没有权限查看它」 |
| `TEST_SUITE_NOT_FOUND` | 404 | 「测试套件不存在，或你没有权限查看它」 |

> ⚠️ **「不存在」与「不可见」共用同一个码与文案** ——
> 与 M07/M08 的同一取舍（`TASK_NOT_FOUND` 同）。
> **理由**：区分它们会让 API 变成**存在性探针**（可以枚举 id 空间，探测别的租户有没有某条数据）。
> **代价如实登记**：用户无法从消息区分「输入错了」与「无权访问」。
> **缓解**：两种情况的**排查动作相同**（找管理员确认权限 / 检查 id），
> 因此**合并文案不损失可操作性**。

#### 2.1.2 权限与可写性

| code | HTTP | message |
|---|---|---|
| `TEST_CASE_NOT_WRITABLE` | 403 | 「该用例当前不可修改（可能已归档，或所属测试项目/项目已归档）」 |
| `TEST_SUITE_NOT_WRITABLE` | 403 | 「该套件当前不可修改」 |
| `TEST_PROJECT_NOT_WRITABLE` | 403 | 「该测试项目当前不可修改」 |

> ⚠️ **文案必须指出三种可能**（`02-domain-model.md` §3.6 的纪律）：
> 「用例已归档」「测试项目已归档」「M06 项目已归档」是**三个不同的原因**，
> 且**排查动作不同**（前者要恢复用例，后两者要取消归档）。
> **一条只说「不可修改」的消息会让用户查错方向**（O-22 / O-27 的形态）。

#### 2.1.3 状态机

| code | HTTP | message |
|---|---|---|
| `TEST_CASE_STATUS_TRANSITION_INVALID` | 409 | 「不允许从「{from}」流转到「{to}」」（占位符由实现填充） |
| `TEST_CASE_STATUS_NO_CHANGE` | 409 | 「用例已经是「{status}」状态，无需重复操作」 |
| `TEST_CASE_STATUS_TERMINAL` | 409 | 「该用例已归档，归档后不能再改变状态。如需继续使用，请新建一条用例」 |
| **`TEST_CASE_STEPS_REQUIRED`** | 409 | 「提交生效前需要至少 1 个测试步骤，且每一步都要填预期结果」 |

> ⚠️ **`TEST_CASE_STATUS_TRANSITION_INVALID` 的文案不能只说「不允许的状态流转」** ——
> 它要**报出 from 与 to**，用户才知道自己点了什么、为什么不行。
>
> ⚠️ **`DRAFT → DEPRECATED` 的文案是特例**（`02-domain-model.md` §3.6）：
> 「草稿不能直接标记为已过时（它从未生效过）。可以先激活，或者直接归档」
> —— **它给出了两条出路**。

#### 2.1.4 关联（**本模块特色**）

| code | HTTP | message |
|---|---|---|
| `TEST_CASE_LINK_TARGET_NOT_WRITABLE` | 409 | 「关联目标当前不可修改（它可能已完结，或其所属项目已归档）」 |
| `TEST_CASE_LINK_CROSS_PROJECT` | 409 | 「只能关联本项目的需求或任务」 |
| `TEST_CASE_LINK_TARGET_NOT_FOUND` | 404 | 「要关联的需求或任务不存在」 |

> ⚠️ **三个码不能合并**（`02-domain-model.md` §9.1.2 的论证）：
> 「目标不存在」「目标不可写」「目标跨项目」是**三个不同的问题**，
> 用户的**下一步动作完全不同**（检查 id / 等归档解除 / 选本项目的目标）。
> **合并成一个「不能关联」就是 O-41 的形态**（契约说一件事、实现做另一件事，
> 且用户无法从消息判断该做什么）。

#### 2.1.5 校验

| code | HTTP | message |
|---|---|---|
| `TEST_CASE_CODE_INVALID` | 400 | 「用例编码格式不合法」 |
| `TEST_CASE_TITLE_REQUIRED` | 400 | 「用例标题不能为空」 |
| `TEST_CASE_TITLE_TOO_LONG` | 400 | 「用例标题不能超过 256 个字符」 |
| `TEST_CASE_TEXT_TOO_LONG` | 400 | 「文本内容不能超过 20000 个字符」 |
| `TEST_CASE_STEP_ACTION_REQUIRED` | 400 | 「第 {n} 步的操作不能为空」 |
| `TEST_CASE_STEP_EXPECTED_REQUIRED` | 400 | 「第 {n} 步的预期结果不能为空」 |
| `TEST_CASE_STEP_TOO_LONG` | 400 | 「单步内容不能超过 2000 个字符」 |
| `TEST_CASE_STEPS_TOO_MANY` | 400 | 「单个用例的步骤不能超过 200 步」 |
| `TEST_CASE_VERSION_CONFLICT` | 409 | 「该用例已被他人修改，请刷新后重试」 |
| `TEST_CASE_PAGE_SIZE_INVALID` | 400 | 「每页条数必须在 1 到 100 之间」 |
| `TEST_SUITE_NAME_REQUIRED` | 400 | 「套件名称不能为空」 |
| `TEST_SUITE_NAME_DUPLICATED` | 409 | 「同一层级下已存在同名套件」 |
| `TEST_SUITE_DEPTH_EXCEEDED` | 400 | 「测试套件的层级不能超过 {max} 层」 |
| `TEST_SUITE_MOVE_INTO_DESCENDANT` | 409 | 「不能把套件移动到它自己的子套件下」 |
| `TEST_SUITE_PARENT_SELF` | 400 | 「不能把套件的父级设为它自己」 |
| `TEST_SUITE_MOVE_NO_CHANGE` | 400 | 「套件已经在该父级下，无需移动」——⚠️ **不是幂等成功**，见下 |
| `TEST_SUITE_TOO_LARGE` | 400 | 「移动的子树过大，请分批调整」——⚠️ 默认上限 **1000 个节点**，见下 |
| `TEST_SUITE_NOT_IN_SAME_PROJECT` | 400 | 「套件必须属于同一个测试项目」 |
| `TEST_PROJECT_NAME_DUPLICATED` | 409 | 「同一项目下已存在同名测试项目」 |
| `TEST_CASE_TAG_TOO_MANY` | 400 | 「单个用例的标签不能超过 20 个」 |
| `TEST_CASE_TAG_NOT_IN_PROJECT` | 400 | 「标签必须属于该用例所在的项目」 |
| `TEST_CASE_LINK_URL_INVALID` | 400 | 「链接必须以 http:// 或 https:// 开头」 |
| `TEST_CASE_VERSION_SNAPSHOT_TOO_LARGE` | 400 | 「用例内容过大，无法生成版本快照」 |
| `TEST_CASE_SUITE_REQUIRED` | 400 | 「该测试项目下还没有套件，请先创建套件」 |

> ⚠️ **`TEST_SUITE_MOVE_NO_CHANGE`（2026-11-02 新增）为什么是「拒绝」而不是「幂等成功」**：
> 移动到**当前父**既不是错误也不是有效操作。但允许它就会发一个**什么都没变**的域事件
> （`06-event-contract.md` §5.1「内容不变不发事件」），下游通知 / 审计 / 索引
> 会收到一次没有信息量的变更。⇒ 用专门的错误码拒绝。
> ⚠️ **配套要求**：前端「移动」对话框里**当前父必须不出现在候选里**
> （它是默认选中项，摆出来就是让用户选中一个必然失败的值）。
> ⚠️ 判据**不能**写成 `newParentId != null && equals(...)` —— 根套件「移到根」时
> 两边**都是 null**，漏判会把它当成合法移动。
>
> ⚠️ **`TEST_SUITE_TOO_LARGE`（2026-11-02 新增）的上限是应用层参数**：
> 默认 **1000 个节点（含被移动节点自己）**，对应
> `TestSuiteHierarchyPolicy.DEFAULT_MAX_SUBTREE_SIZE`。
> **库层表达不了这条** —— SQL 约束限制不了「一次操作影响多少行」。
> 目的是防止一次移动**锁住整张表**：移动要批量重写子树 `path` / `depth`，
> 上万节点时那条 UPDATE 会长时间持锁（`03-database-design.md` §11.1）。
> ⚠️ 计数口径是**节点数**，**不是高度**：扁平子树高度是 0，用高度判会让
> 「999 个节点的扁平子树」全部通过。

> ⚠️ **最后一条 `TEST_CASE_SUITE_REQUIRED` 为什么存在**：
> 「新建用例时指定了一个**不属于本测试项目**的套件」有两种原因：
> ① 套件确实在别的测试项目 → `TEST_SUITE_NOT_IN_SAME_PROJECT`
> ② 套件 id 不存在 → `TEST_SUITE_NOT_FOUND`
> **还有一个第三种**：测试项目下**一个套件都没有**，而前端的套件下拉是空的
> → 用户无从选择，**这不是错误，是缺前置数据**。
> **消息要能区分这三种**，否则用户会在「创建套件」和「检查 id」之间乱猜。

#### 2.1.6 编码与冲突

| code | HTTP | message |
|---|---|---|
| `TEST_CASE_CODE_CONFLICT` | 500 | 「用例编码生成冲突，请重试」 |
| `TEST_CASE_VERSION_SNAPSHOT_INVALID` | 500 | 「版本快照格式不合法，请联系管理员」 |

> ⚠️ **这两个是 500 而不是 4xx** —— 它们是**服务端内部问题**
> （编码冲突说明序列有并发缺陷；快照不合法说明序列化有缺陷）。
> **把内部问题报成 400 会把一个开发期缺陷伪装成用户错误**（M08 的 `TaskApiErrorCode` 原文的论证）。

### 2.2 `TestCaseApiErrorCode`（`com.nexora.testcase.api`，门面专用）

| code | HTTP | message |
|---|---|---|
| `TESTCASE_API_DEPENDENCY_MISSING` | **503** | 「调用参数非法（`tenantId` / `testCaseId` / `testProjectId` / `requirementId` 必须为正数，`limit` 必须为正数，集合参数不可为空），或依赖模块不可用」 |

> ⚠️ **取 503 而不是 400**（与 M08 一致，**M06/M07 是 500**）——
> 理由见 `01-module-design.md` §4.3 与 `00-scope.md` §4.3 的完整说明。
> **这是一处已核实的既有不一致**：
>
> | 模块 | `API_DEPENDENCY_MISSING` 的 HTTP 状态 |
> |---|---|
> | M06 `ProjectApiErrorCode` | `500` |
> | M07 `RequirementApiErrorCode` | `500` |
> | **M08 `TaskApiErrorCode`** | **`503`** |
> | **M09（本模块）** | **`503`**（与 M08 一致） |
>
> **若将来统一为 500，应同时改 M06 / M07 / M08 / M09 四处**
> （M08 的 Javadoc 原话：「不应只改一处」）。

### 2.3 一个必须写下的取舍：错误码的**稳定性**

`domain` 的错误码与 `api` 的错误码**演进策略不同**：

| | `TestCaseErrorCode`（domain） | `TestCaseApiErrorCode`（api） |
|---|---|---|
| 使用者 | **用户**（HTTP 层） | **调用方开发者**（M13 / M19） |
| message | **可随改文案调整** | **一经发布就保持稳定** |
| 增删 | 可增、可细化 | **只增不减** |

**理由**（与 M05/M06/M07/M08 逐字同源）：
契约上的错误码是**调用方的编译期/运行期依赖**，
删一个会让 M13 在一个平静的升级后突然开始报「未知错误码」。

---

## 3. 测试项目与测试套件

### 3.1 创建测试项目

```
POST /api/v1/projects/{projectId}/test-projects
```

**权限**：`testcase:project:create`

**请求体**：

```json
{
  "name": "回归测试",
  "description": "每个版本发布前执行"
}
```

| 字段 | 类型 | 必填 | 约束 |
|---|---|:---:|---|
| `name` | string | ✅ | 1–128 字符，去空白后非空；**同一项目下唯一** |
| `description` | string | ❌ | ≤ 2000 字符 |

**响应 200**：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "id": 12,
    "projectId": 34,
    "name": "回归测试",
    "description": "每个版本发布前执行",
    "status": "ACTIVE",
    "version": 0,
    "createdAt": "2026-09-27T10:15:30Z",
    "createdBy": "u-1001"
  },
  "traceId": "..."
}
```

> ⚠️ **不返回 `testProjectId` 之外的容器字段**（如 `caseCount`）——
> 它是派生值，会在响应生成后被别的事务改变（M08 的同一判断）。

### 3.2 测试项目列表

```
GET /api/v1/projects/{projectId}/test-projects?status=ACTIVE&page=1&pageSize=20
```

**权限**：`testcase:view`

| 参数 | 类型 | 必填 | 说明 |
|---|---|:---:|---|
| `projectId` | path | ✅ | 所属 M06 项目 |
| `status` | query | ❌ | `ACTIVE` / `ARCHIVED`；缺省 = 只返回 `ACTIVE` |
| `page` / `pageSize` | query | ❌ | 见 §1.2 |

**响应 200**：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "records": [
      {
        "id": 12,
        "projectId": 34,
        "name": "回归测试",
        "description": "每个版本发布前执行",
        "status": "ACTIVE",
        "caseCount": 128,
        "version": 0,
        "updatedAt": "2026-09-27T10:15:30Z"
      }
    ],
    "page": 1,
    "pageSize": 20,
    "total": 3
  },
  "traceId": "..."
}
```

> **`caseCount` 在列表里返回**（与 §3.1 的注记不矛盾）：
> 「某个测试项目下有多少用例」是**列表页的核心信息**（用户用它决定点进哪个），
> 而它的**漂移窗口**（列表渲染期间有人新增用例）**不会导致误操作**。
> **判据**：派生值**什么时候可以返回**，取决于「读到旧值会不会让人做错事」。
> - 列表页的计数：**不会**（点进去就看真实的了）→ ✅ 返回
> - 用来做**乐观锁或审批**判断的计数：**会** → ❌ 不返回
>
> ⚠️ **`caseCount` 的实现必须走 `idx_test_case_by_suite` 或 `idx_test_case_by_project`**，
> **不得让列表接口对每个测试项目各发一次 `COUNT`**（N+1）。
> **落点**：`09-test-plan.md` §3.3 有一条断言「列表接口只发 1 次 SQL」
>（用 `P6Spy` 或 datasource 代理统计，M04/M06 已有先例）。

### 3.3 更新 / 归档测试项目

```
PATCH  /api/v1/test-projects/{testProjectId}          # 更新
POST   /api/v1/test-projects/{testProjectId}/archive  # 归档（高危）
DELETE /api/v1/test-projects/{testProjectId}          # 删除（高危，需 confirmed）
```

**权限**：`testcase:project:update` / `testcase:project:archive` / `testcase:project:delete`

**`PATCH` 请求体**（**字段级更新**）：

```json
{
  "name": "回归测试（v2）",
  "description": "……",
  "version": 0
}
```

⚠️ **三个语义必须写清**：

| 情况 | 语义 |
|---|---|
| 字段**缺失** | **不修改**该字段 |
| 字段为 **`null`** | **清空**该字段（仅 `description` 允许；`name` 为 `null` → 400） |
| `version` **不匹配** | 409 `TEST_CASE_VERSION_CONFLICT` |

**`DELETE` 请求体**：

```json
{ "confirmed": true }
```

**删除的前置条件**：**其下没有任何套件**。否则 409：

| code | message |
|---|---|
| `TEST_PROJECT_NOT_EMPTY` | 「该测试项目下还有 {n} 个测试套件，请先删除它们」 |

> ⚠️ **为什么不级联删除**：删除测试项目会连带删除它下面的**全部用例与版本历史**。
> 一次误操作可能抹掉几千条用例与它们的版本快照 ——
> **这是本模块唯一一个「不可逆且影响面大」的操作**。
> **因此要求「先清空」**：它把一次大删除**拆成多次小删除**，
> 每一步用户都能看到还剩多少（`03-database-design.md` §11 的巡检可兜底）。
>
> **这与 §3.5 的「删除套件」不同** —— 删除套件**只影响用例的归属**（不删用例），
> 因此套件删除**允许有子用例**（`03-database-design.md` §3.3）。

**归档的语义**（`02-domain-model.md` §4.3）：

> **归档测试项目 ⇒ 其下所有套件与用例变为只读，但不改变它们的 `status`。**
> **实现方式是「查测试项目的状态」，不是「批量更新用例」。**

**响应 200**（归档）：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "id": 12,
    "status": "ARCHIVED",
    "version": 1,
    "affectedCaseCount": 128
  },
  "traceId": "..."
}
```

> ⚠️ **`affectedCaseCount` 是本接口特有的一处设计**：
> 归档会让 N 条用例变只读，**用户必须知道 N 是多少**。
> **若 `data` 里没有它**，用户只能看到一个「成功」，
> 而这条操作的影响面（128 条用例不能再改了）**完全不可见**。
>
> ⚠️ **它同时是「为什么不批量改用例状态」的一个正面理由**：
> 批量改会产生 **128 条审计记录**（一次操作），审计表会被这类操作淹没；
> 而 `affectedCaseCount` 用**一次查询**给出了同样的信息。

### 3.4 创建套件 / 套件树

```
POST /api/v1/test-projects/{testProjectId}/test-suites   # 创建（可指定 parentId）
GET  /api/v1/test-projects/{testProjectId}/test-suites/tree   # 树
```

**权限**：`testcase:suite:create` / `testcase:view`

**创建请求体**：

```json
{
  "parentId": null,
  "name": "登录模块",
  "sortOrder": 10
}
```

| 字段 | 类型 | 必填 | 约束 |
|---|---|:---:|---|
| `parentId` | number | ❌ | `null` = 根套件；非空时必须是**同测试项目**的套件 |
| `name` | string | ✅ | 1–128 字符；**同一父节点下唯一** |
| `sortOrder` | number | ❌ | 缺省 = 同级最大值 + 10 |

**树响应**（**注意：这是「嵌套集合」，用 `items` 而不是 `records`**）：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "items": [
      {
        "id": 100,
        "parentId": null,
        "name": "登录模块",
        "depth": 0,
        "sortOrder": 10,
        "caseCount": 34,
        "version": 0,
        "children": [
          {
            "id": 101,
            "parentId": 100,
            "name": "密码相关",
            "depth": 1,
            "sortOrder": 10,
            "caseCount": 12,
            "version": 3,
            "children": []
          }
        ]
      }
    ],
    "total": 5
  },
  "traceId": "..."
}
```

**为什么这里用 `items` 而不是 `records`**（`01-module-design.md` §4.1 的落点）：

- 它是**一棵树**，不是「一页数据」—— `page` / `pageSize` **没有意义**（树要一次给全）
- `total` **仍然是总数**（所有层级的节点数），供前端显示「共 5 个套件」
- **这与 §1.2 的「普通分页列表用 `records`」不矛盾** ——
  两者是**不同的形状**，用在**不同的场景**（这是 D60 更正后的正确结论）

> ⚠️ **树的大小必须有上限**（防止「一个测试项目下 5 万个套件」拖垮页面）。
> **配置项 `nexora.testcase.suite.tree.max-nodes`（默认 5000）**，
> 超过时返回 **400** + 「测试套件过多，请分层查看」。
> **不提供「懒加载子树」** —— 那会引入「前端要维护树的局部状态」的复杂度，
> 而 5000 个节点的树在 128 层深以内是可控的（`depth <= 3` 意味着宽度可以很大）。

### 3.5 删除套件（**高危 + 二次确认**）

```
DELETE /api/v1/test-suites/{testSuiteId}
```

**权限**：`testcase:suite:delete`

**请求体**：

```json
{ "confirmed": true }
```

**响应 200**：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "deletedSuiteCount": 4,
    "affectedCaseCount": 12
  },
  "traceId": "..."
}
```

> ⚠️ **`deletedSuiteCount` 是「套件 + 其全部子树」的数量**（不是 1）。
> **用户点的是「删除这个套件」，实际删掉 4 个** ——
> 若不返回这个数，用户会以为只删了一个（`01-module-design.md` §4.2 的二次确认提示
> **必须在操作前**也给出这个数，见 §3.6）。
>
> ⚠️ **`affectedCaseCount` 是「被移到未分组」的用例数**（**不是被删除的**）。
> 这个区别是**必须说清的**：
> **「删除套件」不会删除任何用例**（`02-domain-model.md` §4.2 / `03-database-design.md` §3.3）。
> 若接口只返回一个「成功」，用户**无法确定用例是否还在** —— 而这是最容易误判的一点。

### 3.6 删除前的**影响预览**（**本模块新增的一个接口**）

```
GET /api/v1/test-suites/{testSuiteId}/deletion-impact
```

**权限**：`testcase:suite:delete`

**响应 200**：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "suiteCount": 4,
    "caseCount": 12,
    "maxDepthBelow": 2
  },
  "traceId": "..."
}
```

> **为什么新增这个接口**（一处**主动增加**的接口）：
> 「删除套件」是本模块**唯一的破坏性操作**，而它的影响面**不是自明的**
> （用户看到的是一个节点，实际删的是一棵子树 + 影响 12 条用例的归属）。
> **二次确认的提示文案里的数字必须来自服务端** ——
> 若让前端自己算，它就要**拉整棵树再数**（多一次请求 + 前端维护树结构），
> 而这正是 O-24 那一类「两份来源」的温床。
>
> ⚠️ **这是 M09 唯一一个「超出 §19 明文要求」的接口。**
> 之所以做，是因为不做的话「二次确认」就**只剩一个 `confirmed: true` 的复选框**
> —— 用户点下去时**完全不知道自己在删什么**。
> `05-permission-matrix.md` §9.3 会说明「二次确认不是权限，是知情」。
>
> **代价如实登记**：多一个接口、多一处权限判定。
> **但它是只读接口**（`GET`），不改数据，因此风险很低。

---

## 4. 测试用例

### 4.1 创建用例

```
POST /api/v1/test-projects/{testProjectId}/test-cases
```

**权限**：`testcase:create`

**请求体**：

```json
{
  "testSuiteId": 101,
  "title": "登录失败三次后账号锁定",
  "description": "验证连续输错密码的锁定策略",
  "precondition": "已注册账号 13800000000，且账号未被锁定",
  "expectedResult": "账号被锁定 30 分钟，并提示剩余时间",
  "priority": "P1",
  "requirementId": 456,
  "taskId": null
}
```

| 字段 | 类型 | 必填 | 约束 |
|---|---|:---:|---|
| `testSuiteId` | number | ❌ | `null` = 未分组；非空时必须是**同测试项目**的套件 |
| `title` | string | ✅ | 1–256 字符 |
| `description` | string | ❌ | ≤ 20000 |
| `precondition` | string | ❌ | ≤ 20000 |
| `expectedResult` | string | ❌ | ≤ 20000。⚠️ **用例级预期结果是可选的**，步骤级必填（`02-domain-model.md` §2.1.1） |
| `priority` | string | ❌ | M04 `PRIORITY` 字典的 item code |
| `requirementId` | number | ❌ | 非空时：**同项目** **且** `isRequirementWritable` 为 `true`（§8） |
| `taskId` | number | ❌ | 非空时：**同项目** **且** `isTaskWritable` 为 `true`（§8） |

**创建后的初始状态**：**`DRAFT`**，`currentVersionNo = 0`（**还没生成任何版本**），
**`steps` 为空**（`DRAFT` 允许 0 步，`02-domain-model.md` §6.2）。

**响应 200**：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "id": 1001,
    "code": "TC000123",
    "projectId": 34,
    "testProjectId": 12,
    "testSuiteId": 101,
    "title": "登录失败三次后账号锁定",
    "status": "DRAFT",
    "version": 0,
    "versionNo": 0,
    "createdAt": "2026-09-27T10:15:30Z"
  },
  "traceId": "..."
}
```

> ⚠️ **`version` 与 `versionNo` 必须在契约里同时出现并说明区别**（`02-domain-model.md` §2.1.2）：
> - **`version`（乐观锁）**：客户端在**每次写请求**里都要回传
> - **`versionNo`（业务版本号）**：**只读**，由服务端在关键变更时 +1
>
> **这是本模块最容易混淆的一处命名**。契约里**必须**有一段说明（就这段），
> 且**每个写接口的请求体示例里都要出现 `version`**（让「要传它」这件事无法被忽略）。

### 4.2 用例列表（项目内）

```
GET /api/v1/projects/{projectId}/testcases?status=ACTIVE&testProjectId=12&testSuiteId=101&keyword=登录&page=1&pageSize=20
```

**权限**：`testcase:view`

| 参数 | 类型 | 必填 | 说明 |
|---|---|:---:|---|
| `projectId` | path | ✅ | |
| `testProjectId` | query | ❌ | 按测试项目筛 |
| `testSuiteId` | query | ❌ | 按套件筛（**含子树**，见下） |
| `status` | query | ❌ | 多值用逗号分隔；缺省 = 不含 `ARCHIVED` |
| `priority` | query | ❌ | M04 字典 code |
| `requirementId` | query | ❌ | 反查「这个需求有哪些用例」 |
| `taskId` | query | ❌ | 反查「这个缺陷有哪些用例」 |
| `keyword` | query | ❌ | **模糊匹配 `title`**（不匹配正文，见下） |
| `page` / `pageSize` | query | ❌ | 见 §1.2 |

⚠️ **三处必须写清的语义**：

| # | 语义 | 说明 |
|---|---|---|
| 1 | **`testSuiteId` 含子树** | 传 `101` 会返回 101 及其**全部后代**的用例（走 `path LIKE 'prefix%'`）。**不提供「只看直接子级」的选项** —— 那是一个几乎不会被用到的开关，而它会让「为什么少了用例」变成一个常见的困惑 |
| 2 | **`keyword` 只匹配 `title`** | 匹配正文需要全文索引（PostgreSQL 的 `tsvector` 或 `pg_trgm`），而 M09 的表**没有这类索引**。**若匹配正文，这个参数会静默变成全表扫**（在数据量增长后表现为「偶尔很慢」，`00-scope.md` §5 坑 #1 的同族）。**契约里必须写明「只匹配标题」** |
| 3 | **`status` 缺省不含 `ARCHIVED`** | 「归档的用例默认消失」是归档的意义。显式传 `status=ARCHIVED` 才能看到 |

**响应 200**（**用 `records`**）：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "records": [
      {
        "id": 1001,
        "code": "TC000123",
        "title": "登录失败三次后账号锁定",
        "status": "ACTIVE",
        "priority": "P1",
        "testProjectId": 12,
        "testSuiteId": 101,
        "testSuiteName": "密码相关",
        "requirementId": 456,
        "requirementTitle": "账号安全策略",
        "taskId": null,
        "taskTitle": null,
        "versionNo": 3,
        "version": 5,
        "updatedAt": "2026-09-27T10:15:30Z",
        "updatedByName": "张三"
      }
    ],
    "page": 1,
    "pageSize": 20,
    "total": 128
  },
  "traceId": "..."
}
```

> ⚠️ **`testSuiteName` / `requirementTitle` / `taskTitle` / `updatedByName` 是「解析后的展示字段」**：
> - `testSuiteName` 来自**本模块**（`test_suite` 表，**可以 JOIN**）
> - `requirementTitle` / `taskTitle` 来自**跨模块**：
>   **M09 不得 JOIN M07/M08 的表**（硬约束 1）。
>   正确做法是**批量调 Facade**（`findAllByIds`）解析 ——
>   ⚠️ **必须批量，不得循环单个调用**（N+1）
> - `updatedByName` 来自 M02，同样批量解析
>
> **三个解析都可能失败** → 返回 `null` + 一条 `degradation`（§1.7）。
> **前端必须能显示「（模块不可用）」而不是空白** ——
> 空白会让用户以为「这条用例没有关联需求」，而**实际是需求模块挂了**。

### 4.3 用例池（跨项目）

```
GET /api/v1/testcases?status=ACTIVE&page=1&pageSize=20
```

**权限**：`testcase:view`

**语义**：返回**当前用户在全部可见项目**里的用例。
可见项目集合来自 `ProjectVisibilityFacade.visibleProjects(tenantId, userId, limit)`。

> ⚠️ **这是 M09 唯一一个「跨项目」的列表**，因此有两条额外约束：
> 1. **`limit` 必须传给 `visibleProjects`** ——
>    一个用户在 1000 个项目里有权限时，无条件列全部会让查询退化
> 2. **可见项目集合为空时返回空列表（不是 403）** ——
>    「你没有可见的项目」是一个**正常状态**（新用户），不是权限错误
>    （与 M08 的 `VisibleProjects` 同一取舍）

### 4.4 用例详情（**含 `allowedActions`**）

```
GET /api/v1/test-cases/{testCaseId}
```

**权限**：`testcase:view`

**响应 200**：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "id": 1001,
    "code": "TC000123",
    "projectId": 34,
    "testProjectId": 12,
    "testProjectName": "回归测试",
    "testSuiteId": 101,
    "testSuiteName": "密码相关",
    "title": "登录失败三次后账号锁定",
    "description": "验证连续输错密码的锁定策略",
    "precondition": "已注册账号 13800000000，且账号未被锁定",
    "expectedResult": "账号被锁定 30 分钟，并提示剩余时间",
    "status": "ACTIVE",
    "priority": "P1",
    "requirementId": 456,
    "requirementTitle": "账号安全策略",
    "taskId": null,
    "taskTitle": null,
    "steps": {
      "items": [
        { "stepNo": 1, "action": "输入错误密码", "testData": "wrong-pwd", "expectedResult": "提示密码错误" },
        { "stepNo": 2, "action": "重复 3 次", "testData": null, "expectedResult": "账号被锁定" }
      ],
      "total": 2
    },
    "labelIds": [10, 20],
    "versionNo": 3,
    "version": 5,
    "governor": false,
    "allowedActions": ["update", "replaceSteps", "activate", "deprecate", "archive", "addAttachment"],
    "createdAt": "2026-09-27T10:15:30Z",
    "createdByName": "张三",
    "updatedAt": "2026-09-27T11:20:00Z",
    "updatedByName": "李四"
  },
  "traceId": "..."
}
```

#### 4.4.1 `allowedActions` 的取值与生成规则

| 动作 | 出现的条件 |
|---|---|
| `update` | 可写（`isTestCaseWritable`） |
| `replaceSteps` | 可写 |
| `activate` | 可写 **且** `status ∈ {DRAFT, DEPRECATED}` **且** `steps.total >= 1` |
| `deprecate` | 可写 **且** `status = ACTIVE` |
| `archive` | 可写 **且** `status ≠ ARCHIVED` |
| `addAttachment` | 可写 |
| `replaceTags` | 可写 |
| `replaceLinks` | 可写 |
| `linkRequirement` | 可写 **且** `requirementId` 为空 |
| `unlinkRequirement` | 可写 **且** `requirementId` 非空 |
| `linkTask` | 可写 **且** `taskId` 为空 |
| `unlinkTask` | 可写 **且** `taskId` 非空 |
| `viewVersions` | **总是** |

> ⚠️ **`activate` 依赖 `steps.total`** —— 这是 `allowedActions` 里唯一一个
> **需要额外查询才能算出**的动作。**它必须查**（`02-domain-model.md` §2.4.1）：
> 若不算它，一条 0 步的草稿会拿到 `activate`，
> 而用户点下去得到 409 `TEST_CASE_STEPS_REQUIRED` ——
> **界面给了后端不允许的操作**（`00-scope.md` §5 坑 #9 的形态）。
>
> ⚠️ **但这带来一个「`allowedActions` 有额外代价」的事实**：
> 详情接口**至少要发 2 次查询**（用例 + 步骤计数）。
> **如实登记**：这是为了让「能做才显示」成立，**代价可接受**（1 次 COUNT，走索引）。

> ⚠️ **`allowedActions` 不是权限判定**（与 M07/M08 逐字同）：
> 它表达的是「**当前状态下业务上允许什么**」，**不含**「用户有没有权限点」。
> 权限由 `@RequiresPermission` 拦（§6），**两者都不能省**：
> 前端用 `allowedActions` 决定**显示什么按钮**，用权限点决定**显示什么菜单**。

#### 4.4.2 `governor` 必须在**列表项**上也有（O-25 的教训）

`governor` = 「当前用户在本项目内是治理者」（数据范围为 `ALL` 时等同 `OWNER`）。
**它是用户级事实，但必须在每个列表项上返回** ——
理由与 M08 完全同源（O-25 的两轮教训）：

> **M09 的前端也有「选一个项目/套件 → 判断我能不能在里面建用例」这类交互**
> （如「从池视图快捷创建到某项目」）。
> 若 `governor` 只在详情接口返回，前端就要**为每个候选项目各调一次详情**
> —— 把 O(1) 的判定变成 **O(n) 个请求**。
>
> **因此：`governor` 出现在 §4.2、§4.3、§5.2 的每个列表项上。**

**代价如实登记**（照抄 M08 §2 的登记方式）：
治理者是**用户级事实**，却在**每一条列表项**上重复。
在 M08 那里这是 O-25 的修复代价；**M09 直接沿用，不再重复这个错误。**

### 4.5 替换用例的步骤（**整体替换**）

```
PUT /api/v1/test-cases/{testCaseId}/steps
```

**权限**：`testcase:update`

**请求体**：

```json
{
  "version": 5,
  "steps": [
    { "action": "输入错误密码", "testData": "wrong-pwd", "expectedResult": "提示密码错误" },
    { "action": "重复 3 次", "testData": null, "expectedResult": "账号被锁定" }
  ]
}
```

⚠️ **四处必须写清**：

| # | 语义 |
|---|---|
| 1 | **`stepNo` 不在请求体里** —— 服务端按数组顺序重排为 1..N（`02-domain-model.md` §2.2.4） |
| 2 | **`steps` 为空数组 = 清空步骤**（合法，仅当用例 `status = DRAFT`） |
| 3 | **`steps` 字段缺失 → 400**（不是「不改步骤」—— 这个接口**就是**改步骤的） |
| 4 | **替换后触发版本快照**（步骤变更**是关键变更**，`02-domain-model.md` §4.4 D4b） |

**响应 200**：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "id": 1001,
    "steps": {
      "items": [
        { "stepNo": 1, "action": "输入错误密码", "testData": "wrong-pwd", "expectedResult": "提示密码错误" },
        { "stepNo": 2, "action": "重复 3 次", "testData": null, "expectedResult": "账号被锁定" }
      ],
      "total": 2
    },
    "versionNo": 4,
    "version": 6
  },
  "traceId": "..."
}
```

> ⚠️ **响应里同时返回 `versionNo` 与 `version`** ——
> 因为这次操作**同时推进了两个号**（业务版本 3→4、乐观锁 5→6）。
> **前端必须用返回的新 `version` 更新本地状态**，否则下一次写会 409。

**状态限制**：

| 用例状态 | 能否替换步骤 |
|---|:---:|
| `DRAFT` | ✅（可 0 步） |
| `ACTIVE` | ✅（**不能变成 0 步**，否则 409 `TEST_CASE_STEPS_REQUIRED`） |
| `DEPRECATED` | ✅（同 `ACTIVE`） |
| `ARCHIVED` | ❌ 403 `TEST_CASE_NOT_WRITABLE` |

> ⚠️ **`ACTIVE` 用例不能把步骤清空** ——
> 若允许，就出现了一条「生效中但没有步骤」的用例，**直接破坏了
> `02-domain-model.md` §2.3 不变式 #6**。
> **这是一个「通过步骤接口绕过状态机前置条件」的漏洞路径**，必须在契约里堵住。
> **落点**：`09-test-plan.md` 有一条集成用例专门测这条路径。

### 4.6 更新用例基本信息

```
PATCH /api/v1/test-cases/{testCaseId}
```

**权限**：`testcase:update`

**请求体**（字段级更新，语义见 §3.3）：

```json
{
  "title": "登录失败五次后账号锁定",
  "description": "……",
  "precondition": "……",
  "expectedResult": "……",
  "priority": "P0",
  "testSuiteId": 102,
  "version": 6
}
```

⚠️ **四处必须写清**：

| # | 语义 |
|---|---|
| 1 | 字段**缺失** → 不改；字段为 `null` → 清空（`title` 为 `null` → 400） |
| 2 | **`precondition` / `expectedResult` 的变更触发版本快照**（关键变更）；**`title` / `description` / `priority` / `testSuiteId` 不触发**（`02-domain-model.md` §4.4 D4b） |
| 3 | **`testSuiteId` 换成别的套件**：必须是**同测试项目**的套件（否则 400 `TEST_SUITE_NOT_IN_SAME_PROJECT`） |
| 4 | **`requirementId` / `taskId` 不在此接口** —— 它们各有独立端点（§8），**因为它们的校验更重**（要跨模块调 Facade + 二次确认语义不同） |

> ⚠️ **第 2 条是「什么算关键变更」在契约里的唯一落点** ——
> 它决定了「用户改个标题会不会产生一个版本」。
> **若前端把「保存」实现成「把整个表单 PATCH 一遍」**（包含 `precondition`），
> 那么即使 `precondition` 没变，也会触发版本。
> **因此契约必须写明**：服务端**比较新旧值**，
> **值未变**即使字段出现在请求体里**也不触发版本**。
> **落点**：`09-test-plan.md` 有两条对照用例
>（「改标题不产生版本」/「改主体字段产生版本」）。

### 4.7 状态流转（**一动作一端点**）

```
POST /api/v1/test-cases/{testCaseId}/activate     # DRAFT/DEPRECATED → ACTIVE
POST /api/v1/test-cases/{testCaseId}/deprecate    # ACTIVE → DEPRECATED
POST /api/v1/test-cases/{testCaseId}/archive      # 任何非终态 → ARCHIVED（高危，需 confirmed）
```

**权限**：`testcase:status:change`（另见 §6 的归档权限）

**通用请求体**：

```json
{ "version": 6, "reason": "需求已变更", "confirmed": true }
```

| 字段 | 必填 | 说明 |
|---|:---:|---|
| `version` | ✅ | 乐观锁 |
| `reason` | ❌ | 仅在 `deprecate` / `archive` 时接受（记进变更记录）**和审计** |
| `confirmed` | 仅 `archive` | 高危动作 |

**通用响应**（**含新的 `allowedActions`**）：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "id": 1001,
    "status": "ACTIVE",
    "version": 7,
    "versionNo": 4,
    "allowedActions": ["update", "replaceSteps", "deprecate", "archive", "addAttachment", "viewVersions", "linkRequirement", "linkTask", "replaceTags", "replaceLinks"]
  },
  "traceId": "..."
}
```

> ⚠️ **流转后必须返回新的 `allowedActions`**（与 M08 同）：
> 否则前端要**自己维护状态机副本**才能更新按钮 ——
> 而那会变成「同一规则的第二份实现」（硬约束 2），
> 且**前端的副本会随版本升级与后端漂移**（O-24 / O-33 的形态）。

**非法流转的响应**（三态，`02-domain-model.md` §3.3）：

```json
{
  "code": "TEST_CASE_STATUS_TRANSITION_INVALID",
  "message": "不允许从「草稿」流转到「已过时」。草稿不能直接标记为已过时（它从未生效过）。可以先激活，或者直接归档",
  "data": { "status": "DRAFT", "allowedActions": ["update", "replaceSteps", "activate", "archive", "viewVersions"] },
  "traceId": "..."
}
```

> ⚠️ **这里用到了 O-16 的能力**（`Result.failure` 带 `data`）：
> 失败响应里返回**当前状态与当前允许的动作**，
> **前端因此可以就地刷新按钮**，而不必再发一次详情请求。
> **若 `data` 为 `null`**，前端只能要么重新拉详情（多一次请求），
> 要么显示一个永远过时的界面。
>
> ⚠️ **但 `data` 只带 `status` 与 `allowedActions`** ——
> **不带用例正文**（`precondition` / 步骤）。理由：
> 失败响应可能被前端展示在**日志或错误提示里**，
> 而正文可能含**测试账号密码**（`01-module-design.md` §10.4 的同一禁令）。

### 4.8 归档的语义（**必须写清，因为它是唯一的终态**）

```
POST /api/v1/test-cases/{testCaseId}/archive
{ "version": 6, "confirmed": true, "reason": "需求已下线" }
```

**归档后**：

| 项 | 变化 |
|---|---|
| `status` | → `ARCHIVED` |
| 能否再流转 | ❌（`TEST_CASE_STATUS_TERMINAL`） |
| 能否改内容 | ❌（403 `TEST_CASE_NOT_WRITABLE`） |
| 是否出现在默认列表 | ❌ |
| **版本历史** | ✅ **保留且仍可查看**（`GET /test-cases/{id}/versions`） |
| **变更记录** | ✅ 保留 |
| **关联的需求/任务** | ✅ **保留**（不清空） |

> ⚠️ **「版本历史在归档后仍可查」必须写明** ——
> 它是归档与删除的**根本区别**，也是「为什么本模块没有删除用例」的理由：
> **用例承载了「历史上怎么验证这个需求」这个不可重建的信息。**

### 4.9 明确**没有**的接口

```
❌ DELETE /api/v1/test-cases/{testCaseId}        # 用例无删除，只有归档
❌ POST   /api/v1/test-cases/{testCaseId}/run    # §19 不实现测试执行
❌ GET    /api/v1/test-cases/{testCaseId}/runs   # 同上
❌ POST   /api/v1/test-cases/{id}/clone          # §19 未列；且它会把版本历史语义搞复杂
❌ PATCH  /api/v1/test-cases/{id}/steps/{stepNo} # 步骤不做逐步修改（整组替换）
❌ POST   /api/v1/test-suites/{id}/reorder-batch # 套件不做拖拽（03-database-design §5.3）
```

---

## 5. 未分组用例

### 5.1 语义

`testSuiteId = null` 的用例。**它有两种来源**（`02-domain-model.md` §4.2 / `03-database-design.md` §3.3）：

1. 创建时未指定套件
2. **所属套件被删除**（被移到未分组）

**契约层面不区分这两者**（`01-module-design.md` §4.2 的取舍）。

### 5.2 未分组用例列表

```
GET /api/v1/test-projects/{testProjectId}/test-cases?ungrouped=true&page=1&pageSize=20
```

**权限**：`testcase:view`

> ⚠️ **为什么单独一个查询参数而不是「`testSuiteId` 传特殊值」**：
> `testSuiteId=null` 与「不传 `testSuiteId`」在前端**无法区分**（都序列化成缺失）。
> 用一个显式的布尔参数把语义**放在契约里**，而不是靠「参数与缺省值的巧合」。

**响应**：同 §4.2 的形态（`records`）。

---

## 6. 接口与权限对照（全量）

> **这张表是 `05-permission-matrix.md` §5.2 的下游**（那边有完整矩阵）。
> 这里只列端点与权限点的**一一对应**。

| # | 方法与路径 | 权限点 | 高危 | 二次确认 |
|---|---|---|:---:|:---:|
| 1 | `POST /api/v1/projects/{projectId}/test-projects` | `testcase:project:create` | | |
| 2 | `GET /api/v1/projects/{projectId}/test-projects` | `testcase:view` | | |
| 3 | `GET /api/v1/test-projects/{testProjectId}` | `testcase:view` | | |
| 4 | `PATCH /api/v1/test-projects/{testProjectId}` | `testcase:project:update` | | |
| 5 | `POST /api/v1/test-projects/{testProjectId}/archive` | `testcase:project:archive` | ✅ | ✅ |
| 6 | `DELETE /api/v1/test-projects/{testProjectId}` | `testcase:project:delete` | ✅ | ✅ |
| 7 | `POST /api/v1/test-projects/{testProjectId}/test-suites` | `testcase:suite:create` | | |
| 8 | `GET /api/v1/test-projects/{testProjectId}/test-suites/tree` | `testcase:view` | | |
| 9 | `PATCH /api/v1/test-suites/{testSuiteId}` | `testcase:suite:update` | | |
| 10 | `POST /api/v1/test-suites/{testSuiteId}/move` | `testcase:suite:update` | ✅ | ✅ |
| 11 | `GET /api/v1/test-suites/{testSuiteId}/deletion-impact` | `testcase:suite:delete` | | |
| 12 | `DELETE /api/v1/test-suites/{testSuiteId}` | `testcase:suite:delete` | ✅ | ✅ |
| 13 | `GET /api/v1/test-projects/{testProjectId}/test-cases` | `testcase:view` | | |
| 14 | `GET /api/v1/projects/{projectId}/testcases` | `testcase:view` | | |
| 15 | `GET /api/v1/testcases` | `testcase:view` | | |
| 16 | `POST /api/v1/test-projects/{testProjectId}/test-cases` | `testcase:create` | | |
| 17 | `GET /api/v1/test-cases/{testCaseId}` | `testcase:view` | | |
| 18 | `PATCH /api/v1/test-cases/{testCaseId}` | `testcase:update` | | |
| 19 | `PUT /api/v1/test-cases/{testCaseId}/steps` | `testcase:update` | | |
| 20 | `POST /api/v1/test-cases/{testCaseId}/activate` | `testcase:status:change` | | |
| 21 | `POST /api/v1/test-cases/{testCaseId}/deprecate` | `testcase:status:change` | | |
| 22 | `POST /api/v1/test-cases/{testCaseId}/archive` | `testcase:archive` | ✅ | ✅ |
| 23 | `GET /api/v1/test-cases/{testCaseId}/versions` | `testcase:view` | | |
| 24 | `GET /api/v1/test-cases/{testCaseId}/versions/{versionNo}` | `testcase:view` | | |
| 25 | `GET /api/v1/test-cases/{testCaseId}/change-logs` | `testcase:view` | | |
| 26 | `GET /api/v1/test-cases/{testCaseId}/tags` | `testcase:view` | | |
| 27 | `PUT /api/v1/test-cases/{testCaseId}/tags` | `testcase:tag:replace` | | |
| 28 | `GET /api/v1/test-cases/{testCaseId}/links` | `testcase:view` | | |
| 29 | `PUT /api/v1/test-cases/{testCaseId}/links` | `testcase:link:replace` | | |
| 30 | `GET /api/v1/test-cases/{testCaseId}/attachments` | `testcase:view` | | |
| 31 | `POST /api/v1/test-cases/{testCaseId}/attachments` | `testcase:attachment:add` | | |
| 32 | `DELETE /api/v1/test-cases/{testCaseId}/attachments/{attachmentId}` | `testcase:attachment:delete` | ✅ | ✅ |
| 33 | `PUT /api/v1/test-cases/{testCaseId}/requirement` | `testcase:link:requirement` | | |
| 34 | `PUT /api/v1/test-cases/{testCaseId}/task` | `testcase:link:task` | | |
| 35 | `POST /api/v1/test-projects/{testProjectId}/runs` | `testcase:create` | | |
| 36 | `GET /api/v1/test-projects/{testProjectId}/runs` | `testcase:view` | | |
| 37 | `GET /api/v1/test-runs/{runId}` | `testcase:view` | | |
| 38 | `PATCH /api/v1/test-runs/{runId}/items/{itemId}` | `testcase:status:change` | | |
| 39 | `POST /api/v1/test-runs/{runId}/execute` | `testcase:run:execute` | ✅ | ✅ |
| 40 | `POST /api/v1/test-runs/{runId}/cancel` | `testcase:run:execute` | ✅ | ✅ |
| 41 | `POST /api/v1/test-runs/{runId}/complete` | `testcase:status:change` | | |
| — | `POST /api/v1/test-runs/webhooks/{providerCode}` | 无用户权限（签名认证） | | |

**共 41 个用户端点 / 19 个权限点，另有 1 个签名 Webhook 回调入口**（`05-permission-matrix.md` §3 会逐条定义）。

> ⚠️ **本行原写「15 个权限点」，已于 2026-09-27 更正为 18**（见 `05-permission-matrix.md` §0）。
> 原因：本表按**端点**列，而 `testcase:view` 一个权限点覆盖了 **10 个**端点
> （#2/#3/#8/#13/#14/#15/#17/#23/#24/#25）——「表的行数感」被误当成了「权限点数感」，
> 顺着 M08 的「15 个」写下来了。
> **§12 的第 2 行引用了这个数字，也一并更正** ——
> 两处写同样的内容**不构成交叉验证**（它们来自同一次抽取）。

> ⚠️ **`testcase:archive` 为什么单独一个权限点**（而不是归 `status:change`）：
> **归档是唯一不可逆的状态流转**（`02-domain-model.md` §3.2 的终态）。
> 把它与「激活 / 标记过时」放在同一个权限点下，意味着
> **「能让用例生效的人」同时也能「把它永久封存」** ——
> 这与 M08 把 `archive` 单列（而非归入 `task:status:change`）同一取舍。
> **权限点的粒度应当反映「风险的粒度」，不是「动作的相似度」。**

---

## 7. 标签、链接、附件

### 7.1 查询标签

```
GET /api/v1/test-cases/{testCaseId}/tags
```

**响应 200**：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "items": [
      { "labelId": 10, "code": "SMOKE", "name": "冒烟测试" },
      { "labelId": 20, "code": "SECURITY", "name": "安全" }
    ],
    "total": 2
  },
  "traceId": "..."
}
```

> ⚠️ **`code` / `name` 是解析出来的**（M09 只存 `labelId`，`02-domain-model.md` §9.3）。
> **标签被删除时**，该项应返回 `{ "labelId": 10, "code": null, "name": null, "deleted": true }`
> + 一条 `degradation`（`03-database-design.md` §11.3 的孤儿行）。
> **前端必须显示「标签已删除」而不是隐藏它** ——
> 隐藏会让用户以为「我从来没打过这个标签」，而**实际是别人删了标签定义**。

### 7.2 整体替换标签

```
PUT /api/v1/test-cases/{testCaseId}/tags
{ "version": 7, "labelIds": [10, 20] }
```

**权限**：`testcase:tag:replace`

| 约束 | 说明 |
|---|---|
| 每个 `labelId` 必须**属于该用例的项目** | 经 `ProjectQueryFacade.labelsOf(tenantId, projectId)` 校验；不满足 → 400 `TEST_CASE_TAG_NOT_IN_PROJECT` |
| 数量 ≤ 20 | 否则 400 `TEST_CASE_TAG_TOO_MANY` |
| `labelIds: []` | **合法**（清空全部标签） |

> ⚠️ **整体替换 vs 增量**：与 M08 §8.4 同 —— **整体替换**。
> 理由：标签集合是**小集合**（≤ 20），且「我想让它的标签**正好是**这 3 个」
> 比「加一个 / 删一个」更接近用户的真实意图。**增量接口会需要「比较前后差异」的逻辑**，
> 而那正是 O-41 那类「契约与实现错位」的高发区。

### 7.3 查询 / 替换外部链接

```
GET /api/v1/test-cases/{testCaseId}/links
PUT /api/v1/test-cases/{testCaseId}/links
{ "version": 7, "links": [ { "title": "脑图", "url": "https://example.com/mindmap/123" } ] }
```

**权限**：`testcase:link:replace`

| 约束 | 说明 |
|---|---|
| `url` 必须以 `http://` 或 `https://` 开头 | 否则 400 `TEST_CASE_LINK_URL_INVALID`。⚠️ **这是安全边界**（`03-database-design.md` §6.2）：`javascript:` / `data:` scheme 会被渲染成可点链接 → 存储型 XSS |
| `title` 非空、≤ 256 | |
| 数量 ≤ 20 | |
| `links: []` | 合法（清空） |

> ⚠️ **`sortOrder` 由数组顺序决定**（服务端重排，与步骤同）——
> **不接受客户端传 `sortOrder`**（理由同 `stepNo`）。

### 7.4 附件（**只登记元数据**）

```
GET    /api/v1/test-cases/{testCaseId}/attachments
POST   /api/v1/test-cases/{testCaseId}/attachments
PATCH  /api/v1/test-cases/{testCaseId}/attachments/{attachmentId}   # 确认上传完成
DELETE /api/v1/test-cases/{testCaseId}/attachments/{attachmentId}
```

### ⚠️ 2026-10-09 补上：**确认上传完成**（`PATCH …/attachments/{attachmentId}`）

**请求**：`{ "storageKey": "t1/2026/10/01J8Z9K2M4N6P8Q0R2S4T6V8W0" }`

**权限点**：`testcase:attachment:add`。**响应**：空结果。

⚠️ **为什么必须有它**：本节的「登记请求体」里 `storageKey` 是 `null`，
而本节又写着「`storageKey` 由**上传完成后的确认动作**产生」——
**那个动作此前只存在于领域层**（`TestCaseAttachment.confirm(...)` 与仓储
`updateWithVersion` 的注释），**没有服务方法与端点**。
结果：附件**永远停在 `PENDING`**（登记为 `OPEN-DECISIONS` **O-45**）。

⚠️ **服务端不信客户端**：拿 `storageKey` 去 M19 复核两件事 ——
① 这个键是 M19 为**本租户**签发过的（`requireIssued`）；
② **M19 说它已核实**（查快照）。两者都过才置 `READY`。

| 情况 | 结果 |
|---|---|
| 键不是 M19 签发的 | **400** `STORAGE_KEY_NOT_ISSUED` |
| 键属于别的租户 | **404**（不是 403 —— 403 会外泄「这个键存在」） |
| 对象尚未核实 | **409**（先调 M19 的 `POST /storage/objects/{id}/verify`） |
| 附件不是 `PENDING` | **409**（`READY` 是终态） |

⚠️ **M09 与 M07/M08 的一处差异**：M07/M08 **登记时就带键**，因此还能订阅
M19 的 `StorageObjectVerifiedEvent` 兜「先登记后核实」的顺序；
而 M09 的 `PENDING` 行**还没有键**（键正是本接口写进去的）——
**事件无从关联**。因此 M09 只能走显式确认，且必须**先核实、后确认**。

**登记请求体**：

```json
{
  "fileName": "登录流程图.png",
  "fileSize": 204800,
  "contentType": "image/png",
  "storageKey": null
}
```

**响应 200**：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "id": 5001,
    "fileName": "登录流程图.png",
    "fileSize": 204800,
    "contentType": "image/png",
    "storageKey": null,
    "uploadStatus": "PENDING",
    "version": 0,
    "createdAt": "2026-09-27T10:15:30Z"
  },
  "traceId": "..."
}
```

> ⚠️ **登记时 `storageKey` 为 `null`、`uploadStatus` 为 `PENDING`** ——
> 文件本体还没上传（本模块的登记流程**不上传字节**），`READY` 只能由
> `PATCH .../attachments/{id}`（确认动作，§7.4.1）在 M19 复核通过后产生。
>
> ✅ **2026-10-31（O-47）：响应里的 `storageKey` <u>会返回</u>**（三模块统一口径）。
> 早先它恒为 `null` 且**不下发**，理由是「它是敏感值」—— 而那条理由的**前提**是
> 「服务端能代换临时地址」，M09 **没有**这个入口 ⇒ 附件**没有下载能力**。
> 现在前端拿它调 M19 的 `GET /storage/download-url?key=...`
> （`storageApi.downloadUrlByKey`）换短时效地址；防线在 M19（签发/下载都过租户校验）。
> ⚠️ 界面只在 `uploadStatus === "READY"` 且 `storageKey` 非空时给下载按钮。
>
> ⚠️ **而库层的 `ck_test_case_attachment_ready_has_key` 仍然要有**
>（`03-database-design.md` §6.3）—— 它是**为那一天准备的**，
> 且它保证「不会有 READY 但没有 key 的附件」这个不变式**在库层就成立**，
> 无论未来是哪段代码来做状态转换。

### 7.5 删除附件（**高危**）

```
DELETE /api/v1/test-cases/{testCaseId}/attachments/{attachmentId}
{ "confirmed": true }
```

**权限**：`testcase:attachment:delete`

---

## 8. 关联需求 / 关联任务（**本模块最重要的两个端点**）

### 8.1 关联需求

```
PUT /api/v1/test-cases/{testCaseId}/requirement
{ "version": 7, "requirementId": 456 }
```

**权限**：`testcase:link:requirement`

**`requirementId: null` = 解除关联。**

**服务端五步**（`02-domain-model.md` §9.1.2 的落点）：

```
① 加载用例（带租户过滤）                  → 404 TEST_CASE_NOT_FOUND
② 乐观锁 version 匹配                      → 409 TEST_CASE_VERSION_CONFLICT
③ 用例自身可写（isTestCaseWritable）        → 403 TEST_CASE_NOT_WRITABLE
④ 【跨模块】两个判定：
   4a. requirementQueryFacade.findById(tenantId, requirementId)
       → 空 = 404 TEST_CASE_LINK_TARGET_NOT_FOUND
   4b. requirement 的 projectId ≠ 用例的 projectId
       → 409 TEST_CASE_LINK_CROSS_PROJECT
   4c. requirementQueryFacade.isRequirementWritable(tenantId, requirementId) = false
       → 409 TEST_CASE_LINK_TARGET_NOT_WRITABLE
⑤ 更新 + 变更记录 + 审计 + 事件
```

> ⚠️ **4b 与 4c 是两个不同的问题，两个不同的错误码**（最重要的一条）：
>
> | 判定 | 覆盖什么 | 不覆盖什么 |
> |---|---|---|
> | `isRequirementWritable` | **需求的状态**（非 `DONE`/`CANCELLED`）**+ 需求所属项目是否归档** | **完全不看「是不是同一个项目」** |
> | `projectId` 相等 | **是否同项目** | 不看状态 |
>
> **一条在别的项目里状态健康的 `ACTIVE` 需求，`isRequirementWritable` 会返回 `true`。**
> —— 若只做 4c，**跨项目关联会静默成功**。
> —— 若只做 4b，**往归档项目下的只读需求关联会静默成功**。
> **两个都必须做**（`01-module-design.md` §4.5）。
>
> ⚠️ **优化（可选，但必须保持两个判定都存在）**：
> 先 `findById`（拿到 `projectId`），**若跨项目就立即拒绝**（省一次调用），
> **同项目时仍必须调 `isRequirementWritable`**。
> **不得**用快照的 `status` 自己判「是不是只读态」——
> `RequirementSnapshot.status` 是 `String` 且调用方**必须处理未知值**，
> 而 `isRequirementWritable` 的 **fail-closed**（M06 不可用时返回 `false`）
> **是快照的 `status` 字段表达不了的**。

**响应 200**：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "id": 1001,
    "requirementId": 456,
    "requirementTitle": "账号安全策略",
    "versionNo": 4,
    "version": 8,
    "allowedActions": ["update", "replaceSteps", "deprecate", "archive", "unlinkRequirement", "linkTask", "viewVersions", "addAttachment", "replaceTags", "replaceLinks"]
  },
  "traceId": "..."
}
```

> ⚠️ **注意 `allowedActions` 从 `linkRequirement` 变成了 `unlinkRequirement`** ——
> 前端因此**不需要自己推断**「现在该显示『关联需求』还是『解除关联』按钮」。

### 8.2 关联任务

```
PUT /api/v1/test-cases/{testCaseId}/task
{ "version": 8, "taskId": 789 }
```

**权限**：`testcase:link:task`

**服务端五步**：完全同 §8.1，只是把 M07 的 Facade 换成 M08 的
（`taskQueryFacade.findById` / `isTaskWritable`）。

> ⚠️ **`isTaskWritable` 的三个边界**（M08 已交付，Javadoc 原文「供 M09 在写关联前快速判定」）：
> 1. 任务不存在 → `false`（**与「存在但不可写」同一个值**）
> 2. **M06 不可用 → `false`（fail-closed）**
> 3. 「可写」= **状态不是终态**（`DONE`/`CANCELLED`/`VERIFIED`）**且** 项目未归档
>
> ⚠️ **第 1 条带来一个错误码的分工问题**：
> `isTaskWritable` 返回 `false` 时，**无法区分「任务不存在」与「任务不可写」**。
> **因此 §8.1 的第 4a 步（`findById` 判存在）不是可选的** ——
> 它把「不存在」从「不可写」里分出来。
> **顺序：先 `findById` 判存在（404），再判跨项目（409），最后 `isTaskWritable`（409）。**

### 8.3 两个关联的**空值语义**

| 请求体 | 语义 |
|---|---|
| `{ "requirementId": 456 }` | 关联到 456 |
| `{ "requirementId": null }` | **解除关联** |
| `{ "version": 7 }`（字段缺失） | **400** `TEST_CASE_LINK_TARGET_REQUIRED` |

> ⚠️ **第 3 行与 `PATCH` 的「字段缺失 = 不改」不同，必须写清**：
> `PUT /requirement` 的**唯一作用**就是设置这一列。
> 若「字段缺失」被解释成「不改」，那么**一个漏传字段的客户端会得到 200**
> —— 它以为关联成功了，实际什么都没发生（**静默失败**）。
> **显式 400 让这个错误在开发期就暴露。**

### 8.4 两列能否同时非空

**能。** 且**不需要额外的约束**（`02-domain-model.md` §9.1.3）。
一次用例既可以验证某个需求，又可以关联某个缺陷。

**但两个关联是两次独立的请求**（各带自己的 `version`）——
**因为它们的校验成本不同**（一个查 M07、一个查 M08），
且**合并成一个端点会让「只改其中一个」的客户端要带上另一个的现值**
（而那正是「读-改-写」竞态的温床）。

---

## 9. 版本与变更记录

### 9.1 语义（**必须写清「版本」是什么**）

**版本 = 用例内容的完整快照**（含步骤），在**关键变更**时生成
（`02-domain-model.md` §4.4 D4b）：

| 触发版本 | 不触发版本 |
|---|---|
| 步骤增删改 | 标题 / 描述 / 优先级 |
| 用例级 `precondition` 变更 | 标签 / 外部链接 |
| 用例级 `expectedResult` 变更 | 关联需求 / 关联任务 |
| | 附件 |

> ⚠️ **「关联需求变更不触发版本」是一个需要论证的判断**：
> 关联是**用例与外部对象的关系**，不是**用例的内容**。
> 「这条用例验的是哪个需求」变了，**用例本身怎么验没变** ——
> 而版本快照的作用是「回答『上一版是怎么验的』」。
> **若关联变更也触发版本**，一条用例在被反复重新关联时会积累大量**内容完全相同**的版本。

### 9.2 版本列表

```
GET /api/v1/test-cases/{testCaseId}/versions?page=1&pageSize=20
```

**权限**：`testcase:view`

**响应 200**（**用 `records`**）：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "records": [
      {
        "versionNo": 3,
        "changeSummary": "测试步骤由 5 步改为 7 步",
        "createdAt": "2026-09-27T11:20:00Z",
        "createdByName": "李四"
      },
      {
        "versionNo": 2,
        "changeSummary": "前置条件变更",
        "createdAt": "2026-09-26T09:10:00Z",
        "createdByName": "张三"
      }
    ],
    "page": 1,
    "pageSize": 20,
    "total": 3
  },
  "traceId": "..."
}
```

> ⚠️ **列表里不返回 `snapshot`** —— 一个 10 KB 的 jsonb 乘以 20 条 = 200 KB 的响应，
> 而列表页**只需要「有哪些版本、什么时候、谁、改了什么」**。
> **要快照就取单版**（§9.3）。这与 M08 的「评论不返回附件」同一取舍。

### 9.3 单个版本（**含快照**）

```
GET /api/v1/test-cases/{testCaseId}/versions/{versionNo}
```

**响应 200**：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "versionNo": 3,
    "snapshot": {
      "code": "TC000123",
      "title": "登录失败三次后账号锁定",
      "description": "……",
      "precondition": "……",
      "expectedResult": "……",
      "status": "ACTIVE",
      "priority": "P1",
      "steps": [
        { "stepNo": 1, "action": "输入错误密码", "testData": "wrong-pwd", "expectedResult": "提示密码错误" }
      ],
      "requirementId": 456,
      "taskId": null,
      "labelIds": [10, 20]
    },
    "changeSummary": "测试步骤由 5 步改为 7 步",
    "createdAt": "2026-09-27T11:20:00Z",
    "createdByName": "李四"
  },
  "traceId": "..."
}
```

> ⚠️ **`snapshot` 的内容范围**与 `02-domain-model.md` §7.2 逐字一致
>（**不含** `id` / `projectId` / `testSuiteId` / `version` / 附件）。
> **契约里必须把这一点写清**，否则调用方会以为快照是「整个用例的镜像」，
> 而在需要 `testSuiteId` 时发现取不到。
>
> ⚠️ **不提供「回滚到某一版」的接口** ——
> 回滚是一个**破坏性操作**（它会产生一个新版本，内容等于旧版），
> 且 §19 未要求。**用户可以用「查看旧版 → 手工改回去」达成同样效果**，
> 代价是多几步操作，**收益是不会误点**。

### 9.4 ⚠️ 变更记录**不提供 `changeType` 筛选**（**O-41 的教训**）

```
GET /api/v1/test-cases/{testCaseId}/change-logs?page=1&pageSize=20
```

**注意：没有 `changeType` 参数。**

**为什么刻意不做**（这是 M09 从 M08 的 O-41 直接学到的）：

> **O-41 的形态**：契约说 `changeType` 是「可选参数」，
> 而实现是「非空即 400」（因为当前仓储没有该维度的查询）。
> **契约与实现错位，而前端按契约传了参数就报错。**
>
> **M09 的处置**：**第一版契约里就不出现这个参数** ——
> 列表**只按时间倒序**。这样**不可能**出现「契约说可选、实现拒绝」的错位。
>
> **为什么不做全**：「按变更类型筛」的需求**没有被任何已交付模块验证过**
> （M07/M08 都没实现）。而**加一个参数是向后兼容的改动** ——
> 等真的有用户提出，再加，且那时实现会与契约同时做。

**响应 200**（**用 `records`**）：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "records": [
      {
        "id": 9001,
        "changeType": "STEPS",
        "fieldName": null,
        "oldValue": "5 步",
        "newValue": "7 步",
        "createdAt": "2026-09-27T11:20:00Z",
        "createdByName": "李四"
      },
      {
        "id": 9000,
        "changeType": "UPDATED",
        "fieldName": "priority",
        "oldValue": "P2",
        "newValue": "P1",
        "createdAt": "2026-09-27T10:00:00Z",
        "createdByName": "张三"
      }
    ],
    "page": 1,
    "pageSize": 20,
    "total": 12
  },
  "traceId": "..."
}
```

> ⚠️ **`oldValue` / `newValue` 的内容禁令**（与 `02-domain-model.md` §12.3 同源）：
> **不得包含用例正文、步骤内容、快照内容**。
> 只记「哪个字段从什么变成什么」（且值**截断到 1000 字符**）。
> **理由**：变更记录是**在列表里批量读的**，
> 而正文可能含**测试账号密码**（`01-module-design.md` §10.4）。

---

## 10. 对外 Facade（`com.nexora.testcase.api`）

### 10.1 `TestCaseQueryFacade`

**供 M13（覆盖率报表）/ M19（通知）调用。**

```java
public interface TestCaseQueryFacade {

    /** 按标识查用例快照。 @return 不存在时为空 */
    Optional<TestCaseSnapshot> findById(long tenantId, long testCaseId);

    /** 批量查（避免调用方 N+1）。 */
    List<TestCaseSnapshot> findAllByIds(long tenantId, Collection<Long> testCaseIds);

    /** 查某项目下的用例快照。 */
    List<TestCaseSnapshot> findByProject(long tenantId, long projectId, String status, int limit);

    /** 查某需求关联的用例快照（供 M13 覆盖率报表反查）。 */
    List<TestCaseSnapshot> findByRequirement(long tenantId, long requirementId, int limit);

    /** 查某任务关联的用例快照。 */
    List<TestCaseSnapshot> findByTask(long tenantId, long taskId, int limit);

    /** 统计某需求关联的用例数（供 M13 覆盖率报表）。 */
    long countByRequirement(long tenantId, long requirementId);

    /** 统计某项目下的用例数（供 M13 统计 / 企业停用前的影响评估）。 */
    long countByProject(long tenantId, long projectId, String status);
}
```

**六条与 M06 / M07 / M08 门面逐字同源的规则**：

| # | 规则 | 为什么 |
|---|---|---|
| 1 | **所有方法显式带 `tenantId`**，不提供「不带租户查全部」的重载 | 否则调用方很容易写出跨租户查询，而这类越权**不会报错**，只会静默读到别人的数据 |
| 2 | **不做可见性过滤，也不做权限判定** | 调用方是内部模块（M13 / M19），不是用户请求；它的用户可能根本没有用例权限 |
| 3 | **参数防御**：`tenantId` / `testCaseId` / `projectId` / `requirementId` / `taskId` 非正数、集合为空、`limit` 非正数 → 抛 `TESTCASE_API_DEPENDENCY_MISSING` | 当作 0 或空结果会让调用方把「参数写错了」看成「没有数据」 |
| 4 | **`status` 是 `String` 而不是枚举**；传未知值**返回空列表而不抛错** | 「M09 加了一个状态值 → M13 编译失败 / 开始 500」是不必要的破坏性变更 |
| 5 | **没有写方法** | 跨模块写用例会让「谁有权改」散到别的模块里。M13 / M19 需要联动时**订阅事件** |
| 6 | **`countByRequirement` 必须走部分索引** | 它是 M13 覆盖率报表的取数路径（`03-database-design.md` §7.2 第 2 条 `EXPLAIN` 断言） |

> ⚠️ **第 5 条带来一个必须说明的缺口**：
> **M09 不提供「M08 的 `isTestCaseWritable`」这类方法** ——
> 因为**没有任何模块需要往用例上写关联**（M09 是链条的末端：
> 它引用需求与任务，而**不被它们引用**）。
> **若将来有模块需要**（如 M13 要「标记用例已被覆盖」），
> **那时按 M07/M08 的形状新增**（fail-closed 三步边界），**而不是现在就造一个用不上的**。

### 10.2 `TestCaseSnapshot`

```java
public record TestCaseSnapshot(
        long id,
        long tenantId,
        long projectId,
        long testProjectId,
        Long testSuiteId,
        String code,
        String title,
        String status,          // String，调用方须处理未知值
        String priority,        // 可为 null
        Long requirementId,     // 可为 null
        Long taskId,            // 可为 null
        int versionNo,
        String createdAt,
        String updatedAt) {
}
```

**刻意不含的字段**（逐条照抄 M07 的 `RequirementSnapshot` / M08 的 `TaskSnapshot` 的判断）：

| 字段 | 理由 |
|---|---|
| `description` / `precondition` / `expectedResult` | 长文本（各上限 20 000）会让快照变成实体搬运 |
| **`steps`** | 步骤是**内嵌集合**；它会让快照的查询变重（一次 JOIN）。需要步骤的一方**回查详情接口**（那里走可见性校验） |
| 自定义字段取值 | 权威在 M04，需要的一方走 M04 的 `CustomFieldFacade`。M09 代理会多一条**无权限校验**的读路径 |
| **`snapshot`（版本 jsonb）** | 它是**历史内容**，可能含测试账号密码 |
| `path` / `depth`（套件的） | 物化路径是本模块的实现细节。暴露它会让调用方依赖路径格式，从而把「换一种树实现」变成跨模块破坏性变更 |
| `labelIds` | 关联是另一张表；需要的一方用 `findByXxx` + 回查 |
| 附件 / 版本计数 | 派生数据会随调用时机漂移，且会让快照的查询变重 |

> ⚠️ **`TestCaseSnapshot` 含 `testProjectId` 与 `testSuiteId`，而 `TaskSnapshot` 不含层级信息** ——
> 这不矛盾：**套件是「归属容器」（用于筛选与分组），而任务的 `path`/`depth` 是「树的实现」**。
> 判据是**「调用方需不需要用它做判定」**（M13 要按测试项目区分覆盖率口径），
> 而不是「它是不是实现细节」。

**日期字段用 `String`**（ISO-8601），与 M06/M07/M08 同：
跨模块快照的字段类型越简单越好；用 `LocalDate` 会迫使调用方引入同样的类型约定。

### 10.3 `TestProvider`（结构化端口；唯一适配器为 `HttpTestProvider`）

§19 原文：

```java
public interface TestProvider {
    void createRun(...);
    void getRun(...);
    void cancelRun(...);
}
```

**本稿给出的最小可编译签名**（`01-module-design.md` §4.8 的取舍）：

```java
/**
 * 外部测试执行平台接入契约。
 *
 * <p><strong>主应用通过唯一的 {@code HttpTestProvider} 适配外部 HTTP 执行服务，不执行脚本</strong>。
 * 执行结果由签名 Webhook 归一化后写入执行轮次记录；测试项目报告由本模块按全部轮次明细聚合，需求维度报告暂未实现。
 *
 * <p><strong>刻意用 {@code String} 作为运行标识</strong>：
 * 执行结果由 Webhook 归一化后写入执行轮次记录；测试项目报告由本模块按全部轮次明细聚合，需求维度报告暂未实现。
 *
 * <p>当前唯一实现为 {@code HttpTestProvider}；Runner/Agent 独立部署，主应用仅负责控制面。
 */
public interface TestProvider {

    /**
     * 触发一次测试运行。
     *
     * @return 运行标识（由实现方定义其格式）
     */
    String createRun(long tenantId, long testProjectId, List<Long> testCaseIds);

    /**
     * 查询一次运行的状态。
     *
     * @return 运行的当前状态描述（由实现方定义其格式）
     */
    String getRun(long tenantId, long testProjectId, String runId);

    /** 取消一次运行。 */
    void cancelRun(long tenantId, long testProjectId, String runId);
}
```

> ⚠️ **§19 的 `...` 不是可编译的 Java** —— 本稿给出的签名是**解读**，
> 已登记为 `01-module-design.md` §14 的 **P3**。
>
> ⚠️ **`tenantId` 是每个方法的第一个参数** —— 与所有 Facade 同源：
> **不提供不带租户的方法**（否则未来的实现者会写出跨租户的运行）。
>
> **实现边界**：`TestProvider` 已由 `TestRunService` 接入启动、状态查询和取消路径，当前实现为 `HttpTestProvider`。它不承载脚本执行；外部 Runner/Agent 尚未实现。测试项目报告查询已由 §11.2 提供，需求维度报告暂未实现。

---

## 11. 测试执行控制面契约

### 11.1 执行轮次

| 方法与路径 | 权限 | 语义 |
|---|---|---|
| `POST /api/v1/test-projects/{testProjectId}/runs` | `testcase:create` | 创建执行轮次；可选 `name`、`environment`、`testCaseIds`，服务端校验租户、项目可见性和最多 200 条用例 |
| `GET /api/v1/test-projects/{testProjectId}/runs` | `testcase:view` | 查询轮次摘要及结果计数 |
| `GET /api/v1/test-runs/{runId}` | `testcase:view` | 查询轮次详情与明细 |
| `PATCH /api/v1/test-runs/{runId}/items/{itemId}` | `testcase:status:change` | 人工记录明细结果、实际结果和缺陷关联 |
| `POST /api/v1/test-runs/{runId}/execute` | `testcase:run:execute` | 通过 `HttpTestProvider` 请求外部执行服务，写入执行关联并转为 `RUNNING` |
| `POST /api/v1/test-runs/{runId}/cancel` | `testcase:run:execute` | 请求外部服务取消并转为 `CANCELLED` |
| `POST /api/v1/test-runs/{runId}/complete` | `testcase:status:change` | 完成人工记录轮次 |

### 11.2 测试项目报告

| 方法与路径 | 权限 | 语义 |
|---|---|---|
| `GET /api/v1/test-projects/{testProjectId}/report` | `testcase:view` | 返回测试项目下全部执行轮次的明细聚合、通过率、最新轮次及按最新在前排列的 `runs` 轮次摘要列表 |

报告统计口径固定为：`totalCount` 是所有轮次明细总数，重复执行同一用例按每条轮次明细分别计数；`passRate = passedCount / totalCount`，无明细时为 `0`。`runs` 返回每轮的通过率所需计数、结果分布、状态、创建时间和详情所需标识，按 `created_at DESC, id DESC` 排序；无轮次时返回空数组。数据由 TestCase 模块在租户和项目可见性校验后聚合，Report 或其它模块不得直接查询 TestRun 表。需求维度汇总暂未实现，Runner/Agent 仍未实现。

### 11.3 Webhook 回调

`POST /api/v1/test-runs/webhooks/{providerCode}` 无用户权限注解，由外部 Provider 使用租户级配置签名调用，返回 `204 No Content`。

必需请求头：`X-Nexora-Timestamp`、`X-Nexora-Signature`。签名为 HMAC-SHA256（`timestamp + "." + JSON body`），时间戳必须在 5 分钟重放窗口内。服务端按 `(tenantId,eventId)` 幂等；并校验 `tenantId`、`providerCode`、`externalRunId`、`externalItemId/testCaseId` 均属于已登记执行轮次。通过校验后将外部状态映射为 `QUEUED`、`RUNNING`、`COMPLETED`、`FAILED`、`CANCELLED` 或 `TIMED_OUT`，并更新明细结果。

V906 新增 `project.test_run_execution`、`project.test_run_webhook_event`，并为 `test_run_item` 增加 `external_item_id`；执行记录与幂等事件均按租户隔离。

## 12. 明确不提供的接口

| 不提供 | 理由 |
|---|---|
| `DELETE /test-cases/{id}` | 用例无删除，只有归档（§4.9） |
| 需求维度的 TestRun 结果汇总 | 当前未提供；需求溯源面板继续只展示关联用例总数及用例自身状态，不展示按需求通过率。测试项目维度报告已由 §11.2 提供 |
| Runner/Agent 脚本执行端点 | 外部 Runner/Agent 尚未实现，由独立服务部署 |
| 任何未列入 §11.1 的运行控制端点 | 仅提供当前已实现的创建、查询、执行、取消、完结、明细记录契约 |
| 用例的 `POST /clone` | §19 未列；且会搞复杂版本历史语义 |
| 步骤的逐条增删改 | 整组替换（`02-domain-model.md` §1.1） |
| 套件的拖拽重排 | `sortOrder` + 上/下移（`03-database-design.md` §5.3） |
| 变更记录的 `changeType` 筛选 | **O-41 的教训**（§9.4） |
| 「回滚到某一版」 | 破坏性操作，§19 未列（§9.3） |
| 用例的 `sortBy` / `orderBy` 参数 | 排序规则服务端固化（§1.5） |
| 用例的全文检索 | 无全文索引；`keyword` 只匹配 `title`（§4.2） |
| 按 `organizationId` 筛选 | 企业维度由项目传递（§1.11） |
| 幂等键 | 业务规则防重（§1.12） |
| 懒加载套件子树 | 树一次给全 + 节点数上限（§3.4） |

---

## 12. 与后端契约的对齐点（**自检表**）

| # | 检查项 | 结论 |
|---|---|---|
| 1 | 每条路由都在 `ModuleGuardInterceptor` 注册 | ⬜ 编码时逐条（§1.4 的表）+ `09-test-plan.md` §4 的守卫测试 |
| 2 | 每个端点都有 `@RequiresPermission` | ✅ §6 的 34 个端点 / **18 个权限点** |
| 3 | 所有权限点登记进 `IamPermissionCatalog`（**三处**） | ⬜ `01-module-design.md` §12.1 || 4 | 列表用 `records`，嵌套集合用 `items` | ✅ §1.2（**D60 更正后的结论**） |
| 5 | 每个列表项都带 `governor` | ✅ §4.2 / §4.3 / §5.2（O-25 的教训） |
| 6 | 每个状态流转响应都带新的 `allowedActions` | ✅ §4.7 |
| 7 | 失败响应带 `status` + `allowedActions`（O-16） | ✅ §4.7 |
| 8 | 二次确认走 `CommandSupport`（收 `Boolean`） | ✅ §1.8 |
| 9 | 写关联前调 M07/M08 的 Facade（fail-closed） | ✅ §8.1 / §8.2 的五步 |
| 10 | 错误消息能指出**具体原因**（不是笼统的「失败」） | ✅ §2.1 的 message 逐条已写具体 |
| 11 | 不提供 `changeType` 筛选（O-41 的教训） | ✅ §9.4 |
| 12 | 跨模块不 JOIN（解析走批量 Facade） | ✅ §4.2 的注记 |
| 13 | 不提供 `sortBy` | ✅ §1.5 |
| 14 | 时间统一 ISO-8601 | ✅ §1.6 |

---

## 13. 待评审确认

| # | 判断 | 依据强度 |
|---|---|---|
| **P-API-1** | 路径前缀用 `/test-cases`（**连字符**）而非 `/testcases` | 中高（§1.3 的论证） |
| **P-API-2** | `testSuiteId` 筛选**含子树** | 中高（§4.2 的语义表） |
| **P-API-3** | `keyword` **只匹配 `title`** | 高（无全文索引，否则静默全表扫） |
| **P-API-4** | 新增 `GET /test-suites/{id}/deletion-impact` | 中（§3.6 的论证；**超出 §19 明文要求**） |
| **P-API-5** | 删除测试项目要求**先清空**（不级联） | 中高（§3.3 的论证） |
| **P-API-6** | 关联需求/任务**各一个独立端点**（不合并进 `PATCH`） | 中高（§4.6 第 4 条 + §8.4） |
| **P-API-7** | 关联时 `projectId` 相等与 `isXxxWritable` **是两个独立判定** | **高**（`01-module-design.md` §4.5 的核心纪律） |
| **P-API-8** | 变更记录**不提供** `changeType` 筛选 | 中高（§9.4，O-41 的教训） |
| **P-API-9** | 步骤接口里 `steps` 字段缺失 → **400**（不是「不改」） | 中高（§4.5 第 3 条） |
| **P-API-10** | 关联接口里目标字段缺失 → **400**（不是「不改」） | 中高（§8.3 的论证） |
| **P-API-11** | 详情接口**不返回** `allowedActions` 之外的用例正文于失败响应 | 高（§4.7 的注记） |
| **P-API-12** | `TestCaseApiErrorCode` 取 **503**（与 M08 一致） | 高（既有不一致，已核实） |
| **P-API-13** | **不提供**「回滚到某一版」 | 中高（§9.3 的论证） |
| **P-API-14** | 归档测试项目**返回 `affectedCaseCount`**，且**不批量改用例状态** | 中高（§3.3 的论证） |

| **P-API-15** | **更正 §6 的权限点数：15 → 18** | **高**（§6 的注记；`05-permission-matrix.md` §0 的权威清单） |

---

## 14. 需查证事项

| # | 事项 | 为什么需要 |
|---|---|---|
| **A-1** | **`@RequiresPermission` 的权限点表达式能否区分「@PathVariable 里的 projectId」与「请求体的 projectId」** | §3.1 的创建接口，`projectId` 在路径里，而权限点判定可能需要它做可见性。需确认既有的 `ProjectAccessGuard` 形状（M06/M07/M08 已解决，应照抄） |
| **A-2** | **`PATCH` 的「字段缺失 vs `null`」在 Jackson 3 里的表达方式** | Boot 4 默认 Jackson 3（包名 `tools.jackson`）。M07/M08 的 `PATCH` 已实现，应查它们的做法（**不要凭记忆**） |
| **A-3** | **`Result.failure` 带 `data` 的调用方式** | O-16 已修复，但**本稿写的是「应该可以」** —— 编码前**必须读 `Result` 与 `GlobalExceptionHandler` 的当前实现** |
| **A-4** | 前端 `lib/api-client.ts` 的 `PageResult<T>` 字段名 | 契约与前端必须一致（§1.2 说 `records`）。**M09 编码前核实** |
| **A-5** | **M06 的 `ProjectQueryFacade.labelsOf` 是否只为 M07/M08 加了 `limit`** | §7.2 校验标签引用要用它。**确认签名**（不要假设） |
| **A-6** | `ProjectVisibilityFacade.visibleProjects` 的返回值形状与上限语义 | §4.3 的池视图依赖它 |

> **2026-10-28 补齐实现**：`SystemFacadeAdapter` 的 `priorityLabel` / `priorityLabels`
> 此前未处理门面运行期异常，字典抖动会让列表/详情整页 500。
> 现两者都降级为空（`Optional.empty()` / `Map.of()`）并记 WARN——
> 本适配器**只服务读路径**，标签是展示增强，契约 §2.2 的 503 约束的是写操作。
> ⚠️ 只捕 `DataAccessException`（`checkstyle:IllegalCatch` 禁 `catch RuntimeException`），
> 编程错误照常抛出。单测 `SystemFacadeAdapterErrorTranslationTest`（4 条），
> 变异撤批量降级后 1 error。

> **运行期失败的降级记录（2026-10-28 补）**：`priorityLabel` / `priorityLabels` 降级为空时，
> 现由 Core 的 `DegradationCollector` 记入本次请求，`degradations()` 汇总后随响应返回，
> 前端据此提示「优先级标签暂时无法解析」。

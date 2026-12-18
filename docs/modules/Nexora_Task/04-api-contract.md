# Nexora_Task API 契约

> 依据：实施文档 §44（API 规范）、§45（返回与分页规范）、§13（M03 权限命名）、
> §56（数据隔离）、§15（M05 的高危操作清单）
> 同层：`01-module-design.md`（决策）、`02-domain-model.md`（不变式）、
> `05-permission-matrix.md`（权限点与落地）、`06-event-contract.md`（事件）
> 上游：`Nexora_Requirement/04-api-contract.md`（**格式基准**）
> 状态：设计稿。**这是编码的直接输入**（00-scope §六：「`04-api-contract.md` 与
> `09-test-plan.md` 的价值最高」）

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
| `code` | `"OK"` 表示成功；失败时为模块错误码（如 `"TASK_NOT_FOUND"`） |
| `message` | 可读消息。**失败时前端必须展示它**（用户拿着它去排障） |
| `data` | 载荷。**失败时恒为 `null`** |
| `traceId` | 链路标识 |
| `degradations` | 降级列表。**无降级时该字段不序列化**（`@JsonInclude(NON_EMPTY)`） |

> **✅ 2026-09-26 更新：O-16 已落地，本节两处受影响的行为之一已改善。**
>
> `Result.failure` 现在有带 `data` 的重载，且 `NexoraException` 与
> `GlobalExceptionHandler` 已打通（失败响应因此能带回现场）。
> 本节原判断「操作被拒但返回当前状态**做不到**」**已不成立**。逐条现状：
>
> | # | 原缺口 | 现状 |
> |---|---|---|
> | 1 | **乐观锁冲突**（`TASK_VERSION_CONFLICT`）前端拿不到最新版本号 | ✅ **已修复**。失败响应 `data` 为 `{ version, status }`（**最小快照**，不含描述正文等调用方可能无权读的字段）。前端读取器 `conflictSnapshot()`。**但仍需注意**：并发路径有两条 —— 请求版本与已加载版本不符时**带** data；带 `version` 条件的 `UPDATE` 影响 0 行时**不带**（那条路径拿不到可信的最新状态），此时前端仍应刷新详情 |
> | 2 | **状态机拒绝**（`TASK_STATUS_TRANSITION_INVALID`）前端拿不到「当前状态」 | ⬜ **未改**。明细仍走独立读接口 —— 在错误响应里回填是一次**契约变更**，需契约先行 |
>
> **原「M08 不自行绕过它」的取舍继续有效**：M08 **不新增**「查版本号」之类的
> 读接口（M07 曾新增一个，本稿不重复——多一个接口就是多一条读路径）。
> 见 §14 D46。

### 1.2 分页

> **⚠️ 本节原写「统一用 `PageSlice<T>`，字段名是 `items` 不是 `records`」，是错的。**
> 2026-09-26 核实后改写为下面两张表——**这两种形状在 M08 里都存在，但用在不同场景**，
> 不是一个「对」一个「错」。

**两种形状，按场景区分**（不是二选一）：

| 场景 | 线上字段 | 类型 | 例 |
|---|---|---|---|
| **普通分页列表** | `records` / `page` / `pageSize` / `total` | `PageResult<T>`（`core.common.response`） | 任务列表 §3.2、缺陷列表 §3.4、工时列表 §6.x |
| **嵌套在其它资源下的集合** | `items`（+ 外层自己的字段） | 各接口自定义的嵌套结构 | 评论分页 §6.1、任务树 §5.3 |

**为什么是 `PageResult` 而不是 `PageSlice`**（核实依据，2026-09-26）：

- `PageSlice<T>(items, total, pageNumber, pageSize)` 是**应用层/服务层的内部类型**
  ——全仓库 **没有任何 `Result<PageSlice<...>>`**（`grep 'Result<PageSlice' backend/modules/` = **0 命中**）；
- `PageResult<T>(records, page, pageSize, total)` 才是**上线类型**，M06/M07/M08 一致
  （`grep 'Result<PageResult' ≥ 6 命中`）。它对应实施文档 §45 的示例，**字段名就是 `records`**；
- 前端 `lib/api-client.ts` 的 `PageResult<T>` 也是 `records`。

**因此 M07 的 D60 判反了**：它写「`items`（Core 的 `PageSlice` 如此） vs `records`
（§45 的示例如此，但与既有代码不一致）」——实际上 `PageSlice` **不是**线上形状，
而 `PageResult`/`records` **恰恰是与既有代码一致的那个**。
本节旧文字据此把 `items` 写成「最容易写错的一处」，**方向搞反了**。
**已同步更正 M07 契约 §1.3 的 D60 行**（见那边的注记）。

| 约定 | 值 |
|---|---|
| **列表反序列化用 `records`；树/评论这类嵌套集合用 `items`** | 二者并存，**不要互相替换** |
| 请求参数 | `page`（1-based）、`pageSize`（**注意：不是 `pageNumber`**） |
| `pageSize` 上限 | **100**（配置项 `nexora.task.list.max-page-size`） |
| `pageSize <= 0` | **400**（`TASK_PAGE_SIZE_INVALID`）——**不提供「-1 = 全量」** |
| `total` | 满足条件的**总数**（不是本页条数） |

### 1.3 URL 前缀与 HTTP 方法

| 前缀 | 含义 | 权限判定 |
|---|---|---|
| `/api/v1/tasks/**` | **任务主体**（跨项目的单资源操作：详情、更新、流转、评论…） | 权限点 + 可见性（经任务所属项目） |
| `/api/v1/projects/{projectId}/tasks/**` | **项目内视图**（列表、看板、树） | 权限点 + 项目可见性 |
| `/api/v1/projects/{projectId}/issues` | **缺陷列表**（= 任务列表 + `taskType` 过滤的语义别名） | 同上 |

| 方法 | 用途 | 幂等 |
|---|---|---|
| `GET` | 读 | ✅ |
| `POST` | 创建 / **状态流转（一动作一端点）** | ❌（重复调用第二次会被状态机拒绝） |
| `PATCH` | 局部更新 | ❌（有 `version` 才安全） |
| `PUT` | **整体替换**（关联需求 / 标签 / 负责人 / 父任务） | ✅（同样内容重复提交结果相同） |
| `DELETE` | **只用于从属资源**（评论 / 附件 / 工时）；**任务本身没有 DELETE** | ✅ |

> **`ModuleGuardInterceptor` 把 `PUT` / `PATCH` / `POST` / `DELETE` 都当写请求**
> （`isWriteRequest` 只放行 `GET`/`HEAD`/`OPTIONS`/`TRACE`）。
> 因此模块被禁用时，**所有非 GET 接口返回 `MODULE_DISABLED`**。

### 1.4 项目内路径与 `ModuleGuardInterceptor` 的双路径注册

M08 有两组路径（`/api/v1/tasks/**` 与 `/api/v1/projects/{projectId}/tasks/**`），
**两组都必须注册 `ModuleGuardInterceptor`**（模块名 `task`）：

```java
// TaskWebConfiguration
registry.addInterceptor(new ModuleGuardInterceptor("task", moduleRegistry))
        .addPathPatterns("/api/v1/tasks/**", "/api/v1/projects/*/tasks/**",
                         "/api/v1/projects/*/issues");
```

> **漏注册 `/api/v1/projects/*/issues` 是易错点**：它是一个「看起来属于 M06 的路径」
> （前缀是 `/projects`），但**内容是 M08 的**。漏注册的后果是「M08 被禁用后，
> 缺陷列表仍然可读」——**静默的**。`09-test-plan.md` §3.8 有路由注册测试。

### 1.5 **不接受客户端排序**（决策 D62 的延续）

所有列表接口的排序**固定**：

| 列表 | 排序 |
|---|---|
| 任务列表 / 任务池 / 缺陷列表 | `updated_at DESC, id DESC` |
| 子任务树 | `path ASC, id ASC`（**必须按 path**，否则树的前序关系会乱） |
| 评论 | `created_at ASC, id ASC`（讨论按时间正序） |
| 变更记录 | `changed_at DESC, id DESC` |
| 工时 | `work_date DESC, id DESC` |

**不接受 `sort` / `order` 参数**：客户端排序会让索引失效（`idx_task_project` 的第四列
`updated_at DESC` 只有在固定排序时才有意义）。

### 1.6 时间与日期格式

| 类型 | 格式 | 例 |
|---|---|---|
| 时间戳（`timestamptz`） | ISO-8601 带偏移 | `"2026-09-24T08:30:00Z"` |
| 日期（`date`） | ISO-8601 date | `"2026-09-30"` |

**可空字段一律用 `null`，不用空字符串**（跨模块契约的一致性要求，M06/M07 同一约定）。

### 1.7 降级响应（`degradations`）

**当 M06 / M07 / M04 / M02 不可用时**，读接口返回**降级结果 + `degradations`**，
而不是 500。写接口**fail-closed**（拒绝）。

```json
{
  "code": "OK",
  "message": "OK",
  "data": { "items": [], "total": 0, "pageNumber": 1, "pageSize": 20 },
  "traceId": "…",
  "degradations": [
    { "dependency": "project", "impact": "可见项目范围不可用，任务列表已降级为空",
      "hint": "请稍后重试；若持续失败请联系管理员" }
  ]
}
```

**M08 的降级清单（七种）**：

| # | `dependency` | 触发 | `impact` | 读接口的行为 | 写接口的行为 |
|---|---|---|---|---|---|
| 1 | `project` | `ProjectVisibilityFacade.visibleProjects` 抛异常 | 可见范围不可用 | 任务池返回**空列表** + 降级（**不是「全部」**） | 拒绝（`TASK_API_DEPENDENCY_MISSING`） |
| 2 | `project` | `ProjectQueryFacade.projectRoleOf` 抛异常 | 项目角色不可判定 | 详情接口 `myRole` = `null` + 降级 | 拒绝 |
| 3 | `project` | `ProjectQueryFacade.labelsOf` 抛异常 | 标签不可解析 | 详情返回**空标签列表** + 降级 | **不拒绝**（写标签时才拒绝） |
| 4 | `project` | `ProjectQueryFacade.cyclesOf` 抛异常 | 迭代不可解析 | 迭代筛选失效 + 降级 | **不拒绝**（写迭代时才拒绝） |
| 5 | `requirement` | `RequirementQueryFacade` 抛异常 | 关联需求不可解析 | 详情返回**空关联列表** + 降级 | **不拒绝**（写关联时才拒绝） |
| 6 | `system` | `DictionaryFacade` / `CustomFieldFacade` 抛异常 | 优先级字典 / 自定义字段不可用 | 相关区块为空 + 降级 | 相关写操作拒绝 |
| 7 | `organization` | `OrganizationQueryFacade.findEmployeeByUserId` 抛异常 | 当前用户的员工身份不可解析（`EMPLOYEE_READ_FAILED`） | 详情 `myRole` = `null`、评论人标识为空 + 降级 | 拒绝（`TASK_API_DEPENDENCY_MISSING`，见 §1.7.4） |

> **第 1 条是本节最重要的一条**：M06 不可用时返回**空列表**而不是「全部」。
> 反过来的话，一次跨模块故障会让**每个租户看到别人的任务**——
> 这不是「降级」，这是**越权**。M07 的 §4.1.5 有同样的判断，M08 照抄。
>
> **第 7 条是 2026-10-28 补的**（此前清单只有六种，漏了 `organization`）。
> M07 的 §1.7 早已登记 `organization` / `DEPENDENCY_UNAVAILABLE`，
> 两模块对同一依赖的降级口径必须一致，否则前端要为每个模块写一套映射。

#### 1.7.1 待决策：写路径的项目角色解析失败，当前报 403 而不是 503（2026-10-28 登记）

**现象**（M07 已实测并修复，M08 / M09 同形态）：`TaskAccessGuard#actorOf` 用**读路径**的
`findEmployeeByUserIdQuietly` 解析「当前用户是哪个员工」。M02 **运行期故障**时它降级为空 →
项目角色退化为 `NONE` → `requireAtLeast(NONE, MEMBER)` 抛
`TASK_PROJECT_ROLE_INSUFFICIENT`（**403**）。403 的语义是「你没权限，去找管理员加角色」，
而真相是「组织模块挂了，谁都得等」——**这是一条错误的用户指引**。

**为什么这一轮不改**：M08 没有**面向用户**的「组织模块不可用」错误码。
`TASK_API_DEPENDENCY_MISSING` **不能直接借用**——理由不是 HTTP 状态，而是**语义**：

> ⚠️ **2026-10-28 更正一处事实错误**：本节此前写「它是内部参数校验码（HTTP 500）」，
> 与实现不符。`TaskApiErrorCode.API_DEPENDENCY_MISSING` 的 `httpStatus()` 是
> **`SERVICE_UNAVAILABLE`（503）**，且 `TaskApiErrorCode` 的类注释逐字解释了为什么
> 取 503 而不是 M06/M07 的 500。**旧说法作废**；「不能借用」的结论保留，
> 但依据换成下面这条。

真正的障碍是**码的语义边界**：`TASK_API_DEPENDENCY_MISSING` 是 `api` 包里的
**跨模块契约码**，它的 `message` 面向**调用方开发者**（「调用参数非法……
或依赖模块不可用」）。把它同时当作**面向终端用户**的「组织模块不可用」，
前端拿到同一个码时无法区分两件完全不同的事：

| 触发者 | 含义 | 该谁处理 |
|---|---|---|
| M09 / M13 调用 M08 的 `api` 时传错参数 | **本平台的编程错误** | 开发者（开发期就会暴露） |
| M02 挂掉导致角色解析失败 | **运行期故障** | 运维 / 等待恢复 |

> ⚠️ **同时暴露出一处契约内部矛盾（新登记，待一并拍板）**：
> 本节 §1.7 的降级清单第 1 行**已经**规定「M06 不可用时写接口拒绝
> `TASK_API_DEPENDENCY_MISSING`」，实现里的 `ProjectFacadeAdapter.unavailable()`
> 也正是这么做的（commit `6f34f09` 起写路径调用失败同样走它）。
> 也就是说：**「M06 挂了」用 `TASK_API_DEPENDENCY_MISSING`，「M02 挂了」却要新增一个码**
> ——同一种「依赖不可用」，两条规则。
> ⇒ 拍板时请一并回答：**是把「依赖不可用」统一到一个码（可能不需要方案 A），
> 还是给「组织」单独开码、并说明为什么项目与组织的处理不同。**

**三个候选**（与 M09 §1.7.1 同一张表）：

| 方案 | 做法 | 代价 |
|---|---|---|
| A | 新增 `TASK_ORGANIZATION_UNAVAILABLE`（503），写路径改用 `require*` 版本 | 新增错误码 + 前端映射 + 契约同步 |
| B | 维持 403，只在 `message` 里区分 | 前端无法按码分流；403 语义仍被污染 |
| C | 把「用户 → 员工」解析上提到 Core 统一给 503 | 跨模块新机制，影响所有模块 |
| **D（新）** | 与 §1.7 第 1 行统一：写路径依赖不可用一律 `TASK_API_DEPENDENCY_MISSING` | 无需新增码；但需接受该码同时承载「编程错误」与「运行期故障」 |

> **M07 已按 A 落地**，边界与判据见 `Nexora_Requirement/04-api-contract.md` §1.7.3。
> 判据同一条：**只有门面抛出才算不可用**；返回空 `Optional` 是有效答案（仍是 403）。

#### 1.7.2 M06 适配器的实现补齐表（2026-10-28，commit `6f34f09`）

**「不可用」有两种**，此前只处理了第一种：

| # | 情况 | 此前行为 | 现在行为 |
|---|---|---|---|
| 1 | 门面 Bean **缺失**（装配期） | 读降级 / 写 503 | 不变 |
| 2 | 门面存在但**调用抛 `DataAccessException`**（运行期） | **500** | 见下表 |

> M06 的 `ProjectQueryFacadeImpl` / `ProjectVisibilityFacadeImpl` **不做**异常翻译，
> 读库失败时把 Spring 的数据访问异常原样抛给调用方——因此第 2 种是**可达**的，
> 不是理论情况。

| 方法 | 调用失败时 | 降级 `impact` |
|---|---|---|
| `requireVisibleProject` / `requireWritableProject` / `requireLabelsOf` / `requireMembersOf` / `requireCycleInProject` / `requireLabelsInProject` / `requireProjectMember` | 抛 503（`TASK_API_DEPENDENCY_MISSING`）并**保留 `cause`** | 不记录（写请求整体失败，响应无 `data`） |
| `isProjectVisible` | **抛 503** | 不记录 |
| `findProjectQuietly` / `isProjectWritable` | 空 / `false` | `PROJECT_READ_FAILED` |
| `findLabelsQuietly` / `findMembersQuietly` | 空 `Optional` | `LINK_METADATA_UNRESOLVED` / `PROJECT_MEMBER_READ_FAILED` |
| `cyclesOf` | 空列表 | `LINK_METADATA_UNRESOLVED` |
| `projectRoleOf` | 空 | `PROJECT_ROLE_READ_FAILED` |
| `projectNames` | 空映射（**不是半截映射**） | `PROJECT_READ_FAILED` |
| `visibleProjects` | `none()`（**不是 `all()`**） | `VISIBLE_SCOPE_UNAVAILABLE` |

**三条必须守住的判据**：

1. **`impact` 必须按「用户可见影响」区分**：`DegradationCollector` 按
   `dependency + impact` 去重，共用一个值会让不同缺失互相吞并，
   最终留下哪条取决于调用顺序。
2. **`isProjectVisible` 是判定入口，不是展示入口**：它失败必须抛 503。
   返回 `false` 会被 `TaskAccessGuard#requireProjectReadable` 翻译成
   404「项目不存在或无权访问」——用户会去找管理员要权限，而真相是模块挂了。
3. **读不到 ≠ 确实没有**：`findLabelsQuietly` / `findMembersQuietly` 返回
   `Optional`。都返回空列表会让详情页把每个标签渲染成「已删除」、
   把「读不到成员」读成「负责人已不在项目内」——两句没有证据的事实陈述。
   写路径（`requireLabelsOf`）则**必须**用严格版本：否则 M06 故障时每个
   合法标签都会被判成「标签不属于该项目」（400）。

#### 1.7.3 降级记录怎么进响应（2026-10-28 集成实测补齐）

**降级「被记录」不等于「被送达」**。本轮集成组（888 条）抓出两个只在 HTTP 层
才看得见的缺口：

| 缺口 | 现象 | 修法 |
|---|---|---|
| 记录**重复** | 一条 `project / VISIBLE_SCOPE_UNAVAILABLE` 在 `degradations` 里出现 **2 次** | `DegradationCollector.merge(dependency, declared)` 按依赖过滤；各适配器传自己的 `DEPENDENCY` |
| 详情**无通道** | `TaskController#detail` 只写 `Result.success(view)`，**从不**带 `degradations` | `TaskDetailQueryService#degradations()` + 控制器带上 |

**为什么单测发现不了**：适配器测试只调**一个**适配器；而 `AccessGuard#degradations()`
是**逐个适配器拼接**的——每个调过 `merge` 的适配器都会把整个请求的记录再报一遍。
这类缺陷只有「完整请求走一遍」才暴露。

**因此本节的 `degradations` 有三条实现约束**：

1. 适配器的 `degradations()` **只能**返回自己 `dependency` 的记录；
2. 每个读端点都必须**显式**把降级记录交给 `Result.success(data, degradations)`——
   不写就是没有，`@JsonInclude(NON_EMPTY)` 不会替你补；
3. 写端点**不**返回降级记录（请求整体失败，响应无 `data`）。

#### 1.7.4 M02 适配器的实现补齐表（2026-10-28）

**先更正一处事实**：§1.7.1 描述现象时写「M02 **运行期故障**时它降级为空 →
项目角色退化为 `NONE` → 403」。**此前实现与之不符**——
`OrganizationFacadeAdapter#findEmployeeByUserIdQuietly` 没有任何 `DataAccessException` 捕获，
运行期故障会一路冒到全局处理器变成 **500**。本轮补齐捕获后，
实现才真正等于 §1.7.1 描述的「降级为空 + 403 + 降级记录」。

> **这不改变待拍板项的方向**：403 是否应该改成 503，仍是 A/B/C/D 四选一（§1.7.1），
> 本轮只让「运行期」与「装配期」两种失败走**同一条**路径——装配期 Bean 缺失
> 一直是「降级为空 → 403」，运行期却给 500，这是同一件事的两套表现。

| 方法 | 调用失败时 | 降级 `impact` |
|---|---|---|
| `requireEmployee` / `requireActiveEmployee` | 抛 503（`TASK_API_DEPENDENCY_MISSING`）并**保留 `cause`** | 不记录（写请求整体失败，响应无 `data`） |
| `findEmployeeByUserIdQuietly` | 空 | `EMPLOYEE_READ_FAILED` |
| `degradations()` | 装配期缺失 → `DEPENDENCY_UNAVAILABLE`；与运行期记录按 `dependency` 合并 | — |

**判据同 §1.7.2**：① `impact` 必须按用户可见影响区分（共用 `DEPENDENCY_UNAVAILABLE`
会让「整体缺席」与「这一次查询失败」互相吞并）；② **只有门面抛出才算调用失败**——
返回空 `Optional` 是「确实没有这个员工」，翻成 404，不能翻成 503。

**本轮同时修掉一处「读不到 ≠ 确实没有」**：`TaskWorkLogCommandService#add` 原先用

```java
boolean active = organizationAdapter.findEmployeeQuietly(tenantId, employeeId)
        .map(employee -> !organizationAdapter.isResigned(employee))
        .orElse(false);
```

`findEmployeeQuietly` 是**读**路径的失败方向。于是 M02 读失败 → `orElse(false)` →
`TASK_ASSIGNEE_NOT_FOUND`（**404「工时登记人不存在」**）。用户会去改一个本来正确的
`employeeId`，而真正的故障在另一个模块。现改为写路径的 `requireEmployee`（失败 503）。

> ⚠️ **M08 与 M07 的形态不同，不要照抄**：M07 的 `findEmployeeQuietly` 服务于
> 「负责人姓名解析」（读），降级为空是对的；M08 的契约 §3.3 只返回
> `assigneeEmployeeId`、**不返回员工姓名**，本模块**没有**「读员工」的场景。
> 因此 M08 的 `findEmployeeQuietly` 已**删除**——它当初唯一的调用点就是上面那段写路径。
> 若将来要给详情加员工姓名，请新加一个读路径方法并记 `EMPLOYEE_READ_FAILED`，
> **不要**复用写路径的 `requireEmployee`（那会让「姓名解析失败」变成整页 503）。

#### 1.7.5 M07 适配器的实现补齐表（2026-10-29）

与 §1.7.2（M06）/ §1.7.4（M02）**同形态**：此前只判断 Bean 是否存在，
零 `DataAccessException` 捕获。可达性：M07 的 `RequirementQueryFacadeImpl`
只在 `IllegalArgumentException` 上做翻译，**不捕获数据访问异常**。

| 方法 | 调用失败时 | 降级 `impact` |
|---|---|---|
| `requireByIds` / `isRequirementWritable` | 抛 503（`TASK_API_DEPENDENCY_MISSING`）并**保留 `cause`** | 不记录（写请求整体失败，响应无 `data`） |
| `findAllByIdsQuietly` | 空映射 | `REQUIREMENT_READ_FAILED` |

**`isRequirementWritable` 是本节最容易写错的一处**：它的返回值被塞进
`TaskLinkPolicy.RequirementRef` 的「只读」标志位。失败时返回 `false` 会让
`requireLinkable` 报 **409「需求只读」**——用户会去找需求负责人解锁，
而真相是需求模块挂了。这与 §1.7.2 判据 2（`isProjectVisible` 失败必须抛 503）
是同一条：**判定入口不能降级，展示入口才能降级**。

**集成用例 180 此前是假绿（2026-10-29 修正）**：它桩的是 `NexoraException`，
**不经过**适配器的 `catch`，而是直接冒到全局处理器被映射成 503——
用例绿了，但「门面抛数据访问异常」这条分支一次都没跑到。
改为 `DataAccessResourceFailureException`，并把断言从 `is5xxServerError()`
收紧为 `isServiceUnavailable()`（5xx 里 500 也算，等于什么都没断言）。

> 同一类假绿在 183（标签降级）也出现过，修法一致：**桩的类型必须是真实形态**，
> 断言必须**窄到具体状态码**。

#### 1.7.6 前端侧的通道：11 个 `impact` 常量与 5 个带降级的端点（2026-10-31 补齐）

**后端实发的 `impact` 取值共 11 个**，以源码为准（`grep 'IMPACT_[A-Z_]* = "'`
在 `Nexora_Task/src/main/java` 下的结果）：

| `dependency` | `impact` | 谁发的 | 界面后果 |
|---|---|---|---|
| `project` | `DEPENDENCY_UNAVAILABLE` | Bean 缺失 | **错误级**：可见范围不可用 / 关联需求区块不完整 |
| `project` | `VISIBLE_SCOPE_TRUNCATED` | 可见项目过多 | 中性 + 「按项目筛选」按钮 |
| `project` | `VISIBLE_SCOPE_UNAVAILABLE` | `visibleProjects` 抛异常 | **错误级**：列表可能不完整（不是「没有任务」） |
| `project` | `PROJECT_READ_FAILED` | 项目名/项目信息读失败 | 中性：项目名称退回标识 |
| `project` | `PROJECT_ROLE_READ_FAILED` | 项目角色读失败 | 中性：可操作范围偏保守 |
| `project` | `PROJECT_MEMBER_READ_FAILED` | 成员列表读失败 | 中性：成员选择器不完整 |
| `project` | `LINK_METADATA_UNRESOLVED` | 标签元数据解析失败 | 中性：标签名退回标识 |
| `requirement` | `REQUIREMENT_READ_FAILED` | 需求标题读失败 | 中性：关联需求退回标识 |
| `organization` | `EMPLOYEE_READ_FAILED` | 姓名解析失败 | 中性：姓名退回「员工 #88」 |
| `system` | `PRIORITY_LABEL_READ_FAILED` | 优先级字典读失败 | 中性：优先级显示原始编码 |
| `system` | `CUSTOM_FIELD_READ_FAILED` | 自定义字段读失败 | 中性：自定义字段区域不渲染 |

**前端 `types.ts` 的 `DEGRADATION_IMPACTS` 此前只有 2 个**
（`DEPENDENCY_UNAVAILABLE` / `VISIBLE_SCOPE_TRUNCATED`），其余 9 个全部落到
兜底分支——**不报错、不崩溃，只是把 `impact` 原始标识直接显示给用户**
（「依赖「project」发生了降级（影响标识 PROJECT_READ_FAILED），含义请咨询管理员」）。
2026-10-31 补到 11 个，并在 `task-format.test.ts` 里用 `it.each` 逐条钉住，
外加两条元断言：**11 条文案互不相同**、**且没有一条是兜底文案**
（兜底文案里带 `dependency` 名，11 条兜底彼此也互不相同 ⇒ 只比
`new Set(texts).size` 会假绿）。

**带 `degradations` 的端点共 5 个**，前端必须用 `api.getEnvelope`：

| 端点 | 后端 | 前端方法 |
|---|---|---|
| `GET /tasks`（任务池） | `queryService.degradations()` | `api.getEnvelope` |
| `GET /tasks/{id}`（详情） | `detailQueryService.degradations()` | `api.getEnvelope` |
| `GET /projects/{id}/tasks/tree` | `hierarchyQueryService.degradations()` | `api.getEnvelope` |
| `GET /projects/{id}/tasks/board` | `queryService.degradations()` | `api.getEnvelope` |
| `GET /tasks/{id}/change-logs` | `queryService.degradations()` | `api.get`（**刻意**，见下） |

变更记录是详情页的一个区块，降级与详情**同源**（M02 姓名 / M06 项目名），
同一页最多一条提示，因此用 `api.get` 拿 `data`，不重复提示。

> **★ 详情端点曾是「两层各自都绿、合起来是断的」**
>
> `TaskController#detail` 在第 94 轮就补了 `detailQueryService.degradations()`，
> 而 `frontend/src/modules/task/api.ts` 仍写着「**不带 `degradations`**（控制器未传）」
> 并用 `api.get`——后端把降级记录送到了响应，前端在**第一层**就丢掉了。
>
> 后果不是「少一条提示」，而是**页面上的断言变成了假话**：详情的
> `myRole`、`assigneeActive`、`labels`、`requirements` 在 M02 / M06 读失败时
> 会退化成「看起来正常但其实是空」的值，于是「我的角色：非成员」
> 与「确实不是成员」在界面上**完全一样**——而区分这两者正是本节存在的全部理由。
>
> 教训（与 M09 第一百四十九轮同一条）：**注释里关于「后端有没有传」的断言
> 必须能指向后端源码的某一行**；指不到的断言，会在后端修好之后继续替缺陷站岗。
> 另外，`api.test.ts` 与组件测试各自绿**不能**证明通道通了——
> 必须有**页面级**用例，否则删掉页面那一行接线没有任何测试会红
> （实测：移除 `<TaskDegradationNotice />` 后 `api.test.ts` 37 项仍全绿，
> 只有 `TaskDetailPage.test.tsx` 的 2 项转红）。

#### 1.7.7 `VISIBLE_SCOPE_TRUNCATED`：文档写了、前端写了，后端**从来没发过**（2026-10-31，第一百五十三轮）

§1.7.6 那张表里有 `project` / `VISIBLE_SCOPE_TRUNCATED`，§3.2 的可见性说明也写着
「`truncated = true` → 额外返回 degradations」。**两处都是承诺，实现里都没有。**

| 证据 | 实测 |
|---|---|
| `ProjectFacadeAdapter#truncatedDegradation()` 的调用方 | `grep` 在 `Nexora_Task/src/main/java` 下**只有定义处** |
| `TaskAccessGuard#degradations()` 的注释 | 「由读用例在解析出 `truncated` 之后追加」—— **没有读用例追加** |
| `TaskQueryService#list` 的 Javadoc | 逐字写着「可见项目被截断时**额外**追加一条降级记录」—— 实现里没有 |
| 前端 `task-format.ts` | **有** `VISIBLE_SCOPE_TRUNCATED` 的专属文案（「你可见的项目过多…请用「项目」筛选器缩小范围」）—— 但**永远命中不到** |

**后果**：可见项目超过上限时，任务池确实被收窄成「与我相关的任务」
（`TaskVisibility.truncatedToSelf`，这部分一直是对的），但**没有任何提示** ——
列表变短与「系统里只有这些任务」在界面上**完全一样**。

**修法**：新增 `TaskAccessGuard#listVisibility()`，在 `visibility().truncated()` 时
用 `DegradationCollector.record(...)` 记一条；`TaskQueryService#list` 改用它。

**为什么单独开一个入口，而不是直接在 `visibility()` 里记**：详情
（`findByIdVisible`）走的是同一条 `visibility()`，而详情页**没有「列表被收窄」这回事** ——
在那里挂「本次列表只覆盖一部分项目」就是一句假话。
`TaskTruncatedScopeDegradationTest` 用一条用例把这条边界钉住
（`详情路径不产生截断降级`）。

**防复发**：跨前后端守卫 `frontend/src/guard/degradation-impact-parity.test.ts`
（双向比对 + 数量快照，见 `Nexora_TestCase/04-api-contract.md` §1.7.7 同一节）。

### 1.8 二次确认

高危操作（`05-permission-matrix.md` §9 的 6 个）要求请求体带：

```json
{ "confirmed": true, ... }
```

`confirmed` 不为 `true` → **HTTP 428**，错误码 `CONFIRMATION_REQUIRED`，
消息形如 `"取消任务属高危操作，需二次确认"`（由 `CommandSupport.requireConfirmed` 生成）。

### 1.9 模块禁用

模块被禁用时（`nexora.modules.task.enabled = false`）：

| 接口类型 | 行为 |
|---|---|
| 读（`GET`） | **正常返回**（`ModuleGuardInterceptor` 只拦写） |
| 写（`POST`/`PATCH`/`PUT`/`DELETE`） | **`MODULE_DISABLED`** |

### 1.10 路径参数命名（**必须用描述性命名**）

| ✅ 正确 | ❌ 错误 | 理由 |
|---|---|---|
| `{taskId}` | `{tid}` | 契约是给人读的；`{tid}` 在 OpenAPI 文档里无法自解释 |
| `{projectId}` | `{pid}` | 同上 |
| `{commentId}` | `{cid}` | 同上 |
| `{attachmentId}` | `{aid}` | 同上 |
| `{workLogId}` | `{wid}` | 同上 |
| `{requirementId}` | `{rid}` | 同上 |
| `{labelId}` | — | 同上 |

> **M07 的教训**：M07 的契约初稿用了 `{cid}` / `{aid}`，编码时发现与实现不一致
> （实现的 `@PathVariable` 用了描述性命名），**契约被修正**。
> **M08 从一开始就用描述性命名**，并在 `09-test-plan.md` §4.4 加一条架构测试
> （扫描所有 `@PathVariable`，断言名字不在缩写黑名单里）。

### 1.11 **不使用** `organizationId` 参数

M08 的接口**不接收也不返回** `organizationId`（`01-module-design.md` §5.2）：
企业维度由项目可见性传递。`/api/v1/tasks/**` 下 `OrganizationContext.get()` 恒为 `0`
（M03 的 `OrganizationContextInterceptor` 只覆盖 `^/api/v1/organizations/(\d+)(/|$)`）。

### 1.12 **不提供**幂等键

M08 的所有写接口**不接收** `Idempotency-Key`（与 M07 一致）。

| 场景 | 重复提交的后果 |
|---|---|
| 创建任务 | **会产生两条任务**（`code` 不同）。**这是接受的**——与 M07 一致 |
| 状态流转 | 第二次被状态机拒绝（`TASK_STATUS_TRANSITION_INVALID`）——**天然幂等** |
| 整体替换（关联/标签/负责人/父） | **天然幂等**（同内容重复提交结果相同） |
| 评论 / 工时 | **会产生两条**。接受的 |

---

## 2. 错误码

### 2.1 `TaskErrorCode`（`com.nexora.task.domain`，`implements NexoraError`）

| # | 错误码 | HTTP | 何时 |
|---|---|---|---|
| 1 | `TASK_NOT_FOUND` | 404 | 任务不存在**或不可见**（**刻意不区分**，见 §2.3） |
| 2 | `TASK_CODE_INVALID` | 400 | 编码格式非法（防御性，正常路径由生成器保证） |
| 3 | `TASK_CODE_DUPLICATE` | 409 | 编码重复（防御性；`uk_task_code` 兜底） |
| 4 | `TASK_TYPE_INVALID` | 400 | `taskType` 不是 5 个取值之一 |
| 5 | `TASK_TYPE_CHANGE_NOT_ALLOWED` | 409 | 非 `TODO` 状态下改 `taskType` |
| 6 | `TASK_STATUS_INVALID` | 400 | `status` 不是 7 个取值之一 |
| 7 | `TASK_TITLE_BLANK` | 400 | 标题去空白后为空 |
| 8 | `TASK_TITLE_TOO_LONG` | 400 | 标题 > 256 |
| 9 | `TASK_DESCRIPTION_TOO_LONG` | 400 | 描述 > 20000 |
| 10 | `TASK_STATUS_TRANSITION_INVALID` | 409 | `(from, to)` 不在 11 条合法边里 |
| 11 | `TASK_VERIFY_ONLY_FOR_BUG` | 409 | `to = VERIFIED` 但 `taskType ≠ BUG` |
| 12 | `TASK_REOPEN_ONLY_FOR_BUG` | 409 | `to = REOPENED` 但 `taskType ≠ BUG` |
| 13 | `TASK_VERIFY_SAME_AS_ASSIGNEE` | 409 | 四眼原则不满足（`verifiedBy == assignee`） |
| 14 | `TASK_REASON_REQUIRED` | 400 | `cancel` / `reopen` / `request-changes` 缺理由 |
| 15 | `TASK_VERSION_CONFLICT` | 409 | 乐观锁冲突 |
| 16 | `TASK_VERSION_MISSING` | 400 | 写请求未带 `version` |
| 17 | `TASK_PROJECT_ARCHIVED` | 409 | 所属项目已归档（只读） |
| 18 | `TASK_PROJECT_NOT_FOUND` | 404 | 项目不存在或不可见 |
| 19 | `TASK_PARENT_NOT_FOUND` | 404 | 父任务不存在或不可见 |
| 20 | `TASK_PARENT_CROSS_PROJECT` | 400 | 父任务与子任务不同项目 |
| 21 | `TASK_PARENT_SELF` | 400 | 父任务是自身 |
| 22 | `TASK_PARENT_CYCLE` | 409 | 会形成环 |
| 23 | `TASK_DEPTH_EXCEEDED` | 400 | 移动后深度超过 `max-depth` |
| 24 | `TASK_ASSIGNEE_NOT_PROJECT_MEMBER` | 400 | 负责人不是项目 ACTIVE 成员 |
| 25 | `TASK_ASSIGNEE_NOT_FOUND` | 404 | 负责人不是本租户在职员工 |
| 26 | `TASK_CYCLE_NOT_IN_PROJECT` | 400 | 迭代不属于该项目 |
| 27 | `TASK_REQUIREMENT_NOT_FOUND` | 404 | 关联的需求不存在或不可见 |
| 28 | `TASK_REQUIREMENT_PROJECT_MISMATCH` | 400 | 需求与任务不同项目，或需求无项目（草稿） |
| 29 | `TASK_REQUIREMENT_READ_ONLY` | 409 | 需求处于只读态（`DONE`/`CANCELLED` 或所属项目已归档） |
| 30 | `TASK_REQUIREMENT_LIMIT_EXCEEDED` | 400 | 关联需求数超上限 |
| 31 | `TASK_LABEL_NOT_IN_PROJECT` | 400 | 标签不属于该项目 |
| 32 | `TASK_LABEL_LIMIT_EXCEEDED` | 400 | 标签数超上限 |
| 33 | `TASK_COMMENT_NOT_FOUND` | 404 | 评论不存在或不属于该任务 |
| 34 | `TASK_COMMENT_REPLY_DEPTH` | 400 | 回复指向了一个回复（只支持一级） |
| 35 | `TASK_ATTACHMENT_NOT_FOUND` | 404 | 附件不存在或不属于该任务 |
| 36 | `TASK_ATTACHMENT_TOO_LARGE` | 400 | 附件超上限 |
| 37 | `TASK_WORK_LOG_NOT_FOUND` | 404 | 工时记录不存在或不属于该任务 |
| 38 | `TASK_WORK_LOG_HOURS_INVALID` | 400 | 工时不满足 `(0, 24]` |
| 39 | `TASK_WORK_LOG_DATE_IN_FUTURE` | 400 | 工时日期晚于今天 |
| 40 | `TASK_ESTIMATED_HOURS_INVALID` | 400 | 预估工时不满足 `[0, 10000]` |
| 41 | `TASK_PAGE_SIZE_INVALID` | 400 | `pageSize <= 0` 或 `> max-page-size` |
| 42 | `TASK_CUSTOM_FIELD_INVALID` | 400 | 自定义字段取值不合法（**透传 M04 的校验结果**） |
| 43 | `TASK_PERMISSION_DENIED` | 403 | **仅用于内控层**（四眼原则等）；权限点不足由 M03 的拦截器直接 403 |

### 2.2 `TaskApiErrorCode`（`com.nexora.task.api`，门面专用）

| # | 错误码 | 何时 |
|---|---|---|
| 1 | `TASK_API_DEPENDENCY_MISSING` | 门面参数非法（`tenantId` / `taskId` / `projectId` 非正数、集合为空、`limit` 非正数）**或依赖模块不可用** |

**为什么门面另有一套错误码**（与 M06/M07 同源）：门面的调用方是**别的模块**，
它们看到的错误语义与 HTTP 客户端不同。「参数写错了」对 HTTP 客户端是 400，
对模块调用方是「你（调用方）的 bug」。**混用会让排障时找错方向。**

### 2.3 一个必须写下的取舍：`TASK_NOT_FOUND` 同时表示「不存在」与「不可见」

```text
任务 99999 不存在              → TASK_NOT_FOUND (404)
任务 12345 存在但你看不到      → TASK_NOT_FOUND (404)
```

**为什么合并**：区分两者会让接口变成一个**可以用来枚举 id 空间的存在性探针**
（攻击者可以逐 id 试探哪些任务存在）。这与 M07 的 `REQUIREMENT_NOT_FOUND`
是同一取舍（M07 的原文：「与 `REQUIREMENT_NOT_FOUND` 同时表示『不存在』与『不可见』同一取舍」）。

**代价**：用户看到「任务不存在」时无法区分「被删了」与「没权限」。
**对价的补偿**：`GET /api/v1/tasks` 的任务池是可见范围的**显式**表达——
用户能从中看出自己的可见范围，而不是靠试探详情接口。

---

## 3. 任务主体

### 3.1 创建任务 / 缺陷

```
POST /api/v1/tasks
```

| 项 | 值 |
|---|---|
| 权限点 | `task:create` |
| 高危 | 否 |
| 二次确认 | 否 |
| 幂等 | 否 |

**请求体**：

```json
{
  "projectId": 42,
  "title": "登录页在 Safari 上白屏",
  "description": "复现步骤：…",
  "taskType": "BUG",
  "priority": "HIGH",
  "parentId": null,
  "assigneeEmployeeId": 88,
  "reporterEmployeeId": 77,
  "cycleId": 5,
  "dueDate": "2026-09-30",
  "estimatedHours": 8.5
}
```

| 字段 | 必填 | 约束 |
|---|---|---|
| `projectId` | **是** | 项目必须**可见**且**可写**（未归档） |
| `title` | **是** | 去空白后 1–256 |
| `description` | 否 | ≤ 20000 |
| `taskType` | 否 | 默认 `TASK`；5 个取值之一 |
| `priority` | 否 | M04 `PRIORITY` 字典的 item code |
| `parentId` | 否 | 父任务必须**同项目**；受层级策略六项校验 |
| `assigneeEmployeeId` | 否 | 必须是项目 ACTIVE 成员 |
| `reporterEmployeeId` | 否 | **默认 = 创建者**；必须是本租户在职员工 |
| `cycleId` | 否 | 必须属于 `projectId` |
| `dueDate` | 否 | ISO date |
| `estimatedHours` | 否 | `[0, 10000]`，精度 2 位 |

**响应**（`201 Created`）：**返回完整详情**（与 §3.3 的详情响应同形），
**含 `allowedActions` 与 `governor`**。

> **为什么创建也返回 `allowedActions`**：前端创建成功后通常会**原地跳转到详情页**。
> 若创建响应不含 `allowedActions`，前端就要多发一次详情请求——
> 而这一次请求的结果可能与创建响应不一致（并发）。**返回完整详情更简单也更一致。**

**错误**：`TASK_PROJECT_NOT_FOUND` / `TASK_PROJECT_ARCHIVED` / `TASK_TITLE_BLANK` /
`TASK_TITLE_TOO_LONG` / `TASK_TYPE_INVALID` / `TASK_PARENT_*` / `TASK_DEPTH_EXCEEDED` /
`TASK_ASSIGNEE_*` / `TASK_CYCLE_NOT_IN_PROJECT` / `TASK_ESTIMATED_HOURS_INVALID`

### 3.2 任务池（跨项目列表）

```
GET /api/v1/tasks
```

| 项 | 值 |
|---|---|
| 权限点 | `task:view` |
| 高危 | 否 |

**查询参数**：

| 参数 | 必填 | 说明 |
|---|---|---|
| `projectId` | 否 | 按项目筛选（**可选**；不传 = 跨项目 = 任务池） |
| `status` | 否 | 单个状态；**不接受多值**（多值会让索引失效） |
| `taskType` | 否 | 单个类型 |
| `assigneeEmployeeId` | 否 | 「我负责的」 |
| `reporterEmployeeId` | 否 | 「我提的」 |
| `dueBefore` | 否 | 到期日 ≤ 该日期 |
| `pageNumber` | 否 | 默认 1 |
| `pageSize` | 否 | 默认 20，上限 100 |

**可见性条件**（`01-module-design.md` §4.2.3）：

```text
unrestricted = true  → 不加项目条件
unrestricted = false → project_id IN (可见项目 id 列表)
truncated = true     → 额外返回 degradations（可见范围被截断）
```

> ⚠️ 最后一行在 2026-10-31 之前是**假的**（`truncatedDegradation()` 零调用方）。
> 现在由 `TaskAccessGuard#listVisibility()` 真正记录 —— 见 §1.7.7。

**响应**：

```json
{
  "code": "OK",
  "message": "OK",
  "data": {
    "items": [
      {
        "id": 12345,
        "code": "TASK000123",
        "projectId": 42,
        "title": "登录页在 Safari 上白屏",
        "taskType": "BUG",
        "status": "IN_PROGRESS",
        "priority": "HIGH",
        "assigneeEmployeeId": 88,
        "dueDate": "2026-09-30",
        "estimatedHours": 8.5,
        "actualHours": 3.0,
        "labelIds": [7, 9],
        "cycleId": 5,
        "updatedAt": "2026-09-24T08:30:00Z"
      }
    ],
    "total": 137,
    "pageNumber": 1,
    "pageSize": 20
  },
  "traceId": "…"
}
```

> **列表项**含 `labelIds`（**只给 id**，不给 name/color）与 `actualHours`（派生值）。
> 标签的 `name`/`color` 由前端用**一次** `GET /api/v1/projects/{projectId}/labels`
> 的结果解析（**避免 N+1**）。
>
> **列表项刻意不含 `description`**（`varchar(20000)`，见 `03-database-design.md` §10.3）。

### 3.3 任务详情（**含 `allowedActions` 与 `governor`**）

### 3.3.1 需求关联任务汇总

`GET /api/v1/tasks/requirement-summary?requirementId={id}`（`task:view`）返回当前租户且当前用户可见的需求关联任务全量统计：`{ "total": 3, "completed": 2 }`。服务端先校验需求可读性，再按任务可见性过滤，不受任务列表分页影响；完成口径为 `DONE` / `VERIFIED`。


```
GET /api/v1/tasks/{taskId}
```

| 项 | 值 |
|---|---|
| 权限点 | `task:view` |
| 高危 | 否 |

**响应**：

```json
{
  "code": "OK",
  "message": "OK",
  "data": {
    "id": 12345,
    "tenantId": 1,
    "projectId": 42,
    "code": "TASK000123",
    "title": "登录页在 Safari 上白屏",
    "description": "复现步骤：…",
    "taskType": "BUG",
    "status": "DONE",
    "priority": "HIGH",
    "parentId": 12300,
    "path": "/12300/12345/",
    "depth": 1,
    "assigneeEmployeeId": 88,
    "reporterEmployeeId": 77,
    "cycleId": 5,
    "dueDate": "2026-09-30",
    "estimatedHours": 8.5,
    "actualHours": 12.0,
    "completedAt": "2026-09-24T08:30:00Z",
    "cancelledAt": null,
    "cancelledReason": null,
    "reopenedAt": null,
    "reopenReason": null,
    "verifiedAt": null,
    "verifiedByEmployeeId": null,
    "version": 7,
    "createdAt": "2026-09-20T02:00:00Z",
    "createdBy": "77",
    "updatedAt": "2026-09-24T08:30:00Z",
    "updatedBy": "88",

    "allowedActions": ["verify", "reopen"],
    "governor": false,
    "myRole": "MEMBER",
    "projectWritable": true,
    "assigneeActive": true,
    "labels": [
      { "id": 7, "code": "regression", "name": "回归", "color": "#FF0000" }
    ],
    "requirements": [
      { "id": 501, "code": "REQ000501", "title": "支持多因素认证", "status": "APPROVED" }
    ],
    "childCount": 2,
    "commentCount": 5,
    "attachmentCount": 1
  },
  "traceId": "…"
}
```

**四个**必须逐条讲清**的字段**：

| 字段 | 类型 | 说明 |
|---|---|---|
| **`allowedActions`** | `String[]` | **后端算出的允许动作**（`01-module-design.md` §4.4.5）。取值 = `start` / `submit-review` / `complete` / `request-changes` / `cancel` / `reopen` / `verify`。**前端不得自己判断状态** |
| **`governor`** | `boolean` | **数据范围 `ALL` 的用户在项目内被视作隐式 OWNER**（M06 决策 D78 + O-25 的修复）。**前端必须拿到它才能正确放开按钮**（O-25 的教训原文） |
| `myRole` | `String\|null` | 项目角色（`OWNER` / `MEMBER` / `VIEWER`）；**非成员为 `null`**；**治理者也为 `null`**（M06 的 `projectRoleOf` 对治理者返回空——「本门面只回答『成员表里是什么』」）。**因此前端判断「能否作为 OWNER 操作」必须用 `myRole` + `governor` 两者** |
| `projectWritable` | `boolean` | 项目未归档。**`false` 时前端应把所有写按钮置灰**（后端也会拒） |

**`allowedActions` 的算法**（后端，`TaskStatusPolicy` + 五层判定的交集）：

```text
allowedActions = {
    action | 状态机允许(from=task.status, to=action.to, type=task.taskType)
           ∧ 当前用户持有该 action 的权限点
           ∧ (项目角色 ≥ MEMBER ∨ governor)
           ∧ projectWritable
           ∧ 该 action 的额外前置条件满足（例如 verify 的四眼原则）
}
```

> **★ 这是 O-25 的正面解决。** O-25 的根因是「前端自己算了一套与后端不一致的判定」。
> M08 用 `allowedActions`（**动作**）+ `governor`（**身份**）两个字段把这件事一次做对：
> 前端**只做渲染**，不做判定。
> **`09-test-plan.md` §3.11 的核心断言**：「后端 `allowedActions` 里的每个动作，
> 前端对应按钮**必须可点**」（00-scope §5 坑 #9）。

**`assigneeActive`**：负责人是否仍是项目的 ACTIVE 成员。
**只在详情接口返回**（列表接口不返回，避免 N+1——列表要批量调 `membersOf`）。
`false` 时前端显示「负责人已不在项目内」。

**★ 本接口带 `degradations`（2026-10-31 更正）**

`TaskController#detail` 返回
`Result.success(TaskDetailResponse.from(...), detailQueryService.degradations())`。
上面四个字段里，**三个**会在依赖读失败时退化，且退化后**看起来完全正常**：

| 字段 | 退化后的值 | 对应的 `impact`（§1.7.6） |
|---|---|---|
| `myRole` | `null` | `PROJECT_ROLE_READ_FAILED` |
| `assigneeActive` | `true` | `PROJECT_MEMBER_READ_FAILED` |
| `labels` | `[]` | `LINK_METADATA_UNRESOLVED` |
| `requirements` | `[]` | `REQUIREMENT_READ_FAILED` |

因此**详情页必须渲染降级提示条**，否则「我的角色：非成员」「没有标签」
「没有关联需求」这三个断言在故障时与真相不可区分。
本契约 §3.3 此前没有写这一句，前端据此在 `api.ts` 里写了「控制器未传」——
详见 §1.7.6 末尾那段。

**错误**：`TASK_NOT_FOUND`

### 3.4 更新任务基本信息

```
PATCH /api/v1/tasks/{taskId}
```

| 项 | 值 |
|---|---|
| 权限点 | `task:update` |
| 高危 | **否**（但改 `taskType` 走 §3.5 的独立端点） |
| 幂等 | 否（有 `version`） |

**请求体**（**全部字段可选**；只传要改的）：

```json
{
  "version": 7,
  "title": "登录页在 Safari 与 Firefox 上白屏",
  "description": "更新后的复现步骤：…",
  "priority": "URGENT",
  "dueDate": "2026-10-05",
  "estimatedHours": 12.0,
  "cycleId": 6
}
```

| 字段 | 说明 |
|---|---|
| `version` | **必填**（`TASK_VERSION_MISSING`）。乐观锁 |
| `title` / `description` / `priority` / `dueDate` / `estimatedHours` / `cycleId` | 可改 |
| **`taskType`** | **不在此端点**（见 §3.5） |
| **`assigneeEmployeeId`** | **不在此端点**（见 §3.6） |
| **`parentId`** | **不在此端点**（见 §3.7） |
| **`status`** | **不在此端点**（见 §4） |
| **`projectId` / `code` / `reporterEmployeeId`** | **不可改**（`01-module-design.md` §2.1） |

**响应**：返回更新后的**完整详情**（同 §3.3）。

**错误**：`TASK_NOT_FOUND` / `TASK_VERSION_MISSING` / `TASK_VERSION_CONFLICT` /
`TASK_PROJECT_ARCHIVED` / `TASK_TITLE_BLANK` / `TASK_CYCLE_NOT_IN_PROJECT` /
`TASK_ESTIMATED_HOURS_INVALID`

### 3.5 变更任务类型（**高危**）

```
POST /api/v1/tasks/{taskId}/type
```

| 项 | 值 |
|---|---|
| 权限点 | `task:update` |
| 高危 | **是** |
| 二次确认 | **是**（`confirmed` 必填） |

**请求体**：

```json
{ "version": 7, "taskType": "BUG", "confirmed": true }
```

**约束**（`02-domain-model.md` §2.3 第 16 条）：

```text
仅当 task.status = 'TODO' 时可改 → 否则 TASK_TYPE_CHANGE_NOT_ALLOWED (409)
```

**为什么单独一个端点**（而不是 `PATCH` 的一个字段）：
「改类型」的语义与「改标题」完全不同（它会改变**可达状态集合**），
因此它需要**自己的二次确认**与**自己的审计动作**（`task.type.change`）。
**把它藏在 `PATCH` 里会让「高危」这个属性丢失**——而 `PATCH` 是低频审计的。

**错误**：`TASK_NOT_FOUND` / `TASK_TYPE_INVALID` / `TASK_TYPE_CHANGE_NOT_ALLOWED` /
`TASK_VERSION_CONFLICT` / `CONFIRMATION_REQUIRED`

### 3.6 分配 / 变更负责人

```
PUT /api/v1/tasks/{taskId}/assignee
```

| 项 | 值 |
|---|---|
| 权限点 | `task:assign` |
| 高危 | 否 |
| 幂等 | **是**（同内容重复提交结果相同） |

**请求体**：

```json
{ "version": 7, "assigneeEmployeeId": 99 }
```

`assigneeEmployeeId` 为 `null` = **取消分配**（合法）。

**约束**：负责人必须是项目的 ACTIVE 成员（`ProjectQueryFacade.membersOf` 校验）
→ 否则 `TASK_ASSIGNEE_NOT_PROJECT_MEMBER`。

**为什么用 `PUT` 而不是 `PATCH`**：「负责人」是**一个槽位**，`PUT` 表达「把它设成这个值」
（含设为 `null`）。`PATCH` 无法区分「不改」与「设为 null」。

**响应**：返回更新后的**完整详情**。

### 3.7 移动任务（改父，**高危**）

```
PUT /api/v1/tasks/{taskId}/parent
```

| 项 | 值 |
|---|---|
| 权限点 | `task:move` |
| 高危 | **是**（**会批量改后代的物化路径**） |
| 二次确认 | **是** |

**请求体**：

```json
{ "version": 7, "parentId": 12300, "confirmed": true }
```

`parentId` 为 `null` = **移到根**。

**六项校验**（`02-domain-model.md` §8.1）：父存在 / 父可见 / **同项目** / 非自身 /
**不产生环** / 深度不超限。

**响应**：

```json
{
  "code": "OK",
  "data": {
    "taskId": 12345,
    "parentId": 12300,
    "path": "/12300/12345/",
    "depth": 1,
    "affectedCount": 3
  }
}
```

> `affectedCount` = 受影响的子树节点数（含自身）。**前端应提示**
> 「本次移动影响 3 个任务」——因为这是一个**批量操作**（M07 的 `requirement:move` 同因）。

**错误**：`TASK_NOT_FOUND` / `TASK_PARENT_NOT_FOUND` / `TASK_PARENT_CROSS_PROJECT` /
`TASK_PARENT_SELF` / `TASK_PARENT_CYCLE` / `TASK_DEPTH_EXCEEDED` / `TASK_VERSION_CONFLICT` /
`CONFIRMATION_REQUIRED`

### 3.8 **没有**删除任务

```text
DELETE /api/v1/tasks/{taskId}   ← 不提供（404）
```

**理由**：任务被引用（M09 的用例、M13 的工时、变更记录、审计）。
物理删除会让这些引用**悬空**，且审计会指向一个不存在的 id。
**「不要这个任务了」用 `POST /api/v1/tasks/{taskId}/cancel` 表达。**

> 与 M07 一致（M07 也不提供 `DELETE /requirements/{id}`）。
> `04-api-contract.md` §11 会再列一次「明确不提供」。

---

## 4. 状态流转（**一动作一端点**）

**七个端点，每个端点对应状态机的一条（或一组）边。**
**不做** `POST /api/v1/tasks/{taskId}/status`（一个端点带 `targetStatus` 参数）——
那会把状态机搬到请求体里，而**状态机必须在后端**（00-scope §四第 5 条）。

| # | 端点 | 动作 | from → to | 权限点 | 高危 |
|---|---|---|---|---|---|
| 1 | `POST /api/v1/tasks/{taskId}/start` | `start` | `TODO`/`REOPENED` → `IN_PROGRESS` | `task:update` | 否 |
| 2 | `POST /api/v1/tasks/{taskId}/submit-review` | `submit-review` | `IN_PROGRESS` → `REVIEW` | `task:update` | 否 |
| 3 | `POST /api/v1/tasks/{taskId}/complete` | `complete` | `REVIEW` → `DONE` | `task:update` | 否 |
| 4 | `POST /api/v1/tasks/{taskId}/request-changes` | `request-changes` | `REVIEW` → `IN_PROGRESS` | `task:update` | 否 |
| 5 | `POST /api/v1/tasks/{taskId}/cancel` | `cancel` | `TODO`/`IN_PROGRESS`/`REVIEW`/`REOPENED` → `CANCELLED` | `task:cancel` | **是** |
| 6 | `POST /api/v1/tasks/{taskId}/reopen` | `reopen` | `DONE` → `REOPENED`（**仅 Bug**） | `task:reopen` | 否 |
| 7 | `POST /api/v1/tasks/{taskId}/verify` | `verify` | `DONE` → `VERIFIED`（**仅 Bug**） | `task:verify` | 否 |

### 4.1 通用请求体

```json
{ "version": 7, "confirmed": true, "reason": "…" }
```

| 字段 | 必填条件 |
|---|---|
| `version` | **总是必填** |
| `confirmed` | 仅 §4 表中标记「高危」的端点 |
| `reason` | `cancel`（必填）/ `reopen`（必填）/ `request-changes`（必填）/ 其它（**不接受**该字段） |

### 4.2 通用响应（**含 `allowedActions`**）

```json
{
  "code": "OK",
  "message": "OK",
  "data": {
    "id": 12345,
    "status": "IN_PROGRESS",
    "version": 8,
    "completedAt": null,
    "cancelledAt": null,
    "reopenedAt": null,
    "verifiedAt": null,
    "allowedActions": ["submit-review", "cancel"]
  },
  "traceId": "…"
}
```

> **状态流转接口必须返回 `allowedActions`**（00-scope §四第 5 条与任务要求）。
> 理由：流转成功后状态变了，**旧页面上的按钮集合已失效**。
> 若前端要自己重算，它就得维护一份状态机副本——**那正是要避免的**。
>
> **也返回 `version`**：前端拿着新版本号，可以立刻发起下一个操作，无需重载详情。

### 4.3 `verify` 的四眼原则（**响应必须可解释**）

```
POST /api/v1/tasks/{taskId}/verify
{ "version": 7 }
```

若当前用户就是 `assigneeEmployeeId`：

```json
{
  "code": "TASK_VERIFY_SAME_AS_ASSIGNEE",
  "message": "确认修复需由修复者之外的人执行（你是该任务的负责人）",
  "data": null,
  "traceId": "…"
}
```

> **消息必须点明「为什么不行」**（M07 的 O-27 的教训：错误消息指向错误的字段）。
> `"你是该任务的负责人"` 让用户立刻知道**该找谁**（而不是去查权限）。
> **`09-test-plan.md` §3.10 会断言消息内容**（00-scope §5 坑 #10）。

### 4.4 状态机跳步的响应（**必须可解释**）

```
POST /api/v1/tasks/12345/complete   （当前 status = TODO）
```

```json
{
  "code": "TASK_STATUS_TRANSITION_INVALID",
  "message": "任务当前状态为 TODO，不能直接完成；允许的动作：start、cancel",
  "data": null,
  "traceId": "…"
}
```

> **消息里必须包含「当前状态」与「允许的动作」**。这是 O-27 的教训在 M08 的第二次落地：
> 只说「不允许的状态流转」等于没说。
> **`09-test-plan.md` §3.10 会断言消息里含当前状态名与至少一个允许动作。**

---

## 5. 项目内视图

### 5.1 项目内任务列表

```
GET /api/v1/projects/{projectId}/tasks
```

| 项 | 值 |
|---|---|
| 权限点 | `task:view` |
| 前置 | `ProjectVisibilityFacade.isProjectVisible` |

**查询参数**：`status` / `taskType` / `assigneeEmployeeId` / `cycleId` / `pageNumber` / `pageSize`

**响应**：`PageSlice<TaskListItem>`（同 §3.2 的列表项形状）。

### 5.1.1 项目任务概览

```
GET /api/v1/projects/{projectId}/tasks/overview
```

权限点为 `task:view`，租户与项目可见性由任务模块守卫校验。响应包含 `total`、`completed`、`completionRate`（0–1）、`overdue` 和 `assignees[{employeeId, name, total, completed, overdue}]`。完成状态为 `DONE`/`VERIFIED`；逾期为 `due_date < current_date` 且状态不属于 `DONE`/`CANCELLED`/`VERIFIED`。统计在数据库侧聚合，负责人仅一次批量结果，不产生 N+1。

**排序固定** `updated_at DESC, id DESC`（走 `idx_task_project`）。

### 5.2 缺陷列表

```
GET /api/v1/projects/{projectId}/issues
```

| 项 | 值 |
|---|---|
| 权限点 | `task:view` |
| 语义 | **任务列表 + `taskType ∈ {BUG, INCIDENT, IMPROVEMENT, TECHNICAL_DEBT}`** |

**这不是新资源**（`01-module-design.md` §11.3）：请求体/响应体与 §5.1 **逐字相同**，
只是**强制**加上了 `taskType` 的 `IN` 条件。

**查询参数**：`taskType`（**可选**，用于在四类里再筛一类）/ `status` / `assigneeEmployeeId` / 分页

> **为什么给一个语义别名而不是让前端传四个 `taskType`**：
> ① 前端传四个值会让查询变成 `IN (...)` 而不是等值（索引利用率略降）；
> ② 更重要的是**「Issue 是什么」这个定义只有一个地方**（后端），
> 前端不需要知道「哪四个类型算 Issue」。这与 `02-domain-model.md` §2.2.2 的
> `TaskType.isIssue()` 是同一条规则的**两端**——**同一个定义，后端算，前端不复制**。

### 5.3 子任务树

```
GET /api/v1/projects/{projectId}/tasks/tree
```

| 项 | 值 |
|---|---|
| 权限点 | `task:view` |

**查询参数**：`rootTaskId`（可选，只返回该任务的子树）/ `taskType`（可选）/ `maxDepth`（可选，默认 = 配置的 `max-depth`）

- **`rootTaskId` 必须属于 URL 上的 `projectId`**（O-35 补充，2026-09-26）：不符返回
  **404 `TASK_NOT_FOUND`**。口径与项目内其它子资源一致（「不可见一律 404」），
  <strong>不区分</strong>「任务不存在」与「任务存在但属于别的项目」——
  否则该接口就成了「这个 id 属于哪个项目」的探测工具。
  **背景**：可见性判定是**按用户**做的，不按项目约束，因此只校验「根任务可见」
  会让 `/projects/1/tasks/tree?rootTaskId=<项目2 的任务>` 返回项目 2 的子树
  （接口作用域未被尊重，虽不构成越权读取）。M07 的需求树是同一写法，**同一轮一并修**。

**响应**（**嵌套结构，不是 `PageSlice`**——与 M07 的树视图一致）：

```json
{
  "code": "OK",
  "data": {
    "items": [
      {
        "id": 12300, "code": "TASK0012300", "title": "登录问题",
        "taskType": "TASK", "status": "IN_PROGRESS", "depth": 0,
        "children": [
          {
            "id": 12345, "code": "TASK000123", "title": "Safari 白屏",
            "taskType": "BUG", "status": "DONE", "depth": 1,
            "children": []
          }
        ]
      }
    ],
    "total": 2
  },
  "traceId": "…"
}
```

| 约定 | 说明 |
|---|---|
| 树**没有分页** | 树视图的语义是「一次看全」。**但受 `maxDepth` 限制** |
| `total` | 树里的**节点总数**（不是根数） |
| 排序 | 按 `path ASC, id ASC`（**前序**） |
| `children` | 叶子节点是 `[]`（不是 `null`） |

> **`depth` 是 0-based**（根 = 0）——`09-test-plan.md` §3.3 会断言（00-scope §5 坑 #2）。
> **树里也返回 `depth`**，让前端不需要自己算层级。

### 5.4 看板视图

```
GET /api/v1/projects/{projectId}/tasks/board
```

| 项 | 值 |
|---|---|
| 权限点 | `task:view` |

**查询参数**：`cycleId`（可选，迭代看板）/ `assigneeEmployeeId`（可选，泳道）

> **★ 本接口没有 `reporterEmployeeId`**（也没有 `status` / `taskType`）——
> 这是**刻意的**：看板按状态分列，不需要 `status` 过滤；而「我提的」
> 依赖 `reporterEmployeeId`，**本项目内看板不提供**。
> 因此 `07-ui-pages.md` §4.3 的看板**不渲染**「我提的」快捷筛选
> （渲染一个点了不生效的按钮比不渲染更糟）。
> **不要为了让前端能筛而做前端过滤**：那样只筛当前页（`pageSize=100`），
> `total` 也会与实际条数不符。

**响应**：**扁平列表**（同 §3.2 的列表项形状）+ 额外的 `cycle` 信息。

```json
{
  "code": "OK",
  "data": {
    "items": [ { "id": 12345, "status": "IN_PROGRESS", "…": "…" } ],
    "total": 87,
    "pageNumber": 1,
    "pageSize": 100,
    "cycle": { "id": 5, "name": "Sprint 12", "status": "ACTIVE",
               "startDate": "2026-09-15", "endDate": "2026-09-29" }
  },
  "traceId": "…"
}
```

> **★ 看板返回扁平列表，列由前端按 `status` 分组**（`01-module-design.md` §15.3 D19）。
> **不做「后端算列」**：那会引入「看板配置」这个新概念（列有哪些、顺序、WIP 上限），
> 而 §18 没有它。
>
> **`cycle` 字段来自 `ProjectQueryFacade.cyclesOf`**（M06 的 Javadoc 原文：
> 「供 M08 的迭代看板」）。**它不在 M08 的表里**——M08 只存 `cycle_id`。

---

## 6. 评论

| # | 端点 | 权限点 | 说明 |
|---|---|---|---|
| 1 | `GET /api/v1/tasks/{taskId}/comments` | `task:view` | 列表（**按 `COALESCE(parent_comment_id, id)` 分组**，让顶层与回复相邻） |
| 2 | `POST /api/v1/tasks/{taskId}/comments` | `task:comment` | 添加 |
| 3 | `DELETE /api/v1/tasks/{taskId}/comments/{commentId}` | `task:comment:delete` | **软删除** |

### 6.1 列表响应

```json
{
  "code": "OK",
  "data": {
    "items": [
      {
        "id": 900,
        "content": "已定位到 Safari 的 ITP 策略",
        "parentCommentId": null,
        "authorEmployeeId": 88,
        "authorId": "88",
        "createdAt": "2026-09-22T03:00:00Z",
        "deletedAt": null,
        "replies": [
          { "id": 901, "content": "确认", "parentCommentId": 900,
            "authorEmployeeId": 77, "createdAt": "2026-09-22T04:00:00Z", "deletedAt": null }
        ]
      }
    ],
    "total": 6
  }
}
```

- **`total` 含被删除的评论**（软删除的评论仍占位——否则回复的上下文会断裂）
- 被删除的评论 `content` 返回 `null`、`deletedAt` 非空（前端显示「该评论已删除」）
- **占位行计入 `pageSize`**（O-34 补充，2026-09-26）：占位行与正常行一样占一个分页名额。
  即「分页作用在**行**上」，与本节开头「按 `COALESCE(parent_comment_id, id)` 分组」同一口径。
  **不做**「先分页可见行、再补占位行」——那会让分页语义出现第二份实现，而两种口径在
  删除较多时结果不同（后者每页可见条数随删除数上升），却没有任何东西会报错。
  代价：删除较多时每页可见的**未删除**评论会少于 `pageSize`。这是有意取舍，如实登记。
- **只支持一级回复**（`02-domain-model.md` §4.2）：`replies` 里的项**没有** `replies`

### 6.2 添加评论

```json
POST /api/v1/tasks/{taskId}/comments
{ "content": "已定位到 Safari 的 ITP 策略", "parentCommentId": null }
```

**约束**：`content` 去空白后 1–4000；`parentCommentId` 只能指向**顶层评论**
→ 否则 `TASK_COMMENT_REPLY_DEPTH`。

**响应**（`201`）：单条评论对象。

### 6.3 删除评论（**软删除**）

```
DELETE /api/v1/tasks/{taskId}/comments/{commentId}
```

- 权限点 `task:comment:delete`（**与 `task:comment` 分开**，否则每个能评论的人都能删别人的评论）
- **不要求二次确认**（软删除，可追溯）
- 审计动作 `task.comment.delete`（**高危**——「含他人评论」）
- 响应：`{"code": "OK", "data": null}`

---

## 7. 附件

| # | 端点 | 权限点 |
|---|---|---|
| 1 | `GET /api/v1/tasks/{taskId}/attachments` | `task:view` |
| 2 | `POST /api/v1/tasks/{taskId}/attachments` | `task:attachment` |
| 3 | `DELETE /api/v1/tasks/{taskId}/attachments/{attachmentId}` | `task:attachment:delete` |

### 7.1 登记附件元数据

```json
POST /api/v1/tasks/{taskId}/attachments
{
  "fileName": "safari-blank.png",
  "fileSize": 204800,
  "contentType": "image/png",
  "storageKey": "t1/2026/10/01J8Z9K2M4N6P8Q0R2S4T6V8W0",
  "uploadStatus": null
}
```

**约束**（`02-domain-model.md` §5.2）：

| 字段 | 约束 | 违反 |
|---|---|---|
| `fileName` | 不含 `/` `\` 与 `..` | `TASK_ATTACHMENT_NAME_INVALID`（库层 CHECK 兜底） |
| `fileSize` | `(0, 20MB]`（配置上限） | `TASK_ATTACHMENT_TOO_LARGE` |
| `storageKey` | 字符集 `[A-Za-z0-9/_.-]`、**不含 `:`**（不是 URL）；⚠️ **且必须是 M19 为本租户签发过的** | `TASK_ATTACHMENT_KEY_INVALID`；⚠️ 未签发 **400** / 别的租户 **404** |
| `uploadStatus` | ⚠️ **只接受 `PENDING` / `FAILED`**（`READY` → **400**） | `TASK_ATTACHMENT_STATUS_INVALID` |

> ✅ **2026-10-09 更新 —— `storageKey` 改为 M19 <u>服务端预分配</u>**（M19 的 D2
> 裁决了 M07 的 D67，M08 同办）。原稿写的是「M19 未交付，第一阶段由前端/调用方传入」，
> 现在 M19 已交付，该待办已关闭。
>
> **登记时本模块做三件事**：
> ① 校验键**形态**（值对象）；② 调 `StorageFacade.requireIssued(key, tenantId)`
> 校验**「这个键是不是 M19 为本租户签发的」**；③ 查一次快照 ——
> **已核实则直接登记为 `READY`**。
>
> ⚠️ **`uploadStatus` 不再接受 `READY`**：客户端能报 `READY` 就是「自证清白」
> （前端报了就绪、实际没上传 → 列表显示可下载、点开 404）。
> 「已就绪」只能由 M19 的核实结果驱动 —— 登记时的快照，或
> `StorageObjectEventListener` 收到的事件。
> 客户端仍可报 `FAILED`（它知道得比服务端多：网络断了）。
>
> ⚠️ **快照优先于客户端自述**：若 M19 说对象已核实，客户端报什么都不该覆盖那个事实。

**响应**（`TaskAttachmentResponse`，列表与登记同形）：

```json
{
  "id": 9001,
  "fileName": "safari-blank.png",
  "fileSize": 204800,
  "contentType": "image/png",
  "storageKey": "t1/2026/10/01J8Z9K2M4N6P8Q0R2S4T6V8W0",
  "uploadStatus": "READY",
  "downloadable": true,
  "createdAt": "2026-10-10T04:00:00Z",
  "createdBy": "u1"
}
```

> ✅ **2026-10-31（O-47）：响应<u>新增</u> `storageKey`** —— 三模块（M07/M08/M09）统一口径。
>
> 早先这里刻意不返回它，理由是「对象键属敏感值，暴露它会让调用方依赖存储布局」。
> 那条理由的**前提**是「服务端能代换临时地址」，而 M08 **没有**这个入口
> ⇒ 结果是 M08 的附件**根本没有下载能力**（M07 有、M08/M09 都没有）。
>
> 现在的链路：前端拿 `storageKey` 调 M19 的
> `GET /storage/download-url?key=...`（`storageApi.downloadUrlByKey`）换一个
> **短时效**预签名地址，再让浏览器直接去取。
> 真正的防线在 M19：签发与下载都过租户校验，**key 本身不含凭据**。
> ⚠️ 按钮只在 `downloadable === true` 且 `storageKey` 非空时出现（决策 D85：
> 不做假按钮 —— 未核实时点它必然失败，而失败发生在存储层，排查方向完全错）。

### 7.2 删除附件（**高危**）

`DELETE` + `confirmed` 必填（**物理删除元数据**，且外部对象键会失效）。

---

## 8. 关联需求与标签（**整体替换**）

### 8.1 查询关联需求

```
GET /api/v1/tasks/{taskId}/requirements
```

**响应**：

```json
{
  "code": "OK",
  "data": {
    "items": [
      { "id": 501, "code": "REQ000501", "title": "支持多因素认证",
        "status": "APPROVED", "requirementType": "STORY", "projectId": 42 }
    ],
    "total": 1
  }
}
```

**数据来源**：`RequirementQueryFacade.findAllByIds(tenantId, requirementIds)`
（**一次批量调用**，不是逐个）。

> **`RequirementSnapshot` 刻意不含 `path` / `depth` / `description`**
> （M07 的 Javadoc：「物化路径是本模块的实现细节……暴露它会让调用方开始依赖路径格式」）。
> M08 因此**也不暴露**关联需求的层级——**这是 M07 的设计意图在 M08 的落地**。

### 8.2 整体替换关联需求

```
PUT /api/v1/tasks/{taskId}/requirements
```

| 项 | 值 |
|---|---|
| 权限点 | `task:link:manage` |
| 高危 | 否 |
| 幂等 | **是** |

**请求体**：

```json
{ "version": 7, "requirementIds": [501, 502] }
```

- `requirementIds` 为空数组 = **清空全部关联**（合法）
- **整体替换**（`02-domain-model.md` §9.1）：删掉不在列表里的、插入新增的

**约束（逐条校验，全部失败即 400/404/409）**：

| # | 校验 | 错误码 |
|---|---|---|
| 1 | 需求存在且**可见** | `TASK_REQUIREMENT_NOT_FOUND` |
| 2 | 需求 `projectId` = 任务 `projectId` | `TASK_REQUIREMENT_PROJECT_MISMATCH` |
| 3 | 需求 `projectId` 非空（草稿不允许关联） | `TASK_REQUIREMENT_PROJECT_MISMATCH` |
| 4 | 需求**可写**（`isRequirementWritable`） | `TASK_REQUIREMENT_READ_ONLY` |
| 5 | 数量 ≤ 20 | `TASK_REQUIREMENT_LIMIT_EXCEEDED` |

**响应**：

```json
{
  "code": "OK",
  "data": {
    "taskId": 12345,
    "version": 8,
    "requirementIds": [501, 502],
    "added": [502],
    "removed": [500]
  }
}
```

> **返回 `added` / `removed` 差集**：前端要提示「已关联 1 条、已解除 1 条」，
> 而**前端自己算差集需要维护「原集合」的副本**——那又是一个前端状态副本。
> **后端算好，前端只渲染**（与 `allowedActions` 同一原则）。

### 8.3 查询标签

```
GET /api/v1/tasks/{taskId}/labels
```

**响应**：`{ "items": [ { "id": 7, "code": "regression", "name": "回归", "color": "#FF0000" } ], "total": 1 }`

**数据来源**：`ProjectQueryFacade.labelsOf(tenantId, projectId)` + 在内存里按 `labelId` 过滤。

**解析不到的 `labelId`**（M06 已删除该标签）：

```json
{ "id": 8, "code": null, "name": null, "color": null, "deleted": true }
```

> **不静默丢弃**：静默丢弃会让「任务上挂着 3 个标签」变成「显示 2 个」，
> 而用户无法知道为什么。`deleted: true` 让前端显示「标签已删除」
> （`02-domain-model.md` §9.3 的取舍）。

### 8.4 整体替换标签

```
PUT /api/v1/tasks/{taskId}/labels
{ "version": 7, "labelIds": [7, 9] }
```

| 项 | 值 |
|---|---|
| 权限点 | `task:link:manage` |
| 校验 | 标签属于同项目（一次 `labelsOf` 比对）；数量 ≤ 10 |
| 响应 | 同 §8.2 的形状（`added` / `removed`） |

---

## 9. 工时

| # | 端点 | 权限点 | 说明 |
|---|---|---|---|
| 1 | `GET /api/v1/tasks/{taskId}/work-logs` | `task:view` | 列表 |
| 2 | `POST /api/v1/tasks/{taskId}/work-logs` | `task:worklog` | 登记 |
| 3 | `PATCH /api/v1/tasks/{taskId}/work-logs/{workLogId}` | `task:worklog` | 修改 |
| 4 | `DELETE /api/v1/tasks/{taskId}/work-logs/{workLogId}` | `task:worklog` | 删除（**高危**） |

### 9.1 登记工时

```json
POST /api/v1/tasks/{taskId}/work-logs
{
  "employeeId": 88,
  "workDate": "2026-09-23",
  "hours": 3.5,
  "note": "定位 Safari ITP 策略"
}
```

**约束**：

| 字段 | 约束 | 违反 |
|---|---|---|
| `employeeId` | 本租户在职员工（M02 校验） | `TASK_ASSIGNEE_NOT_FOUND` |
| `workDate` | **不晚于今天**（**应用层校验**，库层做不到——`03-database-design.md` §5.3） | `TASK_WORK_LOG_DATE_IN_FUTURE` |
| `hours` | `(0, 24]` | `TASK_WORK_LOG_HOURS_INVALID` |
| `note` | ≤ 500 | `TASK_WORK_LOG_NOTE_TOO_LONG` |

**响应**：`201` + 工时对象（含 `id` / `version`）。

> **`employeeId` 允许不是当前用户**：组长可以代记下属工时。**权限点是 `task:worklog`**
> （不是「只能记自己的」）——**这是刻意的**：代记是真实需求，
> 而「只能记自己的」会让每个组长都要有一个下属的账号。

### 9.2 列表响应

```json
{
  "code": "OK",
  "data": {
    "items": [
      { "id": 700, "employeeId": 88, "workDate": "2026-09-23",
        "hours": 3.5, "note": "定位 Safari ITP 策略",
        "createdAt": "2026-09-23T10:00:00Z", "version": 0 }
    ],
    "total": 4,
    "totalHours": 12.0
  }
}
```

> **`totalHours` 是服务端算的求和**（前端不需要自己加）。
> **它也是详情接口 `actualHours` 的来源**（`02-domain-model.md` §6.4：派生值不落列）。

> **`PATCH` 的响应必须带<u>递增后</u>的 `version`**（O-36 补充，2026-09-26）。
> 本节开头写的「写接口返回更新后的资源，消费者不必再读一次」只有在版本号正确时才成立：
> 若响应带旧 `version`，消费者拿它再改一次**必然 409**，而那个 409 会被误读成
> 「有人同时在改」。**递增只由领域对象负责，仓储不再自增**——
> 之前两处各自递增/不自增，结果库里的版本与响应里的版本不一致。

### 9.3 删除工时（**高危**）

`DELETE` + `confirmed` 必填。理由：**工时是 M13 报表的输入，删掉会让报表的数字变小且不可追溯**。

---

## 10. 变更记录与自定义字段

### 10.1 变更记录

```
GET /api/v1/tasks/{taskId}/change-logs
```

| 项 | 值 |
|---|---|
| 权限点 | `task:view` |

**查询参数**：`changeType`（可选）/ `pageNumber` / `pageSize`

**响应**：

```json
{
  "code": "OK",
  "data": {
    "items": [
      { "id": 5000, "changeType": "STATUS", "fieldName": null,
        "oldValue": "IN_PROGRESS", "newValue": "REVIEW",
        "operatorId": "88", "operatorEmployeeId": 88,
        "asRole": "MEMBER", "changedAt": "2026-09-24T08:30:00Z" },
      { "id": 4999, "changeType": "FIELD", "fieldName": "priority",
        "oldValue": "HIGH", "newValue": "URGENT",
        "operatorId": "88", "operatorEmployeeId": 88,
        "asRole": "MEMBER", "changedAt": "2026-09-23T02:00:00Z" }
    ],
    "total": 12,
    "pageNumber": 1,
    "pageSize": 20
  }
}
```

**排序固定** `changed_at DESC, id DESC`。

> **`oldValue` / `newValue` 的内容禁令**（`02-domain-model.md` §7.3）：
> **不含任务描述正文、评论正文、自定义字段值、`storageKey`**。
> **因此前端不能靠变更记录「还原历史版本」**——这是刻意的（长文本与敏感值不进变更记录）。

### 10.2 自定义字段

| # | 端点 | 权限点 |
|---|---|---|
| 1 | `GET /api/v1/tasks/{taskId}/custom-fields` | `task:view` |
| 2 | `PUT /api/v1/tasks/{taskId}/custom-fields` | `task:custom-field:manage` |

**读写都走 M04 的 Facade**（M08 **只编排，不存值**）：

```text
读：CustomFieldFacade.definitions(tenantId, "TASK")  +  CustomFieldFacade.values(...)
写：CustomFieldWriteFacade.replaceValues(tenantId, "TASK", taskId, values)   ← 整体替换
```

**`entityType` 的取值是 `"TASK"`**（不是 `"task"`）——与 M04 的既有约定一致
（`03-database-design.md` §13 Q13 会核对）。

**响应**：

```json
{
  "code": "OK",
  "data": {
    "items": [
      { "fieldCode": "severity", "name": "严重程度", "fieldType": "SELECT",
        "value": "P1", "options": [ { "code": "P1", "label": "P1" } ] }
    ],
    "total": 1
  }
}
```

**错误**：`TASK_CUSTOM_FIELD_INVALID`（**透传 M04 的校验结果**）

---

## 11. 明确不提供的接口

| # | 不提供 | 理由 |
|---|---|---|
| 1 | `DELETE /api/v1/tasks/{taskId}` | 任务被引用（M09/M13/变更记录/审计）；用 `cancel` 表达（§3.8） |
| 2 | `GET /api/v1/tasks/{taskId}/tasks`（子任务列表） | **用树接口**（§5.3）。子任务列表会让人以为子任务是独立资源 |
| 3 | `POST /api/v1/tasks/{taskId}/status`（带 `targetStatus`） | 状态机必须在后端；**一动作一端点**（§4） |
| 4 | `GET /api/v1/tasks/{taskId}/work-logs/summary`（工时汇总） | **M13 Report** 的职责（00-scope「不纳入」）。M08 只在列表里返回 `totalHours` |
| 5 | `GET /api/v1/tasks/{taskId}/test-cases` | **M09 反向**（M09 的 `test_case.task_id`） |
| 6 | `POST /api/v1/tasks/{taskId}/clone` | §18 未列 |
| 7 | `POST /api/v1/tasks/batch`（批量创建） | §18 未列；批量创建会让「每一条都要过六项层级校验」变成一次长事务 |
| 8 | `GET /api/v1/tasks/export`（导出） | §45 / M13 |
| 9 | 任何 `*/platform/*` 平台级接口 | M08 **不需要跨租户能力**（`01-module-design.md` §4.9；00-scope §四第 9 条的平台级先例是「若需要」） |
| 10 | 任务依赖（`blocked by`） | §18 未列（`01-module-design.md` §15.2） |
| 11 | 看板配置（列 / WIP 上限） | 视图配置归 M06（`01-module-design.md` §15.3） |
| 12 | 任务模板 | §18 未列（`01-module-design.md` §15.1） |

> **第 9 条值得展开**：M05 有 `/audit/platform/*`、M03 有 `/iam/platform/*`。
> M08 **没有**平台级需求——任务永远是租户内的。
> **不加「以防万一」的平台接口**：多一个跨租户入口就多一条越权路径。

---

## 12. 接口与权限对照（全量）

| # | 方法与路径 | 权限点 | 高危 | 二次确认 | 前置可见性 |
|---|---|---|---|---|---|
| 1 | `POST /api/v1/tasks` | `task:create` | 否 | 否 | 项目可见 + 可写 |
| 2 | `GET /api/v1/tasks` | `task:view` | 否 | 否 | 任务池（按可见项目集合） |
| 3 | `GET /api/v1/tasks/{taskId}` | `task:view` | 否 | 否 | 任务可见 |
| 4 | `PATCH /api/v1/tasks/{taskId}` | `task:update` | 否 | 否 | 任务可见 |
| 5 | `POST /api/v1/tasks/{taskId}/type` | `task:update` | **是** | **是** | 任务可见 |
| 6 | `PUT /api/v1/tasks/{taskId}/assignee` | `task:assign` | 否 | 否 | 任务可见 |
| 7 | `PUT /api/v1/tasks/{taskId}/parent` | `task:move` | **是** | **是** | 任务可见 |
| 8 | `POST /api/v1/tasks/{taskId}/start` | `task:update` | 否 | 否 | 任务可见 |
| 9 | `POST /api/v1/tasks/{taskId}/submit-review` | `task:update` | 否 | 否 | 任务可见 |
| 10 | `POST /api/v1/tasks/{taskId}/complete` | `task:update` | 否 | 否 | 任务可见 |
| 11 | `POST /api/v1/tasks/{taskId}/request-changes` | `task:update` | 否 | 否 | 任务可见 |
| 12 | `POST /api/v1/tasks/{taskId}/cancel` | `task:cancel` | **是** | **是** | 任务可见 |
| 13 | `POST /api/v1/tasks/{taskId}/reopen` | `task:reopen` | 否 | 否 | 任务可见 |
| 14 | `POST /api/v1/tasks/{taskId}/verify` | `task:verify` | 否 | 否 | 任务可见 + **四眼** |
| 15 | `GET /api/v1/projects/{projectId}/tasks` | `task:view` | 否 | 否 | 项目可见 |
| 16 | `GET /api/v1/projects/{projectId}/issues` | `task:view` | 否 | 否 | 项目可见 |
| 17 | `GET /api/v1/projects/{projectId}/tasks/tree` | `task:view` | 否 | 否 | 项目可见 |
| 18 | `GET /api/v1/projects/{projectId}/tasks/board` | `task:view` | 否 | 否 | 项目可见 |
| 19 | `GET /api/v1/tasks/{taskId}/comments` | `task:view` | 否 | 否 | 任务可见 |
| 20 | `POST /api/v1/tasks/{taskId}/comments` | `task:comment` | 否 | 否 | 任务可见 |
| 21 | `DELETE /api/v1/tasks/{taskId}/comments/{commentId}` | `task:comment:delete` | **是** | 否 | 任务可见 |
| 22 | `GET /api/v1/tasks/{taskId}/attachments` | `task:view` | 否 | 否 | 任务可见 |
| 23 | `POST /api/v1/tasks/{taskId}/attachments` | `task:attachment` | 否 | 否 | 任务可见 |
| 24 | `DELETE /api/v1/tasks/{taskId}/attachments/{attachmentId}` | `task:attachment:delete` | **是** | **是** | 任务可见 |
| 25 | `GET /api/v1/tasks/{taskId}/requirements` | `task:view` | 否 | 否 | 任务可见 |
| 26 | `PUT /api/v1/tasks/{taskId}/requirements` | `task:link:manage` | 否 | 否 | 任务可见 + 需求可写 |
| 27 | `GET /api/v1/tasks/{taskId}/labels` | `task:view` | 否 | 否 | 任务可见 |
| 28 | `PUT /api/v1/tasks/{taskId}/labels` | `task:link:manage` | 否 | 否 | 任务可见 |
| 29 | `GET /api/v1/tasks/{taskId}/work-logs` | `task:view` | 否 | 否 | 任务可见 |
| 30 | `POST /api/v1/tasks/{taskId}/work-logs` | `task:worklog` | 否 | 否 | 任务可见 |
| 31 | `PATCH /api/v1/tasks/{taskId}/work-logs/{workLogId}` | `task:worklog` | 否 | 否 | 任务可见 |
| 32 | `DELETE /api/v1/tasks/{taskId}/work-logs/{workLogId}` | `task:worklog` | **是** | **是** | 任务可见 |
| 33 | `GET /api/v1/tasks/{taskId}/change-logs` | `task:view` | 否 | 否 | 任务可见 |
| 34 | `GET /api/v1/tasks/{taskId}/custom-fields` | `task:view` | 否 | 否 | 任务可见 |
| 35 | `PUT /api/v1/tasks/{taskId}/custom-fields` | `task:custom-field:manage` | 否 | 否 | 任务可见 + 项目可写 |

**35 个端点**。**高危 6 个**（#5 / #7 / #12 / #21 / #24 / #32），其中**5 个要求二次确认**
（#21 删除评论是软删除，不要求）。

**每个权限点被几个端点用到**（**用于核对「有没有权限点没人用」**）：

| 权限点 | 端点数 |
|---|---|
| `task:view` | **15**（#2,3,15,16,17,18,19,22,25,27,29,33,34 + #1/#4 的详情响应不含） |
| `task:create` | 1 |
| `task:update` | 6（#4,5,8,9,10,11） |
| `task:assign` | 1 |
| `task:move` | 1 |
| `task:cancel` | 1 |
| `task:reopen` | 1 |
| `task:verify` | 1 |
| `task:comment` | 1 |
| `task:comment:delete` | 1 |
| `task:attachment` | 1 |
| `task:attachment:delete` | 1 |
| `task:link:manage` | 2 |
| `task:worklog` | 3 |
| `task:custom-field:manage` | 1 |

**15 个权限点，全部有端点使用**（**没有一个「定义了但没人用」**）。
`05-permission-matrix.md` §3.3 会列出**刻意不定义**的权限点。

---

## 13. 对外 Facade（`com.nexora.task.api`）

### 13.1 `TaskQueryFacade`

```java
public interface TaskQueryFacade {

    Optional<TaskSnapshot> findById(long tenantId, long taskId);

    List<TaskSnapshot> findAllByIds(long tenantId, Collection<Long> taskIds);

    /** 查某项目下的任务快照（供 M09 在项目内批量关联）。limit 必填且为正数。 */
    List<TaskSnapshot> findByProject(long tenantId, long projectId, String status, int limit);

    /** 任务是否可写（状态不是终态，且所属项目未归档）。供 M09 在写关联前快速判定。 */
    boolean isTaskWritable(long tenantId, long taskId);

    /** 查某需求关联的任务快照（供 M09 / M13 反查）。limit 必填且为正数。 */
    List<TaskSnapshot> findByRequirement(long tenantId, long requirementId, int limit);

    /** 查工时明细（供 M13 汇总）。时间范围必填。 */
    List<TaskWorkLogSnapshot> workLogsOf(long tenantId, long projectId,
                                         String fromDate, String toDate, int limit);

    /** 查项目下的任务数（供 M13 / 企业停用前的影响评估）。 */
    long countByProject(long tenantId, long projectId, String status);
}
```

**六条与 M06/M07 门面**逐字同源**的规则**：

1. **所有方法显式带 `tenantId`**，不提供「不带租户查全部」的重载
2. **不做可见性（数据范围）过滤**，也不做权限判定
3. **参数防御**：`tenantId` / `taskId` / `projectId` / `requirementId` 非正数、
   集合为空、`limit` 非正数 → 抛 `TaskApiErrorCode.API_DEPENDENCY_MISSING`
4. **`status` 是 `String` 而不是枚举**：调用方须处理未知值
5. **`isTaskWritable` 的三个边界**（**逐条照抄 M07 的 `isRequirementWritable`**）：
   - 任务不存在 → `false`（**与「存在但不可写」同一个值**，刻意不区分——否则门面变成
     可以用来枚举 id 空间的存在性探针）
   - **M06 不可用时 → `false`（fail-closed）**：拿不到项目归档状态就无法证明「可以写」
   - 「可写」的**两个条件必须一起满足**：状态不是终态（本模块的表）**且** 所属项目未归档（**M06** 的表）
6. **没有写方法**（与 M07 同源）：「跨模块写任务会让『谁有权改』散到别的模块里」。
   M09 / M13 / M19 需要联动时**订阅事件**（`06-event-contract.md`）

### 13.2 `TaskSnapshot`

```java
public record TaskSnapshot(
        long id,
        long tenantId,
        long projectId,          // M08 恒非空（01-module-design.md §4.3）
        String code,
        String title,
        String status,           // 7 个已知取值；调用方须处理未知值
        String taskType,         // 5 个已知取值
        Long parentId,
        Long assigneeEmployeeId,
        Long cycleId,
        String dueDate,
        String createdAt,
        String updatedAt) { }
```

**刻意不含的字段**（**逐条照抄 M07 的 `RequirementSnapshot` 的判断**）：

| 字段 | 为什么不含 |
|---|---|
| `description` | 长文本（20000）会让快照变成实体搬运 |
| 自定义字段取值 | 权威在 M04 |
| `cancelledReason` / `reopenReason` | 可能含对个人的评价 |
| **`path` / `depth`** | **物化路径是本模块的实现细节**。暴露它会让调用方开始依赖路径格式，从而把「本模块换一种树实现」变成跨模块破坏性变更。需要层级的一方用 `parentId` 自行组装 |
| 评论 / 附件 / 工时计数 | 派生数据会随调用时机漂移 |
| `labelIds` / `requirementIds` | 关联是**另一张表**；快照带集合会让它的查询变重。需要的一方用 `findByRequirement` 反查 |

**`status` 与 `taskType` 用 `String` 的理由**（M06-D61 / M07 同源）：
「M09 因为 M08 加了一个状态值而编译失败」是不必要的耦合。
**调用方必须自行处理未知值**——若用 `switch` 则要写 `default`，
并**选一个安全方向**（安全方向是「当作不可写」，见 `isTaskWritable`）。

### 13.3 `TaskWorkLogSnapshot`

```java
public record TaskWorkLogSnapshot(
        long id,
        long tenantId,
        long taskId,
        long projectId,
        long employeeId,
        String workDate,      // ISO-8601 date
        BigDecimal hours,     // numeric(5,2)
        String note) { }
```

**为什么 `hours` 是 `BigDecimal` 而不是 `String`**：M13 要**求和**，
用字符串会让每个调用方各自解析（而解析的舍入方式可能不同 → 两套汇总口径）。
**这是与 `TaskSnapshot` 的日期字段用 `String` 相反的选择**，理由见 `06-event-contract.md` §3.4：
**「简单类型」的目标是「调用方不需要引入额外约定」，而不是「一律用 String」**。
`BigDecimal` 是 JDK 类型，不引入约定；而 `LocalDate` 会让调用方关心时区。

### 13.4 `TaskApiErrorCode`

```java
public enum TaskApiErrorCode implements NexoraError {
    API_DEPENDENCY_MISSING("任务模块依赖不可用或参数非法", HttpStatus.SERVICE_UNAVAILABLE);
}
```

> **与 M06/M07 同源**：`TASK_API_DEPENDENCY_MISSING` 的 HTTP 状态是 **503**
> （依赖不可用），不是 400。**参数非法与依赖不可用共用它**——因为对调用方而言，
> 两者都是「你（调用方）现在拿不到结果」，而**区分它们需要调用方读日志**（不是读错误码）。

---

## 14. 待评审确认（D46 起）

| # | 事项 | 本稿的倾向 |
|---|---|---|
| **D46** | `Result.failure` 不带 `data` 导致乐观锁冲突 / 状态机拒绝时无法回传当前状态 | **✅ 2026-09-26 部分已解决**：O-16 落地后 `TASK_VERSION_CONFLICT` 的响应带 `{ version, status }`；`TASK_STATUS_TRANSITION_INVALID` 仍走独立读接口（回填是契约变更）。**M08 仍不为此新增读接口**（M07 曾新增，本稿不重复） |
| **D47** | 创建任务也返回完整详情（含 `allowedActions`） | 采用（§3.1） |
| **D48** | `TASK_NOT_FOUND` 合并「不存在」与「不可见」 | 采用（§2.3） |
| **D49** | `PUT /tasks/{taskId}/assignee` 用 `PUT` 而非 `PATCH`（区分「不改」与「设为 null」） | 采用（§3.6） |
| **D50** | 「改类型」独立成 `POST /tasks/{taskId}/type`（而非 `PATCH` 的一个字段） | 采用（§3.5） |
| **D51** | `POST /tasks/{taskId}/verify` 不要求二次确认（但要求四眼） | 采用 |
| **D52** | 看板返回**扁平列表** + `cycle` 信息，不返回「列」 | 采用（§5.4） |
| **D53** | 树视图**不分页**（受 `maxDepth` 限制） | 采用（§5.3） |
| **D54** | 关联需求 / 标签的替换接口返回 `added` / `removed` 差集 | 采用（§8.2） |
| **D55** | 标签解析失败返回 `{ id, deleted: true }` 而不是丢弃 | 采用（§8.3） |
| **D56** | 工时列表返回 `totalHours`；详情返回 `actualHours`（都是派生值） | 采用（§9.2） |
| **D57** | `TaskWorkLogSnapshot.hours` 用 `BigDecimal`（与 `TaskSnapshot` 的日期用 `String` 相反） | 采用（§13.3） |
| **D58** | `TaskQueryFacade` 加 `findByRequirement` 与 `workLogsOf` 两个方法（M07 未预留） | 采用（§13.1）；**M09/M13 交付前先交付这两个方法，避免它们直读表** |
| **D59** | 变更记录不提供「还原历史版本」能力 | 采用（§10.1） |
| **D60** | 35 个端点是否过多（M07 是 31 个） | 接受。多出的是「改类型」独立端点、`issues` 别名、看板、树、标签两个、工时四个 |
| **D61** | ~~`storageKey` 第一阶段由调用方传入（M19 未交付）~~ ✅ **2026-10-09 已由 M19 裁决并落地：服务端预分配**（`Nexora_Storage/01-module-design.md` D2）。登记时调 `StorageFacade.requireIssued(key, tenantId)`；`uploadStatus` 不再接受客户端报 `READY`（§7.1） | ~~接受；登记跨模块待办~~ → **已关闭** |
| **D62** | 全部 35 个端点的路径参数用描述性命名 | 采用（§1.10）；`09-test-plan.md` §4.4 加架构测试 |

---

## 15. 需查证事项

| # | 需查证 | 核对结论 |
|---|---|---|
| **Q1** | 分页响应字段名是 `items` 还是 `records`？ | ✅ **已核对（2026-09-26 更正）**。**这两个名字属于两个不同的类型**：<br>· `PageSlice<T>(List<T> items, long total, int pageNumber, int pageSize)` —— 是**应用层内部类型**（`core.common.pagination`），**不出现在接口响应上**；<br>· `PageResult<T>(List<T> records, long page, long pageSize, long total)` —— 是**上线类型**（`core.common.response`），M06/M07/M08 的列表接口都用它 → **上线字段是 `records`**。<br>⚠️ **本条原写「是 `items`（决策 D60）」是错的**——它拿内部类型的字段名回答了「线上字段名」这个问题。详见 §1.2 的重写与 M07 契约 §1.1/§14 的更正 |
| **Q2** | `Result.failure` 能否带 `data`？ | ✅ **已核对**。`Result.java` 第 133–137 行硬编码 `data = null`。**不能带** |
| **Q3** | 无降级时 `degradations` 是否序列化？ | ✅ **已核对**。`@JsonInclude(NON_EMPTY)`——**不序列化** |
| **Q4** | `CommandSupport.requireConfirmed` 的失败码？ | ✅ **已核对**。`ErrorCode.CONFIRMATION_REQUIRED`，消息为 `action + "属高危操作，需二次确认"` |
| **Q5** | `ProjectQueryFacade.projectRoleOf` 返回什么？ | ✅ **已核对**。`Optional<String>`；**治理者返回空**（Javadoc 原文：「本门面只回答『成员表里是什么』，不回答『他能做什么』」）→ 详情接口因此**必须同时返回 `governor`** |
| **Q6** | `ProjectQueryFacade.labelsOf` / `cyclesOf` 存在吗？ | ✅ **已核对**。两个方法都在（Javadoc 明写「供 M08」） |
| **Q7** | `RequirementQueryFacade.findByProject` / `isRequirementWritable` 存在吗？ | ✅ **已核对**。两个都在，Javadoc 明写「供 M08」；`isRequirementWritable` 的「M06 不可用时 fail-closed」也已核对 |
| **Q8** | `ModuleGuardInterceptor` 的构造签名？ | ✅ **已核对**。`ModuleGuardInterceptor(String moduleName, ModuleRegistry moduleRegistry)`；`isWriteRequest` 只放行 `GET`/`HEAD`/`OPTIONS`/`TRACE` |
| **Q9** | M04 的 `CustomFieldWriteFacade` 是否存在且为整体替换？ | ✅ **已核对**（M07 的事实基线已确认）。`replaceValues(tenantId, entityType, entityId, values)`——**整体替换而非增量** |
| **Q10** | `entityType` 用 `"TASK"` 还是 `"task"`？ | ⚠️ **需在编码前核对 M04 的既有取值**。M07 的 `02-domain-model.md` 提到 M04 的 `entityType`；本稿按 M06/M07 的**大写下划线风格**假设为 `"TASK"`，**编码前必须打开 `CustomFieldFacade` 的实现确认**。**登记为编码前的第一项检查** |
| **Q11** | 实施文档 §45 是否允许「树视图不分页」？ | ⚠️ **需核对 §45 原文**。本稿的判断是「树受 `maxDepth` 限制即可」，**若 §45 要求所有列表都分页，则需要改为按根分页**。登记为待评审（D53 的补充） |
| **Q12** | M07 的契约是否真的把 `{cid}` 改成了 `{commentId}`？ | ✅ **已核对**（M07 的 `04-api-contract.md` §14 记录了这处修正）。**M08 从第一稿就用描述性命名** |

> **2026-10-28 补齐实现**：上述第 6 条的「抛异常」分支此前**没有实现**——
> `SystemFacadeAdapter` 只判断了门面 Bean 是否存在，运行期调用失败会冒到全局处理器变成 500。
> 现按本表补齐：`dictionaryItems` / `replaceCustomFieldValues` 在
> `DataAccessException` 时抛 `TASK_API_DEPENDENCY_MISSING`（503）；
> `priorityLabel` / `customFieldDefinitions` / `customFieldValues` 降级为空。
> ⚠️ 只捕 `DataAccessException`：项目禁止 `catch RuntimeException`
> （`checkstyle:IllegalCatch`）；门面「字典类型不存在返回空列表」不算调用失败，
> 仍走「优先级不在字典中」的 400。
> 单测 `SystemFacadeAdapterErrorTranslationTest`（6 条），变异撤写路径翻译后 1 failure。

> **运行期失败的降级记录（2026-10-28 补）**：本节第 6 条的「读降级」此前只体现在返回值上，
> `degradations` 仍按 Bean 是否存在判定，前端拿不到提示。现接入 Core 的
> `DegradationCollector`（请求属性，非静态字段），`degradations()` 用 `merge(...)` 汇总。

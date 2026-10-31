# Nexora_Requirement API 契约

> 依据：实施文档 §17（M07 Requirement）、§44（API 规范）、§45（返回规范）、
> §13（权限命名）、§56（数据隔离）
> 上游：`Nexora_Requirement/01-module-design.md`（模块定位与决策）、`02-domain-model.md`（状态机与不变式）
> 同层：`Nexora_Project/04-api-contract.md`（M06 的 API 契约，本模块的格式与深度基准）
> 状态：设计稿

---

## 1. 通用约定

### 1.1 响应体（§45）

```json
{
  "code": "OK",
  "message": "成功",
  "data": { },
  "traceId": "a1b2c3d4",
  "degradations": []
}
```

由 Core 的 `Result<T>(String code, String message, T data, String traceId, List<Degradation> degradations)` 承载。
**`degradations` 在响应级而非分页级**（Core 的实现如此，M06 已确认）。

分页数据用 Core 的 `PageSlice<T>(List<T> items, long total, int pageNumber, int pageSize)`：

```json
{
  "code": "OK",
  "message": "成功",
  "data": {
    "items": [ ],
    "total": 137,
    "pageNumber": 1,
    "pageSize": 20
  },
  "traceId": "a1b2c3d4"
}
```

> **⚠️ 下面这段原判断方向搞反了，2026-09-26 更正。**
>
> 原写：「注意字段名是 `items` 而不是 `records`。§45 的示例用的是 `records`，
> 但 Core 的 `PageSlice` 用的是 `items`（M06 已确认并对齐）。既有代码优先于实施文档的示例。」
>
> **核实结果**：`PageSlice` **是应用层内部类型，不是上线类型**——
> 全仓库 `grep 'Result<PageSlice' backend/modules/` = **0 命中**，
> 而 `Result<PageResult` ≥ 6 命中（M06/M07/M08 一致）。
> 上线的是 `PageResult<T>(records, page, pageSize, total)`，**字段名就是 `records`**，
> 且**与 §45 的示例一致、也与前端 `api-client.ts` 一致**。
>
> 也就是说：**「既有代码优先于实施文档」这条判据本身没错，但当时比错了对象**——
> 把内部类型当成了既有契约。正确结论是 `records`（列表）与 `items`（嵌套集合）**并存**，
> 详见 M08 契约 §1.2 的对照表。

### 1.2 通用规则

| 项 | 约定 |
|---|---|
| URL 前缀 | `/api/v1/requirements/**`（§44 的 `/api/v1/{module}/...`；模块短名 `requirement`） |
| 项目内路径 | `/api/v1/projects/{projectId}/requirements/**`（**挂在项目的 URL 下，但由 M07 的控制器处理**，见 §1.4） |
| HTTP 方法 | `GET` 读、`POST` 创建/动作、`PATCH` 部分更新、`PUT` 整体替换（**仅自定义字段取值**）、`DELETE` 删除（**仅评论/附件/模板**，不删需求） |
| 分页参数 | `pageNumber`（从 1 开始）、`pageSize`（默认 20，上限 100） |
| 排序 | 由后端固定（不接受客户端传排序字段），理由见 §1.5 |
| 时间格式 | ISO-8601 字符串（`2026-09-20T10:15:30Z`）——**`ProjectSnapshot` 已确立的做法** |
| 日期格式 | ISO-8601 日期（`2026-12-31`） |
| `organizationId` | **本模块的接口不使用**（§1.3） |
| 幂等键 | **不提供**（§1.6） |
| 二次确认 | 高危动作要求 `{"confirmed": true}`（§2.6） |
| 模块禁用 | 写接口 503 `MODULE_DISABLED`；读接口放行（`01-module-design.md` §4.5.4） |

### 1.3 `organizationId` 在本模块接口里的角色：**没有角色**

M06 的 `04-api-contract.md` §1.4 列了 `organizationId` 的三种角色（路径参数 / 查询参数 / 实体属性）。
**M07 三种都没有**：

| 角色 | M06 | M07 | 原因 |
|---|---|---|---|
| 路径参数 | ❌ | ❌ | 需求不挂企业（`01-module-design.md` §5.1：**不存 `organization_id`**） |
| 查询参数 | ❌ | ❌ | 同上 |
| 实体属性 | ✅（`project.organization_id`） | ❌ | 同上 |
| **企业上下文** | **恒为 0** | **恒为 0** | 同一个 `OrganizationContextInterceptor` 的正则不匹配 `/api/v1/requirements/**`（`01-module-design.md` §4.5.1） |

**唯一的「企业维度」是隐式的**：用户的**数据范围**可能是 `ORGANIZATION`，
此时他的可见项目被限制在某些企业下，于是需求列表也相应被限制。
**这个映射由 M06 的 `ProjectVisibilityFacade` 完成，M07 看不到「企业」这个概念。**

> **这是 M07 的 API 比 M06 更简单的地方**：M06 需要在文档里解释「企业上下文的三种角色」
> 与「为什么企业级角色不生效」；M07 只需要说「本模块没有企业维度，它由项目可见性传递」。

### 1.4 为什么需求接口有一部分挂在 `/api/v1/projects/{projectId}/` 下

| 路径 | 归属 | 理由 |
|---|---|---|
| `/api/v1/projects/{projectId}/requirements` | **M07 的控制器**（`RequirementController`） | ① 前端是「项目详情页里的需求 Tab」，URL 与前端路由一致；② 「这个项目的需求」是**最自然的入口**，且它的可见性判定只需**一次**项目可见性检查（`01-module-design.md` §4.1.4） |
| `/api/v1/requirements` | M07 | 「需求池」——**跨项目**的列表（§4.1.4 的三种分支） |
| `/api/v1/requirements/{id}` | M07 | 单条需求的操作 |

**「M07 的控制器挂在 `/projects/` 下」是否破坏模块边界**：

| 论点 | 内容 |
|---|---|
| ❌ 反对 | `/projects/` 看起来是 M06 的路径空间 |
| ✅ **本稿** | **URL 空间 ≠ 模块边界**。M06 的 `ModuleGuardInterceptor` 只注册在 `/api/v1/projects/**` 上——**这会让 M07 的项目内需求接口受 `project` 模块的启停控制**（这是一个**必须说清**的副作用，见下） |
| **实施文档的依据** | §16 的 M06 页面清单里有「项目看板」「项目时间线」，而它们的数据在 M08；**实施文档自己就把不同模块的数据挂在项目路径下** |

**`ModuleGuardInterceptor` 的注册范围（**一个必须处理的细节**）**：

```java
// M06 的 ProjectWebConfiguration（真实代码）
registry.addInterceptor(new ModuleGuardInterceptor("project", moduleRegistry))
        .addPathPatterns("/api/v1/projects/**");
```

因此 `/api/v1/projects/12/requirements` **会先经过 `project` 模块的守卫**：

| 场景 | `project` 模块 | `requirement` 模块 | 请求结果 |
|---|---|---|---|
| 都启用 | ✅ | ✅ | 正常 |
| `project` 禁用、`requirement` 启用 | ❌ | ✅ | **写接口 503 `MODULE_DISABLED`（由 project 的守卫拒绝）**，读接口放行 |
| `project` 启用、`requirement` 禁用 | ✅ | ❌ | 写接口 503（由 requirement 的守卫拒绝），读放行 |

**这个行为的语义是正确的**：「项目被禁用了，你当然不能在项目里建需求」。
**但必须在文档里写明**，否则会有人以为是 Bug（「我明明启用了 requirement 模块」）。

**M07 侧的守卫注册**：

```java
// RequirementWebConfiguration
registry.addInterceptor(new ModuleGuardInterceptor("requirement", moduleRegistry))
        .addPathPatterns("/api/v1/requirements/**")
        .addPathPatterns("/api/v1/projects/*/requirements/**");   // ← 项目内的需求接口
```

> **两条路径都要注册**，否则 `/api/v1/projects/12/requirements` 在 `requirement` 模块禁用时
> **不会被拒绝**——而这是一个**静默的模块守卫失效**（`09-test-plan.md` §4.2 用测试兜住）。
> 记为决策 D61。

### 1.5 为什么不接受客户端传排序字段

| 方案 | 问题 |
|---|---|
| 接受 `sort=title,asc` | 需要**白名单**（否则可对未索引列排序 → 慢查询；且可能通过排序顺序**推断**出不可见数据的存在）。白名单本身是又一处需要维护的配置 |
| **本稿：后端固定排序** | 需求列表 `updated_at DESC`；树视图 `path ASC`；评论 `created_at ASC`；变更记录 `changed_at DESC` |

**「为什么不让客户端排序」的深层理由**：本模块的列表查询**带可见性条件**
（`OR` 三分支 + `IN` 列表）。客户端排序会让 `ORDER BY` 的列与索引不匹配，
从而让「可见性过滤 + 排序 + 分页」的组合退化为**全量扫描 + 排序**。
**这是性能与安全同时受影响的一处**。

> **若评审要求支持排序**：只能支持**已建索引的列**（`updated_at` / `created_at` / `due_date` / `priority`），
> 且必须显式白名单。记为决策 D62。

### 1.6 为什么不提供幂等键

与 M06 同一理由（M06 `04-api-contract.md` §1.5）：

| 论点 | 内容 |
|---|---|
| 需求创建**不是**「重试代价高」的操作 | 重复创建一条需求的影响是「多了一条待取消的需求」，用户可以自己取消（`CANCELLED` 是终态但**可以从 `DRAFT` 取消**） |
| 幂等键需要**存储 + 过期 + 清理** | 是平台级基础设施（应放 Core），而不是单个模块的职责 |
| **唯一有幂等诉求的场景** | 「从模板批量创建」——但本稿**不提供批量创建接口**（§11） |

> **若将来提供批量创建**，幂等键应作为 **Core 的能力**统一提供（与 M06 的结论一致）。

### 1.7 降级响应的形状（**本模块的重要差异点**）

M06 的降级来自「M02/M03/M04 不可用」。**M07 多了一处 M06 自己的降级**：

```json
{
  "code": "OK",
  "message": "成功",
  "data": {
    "items": [ ],
    "total": 42,
    "pageNumber": 1,
    "pageSize": 20
  },
  "traceId": "a1b2c3d4",
  "degradations": [
    {
      "dependency": "project",
      "impact": "VISIBLE_SCOPE_TRUNCATED",
      "hint": "可见项目过多，已按「与我相关」过滤，列表可能不完整。请按项目筛选查看完整需求。"
    }
  ]
}
```

| `dependency` | `impact`（稳定常量） | 触发条件 | 前端表现 |
|---|---|---|---|
| `project` | `VISIBLE_SCOPE_TRUNCATED` | `visibleProjects(...).truncated = true`（`01-module-design.md` §4.1.4） | 列表上方黄色提示条 + 「按项目筛选」按钮 |
| `requirement` | `TREE_TRUNCATED` | 需求树节点数超 `requirement.tree.node-limit`（响应收窄为只返回顶层，O-67） | 中性提示条：**「只返回顶层，请逐层展开」**（**没有**「按项目筛选」按钮——本页已在一个项目内） |
| `project` | `DEPENDENCY_UNAVAILABLE` | M06 的 Facade 抛异常 / Bean 不存在 | 列表为空 + 红色提示条（「需求列表暂时不可用」） |
| `organization` | `DEPENDENCY_UNAVAILABLE` | M02 不可用 | 负责人显示为 `#<员工id>` + 提示条 |
| `system` | `DEPENDENCY_UNAVAILABLE` | M04 不可用 | 优先级显示原始 code、自定义字段区不渲染 + 提示条 |
| `iam` | `DEPENDENCY_UNAVAILABLE` | M03 不可用 | **不放行**（§1.7.1） |

#### 1.7.1 M03 不可用时**不降级**（**唯一一个没有降级的依赖**）

| 依赖 | 不可用时 |
|---|---|
| M02 | 降级（显示 `#<id>`） |
| M04 | 降级（不渲染自定义字段区） |
| **M03** | **拒绝所有需要权限的操作**（`UNAUTHORIZED`） |

**理由**：M03 提供的是**权限判定**与**用户身份**。若它不可用：
① 无法判定「能不能做」→ **不能放行**（失败方向必须指向更严）；
② 无法确定「当前用户是谁」→ 连 `created_by` 都写不对。

**这与 M06 的结论一致**（M06 `01-module-design.md` §4.6.3 的 M03 行）。

#### 1.7.2 写接口的降级：**一律失败，不降级**

| 依赖 | 写操作时不可用 | 错误码 | HTTP |
|---|---|---|---|
| M06 | 拿不到项目归属 / 可见性 | `REQUIREMENT_PROJECT_UNAVAILABLE` | 503 |
| M02 | 拿不到员工在职状态（校验负责人） | `REQUIREMENT_ORGANIZATION_UNAVAILABLE` | 503 |
| M03 | 无法判定权限 | `UNAUTHORIZED` | 401/403 |
| M04 | 拿不到字典 / 自定义字段定义 | `REQUIREMENT_DICTIONARY_UNAVAILABLE` / `REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE` | 503 |

> **「调用失败」的确切含义（2026-10-28 补齐实现）**：指门面**抛出**数据访问类异常
> （`DataAccessException` 及其子类，如连接中断、库不可用）。
> ⚠️ 门面约定「字典类型不存在返回空列表」，那是**租户没配**，必须继续走
> 400「优先级不在字典中」——若把它也翻译成 503，用户会被告知「服务不可用」，
> 而实际是值填错了。
> ⚠️ 业务异常（`NexoraException`，400/409 类）与编程错误**原样上抛**：
> 项目禁止 `catch RuntimeException`（`checkstyle:IllegalCatch`，§51），
> 也不应把「值填错了」包装成「依赖挂了」。
> 实现见 `SystemFacadeAdapter`；写路径用 `requireCustomFieldDefinitions`（失败即 503），
> 读路径用 `customFieldDefinitions` / `customFieldValues` / `dictionaryLabel`（降级为空）。

> **M06 的实现补齐（2026-10-28）**：`ProjectFacadeAdapter` 此前**只判断 Bean 是否存在**，
> 没有捕获任何 `DataAccessException`——运行期故障时写路径冒成 **500**、读路径不产生
> `degradations`。现在按上表补齐：
>
> | 方法族 | 调用失败时 |
> |---|---|
> | `requireVisibleProject` / `requireWritableProject` | `REQUIREMENT_PROJECT_UNAVAILABLE`（503），保留 cause |
> | `visibleProjects` | 降级为 `none()`（**不是** `all()`）+ impact `VISIBLE_SCOPE_UNAVAILABLE` |
> | `findProjectQuietly` / `projectNames` / `isProjectWritable` | 降级为空 / `false` + impact `PROJECT_READ_FAILED` |
> | `projectRoleOf` | 降级为空 + impact `PROJECT_ROLE_READ_FAILED`（详情 `myRole` 为空、按钮消失） |
> | **`isProjectVisible`** | **抛 503**（不返回 `false`）——它是读路径里的**判定**入口，调用方把 `false` 翻成 404 |
>
> ⚠️ **三类读降级必须用不同 impact**：降级按 `dependency + impact` 去重，
> 共用同一个会让提示内容取决于调用顺序。
> ⚠️ **`isProjectVisible` 的例外**：返回 `false` 等于告诉用户「这个项目不存在」，
> 而真相是模块挂了——与「员工不存在 ≠ 组织模块故障」同一条判据。


> **唯一例外**：**更新需求基本信息时 M02 不可用 → 放行**（跳过「负责人在职校验」）。
> 理由：「M02 挂了」不该阻止「改需求标题」——在职校验是**增强**，不是**核心**。
> 但 `ownerEmployeeId` **本身**的变更仍要求 M02 可用（那是**核心**：不能把一个需求指派给
> 一个无法验证是否在职的人）。记为决策 D63。

#### 1.7.3 D63 的「放行」到哪为止：**项目角色解析是另一条硬依赖**（2026-10-28 补）

> **这条边界曾被实现搞错，实测已修**：写路径的项目角色要先由「当前用户 → 员工标识」
> 解析（M02 的 `findEmployeeByUserId`），再问 M06「这个员工在项目里是什么角色」。
> 该解析原先走**读路径**方法，M02 故障时降级为空 → 角色退化为 `NONE` →
> 抛 `REQUIREMENT_PROJECT_ROLE_INSUFFICIENT`（**403**）。
>
> 于是 D63 的「放行」**只对治理者成立**：非治理者连「改标题」都会收到 403，
> 而 403 的语义是「你没有权限，去找管理员加角色」——把一次依赖故障
> 说成了权限问题。**契约要求的是 503。**

| 场景（写操作） | 角色来源 | M02 运行期故障时 |
|---|---|---|
| 治理者（数据范围 `ALL`） | 不需要项目角色（恒通过） | **放行**（不引入依赖） |
| 无项目草稿 | `created_by` 与当前账号标识比对 | **放行**（角色不需要员工标识） |
| 项目内需求 | M02 解析员工 → M06 查角色 | **`REQUIREMENT_ORGANIZATION_UNAVAILABLE`（503）** |
| 项目内需求，员工**无档案**（门面返回空） | 同上，但答案确实为空 | **403**（不是模块故障，是「确实不是成员」） |
| **创建需求（记录 `created_by_employee_id`）** | M02 解析当前用户的员工标识 | **503**（见下） |

> **创建为什么也要 503（2026-10-28 补）**：`created_by_employee_id` 是四眼原则的比对基准。
> 它写成 `null` 会让 `RequirementReviewPolicy` 对该需求**永久放行**
> （`01-module-design.md` §4.3.4 的放行只用于「创建者没有员工档案」）。
> 因此**不能**在依赖故障时静默写 `null`——一次抖动会留下一条**永远可自批**的需求，
> 且无任何报错。**门面返回空 `Optional`（确实没有员工档案）仍照常创建**，那是文档写明的可空场景。


> **判据**：只有门面**抛出**才算「模块不可用」；返回空 `Optional` 是**有效答案**。
> 实现收在 `RequirementAccessGuard#requireActorOf` / `#requireActorOfProject`
> （写路径）与 `#actorOf` / `#actorOfProject`（读路径：审计、展示）两族，
> **写路径不得调用读路径那两族**。

#### 1.7.4 前端侧的通道：9 个 `impact`、18 个端点（2026-11-01 核对）

**后端实发的 `impact` 共 9 个**（`grep 'IMPACT_[A-Z_]* = "'` 实测）：

| `impact` | 谁发的 | 界面后果 |
|---|---|---|
| `VISIBLE_SCOPE_TRUNCATED` | 可见项目过多（M06 决策） | 中性 + **「按项目筛选」按钮** |
| `TREE_TRUNCATED` | 需求树节点数超限（O-67，`dependency = requirement`） | 中性：**「只返回顶层，请逐层展开」**（无按钮） |
| `DEPENDENCY_UNAVAILABLE` | Bean **缺失**（`project` / `organization` / `system`） | `project` 走**错误级**；其余中性 |
| `VISIBLE_SCOPE_UNAVAILABLE` | `visibleProjects` 抛异常 | 列表可能不完整（**不是「没有需求」**） |
| `PROJECT_READ_FAILED` | 项目名 / 项目信息读失败 | 中性：退回「项目 #12」 |
| `PROJECT_ROLE_READ_FAILED` | 项目角色读失败 | 中性：可操作范围偏保守 |
| `EMPLOYEE_READ_FAILED` | 姓名读失败 | 中性：退回「员工 #88」 |
| `PRIORITY_LABEL_READ_FAILED` | 优先级字典读失败 | 中性：显示原始编码 |
| `CUSTOM_FIELD_READ_FAILED` | 自定义字段读失败 | 中性：该区域暂不渲染 |

**前端 `DEGRADATION_IMPACTS` 此前只有 2 个**（`VISIBLE_SCOPE_TRUNCATED` /
`DEPENDENCY_UNAVAILABLE`），其余 6 个全部落到兜底分支：

> 依赖「project」发生了降级（影响标识 PROJECT_READ_FAILED），含义请咨询管理员。

**不报错、不崩溃，只是把内部标识甩给用户** —— 而 `describeDegradations`
当时**一条测试都没有**，所以一直没人发现。2026-10-31 补到 8 个并逐条钉住
（`it.each` + 两条元断言：8 条互不相同、且没有一条是兜底）；2026-11-01 因 O-67 增到 **9 个**。

**带 `degradations` 的端点共 18 个**，前端的处理分两类：

| 类别 | 端点 | 前端 | 提示条 |
|---|---|---|---|
| **页面级读**（5） | `GET /requirements`、`/requirements/{id}`、`/projects/{id}/requirements`、`/projects/{id}/requirements/tree`、`/requirement-templates` | `api.getEnvelope` | ✅ 各自的页面 |
| **子资源**（4） | `GET /requirements/{id}/comments`、`/attachments`、`/change-logs`、`/custom-fields` | `api.get`（**刻意**） | 不单独提示 |
| **流转写**（8） | `POST /requirements/{id}/{submit,start-review,resubmit,approve,reject,start,complete,reopen}` | `api.post` | 不提示 |
| **未消费**（1） | `GET /requirement-templates/{id}` | 前端没有这个方法 | — |

**为什么子资源与流转不接**：它们的降级与**详情同源** —— 都来自同一个
`RequirementAccessGuard#degradations()`（`project` + `organization` + `system`
三个适配器），而详情页已经渲染过一条提示。同一页最多一条降级提示，
否则用户会以为出了好几件事（与 M08 把 `change-logs` 留在 `api.get`、
M06 把 `members` 留在 `api.get` 是同一条判断）。

> **★ 「18 个端点 vs 5 个 `getEnvelope`」不是 13 个缺口。**
>
> 早期把这两个数字相减，记成「M07 后端 17 / 前端 7，需要一轮」。核对后
> **一个都不缺**：13 个未接的端点里，12 个是详情页的子资源或流转（同源），
> 1 个前端根本没调用。**端点数不等于缺口数** —— 判据是
> 「这个端点的降级会不会带来页面上**还没有**的信息」。
>
> 这与第 149 轮 M09 的审计教训是同一条：那次用「后端带降级的端点数 vs
> 前端 `getEnvelope` 调用数」比大小，报出 25 处假 GAP。

#### 1.7.5 两个「截断」来源：2026-10-31 补线、2026-11-01 拆开（O-67）

上表第 1 行写的是「可见项目过多（M06 决策）」。这句话在 **2026-10-31 之前不完整**
（`truncatedDegradation()` 唯一调用点的条件其实是「需求树节点数超限」），
在 **2026-11-01 之前**则变成「两个来源共用同一个 `impact`」—— 下面这张表说明
为什么它们**必须**是两个 `impact`：

| 来源 | 条件 | 用户的下一步动作 | `impact` |
|---|---|---|---|
| `RequirementAccessGuard#listVisibility()` | `VisibleProjects.truncated()`（**可见项目过多**，列表收窄为「与我相关」） | **用「项目」筛选器指定一个项目** | `VISIBLE_SCOPE_TRUNCATED` |
| `RequirementHierarchyQueryService#treeDegradations` | `RequirementTreeView.truncated()`（**节点数超上限**，只返回顶层） | **逐层展开**（本页已在一个项目内） | `TREE_TRUNCATED`（O-67 新增） |

⚠️ **共用一个 `impact` 的后果**：需求树页面会显示「你可见的项目过多，本次列表已收窄为
「与我相关的需求」」—— **一件没有发生的事**，而且「按项目筛选」在该页面没有指涉对象
（它本来就在一个项目里）。这与第 153 轮 M09 的判据同源：
**对用户说一件没发生的事，比没有提示更糟。**

**修前**：需求池列表（`GET /requirements`）在可见项目超限时**静默**只返回
「与我相关的需求」，`degradations` 里什么都没有 —— 短列表与「系统里只有这些需求」
在界面上完全一样（与 M08 / M09 修前同型）。

**修法**：`RequirementQueryService#list` 改用 `guard.listVisibility()`；
`projectRequirements`（项目内列表）与详情继续用 `visibility()` ——
它们由 URL 指定项目，契约明确「不受 `visible-project.limit` 影响」，
在那里挂「本次列表只覆盖一部分」就是假话。
`RequirementTruncatedScopeDegradationTest` 用 4 条用例把两侧都钉住
（截断必报 / 未截断不报 / 治理者不报 / **项目内路径不报**）；
`RequirementTreeTruncationDegradationTest`（4 条）钉住树的那个 `impact`
—— 其中一条是**成对断言**：`TREE_TRUNCATED != VISIBLE_SCOPE_TRUNCATED`，
只断言「树发 TREE_TRUNCATED」会在两个常量恰好同值时假绿。

> ⚠️ **仍然未解决的是「两个来源共用一个 `impact`」**：`hint` 与前端文案
> 都只说「可见项目过多 / 已收窄为「与我相关的需求」」⇒ 在**树节点超限**的场景下
> 那句话是假的（那时并没有「与我相关」的收窄）。已登记 **O-67**（三个方案待拍板），
> 本轮**不擅自**拆 `impact` —— 那会同时改动契约、前端常量与守卫快照。

---

## 2. 错误码（`RequirementErrorCode`）

### 2.1 定义位置与形态

```java
package com.nexora.requirement.domain;

public enum RequirementErrorCode implements NexoraError {
    REQUIREMENT_NOT_FOUND("REQUIREMENT_NOT_FOUND", "需求不存在或你没有访问权限",
            HttpStatus.NOT_FOUND),
    ...
}
```

**定义在本模块**（不堆进 Core），与 M01–M06 一致。

### 2.2 全量清单

| 错误码 | HTTP | 说明 | 触发场景 |
|---|---:|---|---|
| `REQUIREMENT_NOT_FOUND` | 404 | 需求不存在**或不可见** | 详情/写操作；**不区分两种情况**（不泄露存在性，与 M06 的 D58 同构） |
| `REQUIREMENT_PROJECT_NOT_FOUND` | 404 | 项目不存在**或不可见** | 项目内需求列表 |
| `REQUIREMENT_PROJECT_REQUIRED` | 409 | 提交前必须关联项目 | `submit` / `resubmit` 时 `projectId` 为空（`02-domain-model.md` §3.2） |
| `REQUIREMENT_PROJECT_ARCHIVED` | 409 | 项目已归档，不能写需求 | M06 的 `isProjectWritable` 返回 false |
| `REQUIREMENT_PROJECT_ROLE_INSUFFICIENT` | 403 | 项目角色不足 | 需要 `≥ MEMBER` 但实际是 `VIEWER` 或非成员（且不是治理者） |
| `REQUIREMENT_STATUS_TRANSITION_INVALID` | 409 | 状态流转非法 | 不在 `02-domain-model.md` §3.2 的流转表里 |
| `REQUIREMENT_SELF_REVIEW_FORBIDDEN` | 403 | 不能评审自己创建的需求 | 四眼原则（`02-domain-model.md` §3.4） |
| `REQUIREMENT_CHILDREN_NOT_DONE` | 409 | 还有子需求未完成或未取消 | `complete` 父需求时（`02-domain-model.md` §8.2） |
| `REQUIREMENT_HIERARCHY_SELF_PARENT` | 409 | 不能把需求移到自己下面 | 移动时 `newParentId == selfId` |
| `REQUIREMENT_HIERARCHY_CYCLE` | 409 | 会形成环 | 新父在自己的子树内（`02-domain-model.md` §8.2 ②） |
| `REQUIREMENT_HIERARCHY_CROSS_PROJECT` | 409 | 子需求必须与父同项目 | 跨项目移动（`01-module-design.md` §14 D5） |
| `REQUIREMENT_TREE_DEPTH_EXCEEDED` | 409 | 树深超过上限 | `newDepth` 或「移动后子树最深层」超限（`02-domain-model.md` §8.2 ③④） |
| `REQUIREMENT_CHILDREN_LIMIT_EXCEEDED` | 409 | 子需求数已达上限 | 配置项 `requirement.children.max-count` |
| `REQUIREMENT_CODE_INVALID` | 400 | 需求编码格式非法 | 值对象构造失败 |
| `REQUIREMENT_TITLE_INVALID` | 400 | 标题非法 | 空白或超长 |
| `REQUIREMENT_PATH_INVALID` | 500 | 物化路径格式非法 | **内部错误**（路径由后端生成，用户无法触发） |
| `REQUIREMENT_PRIORITY_INVALID` | 400 | 优先级不在字典中 | `RequirementPriorityValidator`（`02-domain-model.md` §9.6） |
| `REQUIREMENT_REJECT_REASON_REQUIRED` | 400 | 驳回必须填写理由 | `reject` 时 `rejectReason` 为空 |
| `REQUIREMENT_CANCEL_REASON_REQUIRED` | 400 | 取消必须填写理由 | `cancel` 时 `cancelReason` 为空 |
| `REQUIREMENT_CONCURRENT_MODIFICATION` | 409 | 并发修改冲突 | 乐观锁 `version` 不匹配 |
| `REQUIREMENT_COMMENT_NOT_FOUND` | 404 | 评论不存在 | |
| `REQUIREMENT_COMMENT_DELETED` | 409 | 评论已删除 | 对已软删除的评论再次操作 |
| `REQUIREMENT_ATTACHMENT_NOT_FOUND` | 404 | 附件不存在 | |
| `REQUIREMENT_ATTACHMENT_LIMIT_EXCEEDED` | 409 | 附件数已达上限 | 配置项 `requirement.attachment.max-count` |
| `REQUIREMENT_ATTACHMENT_SIZE_EXCEEDED` | 400 | 附件超过大小上限 | 配置项 `requirement.attachment.max-size-bytes` |
| `REQUIREMENT_TEMPLATE_NOT_FOUND` | 404 | 模板不存在或已停用 | |
| `REQUIREMENT_TEMPLATE_NAME_CONFLICT` | 409 | 模板名已存在 | 部分唯一索引冲突（`03-database-design.md` §5.1） |
| `REQUIREMENT_TEMPLATE_DEFAULT_INVALID` | 409 | 模板的默认值已失效 | 从模板创建时，某个自定义字段的默认值不合法（`03-database-design.md` §5.3） |
| `REQUIREMENT_CUSTOM_FIELD_UNKNOWN` | 400 | 自定义字段 id 不存在 | M04 的定义里没有这个字段 |
| `REQUIREMENT_CUSTOM_FIELD_REQUIRED` | 400 | 必填的自定义字段未提供 | |
| `REQUIREMENT_CUSTOM_FIELD_TYPE_INVALID` | 400 | 自定义字段取值类型非法 | |
| `REQUIREMENT_CUSTOM_FIELD_REFERENCE_INVALID` | 400 | 自定义字段的引用无效 | `user` / `department` 引用不存在 |
| `REQUIREMENT_CUSTOM_FIELD_SENSITIVE` | 400 | 自定义字段疑似包含凭据 | 敏感值形态检测（§57） |
| `REQUIREMENT_DATA_SCOPE_UNSUPPORTED` | 403 | 数据范围类型不受支持 | **当前不可达**（M03 已把 `CUSTOM` 折叠为 `SELF`）；保留作防御 |
| `REQUIREMENT_PROJECT_UNAVAILABLE` | 503 | 项目模块不可用 | M06 的 Facade 调用失败 |
| `REQUIREMENT_ORGANIZATION_UNAVAILABLE` | 503 | 组织模块不可用 | M02 的 Facade 调用失败 |
| `REQUIREMENT_DICTIONARY_UNAVAILABLE` | 503 | 字典服务不可用 | M04 的 `DictionaryFacade` 调用失败 |
| `REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE` | 503 | 自定义字段服务不可用 | M04 的 `CustomFieldFacade` 调用失败 |

### 2.3 `api` 层的错误码（**与 domain 层分开**）

```java
package com.nexora.requirement.api;

/** api 层可抛的错误码（沿用 M05/M06 的做法：api 层的错误码与 domain 层分开）。 */
public enum RequirementApiErrorCode implements NexoraError {
    API_DEPENDENCY_MISSING("REQUIREMENT_API_DEPENDENCY_MISSING",
            "调用参数非法（tenantId / requirementId 必须为正数，集合参数不可为空）",
            HttpStatus.INTERNAL_SERVER_ERROR);
}
```

| 项 | 说明 |
|---|---|
| 为什么与 domain 分开 | **domain 的错误码是给用户看的**（HTTP 4xx/5xx + 可读的 message）；**api 的错误码是给调用方开发者看的**（参数写错了，是**编程错误**，500 合适） |
| 与 M06 一致 | `ProjectApiErrorCode` 只有一个 `API_DEPENDENCY_MISSING`，M07 照抄 |
| **参数防御的语义** | 「参数写错了」**不能**当作「0 / 空结果」——否则调用方会把「我传错了」看成「这个需求没有子需求」，而这类问题**不会有人报障**（M06 的 `ProjectQueryFacade` Javadoc 原文） |

---

## 3. 需求（主体）

### 3.1 创建需求

```
POST /api/v1/requirements
权限：requirement:create
```

**请求**：

```json
{
  "projectId": 12,
  "title": "支持按企业导出需求报表",
  "description": "## 背景\n\n客户要求……",
  "requirementType": "STORY",
  "priority": "HIGH",
  "parentId": null,
  "ownerEmployeeId": 88,
  "dueDate": "2026-12-31",
  "customFields": { "12": "值", "15": "2026-12-31" },
  "templateId": null
}
```

| 字段 | 必填 | 约束 |
|---|:---:|---|
| `projectId` | ❌ | 可空（`DRAFT` 时允许无项目）；若提供，必须可见 + 未归档 |
| `title` | ✅ | 1–256 字符，非空白 |
| `description` | ❌ | ≤ 20000 字符（Markdown 纯文本） |
| `requirementType` | ❌ | 默认 `STORY` |
| `priority` | ❌ | 必须存在于 M04 的 `PRIORITY` 字典 |
| `parentId` | ❌ | 若提供，父必须可见 + 同项目（若两者都有项目） |
| `ownerEmployeeId` | ❌ | 若提供，员工必须存在且在职（M02） |
| `dueDate` | ❌ | `date`；**允许早于今天**（`02-domain-model.md` §2.10） |
| `customFields` | ❌ | `{定义id: 值}`；走 `RequirementCustomFieldValidator` |
| `templateId` | ❌ | 若提供，模板必须可见 + 启用；**请求里显式给的字段优先**（`01-module-design.md` §4.4.1） |

**响应 `201`**：

```json
{
  "code": "OK",
  "message": "成功",
  "data": {
    "id": 456,
    "code": "REQ000042",
    "title": "支持按企业导出需求报表",
    "status": "DRAFT",
    "requirementType": "STORY",
    "priority": "HIGH",
    "projectId": 12,
    "parentId": null,
    "path": "/456/",
    "depth": 0,
    "ownerEmployeeId": 88,
    "dueDate": "2026-12-31",
    "allowedActions": ["submit", "cancel"],
    "myRole": "MEMBER",
    "version": 0,
    "createdAt": "2026-09-20T10:15:30Z"
  },
  "traceId": "a1b2c3d4"
}
```

> ⚠️ **`version` 是本响应必须给出的字段（2026-10-24 补，O-56）**：
> 本响应给了 `allowedActions`（新建草稿只允许 `submit` / `cancel`），
> 而 `POST /requirements/{id}/transitions` 的 `version` 是**必填**。
> 少了它，前端在「创建后立刻流转」时只能**再 GET 一次详情**拿版本号。
> 🚫 **不要**把「创建后需再读一次详情拿 `version`」当契约 —— 本模块的创建响应
> 与 M08 的 `POST /tasks`（直接返回含 `version` 的完整详情）应对同一件事给出同一答案。

**「请求里显式给的字段优先」的实现**：用**独立的 DTO**（`CreateRequirementFromTemplateRequest`），
字段名带 `override` 语义，而不是用 `Optional` 包装（`01-module-design.md` §4.4.1）。

**错误**：

| 场景 | 错误码 | HTTP |
|---|---|---|
| 项目不可见 / 不存在 | `REQUIREMENT_PROJECT_NOT_FOUND` | 404 |
| 项目已归档 | `REQUIREMENT_PROJECT_ARCHIVED` | 409 |
| 项目角色不足（`VIEWER`） | `REQUIREMENT_PROJECT_ROLE_INSUFFICIENT` | 403 |
| 父需求不可见 / 跨项目 | `REQUIREMENT_NOT_FOUND` / `REQUIREMENT_HIERARCHY_CROSS_PROJECT` | 404 / 409 |
| 优先级不在字典 | `REQUIREMENT_PRIORITY_INVALID` | 400 |
| 自定义字段非法 | `REQUIREMENT_CUSTOM_FIELD_*` | 400 |
| M06 不可用 | `REQUIREMENT_PROJECT_UNAVAILABLE` | 503 |

### 3.2 需求池列表（**跨项目**）

```
GET /api/v1/requirements
权限：requirement:view
```

**查询参数**：

| 参数 | 说明 |
|---|---|
| `status` | 状态筛选（可多值，逗号分隔） |
| `requirementType` | 类型筛选（可多值） |
| `priority` | 优先级筛选（可多值） |
| `ownerEmployeeId` | 负责人筛选 |
| `projectId` | **项目筛选**（若提供，等价于走项目内列表） |
| `keyword` | 关键字（匹配 `title`，`ILIKE '%kw%'`） |
| `dueBefore` / `dueAfter` | 截止日期区间 |
| `mine` | `true` 时只返回「我负责的 + 我提的」（**降级路径的手动版本**） |
| `pageNumber` / `pageSize` | 分页 |

**响应**：`PageSlice<RequirementSummary>`，可能带 `degradations`（§1.7）。

**`RequirementSummary` 的字段**（**刻意比详情少**）：

```json
{
  "id": 456,
  "code": "REQ000042",
  "title": "支持按企业导出需求报表",
  "status": "SUBMITTED",
  "requirementType": "STORY",
  "priority": "HIGH",
  "projectId": 12,
  "projectName": "Nexora 平台",
  "ownerEmployeeId": 88,
  "ownerName": "张三",
  "dueDate": "2026-12-31",
  "childCount": 3,
  "commentCount": 5,
  "updatedAt": "2026-09-20T10:15:30Z"
}
```

| 字段 | 为什么有 / 没有 |
|---|---|
| **没有** `description` | 列表页不显示正文；带正文会让响应体积膨胀 10 倍以上（M06 的 `ProjectSnapshot` 不含 `description`，同一理由） |
| **有** `projectName` | 列表页要显示项目名。**由 M07 调 M06 的 `findAllByIds` 批量补齐**（一次调用，不是 N+1） |
| **有** `ownerName` | 同上，调 M02。**M02 不可用时显示 `#88` + `degradations`** |
| **有** `childCount` / `commentCount` | 子查询。**为什么不用冗余列**：派生计数会漂移（`03-database-design.md` §3.2） |
| **没有** `customFields` | 自定义字段是详情页的增强；列表页带它会让 M04 调用变成 N+1 |

**`degradations` 的三种情况**（§1.7）。

### 3.3 需求详情

```
GET /api/v1/requirements/{id}
权限：requirement:view
```

**响应**：`RequirementDetail`

```json
{
  "id": 456,
  "code": "REQ000042",
  "title": "支持按企业导出需求报表",
  "description": "## 背景\n\n客户要求……",
  "status": "SUBMITTED",
  "requirementType": "STORY",
  "priority": "HIGH",
  "priorityLabel": "高",
  "projectId": 12,
  "projectName": "Nexora 平台",
  "parentId": null,
  "path": "/456/",
  "depth": 0,
  "ownerEmployeeId": 88,
  "ownerName": "张三",
  "dueDate": "2026-12-31",
  "createdBy": "42",
  "createdByEmployeeId": 77,
  "createdByName": "李四",
  "submittedAt": "2026-09-18T09:00:00Z",
  "approvedAt": null,
  "rejectReason": null,
  "completedAt": null,
  "cancelledAt": null,
  "cancelledReason": null,
  "customFields": { "12": "值" },
  "customFieldDefinitions": [
    { "id": 12, "code": "customer", "name": "客户名称", "type": "STRING", "required": true }
  ],
  "allowedActions": ["start-review", "approve", "reject", "cancel"],
  "myRole": "MEMBER",
  "asGovernor": false,
  "canReview": true,
  "version": 3,
  "createdAt": "2026-09-17T08:00:00Z",
  "updatedAt": "2026-09-20T10:15:30Z"
}
```

| 字段 | 说明 |
|---|---|
| `priorityLabel` | 优先级的中文名（由 M04 字典翻译）。**M04 不可用时为 `null`** + `degradations` |
| `customFields` + `customFieldDefinitions` | **两者一起返回**，理由见 §3.3.1 |
| **`allowedActions`** | **当前状态下允许的动作清单**，由 `RequirementStatusPolicy.allowedActions(status)` 生成（`02-domain-model.md` §9.1）。**前端不判断状态** |
| **`myRole`** | 当前用户在该需求所属项目内的角色。**必须由后端给出，前端不得自行推断**（M06 已就「从成员列表里找自己」的问题立过规矩） |
| **`asGovernor`** | 当前用户是否以治理者身份访问（数据范围 `ALL`）。前端据此显示「以管理员身份操作」的提示 |
| **`canReview`** | **当前用户是否可以评审**（`approve` / `reject`）。= 四眼原则判定结果（**创建者本人为 `false`**），由服务端 `RequirementReviewPolicy` 计算。⚠️ **前端不得自行判断** —— 它拿不到「当前用户的员工 id」（M03 的 `/auth/me` 不返回员工标识；M02 有门面但无 HTTP 端点）。<br>⚠️ **本字段是决策 D99 的落地**（`07-ui-pages.md` §4 登记为「必须补进 04 文档」的缺口）：**少了它**，创建者会看到一个**可以点**的「批准」按钮，点了才收到 403 `REQUIREMENT_SELF_REVIEW_FORBIDDEN` —— 而那是「**看起来像 Bug 的失败**」 |
| **`version`** | 乐观锁版本。**`PATCH` 时必须回传**（§3.4） |

#### 3.3.1 为什么 `customFields` 与 `customFieldDefinitions` 一起返回

| 方案 | 问题 |
|---|---|
| 只返回 `customFields`（`{定义id: 值}`） | 前端需要**再调一次** M04 的 `/custom-fields?entityType=requirement` 才能知道每个 id 的名字与类型 → 两次请求，且**两次之间定义可能变化** |
| 只返回 `customFieldDefinitions`（前端再拉值） | 同理 |
| **本稿：一起返回** | 一次请求拿到「定义 + 值」。**M04 不可用时两者都为 `null`/`[]`** + `degradations`（前端不渲染自定义字段区） |

**为什么不是「值里内联定义」**：

```json
// ❌ 不采用：值与定义混在一个对象里
"customFields": [
  { "id": 12, "code": "customer", "name": "客户名称", "type": "STRING", "value": "值" }
]
```

| 理由 | 说明 |
|---|---|
| **写入时需要的是 `{定义id: 值}` 的形状** | `CustomFieldWriteFacade.replaceValues(...)` 的签名是 `Map<Long, String>`（**整体替换**）。若 GET 返回的是数组，前端要把它转成 Map 才能提交——**多一步转换，且转换可能出错**（例如漏掉空值字段） |
| 两个字段分开返回，**GET 与 PUT 的形状对称** | GET 返回 `{12: "值"}`，PUT 提交 `{12: "值"}`。**对称的契约更不容易用错** |

### 3.4 更新需求基本信息

```
PATCH /api/v1/requirements/{id}
权限：requirement:update
```

**请求**：

```json
{
  "title": "新的标题",
  "description": "新的正文",
  "priority": "URGENT",
  "ownerEmployeeId": 99,
  "dueDate": "2027-01-31",
  "requirementType": "EPIC",
  "version": 3
}
```

| 字段 | 说明 |
|---|---|
| **`version` 必填** | 乐观锁（`03-database-design.md` §3.1）。缺失时返回 `400`（**不是**「跳过检查」——那会让并发保护形同虚设） |
| `ownerEmployeeId` | **变更负责人是独立的高危动作**？见下 |
| 未传的字段 | **不修改**（`PATCH` 语义）。**传 `null` 表示「设为空」**（与「不传」不同——用独立的 DTO 区分，同 §3.1） |

**`ownerEmployeeId` 的变更是否走独立接口**：

| 方案 | 本稿 |
|---|---|
| 允许在 `PATCH` 里改负责人 | ✅ **允许**，但**审计时记两个动作**：`requirement.update`（若还有别的字段变化）+ `requirement.owner-change`（高危） |
| 独立接口 `POST /requirements/{id}/transfer-owner` | ❌ 不提供。理由：与 M06 的 `transfer-lead` 不同——**M06 的「转移负责人」会同时改变项目控制权**（新负责人可改成员与设置），而 M07 的「换负责人」**只影响谁来推进这条需求**，不涉及权限变更 |

> **这是 M07 与 M06 的一处刻意差异**：M06 的负责人转移是**高危且需要独立接口**的
> （因为它是「转移项目控制权」）；M07 的负责人变更**不涉及控制权**，
> 因此放在 `PATCH` 里即可，但仍记 `highRisk = true` 的审计（`01-module-design.md` §10）。
> 记为决策 D64。

**响应**：同 §3.3 的详情。

**错误**：

| 场景 | 错误码 | HTTP |
|---|---|---|
| 需求不可见 | `REQUIREMENT_NOT_FOUND` | 404 |
| 项目已归档 | `REQUIREMENT_PROJECT_ARCHIVED` | 409 |
| 状态是 `DONE` / `CANCELLED` | `REQUIREMENT_STATUS_TRANSITION_INVALID` | 409 |
| `version` 不匹配 | `REQUIREMENT_CONCURRENT_MODIFICATION` | 409 |
| 新负责人不存在 / 离职 | `REQUIREMENT_ORGANIZATION_UNAVAILABLE`（M02 挂了）/ 400（员工不存在） | 503 / 400 |

### 3.5 移动需求（改父，**高危**）

```
POST /api/v1/requirements/{id}/move
权限：requirement:move
```

**请求**：

```json
{
  "newParentId": 78,
  "version": 3,
  "confirmed": true
}
```

| 字段 | 说明 |
|---|---|
| `newParentId` | **可以是 `null`**（把需求提升为根）。**必须能区分「传 null」与「不传」** → `newParentId` 用 `Optional<Long>` 或 `JsonNullable`；**不传时返回 400**（移动必须明确目标） |
| `confirmed` | **必填 `true`**（高危动作，`01-module-design.md` §10） |
| `version` | 乐观锁 |

**响应**：

```json
{
  "id": 456,
  "parentId": 78,
  "path": "/12/7/78/456/",
  "depth": 3,
  "affectedDescendants": 7,
  "version": 4
}
```

| 字段 | 说明 |
|---|---|
| `affectedDescendants` | **被一并更新 `path` 的后代数量**。前端提示「已同时移动 7 个子需求」——**让批量副作用可见** |

**错误**：`REQUIREMENT_HIERARCHY_SELF_PARENT` / `_CYCLE` / `_CROSS_PROJECT` /
`REQUIREMENT_TREE_DEPTH_EXCEEDED` / `REQUIREMENT_CHILDREN_LIMIT_EXCEEDED`（全部 409）。

### 3.6 删除需求

```
（无此接口）
```

**本稿不提供 `DELETE /api/v1/requirements/{id}`**（`01-module-design.md` §14 D11）。理由：

| 理由 | 说明 |
|---|---|
| 跨模块孤儿数据 | 需求下会有 M08 的任务、M09 的测试用例。M07 物理删除需求时，这些模块的数据**没有清理路径**（M07 不得依赖它们，无法联动） |
| `CANCELLED` 已能覆盖真实需求 | 「这条需求不做了」的正确表达是 `CANCELLED`（可查、带理由、可追溯），而不是「从系统里消失」 |
| 与 M05 的不可变思路一致 | 删掉一条需求会让它的评审痕迹、评论、变更记录消失，而「这条需求是谁提的、为什么被驳回」正是协作要回答的 |

**代价**：误建的需求只能取消，列表里会积累（默认过滤掉 `CANCELLED`，并提供独立的「已取消」视角）。

> **§13 的权限命名示例里列了 `requirement:delete`**？——**实施文档 §13 的示例是 `project:delete`，
> 没有 `requirement:delete`**。本稿**不声明该权限点**，理由同上。

---

## 4. 需求状态流转（**八态的动作接口**）

### 4.1 接口设计：**一个动作一个端点**（而不是一个 `PATCH status`）

```
POST /api/v1/requirements/{id}/submit        提交
POST /api/v1/requirements/{id}/start-review  开始评审
POST /api/v1/requirements/{id}/approve       批准
POST /api/v1/requirements/{id}/reject        驳回
POST /api/v1/requirements/{id}/resubmit      重新提交
POST /api/v1/requirements/{id}/start         开始开发
POST /api/v1/requirements/{id}/complete      完成
POST /api/v1/requirements/{id}/reopen        重开
POST /api/v1/requirements/{id}/cancel        取消
```

| 方案 | 问题 |
|---|---|
| `PATCH /requirements/{id}` 带 `{"status": "APPROVED"}` | ① **权限点无法区分**：批准与驳回需要不同的权限点（`requirement:approve` vs `requirement:reject`），而 `PATCH` 只能挂一个；② **请求体形状不同**：`reject` 需要 `rejectReason`，`cancel` 需要 `cancelReason`，而 `submit` 什么都不需要——塞进一个 DTO 会产生大量可空字段；③ **审计的动作名无法确定**：审计要记 `requirement.approve` 而不是 `requirement.update` |
| **本稿：一个动作一个端点** | 每个端点有自己的权限点、自己的 DTO、自己的审计动作名。**代价是端点数量多（9 个）** |

> **这与会话摘要里「状态机要有唯一实现」并不冲突**：端点是**入口**（9 个），
> 但**流转规则只有一处**（`RequirementStatusPolicy`，`02-domain-model.md` §9.1）。
> 9 个端点最终都调用同一个 `RequirementWorkflowCommandService` 的方法，
> 而那些方法的第一步都是 `requirement.getStatus().requireTransitionTo(target)`。

### 4.2 提交 `submit`

```
POST /api/v1/requirements/{id}/submit
权限：requirement:submit
```

**请求**：`{ "version": 3 }`（**无其它字段**）

**响应**：同 §3.3 的详情（`status = "SUBMITTED"`，`allowedActions` 已更新）。

**错误**：

| 场景 | 错误码 | HTTP |
|---|---|---|
| `projectId` 为空 | `REQUIREMENT_PROJECT_REQUIRED` | 409 |
| 当前状态不是 `DRAFT` | `REQUIREMENT_STATUS_TRANSITION_INVALID` | 409 |
| 项目已归档 | `REQUIREMENT_PROJECT_ARCHIVED` | 409 |

### 4.3 开始评审 `start-review`

```
POST /api/v1/requirements/{id}/start-review
权限：requirement:review
```

**请求**：`{ "version": 3 }`。**响应**：详情（`status = "REVIEWING"`）。

**为什么需要这个动作**（既然 `SUBMITTED` 可以直接 `approve`）：

| 理由 | 说明 |
|---|---|
| 「正在评审中」是一个**有意义的可见状态** | 提交者能看到「已经有人在看了」，而不是「我的需求没人理」 |
| 它是**接单**的语义 | 一个团队有多个评审人时，`start-review` 相当于「我认领这条需求」——避免两人同时评审 |
| **它是可选的** | 直接 `approve` 也合法（`01-module-design.md` §4.3.3 的例外一） |

> **「谁认领了」如何记录**：`start-review` 的**操作人**会被记进变更记录
> （`change_type = 'STATUS'`，`as_role` + `operator_id`）。
> **本稿不新增 `reviewer_employee_id` 列**——理由：`REVIEWING` 是一个**瞬态**
> （很快会变成 `APPROVED`/`REJECTED`），为它加一个持久列会让「谁在评审」这件事
> 在状态变化后变成过期数据。**从变更记录里查「谁把它变成 REVIEWING 的」即可。**
> 记为决策 D65。

### 4.4 批准 `approve` / 驳回 `reject`

```
POST /api/v1/requirements/{id}/approve
权限：requirement:approve

POST /api/v1/requirements/{id}/reject
权限：requirement:reject
```

**`approve` 请求**：

```json
{ "version": 3 }
```

**`approve` 响应**：详情（`status = "APPROVED"`，`asGovernor` 字段反映是否以治理者身份代批）。

**`approve` 的唯一例外**（治理者代批，`02-domain-model.md` §3.5）：

```json
{
  "version": 3,
  "confirmed": true,
  "asGovernor": true
}
```

| 字段 | 说明 |
|---|---|
| `asGovernor` | **必须显式传 `true`** 才能走代批路径。若创建者未离职而传了 `true` → `REQUIREMENT_SELF_REVIEW_FORBIDDEN`（403）。**不提供「自动判断」**——显式传参让「我知道我在绕过四眼原则」成为一个**有意识的操作** |
| `confirmed` | 必填 `true` |

**`reject` 请求**：

```json
{
  "rejectReason": "方案里的成本估算缺失，请补充后重新提交",
  "version": 3
}
```

| 字段 | 说明 |
|---|---|
| `rejectReason` | **必填**，1–1000 字符。库层有 CHECK（`03-database-design.md` §3.1） |
| **不进审计的 `detail`** | 审计只记「填了理由」这个事实（`01-module-design.md` §10：理由可能含对个人的评价） |

**错误**：

| 场景 | 错误码 | HTTP |
|---|---|---|
| 当前状态不是 `SUBMITTED` / `REVIEWING` | `REQUIREMENT_STATUS_TRANSITION_INVALID` | 409 |
| 创建者自批（非治理者代批） | `REQUIREMENT_SELF_REVIEW_FORBIDDEN` | 403 |
| 代批但创建者未离职 | `REQUIREMENT_SELF_REVIEW_FORBIDDEN` | 403 |
| 驳回未填理由 | `REQUIREMENT_REJECT_REASON_REQUIRED` | 400 |
| 代批时 M02 不可用（无法验证离职） | `REQUIREMENT_ORGANIZATION_UNAVAILABLE` | 503 |

### 4.5 重新提交 `resubmit`

```
POST /api/v1/requirements/{id}/resubmit
权限：requirement:submit
```

**请求**：`{ "version": 5 }`。**响应**：详情（`status = "SUBMITTED"`，`rejectReason` 被清空）。

> **`submittedAt` 不更新**（`03-database-design.md` §3.2 D46）——它保留**首次提交时间**。

### 4.6 开始开发 `start` / 完成 `complete` / 重开 `reopen`

```
POST /api/v1/requirements/{id}/start       权限：requirement:update
POST /api/v1/requirements/{id}/complete    权限：requirement:update
POST /api/v1/requirements/{id}/reopen      权限：requirement:update
```

| 动作 | 请求 | 错误 |
|---|---|---|
| `start` | `{ "version": 3 }` | 状态不是 `APPROVED` → 409 |
| `complete` | `{ "version": 3 }` | 状态不是 `IN_PROGRESS` → 409；**有未终态的子需求 → `REQUIREMENT_CHILDREN_NOT_DONE`（409）** |
| `reopen` | `{ "version": 3, "confirmed": true }` | 状态不是 `DONE` → 409；缺 `confirmed` → 428 |

**`complete` 的错误信息必须可操作**：

```json
{
  "code": "REQUIREMENT_CHILDREN_NOT_DONE",
  "message": "还有 3 个子需求未完成或未取消：REQ000043、REQ000044、REQ000045",
  "data": {
    "notDoneChildren": [
      { "id": 457, "code": "REQ000043", "title": "...", "status": "IN_PROGRESS" }
    ]
  }
}
```

> **错误响应里带 `data`**：让前端能直接渲染「哪几个子需求没完成」并给出跳转链接。
> 这比「还有 3 个子需求未完成」的纯文本提示**可操作得多**。
> ~~Core 的 `Result.failure(NexoraError, String)` 是否支持带 `data` **需查证**（§10 Q1）。~~
>
> **⚠️ 2026-09-21 查证结论：`Result.failure` 不支持带 `data`。**
> 一手依据：`backend/Nexora_Core/src/main/java/com/nexora/core/common/response/Result.java:133-137`——
> `failure(NexoraError, String)` 的第 3 个构造参数（`data`）**硬编码为 `null`**，
> 类中**没有**带 `data` 的 `failure` 重载（另一个重载 `:146-148` 委托给它）。
> **因此本节的「错误响应带 `data`」当前无法实现。**
> **✅ 建议改法**：把「未完成子需求列表」改为**一次独立的读接口**
> （例如 `GET /api/v1/requirements/{id}/unfinished-children`），错误响应只给错误码 + 计数。
> 这样**不动 Core、不滥用 `success` 语义**，前端仍能拿到结构化列表。
> 详见 `10-open-questions.md` §6 E4 与 §8 A4（若评审坚持要 Core 支持，应作为**平台级契约变更**统一登记）。

### 4.7 取消 `cancel`（**高危，支持级联**）

```
POST /api/v1/requirements/{id}/cancel
权限：requirement:cancel
```

**请求**：

```json
{
  "cancelReason": "需求方向变更，本期不做",
  "cascadeCancel": false,
  "version": 3,
  "confirmed": true
}
```

| 字段 | 说明 |
|---|---|
| `cancelReason` | **必填**，1–1000 字符 |
| `cascadeCancel` | `true` 时**同事务内**把未终态的后代一并 `CANCELLED`（`01-module-design.md` §4.3.5） |
| `confirmed` | 必填 `true` |

**响应**：

```json
{
  "id": 456,
  "status": "CANCELLED",
  "cancelledAt": "2026-09-20T10:15:30Z",
  "cancelledReason": "需求方向变更，本期不做",
  "cascadedCount": 7,
  "version": 4
}
```

**`cascadeCancel` 的两种行为（**必须在文档里说清**）**：

| `cascadeCancel` | 有未终态子需求时 |
|---|---|
| `false`（默认） | **允许取消**（不级联）。子需求保持原状态——它们**仍然可以被推进**（`01-module-design.md` §4.3.5：「需求树是范围分解，不是执行单元」） |
| `true` | **同事务内**把未终态的后代全部 `CANCELLED`，**逐条写变更记录与审计**（`cascadedCount` 反映数量） |

**错误**：状态是 `DONE` / `CANCELLED` → `REQUIREMENT_STATUS_TRANSITION_INVALID`（409）；
未填理由 → `REQUIREMENT_CANCEL_REASON_REQUIRED`（400）。

---

## 5. 项目内需求列表

```
GET /api/v1/projects/{projectId}/requirements
权限：requirement:view
```

**查询参数**：同 §3.2（去掉 `projectId`——它在路径里）。

**响应**：`PageSlice<RequirementSummary>`。

**与 §3.2 的关键差异**：

| 项 | §3.2 需求池 | §5 项目内列表 |
|---|---|---|
| 可见性判定 | `ProjectVisibilityFacade.visibleProjects(...)` → **三种分支** | `isProjectVisible(...)` → **一次判定**（不可见 → 404） |
| 是否可能降级 | ✅（`truncated` 时降级） | ❌ **永不降级**（项目已确定可见，可见性条件只有一个 `project_id = ?`） |
| `degradations` | 可能有 | 只有 M02/M04 不可用时的显示降级 |

> **项目内列表是本模块的「最热路径」，也是唯一不受 `visible-project.limit` 影响的路径**
> （`01-module-design.md` §4.1.4 的缓解手段②）。

### 5.1 树视图

```
GET /api/v1/projects/{projectId}/requirements/tree
权限：requirement:view
```

**查询参数**：`rootId`（可选，只返回某棵子树）、`maxDepth`（可选，默认用配置值）。

**响应**：**嵌套结构**（不是平铺 + `parentId`）

```json
{
  "items": [
    {
      "id": 456,
      "code": "REQ000042",
      "title": "支持多租户计费",
      "requirementType": "EPIC",
      "status": "APPROVED",
      "priority": "HIGH",
      "depth": 0,
      "childCount": 2,
      "children": [
        {
          "id": 457,
          "code": "REQ000043",
          "title": "计费引擎改造",
          "requirementType": "STORY",
          "status": "IN_PROGRESS",
          "depth": 1,
          "childCount": 1,
          "children": [
            {
              "id": 458,
              "code": "REQ000044",
              "title": "支持按量计费",
              "requirementType": "SUBTASK",
              "status": "DRAFT",
              "depth": 2,
              "childCount": 0,
              "children": []
            }
          ]
        }
      ]
    }
  ],
  "total": 3
}
```

| 项 | 说明 |
|---|---|
| **为什么返回嵌套而不是平铺** | 前端渲染树需要嵌套。若返回平铺，前端每次都要自己组装（且组装逻辑会在多个页面重复） |
| **为什么不是 `PageSlice`** | 树**不能分页**（分页会切断父子关系）。用 `{ items, total }` 的简化形状，`total` 是**节点总数** |
| **`children` 的深度** | 由 `maxDepth` 控制（默认 2，即完整树）。**若树很大，`maxDepth = 0` 只返回顶层**，前端展开时再请求 `rootId` 对应的子树 |
| **`children: []` 而不是 `null`** | 前端不需要判空（空数组与「无子节点」语义相同，且 `null` 会让 `map` 报错） |
| **数据量保护** | 单项目的需求树在数百～数千节点。**若超过配置阈值（如 2000 节点），返回 `maxDepth = 0` 的顶层 + `degradations`**（提示「树过大，请逐层展开」） |

> **树的节点数保护是一个必须有的机制**：一个项目如果有 5000 条需求，
> 一次性返回嵌套结构会产生几 MB 的响应。**降级为「只返回顶层」比返回一个超时更友好。**

---

## 6. 需求评论

```
GET    /api/v1/requirements/{id}/comments          评论列表（权限 requirement:view）
POST   /api/v1/requirements/{id}/comments          添加评论（权限 requirement:comment）
DELETE /api/v1/requirements/{id}/comments/{commentId}    删除评论（权限 requirement:comment:delete）
```

### 6.1 评论列表

**查询参数**：`pageNumber` / `pageSize`（默认 20，上限 200）。

**响应**：`PageSlice<RequirementCommentView>`

```json
{
  "items": [
    {
      "id": 900,
      "content": "这个需求的成本估算缺失",
      "parentCommentId": null,
      "authorId": "42",
      "authorName": "张三",
      "deleted": false,
      "createdAt": "2026-09-20T10:15:30Z",
      "replies": [
        {
          "id": 901,
          "content": "已补充",
          "parentCommentId": 900,
          "authorId": "43",
          "authorName": "李四",
          "deleted": false,
          "createdAt": "2026-09-20T11:00:00Z"
        }
      ]
    }
  ],
  "total": 12,
  "pageNumber": 1,
  "pageSize": 20
}
```

| 项 | 说明 |
|---|---|
| **`replies` 内联在顶层评论里** | 与 `02-domain-model.md` §4.3 的「一级回复」一致。**分页的单位是顶层评论**（不是所有评论） |
| **`total` 是顶层评论数** | 因为分页单位是顶层评论。**这一点必须在文档里写明**，否则前端会以为 `total` 是所有评论数 |
| **`deleted: true` 时 `content` 为 `null`** | 软删除的评论显示为「该评论已删除」占位（`02-domain-model.md` §4.2） |
| `authorName` | M03 不可用时显示 `#<authorId>` + `degradations` |

### 6.2 添加评论

**请求**：

```json
{
  "content": "这个需求的成本估算缺失",
  "parentCommentId": null
}
```

| 字段 | 说明 |
|---|---|
| `content` | 必填，1–4000 字符（Markdown 纯文本） |
| `parentCommentId` | 可空。**必须指向一个顶层评论**（`parent_comment_id IS NULL` 的行）——否则返回 400。**必须属于同一条需求**（`03-database-design.md` §4.1） |

**响应 `201`**：`RequirementCommentView`（单条，`replies: []`）。

**错误**：

| 场景 | 错误码 | HTTP |
|---|---|---|
| 需求不可见 | `REQUIREMENT_NOT_FOUND` | 404 |
| 父评论不存在 / 属于别的需求 | `REQUIREMENT_COMMENT_NOT_FOUND` | 404 |
| 父评论是回复（`parentCommentId` 非空） | 400（`REQUIREMENT_COMMENT_NOT_FOUND` 或专用码） | 400 |
| 需求是 `CANCELLED` | **允许**（终态仍可评论，见下） | — |

**`CANCELLED` / `DONE` 的需求能否评论**：**能**。

| 理由 | 说明 |
|---|---|
| 终态是**状态**，不是**冻结** | 「这条需求取消了，但我们讨论一下为什么」是合理场景 |
| 与 M06 的归档不同 | M06 的归档项目**内容只读**（连迭代/里程碑都不能改）。M07 的 `CANCELLED` 只表示**需求本身的状态终止**，协作痕迹（评论/附件）仍可追加 |
| 一致性 | `01-module-design.md` §9 的表格里写的是「所有**写接口**返回 409」——**评论与附件不在这个范围内**（它们是**协作痕迹**，不是需求本身的字段） |

> **「哪些写操作受终态限制」必须在文档里列全**：
> **受限制**：`PATCH`（改字段）、`move`、`submit`/`approve`/... （状态流转）。
> **不受限制**：评论、附件、自定义字段？——**自定义字段受限制**（它是需求本身的属性）。
> 记为决策 D66。

### 6.3 删除评论

```
DELETE /api/v1/requirements/{id}/comments/{commentId}
权限：requirement:comment:delete
```

**请求**：`{ "confirmed": false }`（**不需要二次确认**）。

**响应 `204`**（无内容）。

**谁能删**：**评论作者本人** 或 **项目 ≥ `OWNER`** 或 **治理者**。

| 项 | 说明 |
|---|---|
| 为什么允许项目 OWNER 删别人的评论 | 评论可能包含不当内容（人身攻击、泄露的信息），需要有清理手段 |
| 为什么不用二次确认 | 软删除（可恢复？**不可恢复**——本稿不提供「恢复评论」的接口）。**但它是软删除**，运维可以从库里改回 `deleted_at = NULL` |
| 审计 | `requirement.comment.delete`，**含被删评论的 id**（不含内容——内容可能含敏感信息） |

---

## 7. 需求附件

```
GET    /api/v1/requirements/{id}/attachments           附件列表（权限 requirement:view）
POST   /api/v1/requirements/{id}/attachments           登记附件元数据（权限 requirement:attachment）
PATCH  /api/v1/requirements/{id}/attachments/{attachmentId}     更新上传状态（权限 requirement:attachment）
DELETE /api/v1/requirements/{id}/attachments/{attachmentId}     删除附件（权限 requirement:attachment:delete）
```

### 7.1 登记附件元数据

**请求**：

```json
{
  "fileName": "需求说明书.pdf",
  "fileSize": 204800,
  "contentType": "application/pdf",
  "storageKey": "tenant/1/req/456/9f8e7d6c.pdf"
}
```

| 字段 | 说明 |
|---|---|
| `storageKey` | ⚠️ **由 M19 服务端预分配**，客户端**原样回传**。**不接受 URL**（库层 CHECK 拒绝含 `:` 的值，`03-database-design.md` §4.2）。⚠️ **登记时必须通过 M19 的 `StorageFacade.requireIssued` 校验**（见下） |
| `fileSize` | 必须 > 0 且 ≤ 配置值（默认 20MB） |

**响应 `201`**：

```json
{
  "id": 800,
  "fileName": "需求说明书.pdf",
  "fileSize": 204800,
  "contentType": "application/pdf",
  "storageKey": "t1/2026/10/01J8Z9K2M4N6P8Q0R2S4T6V8W0",
  "uploadStatus": "PENDING",
  "createdAt": "2026-09-20T10:15:30Z"
}
```

> ⚠️ **2026-10-09 更新 —— 决策 D67 已由 M19 裁决：改为<u>服务端预分配</u>。**
>
> 原稿是「`storageKey` 由前端生成」，理由是「M07 无法生成与对象存储路径一致的键，
> 而前端直传时已经知道」。**M19 的 `01-module-design` D2 把它改掉了**，因为：
>
> 1. ⚠️ **安全**：前端生成 key 意味着客户端可以自选**任意** key（包括
>    `t{其它租户}/...`），而登记**不校验**它 —— 「往别人的前缀里登记附件」
>    是一件**不报错**的事；
> 2. 前端用的 `buildStorageKey(...)` **根本不知道租户前缀规则**，也没有义务知道。
>
> **新流程**（M19 `01-module-design` D10）：
>
> ```
> ① 客户端 → M19  POST /storage/uploads            → { key, url, ... }
> ② 客户端 → S3   PUT {url}
> ③ 客户端 → M19  POST /storage/objects/{key}/verify → 已核实（READY）
> ④ 客户端 → M07  POST /attachments（回传 key）      → 登记元数据
> ```
>
> ⚠️ **登记时 M07 会做两件事**：调 `StorageFacade.requireIssued(key, tenantId)`
> 校验「这个键是 M19 为本租户签发过的」（未签发 **400** / 别的租户 **404** /
> 已删除 **409**）；并查一次快照 —— **若已核实，附件直接登记为 `READY`**。
>
> ⚠️ **`requireIssued` 不是可选的**：只把「生成权」收到服务端，攻击面只是从
> 「自选任意 key」变成「**自选别人签发的 key**」。两半必须成对。

### 7.2 更新上传状态

**请求**：`{ "uploadStatus": "FAILED" }`（或 `"PENDING"` 重试）。

⚠️ **2026-10-09 更新：不再接受 `"READY"`** —— 它返回 **400**。
理由见下表的「谁驱动」。

**响应**：附件视图。

**`uploadStatus` 的状态机**（`02-domain-model.md` §5.1）与**驱动方**：

| from | to | 允许 | 由谁驱动 |
|---|---|---|---|
| `PENDING` | `READY` | ✅ | ⚠️ **只能由 M19 的核实结果**（登记时查快照 / 订阅 `StorageObjectVerifiedEvent`）—— **客户端置不了** |
| `PENDING` | `FAILED` | ✅ | 客户端可报（它知道得比服务端多：网络断了） |
| `FAILED` | `PENDING` | ✅（重试） | 客户端 |
| `READY` | 任何 | ❌（已就绪的附件不能回退） | — |
| `FAILED` | `READY` | ❌（必须先回 `PENDING`） | — |

**非法流转** → 409 `REQUIREMENT_ATTACHMENT_STATUS_INVALID`（需加入 §2.2 的清单）。
**目标是 `READY`** → **400**（请求形状问题，与状态机无关）。

> **为什么状态机这么严格**：`READY` 是**终态**——它意味着「这个附件可用」。
> 允许 `READY → FAILED` 会让「用户看到可下载的附件突然变成失败」，
> 而实际上文件还在（只是状态被改了）。**「就绪」是一个单向的事实。**
>
> ⚠️ **为什么客户端不能置 `READY`**：原稿允许它，那是决策 D31 登记的
> **已知信任缺口** —— 前端可以回调 `READY` 而实际没上传，此时列表显示
> 「可下载」、点击后 404。M19 的 D4 用服务端 `stat()` 核实取代了客户端的自述：
> **「客户端说完成了」不是证据。**

---

## 8. 需求自定义字段

```
GET /api/v1/requirements/{id}/custom-fields    读取（权限 requirement:view）
PUT /api/v1/requirements/{id}/custom-fields    写入（权限 requirement:custom-field:manage）
```

### 8.1 读取

**响应**：

```json
{
  "definitions": [
    { "id": 12, "code": "customer", "name": "客户名称", "type": "STRING", "required": true },
    { "id": 15, "code": "expectDate", "name": "期望上线日", "type": "DATE", "required": false }
  ],
  "values": { "12": "某银行", "15": "2026-12-31" }
}
```

**与 §3.3 的关系**：§3.3 的详情已经内联了这两个字段。**本接口是「单独拉取」的版本**，
用于「详情页只刷新自定义字段区」的场景。**两者返回的数据形状必须一致**（同一处实现）。

### 8.2 写入（**整体替换**）

**请求**：

```json
{
  "values": { "12": "某银行", "15": "2026-12-31" },
  "version": 3
}
```

| 项 | 说明 |
|---|---|
| **整体替换而非增量** | `CustomFieldWriteFacade.replaceValues(...)` 的签名如此（M04 已交付）。**未出现在 `values` 里的字段会被清空**——前端必须先 GET 再改，不能只提交要改的字段 |
| **必须在文档里写明「整体替换」** | 否则前端会只提交改动的字段，导致**其它字段被静默清空** |
| **`values` 为空是「不修改」**（2026-10-28 修正） | `null` / `{}` 不写库、不推进 `version`、不触发必填校验。**不要**把它当成「清空全部」：那样会绕过 `REQUIREMENT_CUSTOM_FIELD_REQUIRED` 并删掉所有取值（实测复现）。清空某个字段请提交该字段的空白值，它照常受必填与类型校验约束 |
| `version` | 乐观锁。**自定义字段的写入也走需求的 `version`**（它们是需求的一部分）；空集合不产生变更，因此不校验也不推进版本 |

**响应**：同 §8.1。

**错误**：

| 场景 | 错误码 | HTTP |
|---|---|---|
| 未知字段 id | `REQUIREMENT_CUSTOM_FIELD_UNKNOWN` | 400 |
| 必填未提供 | `REQUIREMENT_CUSTOM_FIELD_REQUIRED` | 400 |
| 类型非法 | `REQUIREMENT_CUSTOM_FIELD_TYPE_INVALID` | 400 |
| 引用无效（`user` / `department`） | `REQUIREMENT_CUSTOM_FIELD_REFERENCE_INVALID` | 400 |
| 疑似凭据 | `REQUIREMENT_CUSTOM_FIELD_SENSITIVE` | 400 |
| M04 不可用 | `REQUIREMENT_CUSTOM_FIELD_UNAVAILABLE` | 503 |

### 8.3 为什么不提供字段定义管理接口

**自定义字段的「定义」由 M04 管理**（`POST /api/v1/system/custom-fields`，权限 `system:custom-field:manage`）。
M07 **只提供取值的读写**。

| 理由 | 说明 |
|---|---|
| 定义的作用域是 `(tenant_id, entity_type, code)` | 定义是**租户级**的（不是需求级、不是项目级）。M07 提供定义管理接口会让「谁能定义需求的字段」变成一个需求模块的权限点，而它实际上是**系统配置** |
| 与 M06 一致 | M06 的 `04-api-contract.md` §7.3 明确「不提供字段定义管理接口」 |

---

## 9. 需求变更记录

```
GET /api/v1/requirements/{id}/change-logs
权限：requirement:view
```

**查询参数**：`changeType`（可选筛选）、`pageNumber` / `pageSize`（默认 20，上限 200）。

**响应**：`PageSlice<RequirementChangeLogView>`

```json
{
  "items": [
    {
      "id": 5000,
      "changeType": "STATUS",
      "fieldName": null,
      "oldValue": "SUBMITTED",
      "newValue": "APPROVED",
      "operatorId": "42",
      "operatorEmployeeId": 77,
      "operatorName": "李四",
      "asRole": "MEMBER",
      "changedAt": "2026-09-20T10:15:30Z"
    },
    {
      "id": 4999,
      "changeType": "FIELD",
      "fieldName": "priority",
      "oldValue": "MEDIUM",
      "newValue": "HIGH",
      "operatorId": "42",
      "operatorEmployeeId": 77,
      "operatorName": "李四",
      "asRole": "MEMBER",
      "changedAt": "2026-09-19T16:00:00Z"
    }
  ],
  "total": 24,
  "pageNumber": 1,
  "pageSize": 20
}
```

| 项 | 说明 |
|---|---|
| **`fieldName` 的展示** | 后端返回**字段名**（`priority`），**中文名由前端映射**（前端已经有字段标签表）。**若后端返回中文，字段名与展示名的映射就有两处实现** |
| **`oldValue` / `newValue` 可能是 `null`** | ① 新增（`oldValue = null`）；② `description` 的变更（两者都是 `null`，只表示「变了」，`01-module-design.md` §4.6.2） |
| **`asRole`** | `OWNER` / `MEMBER` / `VIEWER` / `GOVERNOR` / `SYSTEM` |
| **受需求可见性约束** | 看不见需求 → 看不见它的变更记录（`01-module-design.md` §4.6.1） |

---


> **实现修正（2026-09-21 核对）**：路径参数名与实现对齐为
> `{commentId}` / `{attachmentId}`（原稿写的是 `{cid}` / `{aid}`）。
> 理由是**与代码库其余模块一致**——M06 用的是 `{batchId}` / `{labelId}` 这类描述性命名，
> 契约若单独用短名，会让生成的 API 文档与客户端代码在模块间风格不一。
>
## 10. 需求模板

```
GET    /api/v1/requirement-templates              模板列表（权限 requirement:view）
GET    /api/v1/requirement-templates/{id}         模板详情（权限 requirement:view）
POST   /api/v1/requirement-templates              创建模板（权限 requirement:template:manage）
PATCH  /api/v1/requirement-templates/{id}         更新模板（权限 requirement:template:manage）
DELETE /api/v1/requirement-templates/{id}         删除模板（权限 requirement:template:manage）
```

### 10.1 模板列表

**查询参数**：`projectId`（可选，返回「该项目级模板 + 租户级模板」）、`enabled`（默认 `true`）。

**响应**：

```json
{
  "items": [
    {
      "id": 20,
      "name": "标准需求模板",
      "description": "适用于常规功能需求",
      "projectId": null,
      "defaultType": "STORY",
      "defaultPriority": "MEDIUM",
      "defaultOwnerEmployeeId": null,
      "defaultDueOffsetDays": 14,
      "defaultCustomFields": { "12": "待填" },
      "enabled": true,
      "version": 1
    }
  ],
  "total": 3
}
```

### 10.2 创建 / 更新模板

**请求**：

```json
{
  "name": "标准需求模板",
  "description": "适用于常规功能需求",
  "projectId": null,
  "defaultType": "STORY",
  "defaultPriority": "MEDIUM",
  "defaultOwnerEmployeeId": null,
  "defaultDueOffsetDays": 14,
  "defaultCustomFields": { "12": "待填" }
}
```

| 字段 | 说明 |
|---|---|
| `projectId` | **可空**（`null` = 租户级模板）。**必须能区分「传 null」与「不传」** → 创建时用独立的 DTO；更新时 `null` 表示「设为租户级」 |
| `defaultDueOffsetDays` | 0–365 |
| `defaultCustomFields` | **不在这里校验取值的类型合法性**（定义会变，`03-database-design.md` §5.3）；创建需求时才校验 |

**错误**：模板名冲突 → `REQUIREMENT_TEMPLATE_NAME_CONFLICT`（409，部分唯一索引冲突）。

### 10.3 删除模板

**请求**：`{ "confirmed": true }`（**需要二次确认**——删除模板是**不可逆**的）。

**响应 `204`**。

**已用模板创建的需求不受影响**（模板只在创建时读取一次，不建立持久关联）。

> **为什么删除模板要二次确认而删除评论不要**：① 删除模板**不可逆**（没有软删除）；
> ② 模板是**共享配置**（删掉会影响所有用它的人），而评论是个人内容。

---

## 11. 明确不提供的接口（**契约的完整性包括「不做什么」**）

| 不提供 | 理由 |
|---|---|
| `DELETE /api/v1/requirements/{id}` | 只提供 `CANCELLED`（§3.6） |
| `POST /api/v1/requirements/batch`（批量创建） | 批量创建需要幂等键（§1.6），而幂等键是 Core 的能力；第一阶段不做 |
| `POST /api/v1/requirements/batch-update`（批量改） | 同上；且批量改会产生大量变更记录（`03-database-design.md` §10.1） |
| `GET /api/v1/requirements/{id}/tasks` | **需求关联任务的数据在 M08**（`01-module-design.md` §3）。M07 提供这个接口就等于「M07 认识任务」 |
| `GET /api/v1/requirements/{id}/test-cases` | 同上（M09） |
| `POST /api/v1/requirements/{id}/custom-fields/definitions` | 定义管理属 M04（§8.3） |
| `GET /api/v1/requirements/{id}/history`（版本快照） | §17 是「变更记录」不是「版本管理」（`02-domain-model.md` §1.2） |
| `POST /api/v1/requirements/import` / `export` | §17 未要求；且导出属数据外带，需独立评估（与 M05 的 `audit:log:export` 同级处理） |
| `GET /api/v1/requirements/statistics`（跨项目统计） | 见下 |

**为什么没有跨项目统计接口**：

| 项 | 说明 |
|---|---|
| M06 有 `GET /projects/{id}/statistics` | 因为 M06 的统计**只含自有数据**（成员数、迭代数） |
| M07 的跨项目统计需要什么 | 「按项目 / 按负责人 / 按状态」的聚合——**这需要遍历用户可见的全部需求**，即 `unrestricted` 分支下的全表扫描 |
| **本稿的选择** | **不提供**。若需要，**按项目维度**的统计可以放在「项目内需求列表」的响应里（`total` 已能回答「这个项目有多少需求」） |
| 第二阶段 | 若确实需要跨项目统计，应作为**独立的报表模块**（M18）的职责，而不是 M07 |

---

## 12. 接口与权限对照（**`05-permission-matrix.md` 的可读版本**）

| # | 接口 | 权限点 | 项目角色 |
|---|---|---|---|
| 1 | `GET /api/v1/requirements` | `requirement:view` | —（可见性由 M06 决定） |
| 2 | `POST /api/v1/requirements` | `requirement:create` | 若提供 `projectId`：≥ `MEMBER`（或治理者） |
| 3 | `GET /api/v1/requirements/{id}` | `requirement:view` | — |
| 4 | `PATCH /api/v1/requirements/{id}` | `requirement:update` | ≥ `MEMBER`（或治理者） |
| 5 | `POST /api/v1/requirements/{id}/move` | `requirement:move` | ≥ `MEMBER`（或治理者） |
| 6 | `POST /api/v1/requirements/{id}/submit` | `requirement:submit` | ≥ `MEMBER`（或治理者） |
| 7 | `POST /api/v1/requirements/{id}/resubmit` | `requirement:submit` | ≥ `MEMBER`（或治理者） |
| 8 | `POST /api/v1/requirements/{id}/start-review` | `requirement:review` | ≥ `MEMBER`（或治理者） |
| 9 | `POST /api/v1/requirements/{id}/approve` | `requirement:approve` | ≥ `MEMBER`（或治理者）+ **四眼原则** |
| 10 | `POST /api/v1/requirements/{id}/reject` | `requirement:reject` | ≥ `MEMBER`（或治理者）+ **四眼原则** |
| 11 | `POST /api/v1/requirements/{id}/start` | `requirement:update` | ≥ `MEMBER`（或治理者） |
| 12 | `POST /api/v1/requirements/{id}/complete` | `requirement:update` | ≥ `MEMBER`（或治理者） |
| 13 | `POST /api/v1/requirements/{id}/reopen` | `requirement:update` | ≥ `MEMBER`（或治理者） |
| 14 | `POST /api/v1/requirements/{id}/cancel` | `requirement:cancel` | ≥ `MEMBER`（或治理者） |
| 15 | `GET /api/v1/projects/{pid}/requirements` | `requirement:view` | —（项目可见性一次判定） |
| 16 | `GET /api/v1/projects/{pid}/requirements/tree` | `requirement:view` | — |
| 17 | `GET /api/v1/requirements/{id}/comments` | `requirement:view` | — |
| 18 | `POST /api/v1/requirements/{id}/comments` | `requirement:comment` | ≥ `MEMBER`（或治理者） |
| 19 | `DELETE /api/v1/requirements/{id}/comments/{commentId}` | `requirement:comment:delete` | 作者本人 或 ≥ `OWNER`（或治理者） |
| 20 | `GET /api/v1/requirements/{id}/attachments` | `requirement:view` | — |
| 21 | `POST /api/v1/requirements/{id}/attachments` | `requirement:attachment` | ≥ `MEMBER`（或治理者） |
| 22 | `PATCH /api/v1/requirements/{id}/attachments/{attachmentId}` | `requirement:attachment` | ≥ `MEMBER`（或治理者） |
| 23 | `DELETE /api/v1/requirements/{id}/attachments/{attachmentId}` | `requirement:attachment:delete` | ≥ `MEMBER`（或治理者） |
| 24 | `GET /api/v1/requirements/{id}/custom-fields` | `requirement:view` | — |
| 25 | `PUT /api/v1/requirements/{id}/custom-fields` | `requirement:custom-field:manage` | ≥ `MEMBER`（或治理者） |
| 26 | `GET /api/v1/requirements/{id}/change-logs` | `requirement:view` | — |
| 27 | `GET /api/v1/requirement-templates` | `requirement:view` | — |
| 28 | `GET /api/v1/requirement-templates/{id}` | `requirement:view` | — |
| 29 | `POST /api/v1/requirement-templates` | `requirement:template:manage` | — |
| 30 | `PATCH /api/v1/requirement-templates/{id}` | `requirement:template:manage` | — |
| 31 | `DELETE /api/v1/requirement-templates/{id}` | `requirement:template:manage` | — |

**两条注脚**：

| # | 注脚 |
|---|---|
| 1 | **读接口不要项目角色**（第 1/3/15/16/17/20/24/26/27/28 行）。理由：可见性已由 M06 的数据范围决定，再要求 `≥ VIEWER` 会产生「列表里看得见、点进去 403」的自相矛盾（M06 的 `05-permission-matrix.md` §6.4 已论证）。**唯一例外**：第 19 行（删除评论）需要「作者本人或 ≥ OWNER」，因为那是**私有资源**的归属判定 |
| 2 | **`—` 表示不需要项目角色**，因为模板是租户级/项目级配置（第 29–31 行），其可见性由「模板列表」自己的过滤决定（项目级模板只对项目可见的人可见） |

---

## 13. 对外 Facade（非 HTTP）

```java
package com.nexora.requirement.api;   // @NamedInterface("api")

/**
 * 需求查询门面，供 M08 / M09 依赖。
 *
 * <p><strong>所有方法显式带 {@code tenantId}</strong>：不提供「不带租户查全部」的重载，
 * 否则调用方很容易写出跨租户查询，而这类越权<strong>不会报错</strong>，只会静默读到别人的数据。
 *
 * <p><strong>本门面刻意不做可见性（数据范围）过滤</strong>——与 M06 的
 * {@code ProjectQueryFacade} 同一原则：
 * M08 的「这个任务属于哪条需求」是内部调用，不是用户请求。
 * 可见性是入口（HTTP 层）的职责，不是 Facade 的职责。
 *
 * <p><strong>本门面也不做权限判定</strong>：调用方拿到数据后自行决定要什么级别。
 *
 * <p><strong>参数防御</strong>：{@code tenantId} 非正数、{@code requirementId} 非正数、
 * 或集合参数为空，一律抛 {@link RequirementApiErrorCode#API_DEPENDENCY_MISSING}。
 */
public interface RequirementQueryFacade {

    /**
     * 按标识查需求快照。
     *
     * @param tenantId      租户标识，必须为正数
     * @param requirementId 需求标识，必须为正数
     * @return 需求快照，不存在时为空
     */
    Optional<RequirementSnapshot> findById(long tenantId, long requirementId);

    /**
     * 批量查需求快照（避免调用方 N+1）。
     *
     * @param requirementIds 需求标识集合，不可为空
     * @return 快照列表（顺序不保证，缺失的标识被忽略）
     */
    List<RequirementSnapshot> findAllByIds(long tenantId, Collection<Long> requirementIds);

    /**
     * 查某项目下的需求快照（供 M08 在项目内批量关联）。
     *
     * @param status 状态筛选，{@code null} 表示不过滤
     * @param limit  上限，必须为正数
     */
    List<RequirementSnapshot> findByProject(long tenantId, long projectId,
                                            String status, int limit);

    /**
     * 需求是否可写（状态不是 DONE / CANCELLED，且所属项目未归档）。
     *
     * <p>供 M08 / M09 在写关联前快速判定。
     */
    boolean isRequirementWritable(long tenantId, long requirementId);
}
```

### 13.1 `RequirementSnapshot`

```java
/**
 * 需求只读快照（跨模块契约）。
 *
 * <p><strong>不含</strong> {@code description}：M08/M09 需要的是
 * 「需求标识 + 标题 + 状态 + 项目」，长文本会让快照变成实体搬运。
 *
 * <p><strong>不含</strong>自定义字段取值：需要的一方走 M04 的
 * {@code CustomFieldFacade}（M07 不代理，避免多一层无权限校验的读路径）。
 *
 * <p><strong>含 {@code projectId}（可空）</strong>：M08 需要「这条需求属于哪个项目」
 * 来决定任务归属；{@code DRAFT} 且未选项目时为 {@code null}。
 */
public record RequirementSnapshot(
        long id,
        long tenantId,
        Long projectId,             // 可空：DRAFT 时可能没有项目
        String code,
        String title,
        String status,              // 用 String 而不是枚举，见下
        String requirementType,     // 同上
        Long parentId,
        Long ownerEmployeeId,
        String dueDate,             // ISO-8601 date，与 ProjectSnapshot 一致
        String createdAt,
        String updatedAt) {
}
```

**`status` 为什么用 `String` 而不是枚举**（与 M06 的 `projectRoleOf` 返回 `String` 同一决策，M06-D61）：

| 理由 | 说明 |
|---|---|
| 需求状态是**演进中的概念** | 将来可能加 `ON_HOLD`、`BLOCKED` 等 |
| 「M08 因为 M07 加了一个状态值而编译失败」是**不必要的耦合** | M08 只关心「这条需求能不能挂任务」，它需要的是 `isRequirementWritable`，而不是完整的枚举 |
| **调用方需自行处理未知值** | **必须写进 Javadoc**，否则 M08 会用 `switch` 且不写 `default` → 编译期报错（那是**好的**失败）；若写 `default` 则要选一个安全方向 |

**`RequirementStatus` / `RequirementType` 枚举是否对外暴露**：

| 项 | 说明 |
|---|---|
| **暴露** | 供 M08/M09 做**展示**（把 `status` 翻译成中文标签时可以参考枚举） |
| **但不作为 Facade 的返回类型** | Facade 返回 `String`（上表）。**枚举只是「已知取值的清单」，不是契约的一部分** |
| 与 M06 的差异 | M06 暴露了 `ProjectRole` 枚举（因为它是**封闭的三值**）。M07 的状态有 8 个值且会演进，**暴露枚举会鼓励调用方写 `switch`** |

### 13.2 事件包（`com.nexora.requirement.domain.event`）

`@NamedInterface("events")`，含 12 个事件（`02-domain-model.md` §11.1）。

**M08/M09 可以订阅**它们（但**当前没有订阅方**，`02-domain-model.md` §11.3 已诚实标注）。

---

## 14. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D60 | 分页字段名 | **列表用 `records`**（`PageResult`，与 §45 示例及前端一致）；**嵌套集合用 `items`** | ~~`items`（原判据「Core 的 `PageSlice` 如此」）~~ **该判据把内部类型当成了上线契约，2026-09-26 更正——见 §1.1 的注记** |
| D61 | `ModuleGuardInterceptor` 的注册路径 | **两条**：`/api/v1/requirements/**` + `/api/v1/projects/*/requirements/**` | 只注册第一条（项目内需求接口在 `requirement` 禁用时**不会被拒绝**，属静默的守卫失效） |
| D62 | 是否支持客户端排序 | **不支持**（后端固定排序） | 支持（需白名单 + 与可见性过滤的索引组合退化） |
| D63 | 更新需求时 M02 不可用 | **放行**（跳过负责人在职校验），但 `ownerEmployeeId` **本身**的变更仍要求 M02 可用；**项目角色解析是另一条硬依赖，M02 故障时返回 503 而不是 403**（§1.7.3） | 一律拒绝（M02 挂了就不能改需求标题） |
| D64 | 负责人变更是否独立接口 | **不独立**（放在 `PATCH` 里），但审计记两个动作（`requirement.update` + 高危的 `requirement.owner-change`） | 独立接口（与 M06 的 `transfer-lead` 对齐，但 M07 的换人不涉及控制权） |
| D65 | 是否新增 `reviewer_employee_id` 列 | **不新增**（`REVIEWING` 是瞬态，从变更记录里查「谁把它变成 REVIEWING 的」） | 新增（状态变化后变成过期数据） |
| D66 | `CANCELLED` / `DONE` 时哪些写操作仍允许 | **评论、附件允许**；**改字段、移动、状态流转、自定义字段不允许** | 全部禁止（「取消后讨论一下为什么」是合理场景） |
| D67 | `storageKey` 由谁生成 | ~~**前端**（它直传时已经知道最终的键）~~<br>✅ **2026-10-09 已由 M19 裁决：改为<u>服务端预分配</u>**（`Nexora_Storage/01-module-design.md` D2）。M07 的实现已同步：登记时调 `StorageFacade.requireIssued(key, tenantId)`（§7.1），`storageKey` 语义由「客户端必填」变为「客户端回传服务端给的值」 | ~~后端（需要 M19 先提供「预分配键」接口）~~ → **已采用** |
| D68 | 错误响应是否带 `data` | ~~**带**（`REQUIREMENT_CHILDREN_NOT_DONE` 返回未完成的子需求列表）——**需查证 Core 的 `Result.failure` 是否支持**（§15 Q1）~~ **⚠️ 2026-09-21 查证：`Result.failure` 不支持 `data`（硬编码 `null`，`Result.java:133-137`），本项无法按原方案实现。建议改为「独立读接口提供未完成子需求列表」**（`10-open-questions.md` §6 E4） | 不带（前端只能显示纯文本提示，不可操作） |
| D69 | 树视图的节点数保护 | **超过配置阈值（2000）时降级为「只返回顶层」+ `degradations`** | 不保护（大项目会返回几 MB 响应 / 超时） |
| D70 | 需求状态枚举是否作为 Facade 返回类型 | **不**（Facade 返回 `String`，枚举只作「已知取值清单」） | 返回枚举（M08 会写 `switch`，M07 加状态值时编译失败） |
| D71 | 是否提供跨项目统计接口 | **不提供**（属报表模块 M18 的职责） | 提供（需要 `unrestricted` 下的全表聚合） |
| D72 | 删除评论是否需要二次确认 | **不需要**（软删除） | 需要（但软删除可运维恢复） |
| D73 | 删除模板是否需要二次确认 | **需要**（不可逆 + 共享配置） | 不需要 |

---

## 15. 需查证事项（**不要当成已知事实使用**）

| # | 事项 | 为什么重要 | 验证方式 |
|---|---|---|---|
| Q1 | Core 的 `Result.failure(NexoraError, String)` **是否支持携带 `data`**？ | §4.6 的 `REQUIREMENT_CHILDREN_NOT_DONE` 希望返回「哪几个子需求没完成」。若 `Result.failure` 不支持 `data`，则只能放在 `message` 里（可读性差），或者**改用 `Result.success(data, degradations)` 表达「业务上的不完整结果」**（但那是**语义滥用**——它明明是一次失败） | 读 `com.nexora.core.common.response.Result` 的静态工厂方法签名 |
| Q2 | `RequiresPermissionInterceptor` 对 `PUT` / `PATCH` 的「是否安全方法」判定 | M07 的模块守卫（`ModuleGuardInterceptor`）用「非安全方法即写操作」判定。需确认它把 `PATCH` / `PUT` / `DELETE` 都视为写 | 读 `ModuleGuardInterceptor` 的实现（M06 的 `ProjectWebConfiguration` 已用它，**但 M06 没有 `PUT` / `PATCH` 之外的写方法**） |
| Q3 | 前端 `Can` 组件的权限判定是否支持「项目角色」维度 | §3.3 的 `myRole` 与 `asGovernor` 要驱动按钮的显示。若 `Can` 只支持权限点，前端需要另一套组件（`RequirementRoleGuard`，与 M06 的 `ProjectRoleGuard` 同构） | 读 `frontend/src/modules/project/components/` 下是否有 `ProjectRoleGuard`（M06 的 `07-ui-pages.md` §5.3 提到过它） |
| Q4 | M06 的 `ProjectVisibilityFacade` 是否已被接受（本稿 §12 的硬前置） | 若 M06 不接受新增这个 Facade，M07 的整个可见性方案要重做 | 评审 M06 的 `04-api-contract.md` 是否新增了该契约 |
| Q5 | 附件上传的实际流程（`03-database-design.md` §12 Q3 的同一条） | §7.1 的 `storageKey` 由前端生成的假设依赖「前端直传」的流程 | 查 M19 的设计文档是否存在；查实施文档是否有对象存储的规划 |

> **Q1 是唯一可能影响 API 形状的一项**：若 `Result.failure` 不支持 `data`，
> §4.6 的错误响应形状要改（把「哪几个子需求」放进 `message`，或改用一个
> 「成功但带 `blockers`」的形状）。**编码前必须确认。**

> **`degradations` 现在同时覆盖「运行期调用失败」（2026-10-28 补）**：
> 原先适配器只按「门面 Bean 是否存在」（装配期事实）决定要不要给降级记录，
> 因此 M04 在运行期抛数据访问异常、读路径降级为空时，响应里**没有任何提示**——
> 用户看到「自定义字段区是空的」会以为本来就没配。
> 现由 Core 的 `DegradationCollector`（基于 `RequestContextHolder` 的请求属性，
> 与 `PersistentAuditEventPublisher` 同一取舍）记录本次请求内被降级的依赖，
> 各适配器的 `degradations()` 用 `merge(...)` 汇总并按 `dependency + impact` 去重。
> ⚠️ **去重不是「合并同类」**：不同影响必须用不同的 `impact` 值。
> 若「优先级标签读不到」与「自定义字段读不到」共用同一个 impact，去重会让它们
> 互相吞并，最终留下哪条取决于调用顺序——因此本模块分别使用
> `PRIORITY_LABEL_READ_FAILED` 与 `CUSTOM_FIELD_READ_FAILED`，
> 装配期的 `DEPENDENCY_UNAVAILABLE` 与它们各自并存。
> ⚠️ 并发安全：容器挂在**请求属性**上而非适配器字段——后者是单例，会把 A 请求的失败报进 B。
> ⚠️ 非 HTTP 线程（定时任务、事件订阅者）没有请求上下文，记录是空操作，这是正常情况。

> **M02 的运行期调用失败也已按同一规则处理（2026-10-28 补）**：
> `OrganizationFacadeAdapter` 的 `requireEmployee` / `requireDepartment`（写路径）
> 在 `DataAccessException` 时抛 `REQUIREMENT_ORGANIZATION_UNAVAILABLE`（503）；
> `findEmployeeQuietly` / `findEmployeeByUserIdQuietly`（读路径）降级为空并记入
> `DegradationCollector`，impact 为 `EMPLOYEE_READ_FAILED`。
> ⚠️ **员工不存在 ≠ 组织模块不可用**：门面返回空 `Optional` 时是 400
> 「员工不存在或已离职」（用户该换个人），只有**抛出**才是 503。
> 两者对用户的指引完全相反，不能合并。
> ⚠️ 部门查询只在写路径（自定义字段 `department` 引用校验），失败即 503、不产生降级记录。

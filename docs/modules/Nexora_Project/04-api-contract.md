# Nexora_Project API 契约

> 依据：实施文档 §44（API 规范）、§45（返回规范）、§16（M06 业务）、
> §56（数据隔离）、§57（Secrets）、§13（权限命名）
> 前缀：`/api/v1/projects`　状态：设计稿

---

## 1. 通用约定

### 1.1 响应体（§45）

```json
{ "code": "SUCCESS", "message": "success", "data": {}, "traceId": "..." }
```

分页 `data`：`{ "records": [], "page": 1, "pageSize": 20, "total": 100 }`

### 1.2 通用规则

| 规则 | 说明 |
|---|---|
| DTO 与领域模型分离 | 请求/响应 DTO 不暴露领域实体（§44） |
| **租户上下文** | **租户一律取自服务端上下文（`TenantContext`），任何接口都不接受客户端指定 `tenantId`**——查询参数、请求体、请求头都不行（沿用 M04 决策 D30 与 M05 决策 D51） |
| **企业上下文** | 项目接口**不接受客户端指定 `organizationId` 来决定可见性**；`organizationId` 只作为**创建项目时的归属**与**列表筛选条件**，且必须落在当前用户的可见范围内（§1.4） |
| **数据范围** | 所有列表与详情接口都受数据范围过滤（`01-module-design.md` §4.1.3）；详情不可见时返回 **404**（不泄露存在性） |
| 校验 | Jakarta Validation |
| 幂等 | 写操作**不提供幂等键**；重复提交由「唯一约束 + 乐观锁」拦截（§1.5） |
| 布尔字段 | 装箱类型 + `@NotNull`（查询参数中可空布尔表示「不过滤」） |
| 高危操作 | 归档、转移负责人、移除成员、降级最后一个负责人需 `confirmed: true` |
| 模块守卫 | 写操作在模块禁用后返回 `MODULE_DISABLED`；**读操作放行**（`01-module-design.md` §4.6.3） |
| 归档项目的写操作 | 一律返回 `PROJECT_ARCHIVED`（409），**读操作正常** |
| 审计 | 所有写操作走 `CommandSupport.audit(...)`（`01-module-design.md` §10） |

### 1.3 本模块错误码（`ProjectErrorCode`）

定义在 `com.nexora.project.domain`，不堆进 `Nexora_Core.ErrorCode`
（AGENTS.md：不把 Common 变成业务垃圾桶）。

| 错误码 | HTTP | 说明 |
|---|---|---|
| `PROJECT_NOT_FOUND` | 404 | 项目不存在，或不在当前用户的可见范围内 |
| `PROJECT_CODE_INVALID` | 400 | 项目编码格式非法（须 `^[A-Z][A-Z0-9]{1,9}$`） |
| `PROJECT_CODE_DUPLICATE` | 409 | 编码在本租户内已被占用 |
| `PROJECT_NAME_INVALID` | 400 | 名称空白或超长 |
| `PROJECT_ORGANIZATION_REQUIRED` | 400 | 未指定归属企业 |
| `PROJECT_ORGANIZATION_NOT_FOUND` | 404 | 归属企业不存在或不属于本租户 |
| `PROJECT_ORGANIZATION_DISABLED` | 409 | 归属企业已停用，不可在其下创建项目 |
| `PROJECT_ORGANIZATION_UNAVAILABLE` | 503 | **依赖降级**：组织模块不可用，无法校验企业/员工（`01-module-design.md` §4.6.3） |
| `PROJECT_ARCHIVED` | 409 | 项目已归档，内容只读 |
| `PROJECT_NOT_ARCHIVED` | 409 | 项目未归档，无法执行恢复 |
| `PROJECT_CONCURRENT_MODIFICATION` | 409 | 乐观锁冲突（`version` 不匹配），请刷新后重试 |
| `PROJECT_LEAD_NOT_FOUND` | 404 | 指定的负责人不存在或不在该项目成员中 |
| `PROJECT_MEMBER_NOT_FOUND` | 404 | 项目成员不存在 |
| `PROJECT_MEMBER_DUPLICATE` | 409 | 该员工已是项目成员 |
| `PROJECT_MEMBER_EMPLOYEE_NOT_FOUND` | 404 | 员工不存在或不属于本租户 |
| `PROJECT_MEMBER_EMPLOYEE_INACTIVE` | 409 | 员工已离职或已禁用，不可加入项目 |
| `PROJECT_MEMBER_LIMIT_EXCEEDED` | 400 | 成员数已达上限（默认 500） |
| `PROJECT_LAST_OWNER_REMOVAL` | 409 | 不能移除或降级项目最后一个负责人 |
| `PROJECT_ROLE_INSUFFICIENT` | 403 | 项目内角色不足（如 `VIEWER` 尝试写） |
| `PROJECT_CYCLE_NOT_FOUND` | 404 | 迭代不存在 |
| `PROJECT_CYCLE_STATE_INVALID` | 409 | 迭代状态不允许该操作（如已有 ACTIVE 迭代时再激活） |
| `PROJECT_CYCLE_DATE_INVALID` | 400 | 迭代起止日期非法（`start > end`） |
| `PROJECT_MILESTONE_NOT_FOUND` | 404 | 里程碑不存在 |
| `PROJECT_LABEL_NOT_FOUND` | 404 | 标签不存在 |
| `PROJECT_LABEL_CODE_DUPLICATE` | 409 | 标签编码在该项目内已存在 |
| `PROJECT_LABEL_COLOR_INVALID` | 400 | 标签颜色格式非法 |
| `PROJECT_VIEW_NOT_FOUND` | 404 | 视图不存在，或为他人私有视图 |
| `PROJECT_VIEW_LIMIT_EXCEEDED` | 400 | 视图数已达上限（默认 100） |
| `PROJECT_VIEW_LAYOUT_INVALID` | 400 | 视图布局不在枚举内 |
| `PROJECT_VIEW_FILTER_INVALID` | 400 | 视图筛选条件不是合法 JSON 或超长 |
| `PROJECT_CUSTOM_FIELD_UNKNOWN` | 400 | 自定义字段定义不存在（或不属于 `entityType = project`） |
| `PROJECT_CUSTOM_FIELD_DISABLED` | 400 | 该自定义字段已停用 |
| `PROJECT_CUSTOM_FIELD_REQUIRED_MISSING` | 400 | 必填自定义字段未提供取值 |
| `PROJECT_CUSTOM_FIELD_TYPE_MISMATCH` | 400 | 自定义字段取值与类型不符 |
| `PROJECT_CUSTOM_FIELD_REFERENCE_INVALID` | 400 | `user` / `department` / `project` 类型的引用无效 |
| `PROJECT_CUSTOM_FIELD_UNSUPPORTED_TYPE` | 400 | 字段类型依赖未交付模块（如 `server` → M10） |
| `PROJECT_CUSTOM_FIELD_SENSITIVE_VALUE` | 400 | 取值命中凭据形态，拒绝写入（§57） |
| `PROJECT_DOC_LINK_NOT_FOUND` | 404 | 文档链接不存在 |
| `PROJECT_DOC_LINK_URL_INVALID` | 400 | URL 非法（须 `http` / `https` 绝对地址） |
| `PROJECT_DOC_LINK_LIMIT_EXCEEDED` | 400 | 文档链接数已达上限（默认 50） |
| `PROJECT_DATA_SCOPE_UNSUPPORTED` | 403 | 数据范围类型 `CUSTOM` 第一阶段不支持 |
| `PROJECT_DEPENDENCY_UNAVAILABLE` | 503 | 依赖模块不可用（通用降级码，见 §1.6） |
| `PROJECT_API_DEPENDENCY_MISSING` | 500 | api 包调用方（M07/M08/M09）缺少必要参数（防御性） |
| `UNAUTHORIZED` / `FORBIDDEN` / `MODULE_DISABLED` / `CONFIRMATION_REQUIRED` / `TENANT_REQUIRED` | 401 / 403 / 503 / 428 / 400 | 取自 `Nexora_Core.ErrorCode` |

**`PROJECT_NOT_FOUND` 同时表示「不存在」与「不可见」是刻意的**（决策 D58）：
返回 403 等于确认「这个 id 存在」，攻击者可以用它枚举项目数量与 id 空间
（与 M05 的详情接口决策 D109 同一思路）。

### 1.4 `organizationId` 在接口里的三种角色（**必须分清**）

| 场景 | `organizationId` 的角色 | 校验 |
|---|---|---|
| 创建项目（`POST /projects`） | **归属声明** | 必须存在、属于本租户、未停用；且**必须在当前用户的企业可见范围内**（否则用户可以往任意企业塞项目） |
| 列表筛选（`GET /projects?organizationId=5`） | **收窄条件** | 与数据范围**取交集**：若 `5` 不在可见范围内，返回空列表（而不是 403——避免探测企业是否存在） |
| 详情 / 子资源 | **不接受** | 项目 id 已唯一确定归属；企业信息从项目读取 |

**「创建时校验企业可见范围」这一条容易被漏**：若只校验「企业存在」，
一个数据范围是「本企业」的用户可以创建**别的企业的**项目——
虽然他自己看不到（列表被过滤），但**那个企业的人会看到**，
等于「任何人都能往别的企业注入数据」。这是**写入侧的越权**，
比读取侧更隐蔽（读取侧至少还有过滤兜底）。

### 1.5 为什么不提供幂等键

| 备选 | 说明 |
|---|---|
| **A（本稿）**：不提供 | 重复创建项目会被 `uk_project_code` 拦住（编码唯一）→ `PROJECT_CODE_DUPLICATE`；重复加成员会被 `uk_project_member` 拦住 → `PROJECT_MEMBER_DUPLICATE`；并发更新由乐观锁拦住 → `PROJECT_CONCURRENT_MODIFICATION` |
| B：请求头 `Idempotency-Key` + 幂等表 | 需要额外的幂等记录表与清理策略。M01–M05 均未引入 |

**A 成立的前提是「所有写操作都有天然的唯一约束或版本校验」**——本模块确实如此。
若将来引入「没有天然唯一键」的写操作（如「记录一次项目活动」），则需要重新评估。

### 1.6 降级响应的形状

当依赖模块不可用导致降级时，**成功的响应也会带降级标记**（不是错误）：

```json
{
  "code": "SUCCESS",
  "message": "success",
  "data": {
    "records": [
      { "id": 100, "code": "NEX", "name": "Nexora 平台",
        "organizationId": 7, "organizationName": null, "leadEmployeeName": null }
    ],
    "page": 1, "pageSize": 20, "total": 3
  },
  "traceId": "...",
  "degradations": [
    { "dependency": "organization", "impact": "ORGANIZATION_NAME_UNAVAILABLE",
      "hint": "组织模块当前不可用，企业名与成员姓名暂时无法解析" }
  ]
}
```

> **⚠️ `degradations` 在 `Result` 的顶层，不是 `data` 的一个字段。**
>
> 本节此前的样例把 `degradations` 写在了 `data`（`PageResult`）**内部** —— 那是错的，
> 而且这个错误**直接导致前端整条通道没接**：`types.ts` 与 `lib/project-format.ts`
> 据此推断「分页统一用 `PageResult`，**没有承载 `degradations` 的位置**」，
> 于是 `api.ts` 四个读接口全部用 `api.get`，降级在客户端第一层就被丢掉，
> 界面只能由「名称为 `null`」**反推**降级（= 「读不到当没有」）。
> 2026-10-31 修正样例并接上通道，详见 §1.6.2。
>
> 判据：**`degradations` 是信封的字段，与 `data` 的形状无关**；
> 文档里的样例 JSON 若把两者嵌套错，会变成实现阶段的错误前提。

| 项 | 说明 |
|---|---|
| `degradations` 是可选数组 | 无降级时**不出现该字段**（不是空数组），前端要能处理字段缺席 |
| **只有「读」才有降级成功响应** | 「写」在依赖不可用时一律**失败**（`PROJECT_ORGANIZATION_UNAVAILABLE`），因为写需要真实校验（企业存在、员工在职），拿不到就不能放行 |
| 前端必须展示降级提示 | 静默降级会让「组织模块挂了」表现为「企业名都是数字」，而没人知道为什么（`01-module-design.md` §4.6.3） |

> **✅ 实现已补齐（2026-10-29 核对，更正本条旧说法）**：
> 原文说「`degradations` 当前未实现、只做日志降级」——**已不成立**。
> 实际实现是 `Result.success(data, degradations)` 的**响应级**承载
> （`ProjectController` 三处 + `ProjectMemberController` 一处），
> 不依赖 `PageResult` 加字段。
>
> **但「后端补了」不等于「前端在兑现」**：前端到 2026-10-31 才接上（§1.6.2）。
> 上一句「本节的设计意图已经在兑现」当时只核对了后端——这类「只核一半」的结论
> 会让缺口在文档里看起来已经关闭。

#### 1.6.1 M02 适配器的实现补齐表（2026-10-29，第九十八轮）

**「不可用」有两种**，此前只处理了第一种：门面 Bean **缺失**（装配期），
以及门面存在但**调用抛 `DataAccessException`**（运行期）。
M02 的 `OrganizationQueryFacadeImpl` 只是
`repository.findByTenantAndId(...).map(...)`，**不做异常翻译** ⇒ 第二种**可达**。
此前它一路冒到 `GlobalExceptionHandler` 的兜底分支变成 **500**。

| 方法 | 调用失败时 | 降级 `impact` |
|---|---|---|
| `requireOrganization` / `requireEmployee` / `requireActiveEmployee` | 抛 **503**（`PROJECT_ORGANIZATION_UNAVAILABLE`）并**保留 `cause`** | 不记录（写请求整体失败，响应无 `data`） |
| `findOrganizationQuietly` / `findEmployeeQuietly` / `findEmployeeByUserIdQuietly` / `findDepartmentQuietly` | 空 `Optional` | `ORGANIZATION_READ_FAILED` |
| `listDepartmentsQuietly` | 空列表 | `ORGANIZATION_READ_FAILED` |
| `degradations()` | 装配期那条 `ORGANIZATION_NAME_UNAVAILABLE` + 运行期 `ORGANIZATION_READ_FAILED` | — |

**写路径为什么不能降级**（三个都是「看起来合理的 4xx」）：

| 方法 | 降级后的后果 |
|---|---|
| `requireOrganization` | 空 → `PROJECT_ORGANIZATION_NOT_FOUND`（**404**），用户会去核对一个本来正确的企业 id |
| `requireEmployee` | 空 → `PROJECT_MEMBER_EMPLOYEE_NOT_FOUND`（**404**） |
| `requireActiveEmployee` | `false` → `PROJECT_MEMBER_EMPLOYEE_INACTIVE`（**409**「已离职或已禁用」），排查者会去查一个状态正常的员工 |

与 M08 的 `isTaskWritable`、M09 的 `isRequirementWritable` 是同一条判据：
**判定入口不能降级**。`degradations()` 用 `merge(DEPENDENCY, declared)`，
只合并本适配器的记录（否则上层逐适配器拼接时一条降级会报 N 次）。

#### 1.6.2 前端侧的通道：2 个 `impact`、4 个端点（2026-10-31 补齐）

**后端实发的 `impact` 只有 2 个**（`grep 'IMPACT_[A-Z_]* = "'` 实测，
都在 `OrganizationFacadeAdapter` 里）：

| `impact` | 何时产生 | 用户能做什么 |
|---|---|---|
| `ORGANIZATION_NAME_UNAVAILABLE` | M02 的 Bean **不在**（模块未装配） | 联系管理员 |
| `ORGANIZATION_READ_FAILED` | M02 在，但**这一次调用抛了** | 稍后重试 |

两者**必须分开**（后端注释原文：降级按 `dependency + impact` 去重，共用一个值会让
「模块整体没装配上」与「这一次查库失败」互相吞并，最终留下哪条取决于调用顺序）。
前端的措辞也必须分开——用户能做的事一样，但管理员要查的东西完全不同。

**前端 `types.ts` 此前叫 `DEGRADATION_IMPACT_LABELS`，有 4 个键**：

```
ORGANIZATION_NAME_UNAVAILABLE   ✅ 真的存在
EMPLOYEE_NAME_UNAVAILABLE       ❌ 后端从来没有发过
DEPARTMENT_NAME_UNAVAILABLE     ❌ 同上
CUSTOM_FIELD_UNAVAILABLE        ❌ 同上
ORGANIZATION_READ_FAILED        ❌ **真实存在，但不在表里**
```

即：4 个键里 3 个是设计期拟的名字，而唯一新加的真实值缺席。
照那张表写 `switch` 的结果是**一条都命中不了，全部走兜底**。
这与 M09 第一百四十九轮、M08 第一百五十轮是同一个病：**前端照一份过期的清单写映射**。
2026-10-31 改为 `DEGRADATION_IMPACTS` / `DEGRADATION_DEPENDENCIES`，
并在注释里写明「这张表必须与 `grep` 结果一一对应」。

**带 `degradations` 的端点共 4 个**：

| 端点 | 前端方法 | 渲染提示条 |
|---|---|---|
| `GET /projects` | `api.getEnvelope` | ✅ 项目列表页 |
| `GET /projects/my` | `api.getEnvelope` | ✅ 项目列表页（`?scope=my`） |
| `GET /projects/{id}` | `api.getEnvelope` | ✅ `ProjectLayout` 页头（所有 Tab 共用） |
| `GET /projects/{id}/members` | `api.get`（**刻意**） | — |

`members` 不接的理由：它的降级与详情**同源**（都是 M02 解析姓名），而成员页是
`ProjectLayout` 的 Tab —— 外壳的详情请求必然先到，提示条已在页头渲染过一次。
同一页最多一条降级提示（与 M08 把 `change-logs` 留在 `api.get` 同一条判断）。

> **★ 改成 `getEnvelope` 会打断跨模块消费方，但 `tsc` 会抓到**
>
> `useProjectList` 被 **3 个别的模块**复用：M07 与 M08 的 `use-visible-projects`、
> M11 的 `LinkProjectDialog`（外加本模块的 `ProjectCodeInput`）。它们都写
> `query.data?.records ?? []` —— 改成信封后这一句会静默得到 `[]`，
> **项目选择器永远是空的且不报错**。
>
> 本轮实测：`npm run typecheck` 一次报出 4 个文件 6 处
> `Property 'records' does not exist on type 'ApiEnvelope<PageResult<...>>'`。
> 这是少见的「类型检查真的挡住了运行期静默错误」的场景 ——
> 因此**改这一层时必须跑 typecheck，不能只跑测试**（测试只覆盖本模块）。

---

## 2. 项目（主体）

### 2.1 创建项目

```
POST /api/v1/projects
```

创建要求当前会话为正数业务租户；平台租户 `0` 返回 `400 TENANT_REQUIRED`，在企业查询、编码查重及写入之前拒绝。
`organizationId` 是内部数字主键，不是企业编码（例如 `wdsg`）。前端通过现有
`GET /organizations?status=ACTIVE&keyword=...&page=1&pageSize=100` 按名称 / 编码搜索候选，
显示「名称（编码）」并提交所选记录的 `id`。该接口按当前会话租户隔离，不代表项目创建授权；
最终仍由项目创建入口校验企业归属、状态和数据范围，不能通过选企业改变会话租户。

请求：

```json
{
  "organizationId": 7,
  "code": "NEX",
  "name": "Nexora 平台建设",
  "description": "一体化 SaaS 平台",
  "leadEmployeeId": 88,
  "startDate": "2026-09-01",
  "targetDate": "2027-03-31",
  "customFields": { "12": "500000", "15": "2026-12-31" }
}
```

| 字段 | 必填 | 校验 |
|---|---|---|
| `organizationId` | 是 | 企业存在、属于本租户、未停用、**在可见范围内**（§1.4） |
| `code` | 是 | `^[A-Z][A-Z0-9]{1,9}$`，租户内唯一（服务端 `toUpperCase` 归一） |
| `name` | 是 | 1–128，去首尾空白后非空 |
| `description` | 否 | ≤ 2000 |
| `leadEmployeeId` | 否 | 员工存在、在职。**若给出，则自动成为项目 `OWNER` 成员**（见下） |
| `startDate` / `targetDate` | 否 | `startDate <= targetDate` |
| `customFields` | 否 | 字段标识 → 值；校验见 `02-domain-model.md` §9.4 |

**响应**：`{ "id": 100 }`（201）

**行为约定**：

| 约定 | 说明 |
|---|---|
| **创建者自动成为 `OWNER` 成员** | 否则「刚建的项目自己改不了设置」（创建者需要 `project:update` 权限点 + 项目角色）。创建者通过 `OrganizationQueryFacade.findEmployeeByUserId` 解析为员工；**解析不到员工时**（如平台管理员没有员工档案）→ 不自动加成员，但项目仍创建成功，并在响应里提示 |
| `leadEmployeeId` 与创建者不同时 | 两人都是 `OWNER`（`02-domain-model.md` §2.4 不变式 2 只要求「至少一个」） |
| 自定义字段与项目**同一事务** | 若自定义字段校验失败，项目不创建。**不能出现「项目建好了但字段报错」**——那会留下一个不完整的项目 |
| 审计 | `project.create`，`resourceId = <projectId>`，`detail` 含编码与名称（**不含自定义字段的值**，见 `01-module-design.md` §10） |

### 2.2 项目列表

```
GET /api/v1/projects
```

| 参数 | 类型 | 必填 | 说明 |
|---|---|---|---|
| `organizationId` | `Long` | 否 | 按归属企业筛选（与数据范围取交集） |
| `status` | `String` | 否 | `ACTIVE` / `ARCHIVED`；**默认只返回 `ACTIVE`** |
| `leadEmployeeId` | `Long` | 否 | 按负责人筛选 |

> **⚠️ 实现修正（2026-09-20 核对）**：本参数**当前不支持**——
> 仓储的查询条件对象没有该维度。请求它会被**显式拒绝（400）**，
> 而不是静默忽略（静默忽略会让用户以为「筛过了」）。
> 前端因此**不提供**该筛选项。要支持需在 `ProjectQuery` 与仓储层加维度。
| `memberEmployeeId` | `Long` | 否 | 按成员筛选（「他参与了哪些项目」） |
| `labelCode` | `String` | 否 | 按标签筛选（需与 `projectId` 语义区分：见下） |
| `keyword` | `String` | 否 | 关键字，匹配 `code` 或 `name`（`ILIKE '%kw%'`） |
| `page` / `pageSize` | `int` | 否 | 默认 1 / 20，`pageSize ≤ 100` |

响应：

```json
{
  "records": [
    {
      "id": 100,
      "code": "NEX",
      "name": "Nexora 平台建设",
      "description": "一体化 SaaS 平台",
      "organizationId": 7,
      "organizationName": "示例科技有限公司",
      "status": "ACTIVE",
      "leadEmployeeId": 88,
      "leadEmployeeName": "张三",
      "startDate": "2026-09-01",
      "targetDate": "2027-03-31",
      "memberCount": 12,
      "cycleCount": 6,
      "milestoneCount": 4,
      "archivedAt": null,
      "createdAt": "2026-09-01T08:00:00Z",
      "updatedAt": "2026-09-17T10:22:31Z",
      "myRole": "OWNER",
      "governor": false
    }
  ],
  "page": 1, "pageSize": 20, "total": 3
}
```

| 字段 | 说明 |
|---|---|
| `organizationName` / `leadEmployeeName` | **按需解析**（走 M02，企业快照有缓存）；组织模块不可用时为 `null` + `degradations` |
| `memberCount` / `cycleCount` / `milestoneCount` | **子查询聚合**（不落冗余列，`03-database-design.md` §3.2）。**列表页的计数只统计 `ACTIVE` 成员与未删除要素** |
| `myRole` | 当前用户在该项目的**项目角色**（`OWNER` / `MEMBER` / `VIEWER` / `null`）。前端据此控制按钮显隐；**真正的拦截在后端**（权限点 + 项目角色） |
| `governor` | 当前用户是否因数据范围为 `ALL` 而在本项目内等同 `OWNER`（决策 D78）。**与 §2.3 详情响应的同名字段同源**（均取自 `ProjectAccessGuard.governor()`） |

> **`governor` 为什么也出现在列表项里**（2026-09-26 补充，O-25 遗留）
>
> 它是**用户级事实**——只看数据范围，与具体项目无关，因此同一响应里
> **每一项的值必然相同**。放在列表项里不是为了表达「每个项目各自是不是」，
> 而是让前端**不必为了判断「我能不能写」而逐个项目去调详情接口**。
>
> 起因：`RequirementFormDialog`（新建需求）用可见项目列表的 `myRole` 判断
> 「选中的项目里我是不是成员」，对治理者显示红字「后端会拒绝创建」——
> 而治理者其实**会被后端放行**。它只提示、不禁用提交按钮，所以不是门禁，
> 但会**劝退一个本可成功的操作**。补上该字段后，前端可用与详情同源的判定
> （`roleAtLeastOrGovernor(..., governor)`）而不必另写一套。
>
> 代价如实登记：治理者是用户级事实，却在**每一条列表项**上重复。这是刻意的——
> 另一种做法（让前端为每个候选项目各调一次详情）会把一个 O(1) 的判定变成 O(n) 请求。

**`labelCode` 为什么不接受**：标签是**项目内私有**的（`02-domain-model.md` §6），
「按标签筛选项目」在跨项目语境下没有唯一语义（项目 A 的 `high` 与项目 B 的 `high` 是不同标签）。
**按标签筛选是「项目内的视图」的能力**（由 M08 的看板实现），不是项目列表的能力。
**记为决策 D59**，若评审要求支持，则需明确「标签按编码跨项目匹配」这一语义。

### 2.3 项目详情

```
GET /api/v1/projects/{id}
```

响应：与列表项同构 + 以下字段：

```json
{
  "customFields": [
    { "fieldId": 12, "code": "budget", "label": "预算", "fieldType": "decimal",
      "value": "500000", "required": false, "enabled": true }
  ],
  "members": [
    { "id": 1, "employeeId": 88, "employeeName": "张三", "userId": "42",
      "role": "OWNER", "departmentId": 5, "departmentName": "研发部",
      "status": "ACTIVE", "joinedAt": "2026-09-01T08:00:00Z" }
  ],
  "docLinks": [ { "id": 1, "title": "技术方案", "url": "https://...", "sortOrder": 10 } ],
  "version": 3
}
```

| 项 | 说明 |
|---|---|
| `customFields` | 由 `CustomFieldFacade.definitions` + `.values` 合并而成；**只返回启用中的字段定义**（停用的定义不再展示，但历史取值不删） |
| `members` | 默认只返回 `ACTIVE` 成员；`includeInactive=true` 时一并返回（`INACTIVE` 用于「历史成员」视角） |
| `version` | **必须返回**：更新接口需要它做乐观锁（§2.4）。不返回会让调用方无法更新 |
| 详情**不返回**迭代 / 里程碑 / 标签 / 视图 | 它们各有独立的分页接口（§3–§6）。**详情不聚合全部子资源**：项目可能有上百个成员与几十个迭代，一次性返回会让详情接口变成最慢的接口 |

### 2.4 更新项目

```
PATCH /api/v1/projects/{id}
```

请求（**局部更新，只传要改的字段**）：

```json
{ "name": "Nexora 平台建设（一期）", "leadEmployeeId": 90, "version": 3 }
```

| 规则 | 说明 |
|---|---|
| `code` **不可修改** | 编码会被外部系统引用（`02-domain-model.md` §2.2）。请求里带 `code` 返回 `PROJECT_CODE_INVALID` |
| `version` **必填** | 乐观锁。不匹配 → `PROJECT_CONCURRENT_MODIFICATION`（409） |
| `leadEmployeeId` 变更 | 等价于**转移负责人**：需要 `confirmed: true` + 高危审计 + 同时把新负责人提升为 `OWNER`（§2.5） |
| 归档项目 | 拒绝 → `PROJECT_ARCHIVED` |
| 审计 | `project.update`，`detail` 记录**改了哪些字段**（不记值，`01-module-design.md` §10） |

### 2.5 转移负责人（独立接口，**高危**）

```
POST /api/v1/projects/{id}/transfer-lead
```

```json
{ "newLeadEmployeeId": 90, "keepOldLeadAsOwner": true, "confirmed": true }
```

| 项 | 说明 |
|---|---|
| 前置 | `newLeadEmployeeId` 必须是**该项目的 `ACTIVE` 成员**（否则 `PROJECT_LEAD_NOT_FOUND`）——「把项目交给一个不在项目里的人」是一个可疑的操作，先加成员再转移 |
| `keepOldLeadAsOwner` | `true`（默认）：原负责人保留 `OWNER`；`false`：原负责人降为 `MEMBER`（**若他是唯一负责人则拒绝** → `PROJECT_LAST_OWNER_REMOVAL`） |
| 为什么独立接口而不是 `PATCH` 的一个字段 | 转移负责人是**高危动作**（转移项目控制权），需要独立的高危审计动作名与二次确认。混在 `PATCH` 里会让「改个名字」与「换负责人」走同一条审计动作 |
| 审计 | `project.transfer-lead`，**高危**，`detail` 含新旧负责人标识 |

### 2.6 归档 / 恢复归档

```
POST /api/v1/projects/{id}/archive      { "confirmed": true }
POST /api/v1/projects/{id}/unarchive
```

| 项 | 归档 | 恢复 |
|---|---|---|
| 前置状态 | `ACTIVE` | `ARCHIVED` |
| 状态不符 | `PROJECT_ARCHIVED` | `PROJECT_NOT_ARCHIVED` |
| 二次确认 | **需要** | 不需要 |
| 高危审计 | ✅ `project.archive` | ❌ `project.unarchive` |
| 副作用 | **无**（不关迭代、不动成员，`02-domain-model.md` §2.5） | 无 |
| 事件 | `ProjectArchivedEvent` | `ProjectUnarchivedEvent` |

**响应**：`204 No Content`

> **归档不做任何数据变更这一点必须在契约里写明**：否则使用者会期望
> 「归档时进行中的迭代自动关闭」，而那个行为**我们刻意不做**
> （`02-domain-model.md` §2.5：不可见的副作用在恢复时无法还原）。

---

## 3. 项目成员

```
GET    /api/v1/projects/{id}/members
POST   /api/v1/projects/{id}/members
PATCH  /api/v1/projects/{id}/members/{memberId}
DELETE /api/v1/projects/{id}/members/{memberId}?confirmed=true
```

### 3.1 成员列表

| 参数 | 说明 |
|---|---|
| `status` | `ACTIVE`（默认）/ `INACTIVE` / `ALL` |
| `role` | 按项目角色筛选 |
| `departmentId` | 按部门筛选（展示用，不做数据范围） |
| `keyword` | 匹配姓名 / 工号（**服务端解析姓名后再匹配**，见下） |
| `page` / `pageSize` | 默认 1 / 20，上限 200 |

**`keyword` 的实现顺序是一个需要注意的点**：

```text
若先按 keyword 过滤再解析姓名 → 无法过滤（库里只有 employeeId，没有姓名）
正确顺序：① 按项目取成员（≤ 200 条）→ ② 批量解析姓名 → ③ 按 keyword 过滤 → ④ 分页
```

**代价**：`keyword` 过滤时无法用数据库分页（必须在内存里过滤）。
**缓解**：成员上限 500（`02-domain-model.md` §3.6），内存过滤可接受。
**记为决策 D60**：若成员上限放开到数千，这个实现需要改成「姓名冗余列 + 索引」。

### 3.2 添加成员

```
POST /api/v1/projects/{id}/members
```

```json
{ "employeeIds": [88, 90], "role": "MEMBER" }
```

| 项 | 说明 |
|---|---|
| **支持批量** | 加成员几乎总是批量操作（拉一个小组进项目）。逐个调用会让「部分成功」成为常态，而用户很难判断哪些成功了 |
| 部分失败 | **整批失败**（同一事务）。返回 `data: { "failed": [{ "employeeId": 90, "code": "PROJECT_MEMBER_EMPLOYEE_INACTIVE" }] }` 与 400，**不写任何一条** |
| 校验 | 员工存在（M02）、在职（M02）、未重复、未超上限 |
| 项目角色 | `role` 应用于本批全部；逐个调角色用 `PATCH` |
| 归档项目 | 拒绝 → `PROJECT_ARCHIVED` |
| 审计 | `project.member.add`（**每条成员一条审计**，而不是一批一条——审计要能回答「谁被加进来了」） |

**为什么「整批失败」而不是「尽力而为」**：尽力而为会让「加了 3 个、失败 2 个」
变成需要人工核对的中间状态。整批失败让人修正输入后重试，**语义清晰**。

### 3.3 变更项目角色

```
PATCH /api/v1/projects/{id}/members/{memberId}
```

```json
{ "role": "VIEWER" }
```

| 校验 | 失败 |
|---|---|
| 成员存在且属于该项目 | `PROJECT_MEMBER_NOT_FOUND` |
| 目标是 `OWNER` 且要降级，且他是**最后一个** `OWNER` | `PROJECT_LAST_OWNER_REMOVAL` |
| 目标已是 `INACTIVE` | `PROJECT_MEMBER_NOT_FOUND`（`INACTIVE` 不参与角色变更，需先重新加入） |
| 项目已归档 | `PROJECT_ARCHIVED` |
| 项目角色不足（调用者不是 `OWNER`） | `PROJECT_ROLE_INSUFFICIENT`（403） |
| 审计 | `project.member.role-change`，**高危**，`detail` 含新旧角色 |

### 3.4 移除成员（**高危**）

```
DELETE /api/v1/projects/{id}/members/{memberId}?confirmed=true
```

| 项 | 说明 |
|---|---|
| 行为 | `member_status = INACTIVE`、`left_at = now()`、`left_reason = REMOVED`（**不删行**，`03-database-design.md` §3.4） |
| 最后一个 `OWNER` | 拒绝 → `PROJECT_LAST_OWNER_REMOVAL` |
| 二次确认 | 需要 |
| 审计 | `project.member.remove`，**高危**，`detail` 含员工标识与角色 |
| 事件 | `ProjectMemberRemovedEvent(reason = REMOVED)` |
| 副作用 | **无**（不动该成员在 M07/M08 里已指派的工作。那是 M07/M08 的事，且它们的指派记录应保留） |

> **「移除成员不做任何跨模块副作用」是有意的**：一个常见的期望是
> 「移除成员时把他名下的任务转给别人」。但那需要 M06 依赖 M08（禁止），
> 且「转给谁」是猜测。正确的做法是 M08 在它自己的成员变更视图里提示「有 N 个任务待重新指派」。

### 3.5 「我的项目」

```
GET /api/v1/projects/my
```

| 项 | 说明 |
|---|---|
| 语义 | 当前登录用户作为 `ACTIVE` 成员参与的项目 |
| 实现 | 按 `user_id` 查 `project_member`（`idx_project_member_user`），**不受数据范围收窄**（自己参与的项目必然可见） |
| 为什么独立接口 | 「我的项目」是最常用的入口（首页 / 侧栏），且它**不需要数据范围解析**（少一次 M03 调用）。放在 `GET /projects` 上做成 `scope=mine` 会让列表接口承担两种语义 |
| 无账号 / 无员工档案 | 返回空列表（**不报错**）：平台管理员可能没有员工档案，这不是错误 |

---

## 4. 迭代（Cycle）

```
GET    /api/v1/projects/{id}/cycles
POST   /api/v1/projects/{id}/cycles
PATCH  /api/v1/projects/{id}/cycles/{cycleId}
POST   /api/v1/projects/{id}/cycles/{cycleId}/activate
POST   /api/v1/projects/{id}/cycles/{cycleId}/close
DELETE /api/v1/projects/{id}/cycles/{cycleId}
```

| 接口 | 说明 |
|---|---|
| `GET` | 按 `startDate DESC`；参数 `status` 可筛选 |
| `POST` | `{ "name", "goal", "startDate", "endDate" }`；新建为 `PLANNED` |
| `PATCH` | 改名称/目标/起止日期；**`COMPLETED` 迭代不可改**（`PROJECT_CYCLE_STATE_INVALID`） |
| `activate` | `PLANNED → ACTIVE`；已有 `ACTIVE` 迭代时 → `PROJECT_CYCLE_STATE_INVALID`（库层部分唯一索引兜底） |
| `close` | `ACTIVE → COMPLETED`；**不搬运未完成任务**（`02-domain-model.md` §4.3）；响应里带 `unfinishedHint`（见下） |
| `DELETE` | **只允许删除 `PLANNED` 迭代**（`ACTIVE` / `COMPLETED` 拒绝）——删掉已完成的迭代会丢失「那段时间做了什么」 |

**`close` 的响应**：

```json
{ "id": 3, "status": "COMPLETED",
  "unfinishedHint": "该迭代下可能仍有未完成项。任务搬运请在任务模块中处理。" }
```

**`unfinishedHint` 是纯文本提示，不是数据**：M06 不知道有多少未完成项
（那在 M08）。给一个「可能仍有」的提示，是为了让用户知道**我们没搬**，
而不是让他以为「关了就自动搬好了」。

---

## 5. 里程碑（Milestone）

```
GET    /api/v1/projects/{id}/milestones
POST   /api/v1/projects/{id}/milestones
PATCH  /api/v1/projects/{id}/milestones/{milestoneId}
POST   /api/v1/projects/{id}/milestones/{milestoneId}/complete
POST   /api/v1/projects/{id}/milestones/{milestoneId}/reopen
DELETE /api/v1/projects/{id}/milestones/{milestoneId}
```

| 接口 | 说明 |
|---|---|
| `GET` | 按 `sortOrder` + `targetDate`；参数 `status` 可筛选 |
| `POST` | `{ "name", "description", "targetDate", "sortOrder" }` |
| `PATCH` | 改名称/描述/目标日期/排序 |
| `complete` / `reopen` | `OPEN ⇄ COMPLETED`（**允许回退**，`02-domain-model.md` §5 不变式 2） |
| `DELETE` | 允许（里程碑不承载业务数据）；审计 `project.milestone.delete` |

**里程碑没有 `progress` 字段**（`02-domain-model.md` §5）：请求里带 `progress` 会被忽略
（不是报错——宽容处理未知字段是 Jackson 的默认行为；但**契约里明确写「不支持」**，
避免使用者以为它生效了）。

---

## 6. 标签（Label）与视图（View）

### 6.1 标签

```
GET    /api/v1/projects/{id}/labels
POST   /api/v1/projects/{id}/labels
PATCH  /api/v1/projects/{id}/labels/{labelId}
DELETE /api/v1/projects/{id}/labels/{labelId}
```

| 字段 | 校验 |
|---|---|
| `code` | `^[a-z][a-z0-9_-]{1,63}$`，**项目内唯一**；创建后**不可改**（它会被 M08 引用） |
| `name` | 1–64 |
| `color` | `^#[0-9A-Fa-f]{6}$` 或空 |
| `sortOrder` | ≥ 0 |

**删除标签**：M06 只删自己的定义。**M08 引用了该标签怎么办**——
M06 不检查（依赖方向禁止）。M08 应订阅 `ProjectLabelChangedEvent` 并自行告警
（与 M04 的 `MenuCatalogChangedEvent` → M03 的处理同一模式）。

### 6.2 视图

```
GET    /api/v1/projects/{id}/views
POST   /api/v1/projects/{id}/views
PATCH  /api/v1/projects/{id}/views/{viewId}
DELETE /api/v1/projects/{id}/views/{viewId}
```

| 项 | 说明 |
|---|---|
| 可见性 | `shared = true` 的视图项目内所有 `ACTIVE` 成员可见；`shared = false` **只有 `ownerId` 可见**（他人访问返回 `PROJECT_VIEW_NOT_FOUND`，不泄露存在性） |
| 修改 / 删除权限 | `ownerId` 本人**或**项目 `OWNER` |
| `filter` | JSON 对象；服务端只校验「是合法 JSON」+ 长度 ≤ 4096，**不解析语义**（`02-domain-model.md` §7.2） |
| `layout` | `LIST` / `BOARD` / `CALENDAR` / `TIMELINE` / `TABLE` |
| 上限 | 100/项目 |

**`filter` 的契约声明**：

```json
{
  "name": "我的高优待办",
  "layout": "BOARD",
  "filter": { "assigneeId": 42, "priority": ["HIGH", "URGENT"] },
  "groupBy": "status",
  "sortSpec": "priority:desc,updatedAt:desc",
  "shared": false
}
```

> **服务端不解释 `filter` 的含义**，但**必须校验它是合法 JSON**——
> 否则前端会拿到一个无法 `JSON.parse` 的字符串，而错误发生在**渲染时**（离写入很远）。
> 在写入时拒绝，是「错误尽早暴露」的体现。

---

## 7. 项目级自定义字段

```
GET /api/v1/projects/{id}/custom-fields
PUT /api/v1/projects/{id}/custom-fields
```

### 7.1 读取

`GET` 返回定义 + 取值（与 §2.3 的 `customFields` 同构）。

### 7.2 写入（**项目级写入口**）

```
PUT /api/v1/projects/{id}/custom-fields
```

```json
{ "values": { "12": "500000", "15": null } }
```

| 项 | 说明 |
|---|---|
| 语义 | **整体替换**（不是增量）：未出现在 `values` 里的字段被清空。传 `null` 值表示清空该字段 |
| 空 `values` | **`null` / `{}` 表示「不修改」，不是「清空全部」**（2026-10-28 修正）：不写库、不触发必填校验。原先把它当「清空全部」会绕过必填并删光取值；要清空某字段请提交该字段的空白值 |
| 为什么整体替换 | 与 M04 的 `PUT /custom-field-values` 语义一致（`ReplaceCustomFieldValuesRequest`）。增量语义需要「删除」与「未提供」两个不同的信号，而 JSON 只能表达 `null` |
| 权限 | `project:custom-field:manage` + 项目角色 `≥ MEMBER` |
| 校验 | `ProjectCustomFieldValidator`（`02-domain-model.md` §9.4）：定义存在、启用、必填、类型、引用完整性、敏感值形态 |
| 存储 | **调 M04 新增的 `CustomFieldWriteFacade.replaceValues(...)`**（`01-module-design.md` §4.4.2），M06 不直接写 M04 的表 |
| 事务 | 与「读取当前值做对比」**不要求同一事务**：自定义字段是增强属性，不存在「项目与字段必须同时成功」的约束（与 §2.1 的创建不同——创建时字段失败会让项目不完整） |
| 审计 | `project.custom-field.update`，`detail` 只记**改了哪些字段标识**，不记值（`01-module-design.md` §10） |

**与 M04 的 `PUT /api/v1/system/custom-field-values` 的分工**：

| 入口 | 权限 | 定位 |
|---|---|---|
| `PUT /api/v1/system/custom-field-values` | `system:custom-field:manage` | 系统管理员的批量维护通道（M04 提供） |
| `PUT /api/v1/projects/{id}/custom-fields` | `project:custom-field:manage` + 项目角色 | 业务用户的日常填写通道（M06 提供） |

**两者写同一份数据**（M04 的 `sys_custom_field_value`）。需要评审确认这个分工
（`01-module-design.md` §4.4.2 与决策 D5），**并建议 M04 在其契约里写明二者的定位**。

### 7.3 为什么不提供字段定义管理接口

字段定义的管理（新建/改/删字段）在 M04 的 `/api/v1/system/custom-fields`。
M06 **不代理**这些接口——代理会让「改字段定义」有两种入口，
且 M06 无权判定「谁能改定义」（那是 `system:custom-field:manage`）。

**前端行为**：项目设置页的「自定义字段」区域提供**跳转到 M04 的自定义字段管理页**的链接
（带 `entityType=project` 预筛选），而不是自己实现定义管理。

---

## 8. 文档链接

```
GET    /api/v1/projects/{id}/doc-links
POST   /api/v1/projects/{id}/doc-links
PATCH  /api/v1/projects/{id}/doc-links/{linkId}
DELETE /api/v1/projects/{id}/doc-links/{linkId}
```

| 字段 | 校验 |
|---|---|
| `title` | 1–128 |
| `url` | 绝对 URL，**协议限 `http` / `https`**（`ck_project_doc_link_url_scheme` 库层兜底） |
| `sortOrder` | ≥ 0 |

**只存链接，不存文档内容**（`01-module-design.md` §3，决策 D6）。

---

## 9. 项目统计

```
GET /api/v1/projects/{id}/statistics
```

响应：

```json
{
  "memberCount": 12,
  "activeMemberCount": 11,
  "ownerCount": 2,
  "cycleCount": 6,
  "activeCycle": { "id": 3, "name": "2026-S19", "endDate": "2026-09-26" },
  "milestoneTotal": 4,
  "milestoneCompleted": 1,
  "milestoneCompletionRate": 0.25,
  "docLinkCount": 3,
  "customFieldCompletionRate": 0.67,
  "lastActivityAt": "2026-09-17T10:22:31Z"
}
```

| 项 | 说明 |
|---|---|
| **只统计 M06 自有数据** | 任务数、缺陷数、需求进度**不在本接口**（`01-module-design.md` §4.6.4） |
| `activeCycle` | 最多一个（库层部分唯一索引保证） |
| `customFieldCompletionRate` | 「已填值的必填字段数 / 必填字段总数」；无必填字段时为 `null` |
| `lastActivityAt` | 项目 `updated_at`。**不是「任务最后更新时间」**（那在 M08）。契约里必须写清，否则会被误解 |
| 缓存 | **不缓存**（`01-module-design.md` §8） |

> **本接口的响应形状刻意「看起来不完整」**：没有 `taskCount` / `doneRate`。
> 这是为了让使用者立刻意识到「跨模块统计不在 M06」，
> 而不是先实现一个 `taskCount: 0`（那会让人以为「任务数为 0」是真的）。

---

## 10. 对外 Facade（非 HTTP）

定义在 `com.nexora.project.api`（标 `@NamedInterface("api")`），供 M07/M08/M09 依赖。

```java
/**
 * 项目查询门面，供其它模块依赖。
 *
 * <p>这是 Nexora_Project 对外暴露的查询能力边界。其它模块<strong>只能</strong>
 * 依赖本包与 {@code com.nexora.project.domain.event}，不得引用
 * domain.model / application / adapter / infrastructure 下的任何类型。
 *
 * <p><strong>所有方法显式带 {@code tenantId}</strong>：不提供「不带租户查全部」的重载，
 * 否则调用方很容易写出跨租户查询。
 */
public interface ProjectQueryFacade {

    /** 按标识查项目快照。 */
    Optional<ProjectSnapshot> findById(long tenantId, long projectId);

    /** 批量查项目快照（避免调用方 N+1）。 */
    List<ProjectSnapshot> findAllByIds(long tenantId, Collection<Long> projectIds);

    /**
     * 查某员工在某项目内的项目角色。
     *
     * <p>返回空表示「不是该项目成员」。
     * <strong>本模块不替调用方做权限判定</strong>：调用方拿到角色后自行决定要什么级别
     * （{@code 01-module-design.md} §4.2.5）。
     */
    Optional<String> projectRoleOf(long tenantId, long projectId, long employeeId);

    /** 项目是否可写（未归档）。供 M07/M08 在写操作前快速判定。 */
    boolean isProjectWritable(long tenantId, long projectId);

    /** 查项目成员（`ACTIVE`）。 */
    List<ProjectMemberSnapshot> membersOf(long tenantId, long projectId);

    /** 查项目的标签（供 M08 校验标签引用）。 */
    List<ProjectLabelSnapshot> labelsOf(long tenantId, long projectId);

    /** 查项目的迭代（供 M08 的迭代看板）。 */
    List<ProjectCycleSnapshot> cyclesOf(long tenantId, long projectId);

    /** 查项目在某企业下的数量（供企业停用前的影响评估）。 */
    long countByOrganization(long tenantId, long organizationId, String status);
}
```

```java
public record ProjectSnapshot(
        long id, long tenantId, long organizationId,
        String code, String name, String status,
        Long leadEmployeeId, String startDate, String targetDate,
        String archivedAt, String createdAt, String updatedAt) {
}
```

| 约定 | 理由 |
|---|---|
| `ProjectSnapshot` **不含 `description`** | M07/M08 需要的是「标识 + 名称 + 状态」，长文本会让快照变成实体搬运 |
| `ProjectSnapshot` **不含自定义字段取值** | 需要的一方走 M04 的 `CustomFieldFacade`。M06 不代理（避免多一层**无权限校验**的读路径，与 M05 的 `AuditLogSnapshot` 不含 IP 同理） |
| `ProjectSnapshot` **不含 `organizationName`** | 那是 M02 的数据。需要的一方自己调 M02 |
| 日期用 `String`（ISO-8601） | 与 M04 的 `ResolvedConfig<String>` 同理：跨模块快照的字段类型越简单越好；用 `LocalDate` 会迫使调用方引入同样的类型约定 |
| `projectRoleOf` 返回 `String` 而不是枚举 | 枚举是 `com.nexora.project.api.ProjectRole`（本包内，**可以**用）。**但返回 `String` 让调用方在 `switch` 时不会因为枚举新增值而编译失败**——这是一个刻意的松耦合选择；调用方需自行处理未知值 |

> **`projectRoleOf` 返回 `String` 是一个需要评审的取舍**（决策 D61）：
> 用枚举更类型安全，用 `String` 更松耦合。本稿选 `String`，
> 因为项目角色是**演进中的概念**（将来可能加 `GUEST`），
> 而「M08 因为 M06 加了一个角色值而编译失败」是不必要的耦合。

### 10.1 事件包（`com.nexora.project.domain.event`）

标 `@NamedInterface("events")`，供 M07/M08/M09 订阅（事件清单见 `06-event-contract.md`）。

**M06 在首次编码时就把事件包声明好**：M01/M02/M04/M05 都踩过
「未导出就无法订阅、且 `ApplicationModules.verify()` 直接让构建失败」这个坑。

---

## 11. 明确不提供的接口（**契约的完整性包括「不做什么」**）

| 不提供 | 原因 |
|---|---|
| `DELETE /api/v1/projects/{id}` | **不提供物理删除**，只提供归档（`01-module-design.md` §4.3）。§13 示例中的 `project:delete` 未被采纳 |
| `PATCH /api/v1/projects/{id}` 改 `code` | 编码会被外部系统引用（`02-domain-model.md` §2.2） |
| `POST /api/v1/projects/{id}/restore` | 与 `unarchive` 重复；`unarchive` 是唯一恢复入口 |
| 项目模板 / 从模板创建 | §16 未要求；模板会引入「项目初始化的默认成员/标签/迭代」整套语义 |
| 项目导入 / 导出 | §16 未要求。导出属数据外带，需要独立的风险评估（与 M05 的导出需二次确认同理） |
| 批量归档 / 批量删除 | 批量高危操作的影响面难以在界面上讲清（「归档这 30 个项目」意味着 30 个项目的所有写操作失效） |
| 跨模块统计（任务数 / 完成率） | 依赖方向禁止（`01-module-design.md` §4.6.4） |
| 成员任务重指派 | 属 M08，且「转给谁」是猜测（§3.4） |
| 自定义字段**定义**管理 | 在 M04（§7.3） |
| 项目级权限点 | 项目角色不产生权限点（`01-module-design.md` §4.2.3） |

---

## 12. 接口与权限对照

| 接口 | 权限点 | 项目角色要求 | 二次确认 |
|---|---|---|---|
| `GET /projects`、`GET /projects/my` | `project:view` | — | — |
| `GET /projects/{id}` | `project:view` | — | — |
| `POST /projects` | `project:create` | — | — |
| `PATCH /projects/{id}` | `project:update` | `≥ OWNER` | — |
| `POST /projects/{id}/transfer-lead` | `project:update` | `≥ OWNER` | ✅ |
| `POST /projects/{id}/archive` | `project:archive` | `≥ OWNER` | ✅ |
| `POST /projects/{id}/unarchive` | `project:archive` | `≥ OWNER` | — |
| `GET /projects/{id}/members` | `project:member:view` | — | — |
| `POST /projects/{id}/members` | `project:member:manage` | `≥ OWNER` | — |
| `PATCH /projects/{id}/members/{mid}` | `project:member:manage` | `≥ OWNER` | — |
| `DELETE /projects/{id}/members/{mid}` | `project:member:manage` | `≥ OWNER` | ✅ |
| `GET/POST/PATCH/DELETE /cycles*` | `project:cycle:manage` | `≥ MEMBER`（读 `≥ VIEWER`） | — |
| `GET/POST/PATCH/POST/DELETE /milestones*` | `project:milestone:manage` | `≥ MEMBER`（读 `≥ VIEWER`） | — |
| `GET/POST/PATCH/DELETE /labels*` | `project:label:manage` | `≥ MEMBER`（读 `≥ VIEWER`） | — |
| `GET/POST/PATCH/DELETE /views*` | `project:view-config:manage` | `≥ MEMBER`（读 `≥ VIEWER`；私有视图仅创建者） | — |
| `GET /projects/{id}/custom-fields` | `project:view` | — | — |
| `PUT /projects/{id}/custom-fields` | `project:custom-field:manage` | `≥ MEMBER` | — |
| `GET/POST/PATCH/DELETE /doc-links*` | `project:update` | `≥ MEMBER`（读 `≥ VIEWER`） | — |
| `GET /projects/{id}/statistics` | `project:view` | — | — |

> **「读」不要求项目角色**（`≥ VIEWER` 的阈值是「无要求」）：
> 数据范围已经决定了「能看见哪些项目」，而「看得见却读不了」是自相矛盾的。
> 详见 `02-domain-model.md` §9.1 的说明。
>
> **但 `POST/PATCH/DELETE /views` 例外**：视图是**个人的配置**，
> 它的读可见性由 `shared` 决定，写由 `ownerId` 或项目 `OWNER` 决定
> （不是单纯的 `≥ MEMBER`）。见 §6.2。

---

## 13. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D58 | 项目不可见时返回 404 还是 403 | **404**（不泄露存在性） | 403（可枚举项目数量与 id 空间） |
| D59 | 项目列表是否支持按标签筛选 | **不支持**（标签项目内私有，跨项目无语义） | 支持（需定义「标签按编码跨项目匹配」） |
| D60 | 成员列表 `keyword` 的实现 | 内存过滤（成员上限 500） | 姓名冗余列 + 索引（成员上限放开后需要） |
| D61 | `projectRoleOf` 返回枚举还是字符串 | **字符串**（松耦合，M06 加角色值不会让 M08 编译失败） | 枚举（类型安全，但耦合更紧） |
| D62 | 是否提供幂等键 | **不提供**（靠唯一约束 + 乐观锁） | 提供（需幂等记录表与清理策略） |
| D63 | 批量加成员的部分失败策略 | **整批失败**（同一事务） | 尽力而为（留下需人工核对的中间状态） |
| D64 | `organizationId` 是否可作为列表筛选 | 可以，但**与数据范围取交集**（不可见则返回空，不返回 403） | 不接受该参数（用户无法按企业收窄） |
| D65 | 创建项目时是否校验企业可见范围 | **校验**（防止向不可见企业注入项目） | 不校验（写入侧越权） |
| D66 | 转移负责人是否独立接口 | **独立**（独立高危审计动作名 + 二次确认） | 作为 `PATCH` 的一个字段（与改名字共用审计动作） |
| D67 | 视图 `filter` 是否后端解析 | **不解析**，只校验 JSON 合法性 | 解析（需了解 M08 的字段语义） |
| D68 | 项目统计的响应形状 | **只含 M06 自有数据**（刻意「看起来不完整」） | 含 `taskCount: 0`（会被误以为是真的 0） |
| D69 | 归档 / 恢复是否需要 `confirmed` | 归档需要，恢复不需要 | 都需要（恢复无破坏性，加确认是噪音） |
| D70 | 是否提供项目导入导出 | **不提供**（§16 未要求；导出属数据外带需独立评估） | 提供 |
| D71 | 自定义字段写入是否要求与读取同事务 | 不要求（增强属性，非核心约束） | 要求（实现更复杂，收益不明） |

---

## 14. 需查证事项（**不要当成已知事实使用**）

> **已查证（2026-09-18）**：本节四处的结论见 `10-open-questions.md`。
> 摘要：**Q1** = `created_by` 是**数字主键的字符串**（`String.valueOf(userId)`），本稿的比较式**成立**（依据 `AuthCommandService.java:124`、`CurrentOperatorResolver.java:36-39`）；
> **Q8** = M02 **无**「按关键字搜员工」接口（**编码阻塞**，需提需求或降级为部门树逐级选择）；
> **Q9** = M02 **无**「当前用户可见企业列表」接口 → D64 的降级「先不做」**成立**；
> **Q10** = 本稿 §2.3 响应**未含** `limits`（设计缺口，建议补，取值走 `SystemConfigFacade`）。

本模块的接口形状大多由自身决定（依据 §44 与 §45），但有四处依赖**其它模块的既有事实**，
且都会**静默**影响契约的正确性。编号与其它文档统一（见 `07-ui-pages.md` §10、`09-test-plan.md` §10）：

| # | 事项 | 影响本契约的哪一处 | 若假设错误的后果 |
|---|---|---|---|
| **Q1** | `CurrentOperatorResolver` 在 M06 的接口上返回的是**数字字符串**还是登录名？ | `core.project.created_by` 的值形态 → `GET /projects/my` 与 `SELF` 数据范围的「我创建的项目」分支（§2.2） | 若是登录名，`created_by = String.valueOf(userId)` **永不匹配** → 用户创建项目后**看不见自己的项目**，且不报错 |
| **Q8** | M02 是否已提供**员工列表 / 搜索**接口？<br>**已查证：没有（编码阻塞）** | `POST /projects/{id}/members` 的成员选择来源（§3.2） | 无该接口 → 成员选择器只能手工输 id → 成员页**不可用**。**需在编码前确认**，若缺失则要向 M02 提需求 |
| **Q9** | M02 是否提供「当前用户可见的企业列表」接口？<br>**已查证：没有 → D64 降级成立** | `GET /projects` 的 `organizationId` 筛选（§2.2、§1.4）的**可选值来源** | 无该接口 → 筛选器只能让用户手输企业 id（不可用）→ 该筛选**先不做**（D64 的降级） |
| **Q10** | `GET /projects/{id}` 的响应是否包含 `limits`（成员/视图/文档链接上限）？<br>**已查证：本稿 §2.3 未含 → 建议补** | §2.3 的响应字段 | 不包含 → 前端只能**硬编码**上限值，后端配置调整后提示失真（`07-ui-pages.md` D113） |

> **Q1 是本契约里最危险的一条**：它不影响任何接口的**形状**，只影响**一个过滤条件是否成立**。
> 因此它不会被任何契约评审发现，只会在用户报「我建了项目但列表里没有」时暴露。
> **编码第一步必须验证它**（创建项目后直接查 `core.project.created_by` 的实际值）。

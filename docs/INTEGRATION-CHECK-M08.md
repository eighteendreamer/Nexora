# Nexora_Task（M08）剩余联调报告

> **日期**：2026-09-25
> **范围**：M08 后端 + 前端的「剩余未走路径」——评论 / 附件 / 关联需求 / 看板 / 任务树 /
> 自定义字段 / 工时 / 变更记录 / 标签，以及跨模块协作、权限边界、跨租户隔离、生命周期约束。
> **方式**：真实实例 + 真实 HTTP（curl）。**每个新接口先读 DTO 字段再发请求**。
> **代码改动**：**无**。本报告只记录，不改代码。
> **环境**：本机 PostgreSQL + Redis，端口 `8086`（用完已停）。租户 **4**（gamma-demo）。
> **前置已走通**（不在本轮范围）：建任务 / 分配 / 状态机（含 Bug 的 verify/reopen 分支）。

---

## 一、结论摘要

| 项 | 数量 |
|---|---|
| 走通的请求/路径 | **约 120 条**（见 §2 分项） |
| **真问题（已核实根因）** | **3 个**（P1 / P2 / P3） |
| 疑似但未核实 | 4 个（S1–S4） |
| 未走通（含原因） | 见 §5 |

**三个真问题都不是单元测试能发现的**，全部落在「接缝」上：

- **P1** 契约/控制器/前端都说「软删除的评论在列表里占位」，**仓储把已删除行整个排除了** ——
  回复的上下文断裂（设计明确要避免的那件事）。
- **P2** 任务树接口**忽略 URL 里的 `projectId`**：传另一个项目的 `rootTaskId` 会返回那个项目的子树。
- **P3** 工时 `PATCH` **返回过期 `version`**：按响应里的 version 再改一次必然 409。

---

## 二、逐条路径与结果

图例：✅ 成功且符合预期 · ❌ 成功但**不符预期**（问题）· ⛔ 被正确拒绝 · ⬜ 未走

### 2.1 评论（11 条）

| # | 路径 | 结果 |
|---|---|---|
| 1 | `POST /tasks/3/comments`（TODO 任务） | ✅ 201 |
| 2 | `POST /tasks/1/comments`（DONE 任务，协作痕迹应允许） | ✅ 201 |
| 3 | `GET /tasks/3/comments` | ✅ 200 |
| 4 | `POST .../comments {parentCommentId:1}` 回复顶层 | ✅ 201 |
| 5 | 回复一条回复（`parentCommentId:3`） | ⛔ 400 `TASK_COMMENT_REPLY_DEPTH` |
| 6 | 回复不存在的父评论 | ⛔ 404 `TASK_COMMENT_NOT_FOUND` |
| 7 | 用**别的任务**的评论作父 | ⛔ 404 `TASK_COMMENT_NOT_FOUND` |
| 8 | `DELETE .../comments/1`（软删除） | ✅ 204 |
| 9 | **删除后列表** | ❌ **已删评论消失、`total` 不含它、其回复变成无父的顶层项**（P1） |
| 10 | 重复删除 | ⛔ 404 `TASK_COMMENT_NOT_FOUND`（消息「评论已删除」） |
| 11 | 删除别任务的评论 | ⛔ 404 `TASK_COMMENT_NOT_FOUND` |

### 2.2 附件（9 条）

| # | 路径 | 结果 |
|---|---|---|
| 1 | `POST .../attachments` 登记元数据 | ✅ 201 |
| 2 | `GET .../attachments`（**不含 `storageKey`**） | ✅ 200 |
| 3 | `storageKey` 含 `:`（URL 形态） | ⛔ 400 可读消息 |
| 4 | `fileSize` 为负 | ⛔ 400 `VALIDATION_ERROR` |
| 5 | `DELETE` 不带 `confirmed` | ⛔ 428 `CONFIRMATION_REQUIRED` |
| 6 | `DELETE {confirmed:false}` | ⛔ 428 |
| 7 | `DELETE {confirmed:true}` | ✅ 204 |
| 8 | 删除后列表 | ✅ 空 |
| 9 | 删除不存在的附件 | ⛔ 404 `TASK_ATTACHMENT_NOT_FOUND` |

### 2.3 关联需求（7 条）与标签（5 条）

| # | 路径 | 结果 |
|---|---|---|
| 1 | `PUT /tasks/3/requirements {version:0, [2]}` | ✅ 200，`added:[2]`，version→1 |
| 2 | `GET /tasks/3/requirements` | ✅ 一致 |
| 3 | 关联不存在的需求 | ⛔ 404 `TASK_REQUIREMENT_NOT_FOUND` |
| 4 | 关联 **DONE** 需求 | ⛔ 409 `TASK_REQUIREMENT_READ_ONLY` |
| 5 | 用过期 `version` 写 | ⛔ 409 `TASK_VERSION_CONFLICT` |
| 6 | 缺 `version` | ⛔ 400 `VALIDATION_ERROR` |
| 7 | 关联**别的项目**的需求（项目2 的需求5 → 任务在项目1） | ⛔ 400 `TASK_REQUIREMENT_PROJECT_MISMATCH` |
| 8 | `PUT /tasks/3/labels {version:1,[1]}` | ✅ 200 |
| 9 | `GET /tasks/3/labels` | ✅ 一致 |
| 10 | 挂**别的项目**的标签 | ⛔ 400 `TASK_LABEL_NOT_IN_PROJECT` |
| 11 | **删除 M06 的标签后**再读任务标签 | ✅ `{deleted:true}` 占位（**与 P1 形成对比**） |

### 2.4 看板（4 条）与任务树（6 条）

| # | 路径 | 结果 |
|---|---|---|
| 1 | `GET /projects/1/tasks/board` | ✅ 扁平列表 |
| 2 | `GET board?cycleId=999` | ✅ 空 + `cycle:null` |
| 3 | `GET board?pageSize=200` | ⛔ 400 `TASK_PAGE_SIZE_INVALID` |
| 4 | 不可见项目的 board | ⛔ 404 `TASK_PROJECT_NOT_FOUND` |
| 5 | `GET /projects/1/tasks/tree` | ✅ 嵌套，`total`=节点数 |
| 6 | `GET tree?rootTaskId=3` | ✅ 子树 |
| 7 | `GET tree?maxDepth=0 / 1` | ✅ 深度过滤正确 |
| 8 | 不可见项目的 tree | ⛔ 404 |
| 9 | **`GET /projects/1/tasks/tree?rootTaskId=6`（任务6 属项目2）** | ❌ **返回了项目2 的子树**（P2） |

### 2.5 移动 / 层级（8 条）

| # | 路径 | 结果 |
|---|---|---|
| 1 | `PUT /tasks/5/parent {parentId:3}` 无确认 | ⛔ 428 |
| 2 | 带确认 | ✅ 200，`path=/3/5/`，`affectedCount=1` |
| 3 | 树反映移动 | ✅ |
| 4 | 移到**自己的后代**下（成环） | ⛔ 409 `TASK_PARENT_CYCLE` |
| 5 | 移到自己下 | ⛔ 400 `TASK_PARENT_SELF` |
| 6 | 移到**别的项目**的父任务 | ⛔ 400 `TASK_PARENT_CROSS_PROJECT` |
| 7 | 移到不存在的父 | ⛔ 404 `TASK_PARENT_NOT_FOUND` |
| 8 | 移到根（`parentId:null`） | ✅ 200 |

### 2.6 自定义字段（7 条）

| # | 路径 | 结果 |
|---|---|---|
| 1 | M04 建 `entityType=task` 字段 | ✅ 201 |
| 2 | `GET /tasks/3/custom-fields` | ✅ 含定义 + `value:null` |
| 3 | `PUT .../custom-fields {version, {1:"S1"}}` | ✅ 200，返回归一化取值 |
| 4 | 再读 | ✅ 一致（写入可查） |
| 5 | 非数字键 `{"abc":...}` | ⛔ 400 可读消息 |
| 6 | 过期 `version` | ⛔ 409 |
| 7 | 不存在的字段 id | ⛔ 400 `TASK_CUSTOM_FIELD_INVALID` |

### 2.7 工时（14 条）

| # | 路径 | 结果 |
|---|---|---|
| 1 | `POST .../work-logs` | ✅ 201 |
| 2 | `GET .../work-logs` | ✅ `totalHours` 服务端求和 |
| 3 | 详情 `actualHours` | ✅ 与列表一致 |
| 4 | 未来日期 | ⛔ 400 `TASK_WORK_LOG_DATE_IN_FUTURE` |
| 5 | `hours=25` | ⛔ 400 `TASK_WORK_LOG_HOURS_INVALID` |
| 6 | 不存在的员工 | ⛔ 404 `TASK_ASSIGNEE_NOT_FOUND` |
| 7 | `PATCH .../work-logs/{id}` | ⚠️ 200，但**响应 `version` 是旧值**（P3） |
| 8–10 | **用响应里的 version 再改一次** | ❌ **409 `TASK_VERSION_CONFLICT`**（P3 的复现） |
| 11 | 直接读列表看真实 version | ✅ 实际已是 1（响应说 0） |
| 12 | `DELETE` 无确认 | ⛔ 428 |
| 13 | `DELETE {confirmed:true}` | ✅ 204 |
| 14 | 删除不存在的工时 | ⛔ 404 `TASK_WORK_LOG_NOT_FOUND` |

### 2.8 变更记录（6 条）

| # | 路径 | 结果 |
|---|---|---|
| 1 | `GET .../change-logs` | ✅ 含 STATUS / LINK / FIELD 记录，倒序 |
| 2 | 带 `changeType` 参数 | ⛔ 400（明确提示「请拉全部分页后前端过滤」） |
| 3 | 分页 | ✅ |
| 4 | 不存在任务 | ⛔ 404 |
| 5 | 状态流转留痕 | ✅ `STATUS: TODO→CANCELLED` |
| 6 | 取消理由 | ⚠️ 详情里有 `cancelledReason`，但变更记录该字段是 `null→null`（S4） |

### 2.9 状态机 / 生命周期约束（18 条）

| # | 路径 | 结果 |
|---|---|---|
| 1–4 | Bug `start→submit-review→complete` 走通 | ✅ |
| 5 | `verify`（当前账号无员工档案） | ⛔ 400「未绑定员工档案，无法作为确认人」（S3） |
| 6 | `cancel` **DONE** 任务 | ⛔ 409「不允许从 DONE 流转到 CANCELLED」（正确） |
| 7 | 新建任务 → `cancel` | ✅ 204，CANCELLED |
| 8–13 | CANCELLED 上 PATCH / 标签 / 关联需求 / 自定义字段 / 移动 / start | ⛔ 全部 409，消息点明「只读」+ 具体动作 |
| 14–16 | CANCELLED 上**评论 / 附件 / 工时** | ✅ 201（协作痕迹不受终态限制，符合设计） |
| 17 | `reopen` 非 Bug 的 DONE 任务 | ⛔ 409 `TASK_REOPEN_ONLY_FOR_BUG` |
| 18 | 归档项目后的写操作（建/改/评论/移动） | ⛔ 全部 409 `TASK_PROJECT_ARCHIVED`；读仍 200 |

### 2.10 权限边界 / 隔离 / 列表（26 条）

| # | 路径 | 结果 |
|---|---|---|
| 1–8 | 受限成员（`TENANT_MEMBER`）：评论 / 建任务 / 标签 / 工时 / 移动 / 自定义字段 | ⛔ **全部 403 + `缺少权限 task:xxx`**（明确拒绝，非静默） |
| 9–13 | 受限成员读不可见任务 / 项目列表 / 树 / 看板 / 缺陷 | ⛔ 404（**不是空列表**） |
| 14 | 受限成员任务池 | ✅ 200 空列表（跨项目列表的降级方向正确） |
| 15–19 | `/issues`、`status`/`taskType` 筛选 | ✅ |
| 20 | 非法 `status` / 多值 `status` | ⛔ 400 |
| 21 | 跨租户：`X-Tenant-Id:1` 用租户4 的 token 读任务 | ⛔ 403（权限先于可见性） |
| 22 | 不存在任务 / 其评论 / 变更记录 | ⛔ 404 |
| 23–26 | 详情计数（`commentCount`/`attachmentCount`/`actualHours`） | ✅ 与各子资源一致 |

---

## 三、真问题（已核实根因）

### P1（严重）评论软删除后不返回占位行，回复上下文断裂

**现象**：任务 3 有 3 条评论——`id=1`（顶层，已软删除）、`id=3`（回复 `id=1`）、`id=6`（顶层）。
删除 `id=1` 后，列表返回 `[6, 3]`，`total=2`：

- 已删除的 `id=1` **完全消失**（既无 `content:null` 占位，也不计入 `total`）；
- `id=3` 作为**无父的顶层项**返回，`parentCommentId` 仍指向不存在的 `1` ——
  这正是契约想避免的「回复的上下文断裂」；
- 详情 `commentCount` 也变成 `1`（不含已删评论）。

**复现**：
```bash
# 任务3 上：评论1 已软删除，评论3 是它的回复，评论6 是顶层
curl -s .../api/v1/tasks/3/comments
# => {"items":[{"id":6,...,"parentCommentId":null},
#             {"id":3,...,"parentCommentId":1,"replies":[]}],"total":2}
# 契约期望：items 含 {id:1, content:null, deletedAt 非空}，total=3
```

**根因（已核实，非推测）**：
1. `TaskCommentRepositoryImpl.listByTask` 的查询硬编码
   `.and(TASK_COMMENT_ENTITY.DELETED_AT.isNull())`
   （`TaskCommentRepositoryImpl.java:88`）——**已删除行被整个排除**，`total` 自然也不含。
2. `TaskCommentQueryService.toView` 里 `comment.isDeleted() ? null : ...` 的**占位分支是死代码**
   （`TaskCommentQueryService.java:171`，其 Javadoc 自己也写明「当前仓储的列表查询已排除软删除行，
   因此这条分支在列表里不会触发」）。
3. 服务层的「两遍分组」会把**父不在本页的回复**追加到 `roots` 末尾
   （`TaskCommentQueryService.java:113-115`），所以孤儿回复既丢了父、又排到了列表尾部。

**契约/前端期望（两处都指向「应有占位」）**：
- 契约 `04-api-contract.md` §6.1 第 940–941 行：**「`total` 含被删除的评论（软删除的评论仍占位
  ——否则回复的上下文会断裂）」**、「被删除的评论 `content` 返回 `null`、`deletedAt` 非空」。
- `TaskCommentController` 类 Javadoc 同一说法；前端
  `frontend/src/modules/task/components/TaskCommentList.tsx:214,249` 有
  `const deleted = comment.deletedAt !== null;` 与「该评论已删除」渲染分支 ——
  **前端准备好了，后端从不发这种行**（死分支）。

**对照**：同模块的「标签已删除占位」（决策 D55）**工作正常**（§2.3 #11），
说明这不是「全模块统一的取舍」，而是评论这一条链路的实现与契约脱节。

**影响**：
- 讨论上下文断裂——用户看到一条「回复」，却看不到它回复的是什么；
- `commentCount` / `total` 与契约不符，前端分页与「共 N 条」提示会对不上；
- 前端已写好的占位 UI 永远不会出现。

**建议**：在 `listByTask` 去掉 `deleted_at IS NULL` 条件（或改为「顶层已删除仍返回、其回复照常」），
让 `toView` 的占位分支生效；`total` 随之包含已删评论。**需同步确认分页语义**
（占位行是否计入 `pageSize`）。这属于「两份真相」类问题（契约/控制器/前端 vs 仓储），
建议顺带排查是否还有其它「软删除 + 占位」的资源存在同类脱节。

---

### P2（中）任务树接口忽略 `projectId`，可返回其它项目的子树

**现象**：
```bash
GET /api/v1/projects/1/tasks/tree?rootTaskId=6     # 任务6 属于项目2
# => {"items":[{"id":6,"code":"TASK000006","title":"项目2任务",...}],"total":1}  HTTP 200
```
`projectId=1` 被完全忽略，返回的是**项目 2** 的子树。

**根因（已核实）**：`TaskHierarchyQueryService.tree`
（`TaskHierarchyQueryService.java:87-121`）在 `rootTaskId != null` 分支里：

```java
Task root = taskRepository.findByIdVisible(tenantId, rootTaskId, guard.visibility())...;
candidates = taskRepository.findSubtree(tenantId, root.path().subtreePrefix(), true);
```
**只校验了「根任务可见」，没有校验 `root.projectId() == projectId`**，
后续 `findSubtree` 按 `path` 前缀取子树——于是把别项目的子树当成了本项目的树。

**边界说明**：
- **不是**越权读取：`rootTaskId` 仍须对调用方可见（拿不到可见性就 404），子树与根同项目。
- **是**接口作用域错误：URL 声明的是项目 1，响应里出现项目 2 的资源；
  「项目 A 的树里不应有项目 B 的任务」这条不变式不成立。
- 前端正常路径不受影响：`TaskChildrenPanel` 用当前任务的 `projectId` + 该任务 `taskId`，
  两者本就同项目。风险在**构造的请求 / 陈旧参数**。

**同款问题在 M07 也复现（已实测，非推测）**：
```bash
GET /api/v1/projects/1/requirements/tree?rootId=5   # 需求5 属项目2
# => 返回项目2 的需求5 子树，HTTP 200
```
`RequirementHierarchyQueryService.tree`（`RequirementHierarchyQueryService.java:113-124`）是同一写法。
**即：这是 M07/M08 共用的模式，而 M07 的「深」联调没覆盖到它。**

**影响**：接口契约被违反；任何「树只含本项目任务」的断言会失败；错误参数会静默返回错误项目的树。

**建议**：在 `rootTaskId` 分支加 `root.projectId() == projectId` 校验，不符返回 400/404
（与项目内列表「不可见一律 404」的口径对齐）。M07 建议同改，否则会再次成为「一处修、一处漏」。

---

### P3（中）工时 `PATCH` 返回过期 `version`，导致「改一次后必然冲突」

**现象**：新建工时（`version:0`）→ `PATCH`（提交 `version:0`）→ 响应 200，但**响应体里
`version` 仍是 `0`**；拿响应里的 `0` 再 `PATCH` 一次 → **409 `TASK_VERSION_CONFLICT`**。

**复现**：
```bash
# 1) 新建工时 → {"id":2,...,"version":0}
# 2) PATCH .../work-logs/2 {"hours":3,"version":0}
#    => 200 {"id":2,"hours":3.00,...,"version":0}   ← version 没变
# 3) PATCH .../work-logs/2 {"hours":4,"version":0}  ← 用响应给的 version
#    => 409 TASK_VERSION_CONFLICT
# 4) GET 列表 → 该行 version 实际已是 1
```

**根因（已核实）**：
- 领域 `TaskWorkLog.update(...)`（`TaskWorkLog.java:125-130`）返回的新实例**沿用旧 `version`**（不递增）；
- 仓储 `TaskWorkLogRepositoryImpl.update(...)`（`...:62-64`）在 DB 侧**把 version 递增为
  `expectedVersion + 1`**；
- 命令服务返回的是 `TaskWorkLogQueryService.toView(updated)`
  （`TaskWorkLogCommandService.java:143`）——即那个**版本未递增的内存对象**，
  而**没有回读**。于是「DB 里是 1、响应里是 0」。

**为什么单元测试没发现**：`TaskPersistenceIntegrationTest.工时更新与删除` 断言的是
**DB 行**的 `version == 1` 与「旧版本再更新失败」（`TaskPersistenceIntegrationTest.java:645-651`），
**没有断言服务/接口返回的 `version`**。仓储是对的，出问题的是「仓储 → 服务 → 响应」这一环。

**影响**：
- 直接调 API 的消费者（契约的设计意图是「写接口返回更新后的资源，前端不必再读一次」）
  拿到的 `version` 不可用于下一次写；
- 本仓库前端**恰好**在 mutation 后 `invalidateQueries` 重新拉列表
  （`use-task-work-logs.ts:68`），所以界面暂时没炸 —— 但这是「前端多拉一次掩盖了后端的错」，
  属于典型的接缝风险。

**建议**：`update` 后返回递增后的版本（回读该行，或让 `TaskWorkLog.update` 自身 `version+1`
并与仓储的 `expectedVersion + 1` 保持一致）。二选一，但**只能有一处定义「谁负责递增」**。

---

## 四、疑似但未核实（**不是结论**）

> 以下均为「看到可疑写法 / 现象，但**未能构造验证条件**」，请勿当作已确认缺陷。

| 编号 | 内容 | 未核实的点 |
|---|---|---|
| **S1** | `TaskHierarchyQueryService.collectProjectTasks` 用 `TaskVisibility.unrestricted(null)` 取项目任务（`...:137`），而项目内列表/看板用 `guard.visibility()`。二者在**可见项目被截断（`truncated`）**时会产生差异：列表只给「我相关的」，树给全项目 | 需要「可见项目数超过上限」的租户才能复现，本环境无法构造。**代码层面的不一致已确认，行为差异未实测** |
| **S2** | 变更记录接口**返回** `degradations`（`TaskChangeLogController.java:79`），但前端用 `api.get` 而非 `api.getEnvelope`（`frontend/.../task/api.ts:480`），降级信息到不了界面 | 需要让 M06/M04 等依赖不可用才能看到是否真有降级项；未构造 |
| **S3** | `verify` 要求操作人**绑定员工档案**，否则 400「未绑定员工档案，无法作为确认人」。租户 4 的 owner（`gammaowner2`）没有员工档案 → **有 `task:verify` 权限也无法验证 Bug** | 无法判定这是「设计如此」还是「数据没配好」。`TaskAccessGuard.currentEmployeeId` 的 Javadoc 说「拿不到员工标识时四眼原则**放行**」，而 `TaskVerificationPolicy` 对「确认人为空」是**拒绝**——**两处说法不一致**，需你确认哪句是权威 |
| **S4** | `cancel` / `reopen` 的**理由**在变更记录里记为 `null→null`（`Task.java:486` / `Task.java:557` 硬编码）。详情里 `cancelledReason` 正常有值 | 代码是**刻意写死**的（疑似「理由不进变更记录」的取舍），但未在文档中找到依据。**看起来像有意，故未列为真问题** |

**另外**：前端 `frontend/src/modules/task/types.ts:1-19` 已自记录 **9 处「契约与实现不一致」**。
本轮**新增 1 处**（即 P1，评论软删除占位），它**不在那 9 处清单里**。

---

## 五、没走通 / 没走的路径与原因

| 路径 | 状态 | 原因 |
|---|---|---|
| 看板**迭代筛选**（`cycleId` 命中） | ⬜ | 项目 1/2 **没有迭代数据**，`cycle` 恒为 `null`，只能验证「筛选不到时空结果」 |
| **降级路径**（M06/M04/M07 不可用时的空列表 + `degradations`） | ⬜ | 需要停用/拔掉依赖模块，本轮未做（不想动运行中的实例配置） |
| **模块停用守卫**（`MODULE_DISABLED`，含「`/issues` 最易漏的那条」） | ⬜ | 需要经 M04 停用 task 模块；未执行 |
| **前端写操作点击**（评论 / 附件 / 工时 / 看板 / 树 / 自定义字段） | ⬜ | 本轮为 **API 层**联调，未起前端在浏览器里点。M08 前端写操作仍是 HANDOFF 里的「低可信」项 |
| **跨租户用别租户的业务 id** | ⬜ | 用租户 1 的 header + 租户 4 的 token 得到的是 **403（权限）**，不是 404；要测「别租户的 id 是否 404」需要**另一个租户的有效 token**，本轮没有 |
| 租户 0 / 平台级账号 | ⬜ | 无平台管理员凭据 |
| **并发 / 乐观锁冲突**（同一 version 两路并发） | ⬜ | 未构造真并发；本轮只验证了「顺序提交的过期 version → 409」 |
| **大数据量**（看板 100 上限、树 2000 节点截断、分页边界） | ⬜ | 未构造数据量 |
| 附件**数量上限** / **文件大小上限**（配置驱动） | ⬜ | 未构造到达上限的数据 |

---

## 六、本轮产生的测试数据（未清理）

> 未做删除动作（避免误伤既有数据）。如需清理，请人工确认。

- 任务：**3**（主，TODO）、**4**（3 的子）、**5**（Bug，已 DONE）、**6**（项目2）、**7**（CANCELLED）、**8**（排序测试）
- 评论：任务 3 上 `1`（已软删）/`3`/`6`/`11`；任务 1 上 `2`；任务 5 上 `4`；任务 7 上 `5`；任务 8 上 `7`/`8`/`9`/`10`
- 附件：任务 5 上 `2`、任务 7 上 `3`（`1` 已删）
- 标签：项目 1 的 `regression`(id 1)、`temp-label`(id 3，**已删除**)；项目 2 的 `hotfix`(id 2)
- 需求：项目 2 的 `REQ000005`(id 5)
- 自定义字段：`task.sprint`（id 1）
- 用户：`gammamember1`（id 4，`TENANT_MEMBER` + `SELF`）
- 项目 2 曾归档后**已取消归档**，状态已还原

---

## 七、给下一轮的提示

1. **P1 与 P2 都属于「一处改、另一处漏」**：评论占位在 M08 内与标签占位不一致；
   树的项目校验在 M07/M08 两处都缺。建议按「同一事实是否有多份来源」做一次横扫
   （HANDOFF §五已提出这个方向，本轮又添两例）。
2. **P3 暴露的是「仓储对、服务返回错」**：断言应当打在**响应**上，而不是只打在 DB 行上。
   建议检查其它「写后返回视图」的路径是否也有「返回内存对象而非回读」的情况
   （本轮逐个看过：任务主聚合的写接口返回的是**详情回读**，是正确的；只有工时这一处返回内存对象）。
3. 本报告**未改任何代码**。三个真问题的修复都明确、低风险，但涉及契约语义（尤其 P1 的分页口径），
   建议你拍板后再改。

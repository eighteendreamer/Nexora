# Nexora_Task 模块设计

> 模块编号：M08　优先级：P1
> 依据：实施文档 §18（M08 Task / Issue）、§4（模块化原则）、§13（M03 权限命名）、
> §14（M04 自定义字段）、§30（配置与租户规则）、§36（数据库总体分区）、
> §44/§45（API 与返回规范）、§49/§50（测试与质量门禁）、§56（数据隔离）、§57（Secrets）
> 参考项目（§9 模块总表）：Plane（§54，License AGPL-3.0）
> 同层：`Nexora_Requirement/01-module-design.md`（**主要格式基准**）、`Nexora_Project/01-module-design.md`
> 上游：`docs/modules/Nexora_Task/00-scope.md`（第 0 步：范围与待决事项，5 项建议**全部按建议执行**）
> 状态：设计稿，待评审后进入编码

---

## 1. 模块定位

Nexora_Task 是**企业内部「活儿」从「被指派」到「被确认做完」的权威来源**，负责回答四类问题：

1. **有哪些任务 / 缺陷，谁在做，什么时候要交**（任务主体、负责人、报告人、截止日期、优先级）
2. **它现在走到哪一步了**（七态生命周期与流转轨迹；Bug 多一条验证链路）
3. **它与别的东西是什么关系**（子任务层级、关联需求、项目标签、所属迭代）
4. **它上面积累了多少协作痕迹与成本**（评论、附件、变更记录、工时明细）

实施文档 §18 列出的业务范围：

```text
【Task】创建 / 分配 / 优先级 / 状态 / 截止日期 / 标签 / 评论 / 附件 / 子任务 / 工时 / 关联需求
【Issue】Bug / Incident / Improvement / Technical Debt
【状态机】TODO → IN_PROGRESS → REVIEW → DONE，可 CANCELLED
          Bug 额外：REOPENED（DONE 之后重新打开）、VERIFIED（确认修复）
```

**它与 M07 的根本区别**：M07 是**第一次**「既依赖别人、又被别人依赖」的模块；
M08 是**第一个「一条记录要同时挂到两个外部对象上」的模块**：

```text
M08 依赖 M06（项目）      ← 任务的可见性、项目角色、标签、迭代全部来自 M06
M08 依赖 M07（需求）      ← 关联需求是「引用」，不是层级
M08 被 M09 / M13 / M19 依赖 ← 测试用例挂任务、工时汇总出报表、任务变更发通知
```

这带来三条硬约束：

> **① M08 不得依赖 M09 / M10–M23。** §18 的「任务 ↔ 测试用例」由 **M09 反向写入**
> （M09 的 `test_case.task_id`）。与 M07 不依赖 M08 完全同源：一旦 M08 依赖 M09，
> M08 的交付就被未交付模块阻塞。
>
> **② M08 不得自行实现数据范围解析、可见性判定、治理者规则。** 任务可见性 =
> 「任务所属项目」的可见性，唯一可信实现是 M06 的 `ProjectVisibilityFacade`
> （与 M07 的 §4.1 逐字同源）。M08 自己算一套，就会出现「同一个用户在项目页看得到、
> 在任务页看不到」这类两套真相的故障。
>
> **③ M08 不得依赖 M07 的写接口。** `RequirementQueryFacade` **没有写方法**（其 Javadoc 明写
> 「本门面没有写方法：跨模块写需求会让『谁有权改』散到别的模块里」）。M08 只在
> **自己的表**里写「任务 ↔ 需求」的关联，**不改需求**。

---

## 2. 事实基线：M08 在现有代码中的确切位置

设计不能凭记忆。以下是本稿写作时仓库里的**既有事实**（均已核对源码，**核对日期 2026-09-24**）：

| 事实 | 位置 | 对设计的影响 |
|---|---|---|
| M08 已注册进模块配置 | `Nexora_App/src/main/resources/application.yml:141-144` → `nexora.modules.task`（`artifact: Nexora_Task`、`display-name: 任务`、`order: 80`） | 模块守卫直接用短名 `task`，**不需要改配置** |
| M08 模块骨架已存在但为空 | `backend/modules/Nexora_Task/` 只有 `pom.xml`（**仅依赖 `Nexora_Core`**）与 `package-info.java`（`@ApplicationModule`，包 `com.nexora.task`） | 本轮为设计阶段不写代码；编码时 pom 需补 M02/M03/M04/M06/M07 依赖 |
| **`issue` 模块被注册为一个独立模块** | `application.yml:145-148` → `nexora.modules.issue`（`artifact: Nexora_Issue`、`display-name: 缺陷`、`order: 90`）；且 `backend/modules/Nexora_Issue/` 骨架存在，`backend/pom.xml:52` 把它列在 `<modules>` 里 | **与「Issue 建模为 Task 的类型」冲突**，必须处置，见 §4.8 |
| `project` schema **注释已明确覆盖 M08** | `V1__init_schemas.sql`：`COMMENT ON SCHEMA project IS '项目、需求、任务、缺陷、测试用例（M06-M09）'` | **M08 的表落 `project` schema**（00-scope D2 建议，本稿同意），零迁移成本 |
| `core` schema 注释**止于 M05** | `V1__init_schemas.sql`：`COMMENT ON SCHEMA core IS '租户、组织人员、IAM、系统、审计（M01-M05）'` | 再次确认 M08 不进 `core` |
| M06 已交付 `ProjectVisibilityFacade` | `com.nexora.project.api.ProjectVisibilityFacade`：`visibleProjects(tenantId, userId, limit)` / `isProjectVisible(tenantId, userId, projectId)` | **M08 的可见性判定完全复用它**（§4.2） |
| **M06 的 `ProjectQueryFacade` 刻意不做可见性过滤** | 其 Javadoc 原文：「本门面刻意不做可见性（数据范围）过滤——这一点调用方必须知道」 | 两个门面的分工必须在 M08 的守卫里体现：**可见性走 `ProjectVisibilityFacade`，项目角色走 `ProjectQueryFacade`** |
| M06 已为 M08 预置 `labelsOf` | `ProjectQueryFacade.labelsOf(tenantId, projectId)`，Javadoc 原文「**供 M08 校验标签引用**」 | 任务的标签引用**写时校验**走它，不自己查 M06 的表（§4.7） |
| M06 已为 M08 预置 `cyclesOf` | `ProjectQueryFacade.cyclesOf(tenantId, projectId)`，Javadoc 原文「**供 M08 的迭代看板**」 | 迭代看板与 `cycle_id` 校验走它 |
| `ProjectLabelSnapshot` 的 `code` 被声明为「会被 M08 引用」 | `ProjectLabelSnapshot` Javadoc：「`code` 不可变更：它会被 M08 引用」 | M08 **只存 `label_id`**（主键），展示时用 `code` 解析——见 §4.7 的取舍说明 |
| M06 有三个事件的 Javadoc 声明「预期订阅方含 M08」 | `ProjectLabelChangedEvent`（标签引用校验）、`ProjectCycleStatusChangedEvent`（迭代看板刷新）、`ProjectMilestoneCompletedEvent`（展示层刷新）；另有 `ProjectArchivedEvent` / `ProjectUnarchivedEvent` / `ProjectCreatedEvent` / `ProjectUpdatedEvent` | **本稿判断 M08 订阅 0 个事件**，理由见 §4.9 与 `06-event-contract.md` §4 —— **这是与 M06 预期的一处不同** |
| M07 已为 M08 预置 `findByProject` | `RequirementQueryFacade.findByProject(tenantId, projectId, status, limit)`，Javadoc 原文「**供 M08 在项目内批量关联**」 | 关联需求时的候选列表与校验走它 |
| M07 已为 M08 预置 `isRequirementWritable` | `RequirementQueryFacade.isRequirementWritable(tenantId, requirementId)`，Javadoc 原文「**供 M08 / M09 在写关联前快速判定**」；**M06 不可用时返回 `false`（fail-closed）** | 写关联前必须调它；**它同时覆盖「需求只读态」与「需求所属项目已归档」两个条件**（M07 已替 M08 算好） |
| **`RequirementQueryFacade` 没有写方法** | 其 Javadoc 原文：「本门面没有写方法……M08 / M09 需要联动时走**订阅事件**，而不是反向调用写接口」 | M08 的关联表只写自己的表；**M08 也确实不需要 M07 的写方法**（关联是 M08 的数据） |
| M07 的事件契约**建议** M08 订阅 `RequirementApprovedEvent` | `Nexora_Requirement/06-event-contract.md` §8.2：「建议：M08 订阅 `RequirementApprovedEvent`」；但 `08-reference-projects.md` §3.5 第 6 条判定「需求 → 任务的自动转换」**不做** | 两处自相矛盾；本稿的判断与 §3.5 一致（**不订阅、不自动建任务**），见 §4.9 |
| M03 的 `IamPermissionCatalog` **不含 `task:`** | `TENANT_COMMON_CROSS`（`List.of("tenant:", …, "project:", "requirement:")`）、`PLATFORM_ADMIN.crossModulePrefixes`、`TENANT_MEMBER.crossModulePrefixes = List.of("project:view", "project:member:view", "requirement:view")` | **必须同步扩表**，否则「权限点注册了但没人有」——**不报错**，见 §12 |
| 权限点编码**最多三段** | `PermissionCode` 正则 `^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*){1,2}$`（**2–3 段**）、`MAX_LENGTH = 96`；与库层 `core.iam_permission` 的 `ck_iam_permission_code_format` 一致 | M08 的权限点必须是 `task:xxx` 或 `task:xxx:yyy`，**四段无法注册**（`05-permission-matrix.md` §3） |
| `**OPEN-DECISIONS.md` O-13** | 内置角色默认权限点**不随升级刷新**（`BuiltInRoleProvisioner` 刻意「已存在则跳过」） | M08 的默认授权**发出去就改不回来** → 默认值必须指向更严（§4.10） |
| Core 已提供 `CommandSupport` | `com.nexora.core.application.CommandSupport`：`requireConfirmed` / `publish` / `audit` | M08 的二次确认、事件发布、审计**一律走它**，不自己实现 |
| Core 已提供 `Result` / `PageSlice` / `PageResult` / `Degradation` | `Result<T>(code, message, data, traceId, degradations)`；**「上线」分页类型是 `PageResult<T>(records, page, pageSize, total)`**（沿用实施文档 §45）；`PageSlice<T>(items, total, pageNumber, pageSize)` 是**应用层内部类型**（服务层用它传，Controller 转成 `PageResult`，**不是**线上形状）；`Degradation(dependency, impact, hint)` | M08 的**接口响应**用 `PageResult`（`records`）；服务层内部可用 `PageSlice`。**二者并存，不是二选一**——见 `04-api-contract.md` §1.2 |
| **`Result.failure` 不支持带 `data`** | `Result.java` 第 133–137 行硬编码 `data = null` | 「操作被拒但要返回当前状态」做不到 → 只能塞进 `message`（`docs/CHECKLIST.md` D-2 / O-16 正在讨论） |
| Core 已提供 `ModuleGuardInterceptor` | `com.nexora.core.module.ModuleGuardInterceptor(moduleName, moduleRegistry)`；`isWriteRequest` **只放行 `GET`/`HEAD`/`OPTIONS`/`TRACE`** | M08 用短名 `task`；**`PUT` 也算写**（整体替换接口要留意） |
| M03 已提供 `TenantContextInterceptor` | 租户从请求头进 `TenantContext`（ThreadLocal），`afterCompletion` 清理 | M08 **不自己解析请求头** |
| 迁移号段已排到 V700–V799 | M07 `03-database-design.md` §1 的号段表 | **M08 用 V800–V899**，目录 `db/migration/task/` |
| **M08 的 Tab 位置已被 M06 预留** | `frontend/src/modules/project/project-tabs.ts:11-12` 注释原文：「`order` 留了间隔（10/30/40/60/70/90），给 **M07 的 `requirements`(20)** 与 **M08 的 `board`(5) / `issues`(25)** 留位——它们交付时**不需要改本文件**」 | M08 的前端 Tab 用 `board` = **5**、`issues` = **25**，**不改 M06 的文件**（与 M07 的 D80 同构） |
| 前端已有 `projectTabs` / `projectRoutes` 双贡献机制 | `module-registry.ts` 的 `ProjectTab`（有 `order`、有 `requiresModule`）与 `ProjectSubRoute`（**没有 `order`、没有 `requiresModule`**）；`resolveProjectTabs` / `resolveProjectSubRoutes` | M08 贡献 **2 个 Tab + 3 条子路由**（`board` / `issues` / `tasks/tree`），机制现成 |
| 前端 `REGISTERED_MODULES` 未含 M08 | `module-registry.ts:106-114`：`tenant / organization / iam / system / audit / project / requirement`（7 个） | M08 需新增 `modules/task/module.ts` 并登记（`07-ui-pages.md` §2） |
| **前端角色等级比较登记为跨模块待办** | `frontend/src/modules/requirement/permissions.ts:65-79` 注释原文：「**登记为跨模块待办**：M08/M09 也需要同一套等级比较，届时一并上提」 | M08 的取舍见 `07-ui-pages.md` §7.3：**与 M07 完全一致**（从 `@/modules/project/permissions` 导入），**并把这个待办再挂一轮** |
| M07 的附件表**只存元数据** | `V701__requirement_collaboration.sql` 的 `requirement_attachment`：`file_name` / `file_size` / `content_type` / `storage_key` / `upload_status`，**无 jsonb、无数组** | M08 的附件表**照抄该形状**（M19 Storage 未交付，不做文件存储） |
| M07 的主表**没有特殊类型列** | `RequirementEntity` 注释原文：「**没有特殊类型列**：本表没有 `jsonb` / 数组 / `inet`」 | M08 的表同样**不引入 jsonb / 数组 / `inet`**（§6.4，并说明 00-scope §5 坑 #5 的落点） |
| `JsonbStringTypeHandler` 在 M04 / M06 / M07 **各有一份副本** | `com.nexora.{system,project,requirement}.adapter.output.persistence.JsonbStringTypeHandler` | M08 **不需要**它（无 jsonb 列）；但**这是第 3 份重复实现**，登记为跨模块待办（§12） |
| M07 的变更记录表**只追加不可变** | `requirement_change_log`：无 `updated_at`/`updated_by`，仓储接口不提供 update/delete | M08 的 `task_change_log` 照抄该形状 |
| M07 的编码用「计数行 + `ON CONFLICT DO UPDATE ... RETURNING`」 | `V700` 的 `project.requirement_seq`，决策 D48；**不跳号** | M08 的 `task_seq` 照抄（§6.3） |
| M07 的物化路径是**两步插入** | `V700` 头部注释：先插 `path = '/0/'` 占位，再在同一事务内回填；`'/0/'` 是**合法中间态**，**不写**拒绝它的 CHECK | M08 照抄（§4.5） |
| M07 的树深上限是 `depth BETWEEN 0 AND 2` | `V700` 的 `ck_requirement_depth_range`，与配置项 `requirement.tree.max-depth` 耦合 | M08 的 `ck_task_depth_range` 与配置项 `task.tree.max-depth` 耦合（§4.5） |
| 模块内的 `ModuleConfiguration` 必须显式指定 bean 名 | M06 交付时踩到默认 `moduleConfiguration` 的 `ConflictingBeanDefinitionException` | M08 用 `taskModuleConfiguration` |
| 错误码按模块各自定义 | 各模块 `XxxErrorCode implements NexoraError`；M06/M07 另有 `api` 层的 `XxxApiErrorCode` | `TaskErrorCode` 在 `com.nexora.task.domain`；`TaskApiErrorCode` 在 `com.nexora.task.api` |
| M07 交付时把 `requirement:` 加进了 3 处 `IamPermissionCatalog` | `TENANT_COMMON_CROSS` / `PLATFORM_ADMIN.crossModulePrefixes` / `TENANT_MEMBER.crossModulePrefixes` | M08 需要**同样三处**（§12.1），其中**只有 `PLATFORM_ADMIN` 那处会主动报错**（守卫测试） |

**结论（本模块的边界）**：

```text
拥有：任务 / 缺陷、子任务层级、任务状态机（含 Bug 的验证链路）、
      任务 ↔ 需求关联、任务 ↔ 项目标签关联、任务评论、任务附件、
      任务变更记录、工时明细、任务自定义字段的读写编排
不拥有：项目 / 迭代 / 里程碑 / 项目标签（M06）、需求（M07）、测试用例（M09）、
        员工与部门（M02）、数据范围解析（M03）、自定义字段定义与取值存储（M04）、
        工时统计报表（M13）、通知（M19）、文件存储（M19 Storage）
被依赖：M09（用例挂任务）、M13（工时汇总）、M19（任务变更通知）
依赖：Nexora_Core、M02 organization.api、M03 iam.api、M04 system.api、
      M06 project.api、M07 requirement.api
```

---

## 3. §18 业务范围逐项归属（**先划清，再设计**）

§18 列了 15 项 Task 能力 + 4 个 Issue 类型 + 状态机。其中**三项容易被误认为 M08 的实现**，
先把归属说清，否则 M08 会为不存在的数据造表。

| §18 业务 | 归属 | 说明 |
|---|---|---|
| 创建任务 | **M08** | 聚合根 `Task`（`task_type = TASK`） |
| 分配任务 | **M08** | `assignee_employee_id`（锚定员工，与 M06 成员、M07 负责人一致） |
| 优先级 | **M08（存字段）+ 复用 M04 字典** | 取值为 M04 `PRIORITY` 字典的 item code，**不新增字典** |
| 状态 | **M08** | 七态状态机（§4.4） |
| 截止日期 | **M08** | `due_date`（`date`） |
| 标签 | **M08（引用）+ M06（定义）** | 标签**定义**是项目内私有的（M06 决策 D29）；M08 只存 `label_id` 引用，写时用 `ProjectQueryFacade.labelsOf` 校验 |
| 评论 | **M08** | 聚合 `TaskComment`（软删除，与 M07 同构） |
| 附件 | **M08（仅元数据）** | 只存**附件元数据 + 外部对象键**，**不做文件存储**（M19 Storage 未交付） |
| 子任务 | **M08** | 层级 `parent_id` + 物化路径 `path` + `depth`，**照抄 M07 的 `RequirementPath`** |
| 工时 | **M08** | **工时明细表**（00-scope D4 建议 A）+ 任务上的**预估工时**单列（§4.6，00-scope 未覆盖的一半） |
| 关联需求 | **M08** | **多对多中间表** `task_requirement_link`（00-scope D3 建议）；**关联的需求必须与任务同项目**（§4.7） |
| **Issue：Bug / Incident / Improvement / Technical Debt** | **M08** | **不是独立聚合**，是 `task_type` 的取值（§4.1） |
| 状态机 | **M08** | 按 `task_type` 分支：Bug 额外 `REOPENED` / `VERIFIED`（§4.4） |
| **TestCase / 测试套件 / 测试目录树** | **M09（反向）** | M09 的 `test_case.task_id`。**M08 不建关联表，也不查 M09**（00-scope「不纳入」） |
| **迭代 / 里程碑** | **M06（引用）** | M08 的 `cycle_id` 引用 M06 的迭代；**里程碑不引用**（§14 D6） |
| **工时统计报表** | **M13 Report** | M08 只**记录明细**，不做汇总接口（00-scope「不纳入」） |
| **任务模板** | **不做** | §18 **未列**「任务模板」（§17 列了「需求模板」，§18 没有对应项）。**不因为 M07 有就补一个**（§15 主动收缩） |

> **「Issue 是 Task 的一种类型」是本模块最重要的归属判断。** 见 §4.1。
> 与之配套的是 **`issue` 模块的处置**（§4.8）——这是本稿与 00-scope 之外的一处
> 必须显式记录的现实冲突。

---

## 4. 十个关键设计决策

### 4.1 决策 D1：Issue 是 Task 的一种类型（`task_type`），不是独立聚合

**与 00-scope 一致**（00-scope §三 D1 建议「Task 的一种类型」，本稿同意）。

`task_type` 取值：

| 取值 | 含义 | 属于「Issue」？ |
|---|---|---|
| `TASK` | 普通任务 | 否 |
| `BUG` | 缺陷 | **是** |
| `INCIDENT` | 故障 | **是** |
| `IMPROVEMENT` | 改进 | **是** |
| `TECHNICAL_DEBT` | 技术债 | **是** |

**「是不是 Issue」是派生概念，不落列**：

```text
isIssue(task) ≡ task.task_type <> 'TASK'
```

**不存 `is_issue` 布尔列**：存了就是第二个真相来源，`task_type` 一改它就漂移，
而漂移的后果是「缺陷列表里查不到这个 Bug」这类**静默**故障。

理由（与 00-scope 逐条同源，此处补上本稿的证据）：

1. §18 把两者放在**同一个模块**，且字段高度重叠（标题/状态/优先级/负责人/截止/评论/附件/标签全一样）
2. 状态机只差两条（Bug 的 `REOPENED` / `VERIFIED`）——**用「状态机按类型分支」表达比复制两个聚合更不容易漂移**
3. M07 的先例：`Requirement` 用 `requirement_type` 区分 `EPIC`/`STORY`/`SUBTASK`，**没有为每种类型建一个聚合**
4. **本稿补充**：库层能直接守住「状态与类型匹配」（`CHECK (status NOT IN ('REOPENED','VERIFIED') OR task_type = 'BUG')`，
   见 `03-database-design.md` §3.3）。若分成两张表，这条不变式就只能靠应用层，而应用层守不住并发。

**代价（00-scope 已指出，本稿同意）**：若 Issue 未来分化出完全不同的字段
（Incident 的「影响范围」「故障等级」），`task` 表会变宽。**可接受**——M04 的自定义字段能兜底，
且 `task_type` 的 CHECK 与库层约束都已就位。

**本稿新增的两条边界**（00-scope 未提，编码前必须定）：

| # | 边界 | 决定 | 理由 |
|---|---|---|---|
| D1a | **`task_type` 可变吗？** | **仅当 `status = 'TODO'` 时可改** | 类型决定状态机（Bug 有 `REOPENED`/`VERIFIED`）。若在 `VERIFIED` 时把 Bug 改成 `TASK`，就得到一个「TASK 不该有的状态」——库层 CHECK 会拒绝，但用户看到的是一次莫名其妙的 500。**限制在 `TODO`（所有类型共有的起始态）就不可能出现不匹配** |
| D1b | **任务编码带类型前缀吗？** | **不带**，统一 `TASK` + 6 位零填充 | 编码是**标识**，不是类型的投影。带前缀（`BUG-000123`）意味着改类型要改编码，而编码会被 M09 / M13 / 用户引用（`ProjectLabelSnapshot.code` 的教训：**被引用的标识必须不可变**） |

---

### 4.2 决策 D2：任务可见性**完全复用 M06**（**本模块最重要的决策**）

**与 00-scope 一致**（§四第 1 条「可见性判定：M06 `ProjectVisibilityFacade`，**完全复用**，不要在 M08 里自己算」）。

#### 4.2.1 问题

「我能看到哪些任务」的答案**只能是**「我能看到哪些项目 × 这些项目下的任务」。
项目可见性的唯一可信实现是 M06 的 `ProjectVisibilityFacade`
（它内部才是 `DataScopeSnapshot` + 部门路径 + 项目成员 + 治理者规则）。

M08 若自己实现一套，会出现两套真相：

```text
同一个用户在「项目页」看得到项目 P，在「任务页」却看不到 P 下的任务
—— 这类故障不会报错，只会被用户当成「数据丢了」
```

#### 4.2.2 落地：两个门面，两种用途，**不可互相替代**

| 门面 | 回答什么 | M08 用在哪 |
|---|---|---|
| `ProjectVisibilityFacade.visibleProjects(tenantId, userId, limit)` | 「这个人能看到哪些项目」→ `VisibleProjects(unrestricted, projectIds, truncated)` | 任务池（跨项目列表）的**可见性条件** |
| `ProjectVisibilityFacade.isProjectVisible(tenantId, userId, projectId)` | 「这个人能不能看这个项目」 | 项目内接口的**入口校验**；任务详情/写操作的**第一层可见性** |
| `ProjectQueryFacade.projectRoleOf(tenantId, projectId, employeeId)` | 「这个人在这个项目里是什么角色」→ `Optional<String>` | **项目角色层**（第 4 层判定）。**它不做可见性过滤** |
| `ProjectQueryFacade.isProjectWritable(tenantId, projectId)` | 「这个项目可写吗（未归档）」 | 写操作前的**只读守卫** |

> **关键区分**（M06 的两个门面 Javadoc 逐字写明）：
> `ProjectQueryFacade` **不做**可见性过滤、**不做**权限判定，只回答「成员表里是什么」；
> `ProjectVisibilityFacade` 才回答「这个人能看到什么」。**混用 = 越权或静默空集。**

#### 4.2.3 `VisibleProjects.truncated` 的处理（**M07 已踩过的分支，M08 照抄**）

`visibleProjects` 带 `limit`，返回的 `truncated = true` 表示「可见项目太多，被截断了」。
此时**不能**把 `projectIds` 当作完整集合（那会静默漏掉一部分任务）。

M08 的处理（与 M07 一致）：

| `unrestricted` | `truncated` | 任务池的条件 |
|---|---|---|
| `true` | — | **不加项目条件**（数据范围 `ALL`，`VisibleProjects.all()`） |
| `false` | `false` | `project_id IN (projectIds)` |
| `false` | `true` | `project_id IN (projectIds)` **且** 响应带 `degradations`（`TRUNCATED_VISIBILITY`），提示「可见范围被截断」 |

#### 4.2.4 显式复用声明（写入 `05-permission-matrix.md` §1）

```text
M08 复用 M06 的可见性判定，不另实现：
  · 数据范围解析          → M03 IamQueryFacade.resolveDataScope（M06 已在用）
  · 项目可见性            → M06 ProjectVisibilityFacade
  · 治理者规则（ALL = 项目内隐式 OWNER）→ M06 决策 D78
  · 项目角色              → M06 ProjectQueryFacade.projectRoleOf
  · 项目可写性（归档）    → M06 ProjectQueryFacade.isProjectWritable
M08 只做：把自己的表与「可见项目集合」连接起来。
```

---

### 4.3 决策 D3：**任务必然属于一个项目**（`project_id NOT NULL`）

**这是 00-scope 未覆盖的一处，本稿必须定。**

M07 的 `requirement.project_id` **可空**（`DRAFT` 阶段可以不选项目），
代价是 M07 必须写一条库层约束 `ck_requirement_project_required_after_draft`
（`status = 'DRAFT' OR project_id IS NOT NULL`）以及一整套「草稿可见性」的特判。

**M08 选择相反的方向：`task.project_id NOT NULL`。**

| 方案 | 代价 |
|---|---|
| **A（本稿采用）`project_id NOT NULL`** | 建任务时**必须**先选项目；无法建「私人待办」 |
| B（照抄 M07）`project_id` 可空 | 必须再造一套「无项目任务的可见性」规则——而 M08 的可见性**唯一来源**是项目可见性（§4.2）。**无项目 = 无可见性定义**，只能退化成「只有创建者可见」，那又是一条与 M07 草稿重复的规则 |

**理由**：

1. **可见性必须只有一个来源。** 任务的可见性 = 项目可见性（§4.2）。若 `project_id` 可空，
   就出现「没有项目的任务」这个可见性无定义的状态，M08 必须自己发明一套规则——
   而这正是 AGENTS.md 禁止的「同一规则两套实现」。
2. **M08 的入口本来就是项目内的。** §18 的任务挂在项目下；M06 为 M08 预留的
   两个 Tab（`board` = 5、`issues` = 25）都在 `/projects/:id/*` 下。
3. **「私人待办」不是本模块的职责。** 它更接近 M19 通知或个人工作台；若将来要做，
   应当是「一个隐藏项目」而不是「无项目的任务」。

**连带后果**（必须写进 `04-api-contract.md`）：

- `POST /api/v1/tasks` 的请求体 **`projectId` 必填**
- 库层不写「可空」相关 CHECK；改为 `ck_task_project_positive`（`project_id > 0`）
- 任务池 `GET /api/v1/tasks` 是**跨项目**列表，其可见性条件**必然**包含项目维度（§4.2.3）

---

### 4.4 决策 D4：状态机**按类型分支**，且**终态集合全局一致**

**与 00-scope 的图一致，但本稿补了两条边并显式定义「终态」。**

#### 4.4.1 七个状态与全局终态集合

```text
TODO ─▶ IN_PROGRESS ─▶ REVIEW ─▶ DONE
  └────────┴───────────┴──────▶ CANCELLED

Bug 额外：
  DONE ─▶ VERIFIED        （确认修复：VERIFIED 是 Bug 的终态）
  DONE ─▶ REOPENED        （DONE 之后重新打开）
  REOPENED ─▶ IN_PROGRESS （重新开始处理）
  REOPENED ─▶ CANCELLED   （重新打开后决定不修）
```

**终态集合（全局一致，与 `task_type` 无关）**：

```text
TERMINAL = { DONE, CANCELLED, VERIFIED }
未完成   = status NOT IN (DONE, CANCELLED, VERIFIED)
```

> **为什么坚持「终态集合全局一致」**：若「是否完成」随类型变化（例如「Bug 的 DONE 不算完成、
> 要 VERIFIED 才算」），那么**每一个**过滤条件、每一个索引的 `WHERE`、每一个统计口径
> 都要按 `task_type` 分支。分支会漏——而漏掉的后果是「未完成任务列表里少了几个 Bug」
> 这类静默错误。`VERIFIED` 对非 Bug **不可达**，因此全局的 3 元集合是安全的。

#### 4.4.2 完整流转表（**这是编码与测试的唯一依据**）

通用（所有 `task_type`）：

| # | from | to | 动作 | 权限点 | 副作用 |
|---|---|---|---|---|---|
| 1 | `TODO` | `IN_PROGRESS` | `start` | `task:update` | 无（不改时间戳） |
| 2 | `IN_PROGRESS` | `REVIEW` | `submit-review` | `task:update` | 无 |
| 3 | `REVIEW` | `DONE` | `complete` | `task:update` | 写 `completed_at` |
| 4 | `REVIEW` | `IN_PROGRESS` | `request-changes` | `task:update` | 无（打回） |
| 5 | `TODO` | `CANCELLED` | `cancel` | `task:cancel` | 写 `cancelled_at` + `cancelled_reason`（必填） |
| 6 | `IN_PROGRESS` | `CANCELLED` | `cancel` | `task:cancel` | 同上 |
| 7 | `REVIEW` | `CANCELLED` | `cancel` | `task:cancel` | 同上 |

仅 Bug（`task_type = 'BUG'`）：

| # | from | to | 动作 | 权限点 | 副作用 |
|---|---|---|---|---|---|
| 8 | `DONE` | `VERIFIED` | `verify` | `task:verify` | 写 `verified_at` + `verified_by_employee_id`；**四眼原则**（§4.4.4） |
| 9 | `DONE` | `REOPENED` | `reopen` | `task:reopen` | **清空 `completed_at`**；写 `reopened_at` + `reopen_reason`（必填） |
| 10 | `REOPENED` | `IN_PROGRESS` | `start` | `task:update` | 保留 `reopened_at`（**历史事实**） |
| 11 | `REOPENED` | `CANCELLED` | `cancel` | `task:cancel` | 写 `cancelled_at` + `cancelled_reason` |

**合法边共 11 条**（通用 7 + Bug 专属 4）。**非法组合 = 7×7 − 11 = 38 种**（含自环）。

> **本稿与 00-scope 的两处不同**（**必须在评审时确认**）：
>
> **① 新增 `REVIEW → IN_PROGRESS`（`request-changes`，第 4 条边）。**
> 00-scope 的图里 `REVIEW` 只有 `DONE` 与 `CANCELLED` 两个出口。若照此实现，
> **「复核不通过」只能走 `cancel`**——而「取消」与「打回重做」是两件完全不同的事：
> 前者是**终止**（不可逆、要写理由、是终态），后者是**回到进行中**（可逆、是常态）。
> 缺这条边会逼用户用「取消 + 新建」表达「打回」，而那样**变更记录会断成两条无关的历史**。
>
> **② 显式定义 `VERIFIED` 为 Bug 的终态、`DONE` 对 Bug 不再是终态。**
> 00-scope 只说「Bug 额外两条：`REOPENED`（DONE 之后重新打开）、`VERIFIED`（确认修复）」，
> 没说 `VERIFIED` 从哪来、往哪去。本稿的读法是**唯一能同时满足两个括号注的**：
> `REOPENED` 明写「**DONE 之后**重新打开」→ 必须存在 `DONE → REOPENED`；
> `VERIFIED` 是「确认修复」→ 确认发生在修复完成（`DONE`）之后 → `DONE → VERIFIED`。
> 另一条可能的读法是 `REVIEW → VERIFIED → DONE`（把验证插在中间），
> 但它**与「DONE 之后重新打开」冲突**（Bug 的 `DONE` 会在 `VERIFIED` 之后才到达，
> 而那时已经没有「修复完成待确认」这个阶段了）。**登记为 `02-domain-model.md` §13 的待评审项。**

#### 4.4.3 「先校验状态，再产生副作用」的 8 步顺序（**照抄 M07 的教训**）

M07 的教训原文（`01-module-design.md` §4.2）：**靠约定保证顺序不可靠**，必须由代码形状强制。
M08 的 `TaskTransitionService` 必须按此顺序：

```text
1. 解析租户（TenantContext，不自己解析请求头）
2. 查任务（带 tenant_id 条件；不存在 → TASK_NOT_FOUND）
3. 可见性判定（isProjectVisible；不可见 → TASK_NOT_FOUND，**不区分「不存在」与「不可见」**）
4. 权限点判定（@RequiresPermission，由拦截器完成）
5. 项目角色判定（≥ MEMBER 或治理者）
6. 项目只读判定（isProjectWritable；已归档 → TASK_PROJECT_ARCHIVED）
7. **状态机判定**（`TaskStatusPolicy`；非法 → TASK_STATUS_TRANSITION_INVALID，**此时尚未改任何数据**）
8. 乐观锁判定 + 持久化 + 发事件 + 写审计
```

**第 7 步必须在第 8 步之前**：反过来的话，「跳步被拒」的请求会**先改了数据再报错**
（M05 踩过：先改再校验，异常路径下数据已脏）。

#### 4.4.4 `verify` 的四眼原则（**治理者不豁免**）

`verify`（确认修复）要求 `verified_by_employee_id <> assignee_employee_id`，
即**修的人不能自己确认**。理由：Bug 的「确认修复」是**外部验收**，
自己确认等于没确认（`REOPENED` 这个状态的存在意义就是「验收发现没修好」）。

- **治理者不豁免**（与 M07 的 §4.4 一致）：治理者是「能看到全部数据的人」，
  不是「可以绕过内控的人」。
- **可配置**：`nexora.task.verification.require-distinct-verifier`，默认 `true`。
  **默认必须指向更严**——O-13 的教训：内置默认值发出去就改不回来。
- `reopen` **没有**四眼要求（任何有权限的人都能说「没修好」）。

#### 4.4.5 `allowedActions` 由后端算出（**前端不维护状态机副本**）

详情接口（`GET /api/v1/tasks/{taskId}`）返回：

```json
{
  "allowedActions": ["start", "cancel"],
  "status": "TODO",
  "taskType": "TASK",
  "governor": false
}
```

`allowedActions` = 「**当前用户 + 当前状态 + 当前项目角色 + 项目可写性**」四者的交集。
**前端不得自己判断「这个状态能不能点这个按钮」**（00-scope §四第 5 条）。

> **这是 O-25 的直接教训**：界面挡住后端允许的操作，根因就是前端自己算了一套
> 与后端不一致的判定。M08 用 `allowedActions` + `governor` **两个字段**把这件事一次做对。

---

### 4.5 决策 D5：子任务层级**照抄 M07 的物化路径**（含 `depth` 的 0-based 语义）

**与 00-scope 一致**（§三 D3：子任务是层级，用物化路径，照抄 M07 的 `RequirementPath`）。

M08 直接复用 M07 已经验证过的四条经验（**逐条照抄，不重新设计**）：

| # | 经验 | M08 的落地 |
|---|---|---|
| 1 | **尾斜杠**：`path` 形如 `/12/45/`，**首尾都有斜杠** | 同一格式；`ck_task_path_format CHECK (path ~ '^/(\d+/)+$')` |
| 2 | **`depth` 是 0-based，根 = 0** | `ck_task_depth_parent CHECK ((parent_id IS NULL) = (depth = 0))`；**测试断言根 = 0、子 = 1**（00-scope §5 坑 #2） |
| 3 | **前缀查询方向**：查子树用 `path LIKE '/12/45/%'`（**前缀**，不是 `'%12/45/%'`） | 同一方向；**测试断言「能查到子树」**（坑 #3） |
| 4 | **`varchar_pattern_ops`**：不建它 `LIKE 'prefix%'` 用不上 btree 索引 | `CREATE INDEX idx_task_path ON project.task (tenant_id, path varchar_pattern_ops)` |
| 5 | **两步插入**：`id` 由序列生成，而 `path` 的末段必须是 `id` → 先插 `path = '/0/'`，同事务内回填 | 同一做法；**`'/0/'` 是合法中间态，不写拒绝它的 CHECK** |
| 6 | **树深上限**与配置项耦合 | `ck_task_depth_range CHECK (depth BETWEEN 0 AND 2)` ↔ 配置项 `task.tree.max-depth`；**改配置必须同时新增迁移改这条 CHECK** |

**M08 与 M07 在层级上的三点差异**（必须写清，否则会照抄错）：

| # | 差异 | M08 的做法 | 理由 |
|---|---|---|---|
| D5a | **跨类型父子** | **允许**（一个 `BUG` 可以有 `TASK` 子任务） | 「把 Bug 拆成几个修复任务」是真实用法。父子关系表达的是「工作量分解」，不是「同类归并」 |
| D5b | **跨项目父子** | **禁止** | 可见性锚在项目上（§4.3）。跨项目的父子会让子任务的可见性**与父任务不同**，而树视图必须一次取回整棵子树——那就是一条越权读路径 |
| D5c | **环检测** | 与 M07 同一做法：目标父的 `path` **不能以本节点的 `path` 为前缀**（含自身） | 照抄，不重新推导 |

---

### 4.6 决策 D6：工时 = **明细表** + 任务上的**预估单列**

**00-scope 的 D4 建议 A（工时明细表），本稿同意。但 00-scope 的选项漏了一半。**

00-scope 的 D4 只给了两个选项：

| 00-scope 选项 | 说明 |
|---|---|
| A（建议） | 工时明细（谁、哪天、几小时、备注）—— 可汇总出任何报表 |
| B | 只在 Task 上存一个「预估/实际工时」数字 |

**问题**：B 的措辞把「预估」和「实际」混在一个数字里，而 **A 只回答了「实际怎么记」，
没有回答「预估怎么存」**。「预估工时」是**任务的属性**（一个数字，随任务生命周期变化），
「实际工时」是**明细的汇总**（多行，属于不同的人与天）。**两者不是同一个东西**，
A 方案并不包含预估。

**本稿的决定**：

| 数据 | 形态 | 理由 |
|---|---|---|
| **预估工时** | `task.estimated_hours numeric(7,2)`（单列，可空） | 它是任务的一个属性：一人一次填写、随任务走、不需要按人/按天拆分。⚠️ V800 原写 `numeric(6,2)`（最大 9999.99），与 `ck_task_estimated_hours` 的 `<= 10000` 矛盾，已由 **V803** 加宽为 `numeric(7,2)` |
| **实际工时** | `task_work_log` 明细表（一人一天一条） | 00-scope A 方案；M13 Report 要按人/按天/按项目汇总，明细是唯一能支撑任意维度的形态 |

**连带**：

- 任务的 `estimatedHours` 与 `actualHours`（= 明细求和）**是两个字段**。
  `actualHours` 是**派生数据**，详情接口可返回，但**不落列**（落列就会漂移）。
- **不提供**「工时汇总」接口（00-scope：工时统计报表归 M13）。M13 通过
  `TaskQueryFacade` 拿明细或直接读…… ——**不，M13 不得读 M08 的表**。
  M08 在 `api` 包里提供 `TaskQueryFacade.workLogsOf(...)`（只读、带 `tenantId`），
  M13 用它取数。**这是本稿新增的对外契约，`04-api-contract.md` §13 会定义。**

---

### 4.7 决策 D7：关联需求 = **多对多中间表**，且**必须同项目**

**00-scope 的 D3 建议「多对多 + 中间表 `task_requirement_link`」，本稿同意。本稿补两条约束。**

| # | 约束 | 理由 |
|---|---|---|
| D7a | **一个任务可关联多个需求**（0..N） | 一个任务偶尔服务多个需求（例如「统一升级依赖」同时满足三条技术债） |
| D7b | **一个需求可被多个任务关联**（0..N） | 一个需求通常拆成多个任务 |
| D7c | **关联的需求必须与任务同项目** | 跨项目关联会让「任务详情的可见性」与「关联需求的可见性」出现两条真相：能看任务的人可能看不到它关联的需求，于是详情页要么显示空、要么泄露标题 |
| D7d | **需求 `project_id` 为 `null`（M07 的 `DRAFT` 草稿）时，不允许关联** | 草稿需求是创建者私有的（M07 的可见性规则），M08 看不到它，也就无法校验它是否可写 |

**落地**：

- 中间表 `project.task_requirement_link`：`UNIQUE (task_id, requirement_id)`
- **不建到 `project.requirement` 的外键**（跨模块不建外键——与 M07 的「跨模块不建、模块内建」一致）
- 写关联时**两次跨模块调用**（都在 `RequirementQueryFacade` 上，**M07 已为 M08 备好**）：
  1. `findById(tenantId, requirementId)` → 校验存在 + 取 `projectId` 比对（D7c / D7d）
  2. `isRequirementWritable(tenantId, requirementId)` → **一次调用同时覆盖**「需求不是 `DONE`/`CANCELLED`」
     与「需求所属项目未归档」（M07 的 Javadoc 明写「供 M08 / M09 在写关联前快速判定」）
- 接口形态：`PUT /api/v1/tasks/{taskId}/requirements`（**整体替换**，幂等，与 M04 的
  `CustomFieldWriteFacade.replaceValues` 同风格）

> **为什么是整体替换而不是 add/remove 两个接口**：前端是一个多选控件，用户一次改完提交。
> 拆成两个接口会让「同一次编辑」变成两个请求，中间失败会留下半成品。
> **代价**：并发编辑会互相覆盖 —— 用 `version` 乐观锁挡住（`04-api-contract.md` §4.7）。

---

### 4.8 决策 D8：`issue` 模块的处置（**本稿必须显式记录的现实冲突**）

#### 4.8.1 冲突是什么

`00-scope.md` 建议「Issue 建模为 Task 的一种类型」，但仓库现状是：

```text
application.yml:141-148   同时注册了两个模块：task（order 80）与 issue（order 90）
backend/pom.xml:51-52     同时把 Nexora_Task 与 Nexora_Issue 列在 <modules> 里
backend/modules/Nexora_Issue/  骨架存在（pom.xml + package-info.java，包 com.nexora.issue）
```

即：**平台级配置把 Issue 当作一个独立模块，而本模块的设计把它当作一种类型。**

#### 4.8.2 三个可选方案

| 方案 | 做法 | 代价 |
|---|---|---|
| ~~**A（本稿采用）**~~ ⚠️ **后改为 B —— 见 §4.8.5** | **保留配置不动**，`Nexora_Issue` 骨架保留为占位；Issue 的功能由 `task_type` 承载；**登记为待清理项** | 「模块管理」页会出现一个 `缺陷` 模块，它永远 404（无 Controller） |
| B | 删除 `application.yml` 的 `issue` 注册 + 从 `backend/pom.xml` 移除 `<module>` + 删除目录 | 改 3 个**共享文件**（`application.yml` / `backend/pom.xml` / 目录），影响面超出 M08 |
| C | 保留 `issue` 作为独立模块，放弃「Issue 是 Task 的类型」 | 与 00-scope 的建议相反，且要写两套高度重叠的聚合 |

#### 4.8.3 为什么选 A

1. **前端不会出现空入口**：侧栏菜单由 `REGISTERED_MODULES` 驱动
   （`module-registry.ts:106-114`，M08 交付时也不登记 `issue`），
   后端只做**启用过滤**。因此 `issue` 模块即使 `enabled = true`，**也不会渲染任何菜单项**。
2. **不会有越权或 404 之外的后果**：`ModuleGuardInterceptor` 只影响
   `/api/v1/**` 下**已注册路径**的写请求；`issue` 没有注册任何路径 → 任何
   `/api/v1/issues/**` 请求都是 404（与模块启用无关）。
3. **改共享文件的代价 > 收益**：B 方案要动 `application.yml`（所有模块的注册表）
   与 `backend/pom.xml`（所有模块的构建清单），而收益只是「模块列表少一行」。
   **这是典型的「为了整洁而扩大爆炸半径」。**
4. **处置时机应当是 M09 之后**：M09（TestCase）交付时会面临同一个问题
   （`testcase` 模块也被注册了，且 §19 明确 TestCase 是**独立模块**——
   所以 `testcase` 的注册是**正确的**，不需要清理）。等到 M08/M09 都交付后，
   一次性确认「`issue` 这个名字还要不要」，比现在改三次共享文件更省。

#### 4.8.4 本稿的行动项（写入 §12）

- **M08 交付时同步在 `docs/CHECKLIST.md` 新增一条**：
  「`issue` 模块（`application.yml` order 90 + `backend/modules/Nexora_Issue/`）已由
  `task_type` 承载，配置与骨架**保留为占位**；待 M09 交付后一并决定删除或复用。」
- **M08 不修改** `application.yml`、`backend/pom.xml`、`Nexora_Issue/`。
- `05-permission-matrix.md` §3.3 明确：**M08 不定义任何 `issue:*` 权限点**
  （Issue 没有独立接口，因此没有独立权限点）。

#### 4.8.5 后续：**方案 B 已执行**（2026-09-30）✅ 本节登记的「待清理项」已结清

> 当时选 A 的理由是「**改共享文件的爆炸半径超出 M08**」——
> 而 2026-09-30 那次是**跨模块**工作（M09 交付收尾），**那个理由不再成立**，于是执行了 B：
>
> | # | 移除的内容 |
> |---|---|
> | 1 | `backend/pom.xml`：`<module>modules/Nexora_Issue</module>` **与 `dependencyManagement` 里的条目** |
> | 2 | `Nexora_App/pom.xml`：对该模块的依赖 |
> | 3 | `application.yml`：`nexora.modules.issue` 注册（`artifact: Nexora_Issue` / `display-name: 缺陷` / `order: 90`） |
> | 4 | `ModuleArchitectureTest`：包清单里的 `com.nexora.issue` |
> | 5 | 目录 `backend/modules/Nexora_Issue/` |
>
> ⚠️ **§4.8.3 第 4 条说的「等 M08/M09 都交付后一并确认」，就是这次。**
> 结论以 **§4.1 决策 D1**（「**Issue 是 Task 的一种类型（`task_type`），不是独立聚合**」）为准 ——
> 因此 `Nexora_Issue` **不再是待办项**（`ROADMAP.md` 的 D2 与 §4.1 已于 2026-10-06 同步更正）。
>
> ⚠️ **执行时踩过一个坑**（记在 `memory/2026-09-30.md`）：
> **删 XML 要删「整个元素」，不是「那一行」** —— 只删 `<artifactId>` 那一行会留下
> 非法的 `<dependency>` 块，表现是「**26 个项目全部读不了**」，而报错只说「artifactId 缺失」。

---

### 4.9 决策 D9：M08 **订阅 0 个事件**（与 M06 / M07 的预期不同）

M06 与 M07 都为 M08 预留了「预期订阅方」：

| 事件 | 来源 | 声明 | M08 订阅吗 |
|---|---|---|---|
| `ProjectLabelChangedEvent` | M06 | 「预期订阅方：**M08（标签引用校验）**」 | **否** |
| `ProjectCycleStatusChangedEvent` | M06 | 「预期订阅方 **M08（迭代看板刷新）**」 | **否** |
| `ProjectMilestoneCompletedEvent` | M06 | 预期 M08（展示层刷新） | **否** |
| `ProjectArchivedEvent` / `ProjectUnarchivedEvent` | M06 | 预期 M07/M08/M09 | **否** |
| `ProjectCreatedEvent` / `ProjectUpdatedEvent` | M06 | 预期含 M08 | **否** |
| `RequirementApprovedEvent` | M07 | §8.2「建议 M08 订阅」 | **否** |

**理由（三条，逐条对应上表）**：

1. **标签引用校验是「写时校验」，不是「订阅事件后校验」。**
   写任务时调 `ProjectQueryFacade.labelsOf` 确认标签还在（M06 的 Javadoc 就是为此写的）。
   订阅事件只能**事后**发现「标签被删了」，而那时任务上已经挂着无效引用 —— 已经晚了。
   **正确的做法是写时校验 + 读时容错**（读时 `label_id` 在 `labelsOf` 里找不到 → 前端显示「标签已删除」）。
2. **M08 不做缓存。** 归档状态、迭代状态、里程碑都在**读路径上实时查询**
   （`isProjectWritable` / `cyclesOf`），不落库、不缓存 → **没有需要失效的东西**。
   M07 也没有订阅 `ProjectArchivedEvent`（M07 的 `06-event-contract.md` §4：订阅 0 个），
   M08 与它保持一致。
3. **`RequirementApprovedEvent` 不订阅，因为「需求 → 任务的自动转换」不做。**
   M07 的 `08-reference-projects.md` §3.5 第 6 条已经判定不做（理由：§17 只要求
   「需求关联任务」，**不要求「生成任务」**；跨模块写入违反模块边界）。
   **M07 的 `06-event-contract.md` §8.2 与 `08-reference-projects.md` §3.5 自相矛盾**，
   本稿采纳 §3.5（更保守、更符合模块边界）。

**结论**：M08 的 `06-event-contract.md` 会写「发布 N 个事件、**订阅 0 个**」，
并把上面这张表与三条理由原样放进 §4，让读者知道**这不是遗漏，是判断**。

#### ⚠️⚠️ 2026-10-27 补记：**本决策只覆盖 M06/M07 的 6 个候选，M14 是例外**

**实测**：代码里**存在**一个订阅方 —— `com.nexora.task.infrastructure.StorageObjectEventListener`，
订阅 **M19/M14** 的 `StorageObjectVerifiedEvent` 与 `StorageObjectFailedEvent`
（由 commit `31b81d8`「M08 对接 M19 —— storageKey 服务端预分配 + 状态由核实驱动」加入）。

| 问题 | 回答 |
|---|---|
| 它违反 D9 吗？ | **不违反** —— D9 逐条裁定的是 **M06/M07 的 6 个候选**（本文上方那张表），**M14 不在其中**（M14 当时尚未交付） |
| 为什么它必须订阅？ | 见 `04-api-contract.md` §13 与 `StorageObjectEventListener` 的类注释：它把「上传是否成功」由**服务端的事实**写回附件，**关掉「自证清白」的口子**（客户端原先能报 `READY` 而实际没上传） |
| 那 D9 的「订阅 0 个」还算数吗？ | **算数，但要按上面的范围理解** —— 准确表述是「**不订阅 M06/M07 的那 6 个**」；**M14 的 2 个是例外** |

⚠️ **本文与 `06-event-contract.md` §4 的标题「订阅：0 个」措辞过宽**（它写于 M14 交付之前、
且标题里没有限定范围）⇒ **两处已在 2026-10-27 补记**（保留原论证、补上 M14 例外）。
⇒ 这是 `MEMORY.md` 1.7「**决策完成必须回写清单**」的又一实例：
「订阅 0 个」的**判断仍然成立**，但它的**适用对象**是那 6 个候选，**不是「所有事件」**。

---

### 4.10 决策 D10：默认授权**指向更严**（O-13 的教训）

O-13 的事实（`docs/CHECKLIST.md` 与 `IamPermissionCatalog` 注释）：
**内置角色的默认权限点不随升级刷新**（`BuiltInRoleProvisioner` 刻意「已存在则跳过」）。
因此 M08 加进内置角色的**每一个**权限点，**发出去就改不回来**。

**M08 的默认授权（`05-permission-matrix.md` §4 的完整矩阵）**：

| 内置角色 | M08 的默认授权 | 为什么 |
|---|---|---|
| `PLATFORM_ADMIN` | `task:`（全部） | 它必须持有全部已注册权限点，**否则守卫测试直接红**（唯一会主动报错的一处） |
| `TENANT_OWNER` | `task:`（全部） | 与 M06 的 `project:` / M07 的 `requirement:` 同构：不加则**进不去任务页且不报错**（菜单不显示、接口 403） |
| `TENANT_ADMIN` | `task:`（全部） | 同上 |
| `TENANT_MEMBER` | **仅 `task:view`** | **指向更严**：普通成员默认只读。放宽是租户可以自己做的（自定义角色）；收紧会让已用起来的租户突然失去能力 |
| `ORG_OWNER` / `ORG_ADMIN` / `ORG_MEMBER` | **无** | 企业级角色不参与 `/api/v1/tasks/**` 的权限判定（与 M07 同因：企业上下文只覆盖 `/api/v1/organizations/{id}` 路径） |

**连带**：`TENANT_MEMBER` 只拿到 `task:view`，它仍然受**数据范围 + 项目可见性 + 项目角色**三层收窄
（§4.2），因此「默认只读」不会变成「默认能看全租户的任务」。

---

## 5. 租户与企业双层隔离

### 5.1 租户隔离（强制）

| 层次 | 落地 | 核对 |
|---|---|---|
| 表结构 | `project.task.tenant_id bigint NOT NULL`，**无 `DEFAULT 0`** | 与 M07 的 `V700` 逐字同源：给默认值会让「忘了带租户」**静默**落成平台级数据 |
| 库层约束 | `ck_task_tenant_positive CHECK (tenant_id > 0)` | 同上 |
| 请求入口 | `TenantContextInterceptor`（M03）从请求头写 `TenantContext`（ThreadLocal），`afterCompletion` 清理 | **M08 不自己解析请求头**（00-scope §四第 8 条） |
| 每个查询 | **所有** Mapper 方法带 `tenant_id = ?`；**不提供**不带租户的重载 | 与 M06/M07 的门面约定同源：「不提供『不带租户查全部』的重载，否则调用方很容易写出跨租户查询，而这类越权**不会报错**」 |
| 跨模块调用 | `ProjectVisibilityFacade` / `ProjectQueryFacade` / `RequirementQueryFacade` 的**每个方法都显式带 `tenantId`** | 租户隔离由「每个方法都要求 `tenantId`」这一签名约定保证 |
| 测试 | 「跨租户隔离」集成测试（`09-test-plan.md` §3.4）：A 租户的任务，B 租户查不到、改不了 | 00-scope §5 的四类必测集成测试之一 |

### 5.2 企业维度（**M08 刻意不建 `organization_id`**）

| 事实 | 结论 |
|---|---|
| M07 的 `requirement` 表**不建 `organization_id`**（决策 D44）：企业维度由「项目可见性」传递 | M08 照抄 |
| M03 的 `OrganizationContextInterceptor` 只覆盖 `^/api/v1/organizations/(\d+)(/|$)` | `/api/v1/tasks/**` 下 `OrganizationContext.get()` **恒为 `0`** |
| M03 的 `PermissionCheckerImpl.hasPermission` 会读企业上下文 | **企业级（`ORG_*`）角色不参与任务接口的权限判定** |

**为什么 M08 不建 `organization_id`**：任务的可见性是「任务所属项目的可见性」，
而项目可见性**内部**已经处理了企业/部门维度（M06 的数据范围 + 部门路径）。
M08 再存一份 `organization_id` 就是**第二个真相来源**：项目换归属企业后，
任务上的 `organization_id` 会漂移，而漂移的后果是**静默的越权或漏读**。

**连带后果**（`05-permission-matrix.md` §2 会展开）：M08 的接口**不接收** `organizationId` 参数，
也不返回它。

---

## 6. 数据量与索引策略

### 6.1 容量估算

| 表 | 单租户量级（3 年） | 增长驱动 |
|---|---|---|
| `task` | **10 万 – 100 万** | 项目数 × 每项目任务数。**这是 M08 的主表，也是最大的表** |
| `task_work_log` | **100 万 – 500 万** | **任务数 × 人均登记频率**（每人每天每任务可能一条）→ **本模块增长最快的表** |
| `task_comment` | 50 万 – 300 万 | 任务数 × 讨论密度 |
| `task_change_log` | 100 万 – 500 万 | **每次状态流转 / 字段修改都追加一行**（只增不改） |
| `task_attachment` | 5 万 – 20 万 | 附件是低频操作 |
| `task_requirement_link` | 10 万 – 50 万 | 任务数 × 平均关联需求数（通常 < 2） |
| `task_label` | 10 万 – 50 万 | 任务数 × 平均标签数（通常 < 3） |
| `task_seq` | 每租户 1 行 | — |

> **两个「只增不改」的表**（`task_work_log` 实际可改可删、`task_change_log` 只追加）
> 决定了本模块的索引策略重点在**「按任务倒序取最近 N 条」**，而不是「按条件扫描全表」。

### 6.2 索引清单（完整 DDL 见 `03-database-design.md` §3）

| 索引 | 支撑的查询 | 备注 |
|---|---|---|
| `idx_task_project`（`tenant_id, project_id, status, updated_at DESC`） | 项目内任务列表（**最热路径**） | |
| `idx_task_project_type`（`tenant_id, project_id, task_type, status`） | 缺陷列表（`task_type <> 'TASK'`）、按类型过滤 | |
| `idx_task_tenant_status`（`tenant_id, status, updated_at DESC`） | **任务池**（跨项目、不带 `project_id` 条件） | **M07 的自检发现（决策 D59）在这里第二次适用**：前导列含 `project_id` 的索引对任务池**用不上** |
| `idx_task_path`（`tenant_id, path varchar_pattern_ops`） | 子树前缀匹配 `LIKE '/12/45/%'` | **`varchar_pattern_ops` 必须**，否则不报错、只在数据量上来后「树视图偶尔很慢」 |
| `idx_task_parent`（`tenant_id, parent_id`）`WHERE parent_id IS NOT NULL` | 直接子任务 | 部分索引 |
| `idx_task_assignee`（`tenant_id, assignee_employee_id, status`）`WHERE assignee_employee_id IS NOT NULL` | 「我负责的任务」 | |
| `idx_task_reporter`（`tenant_id, reporter_employee_id`）`WHERE reporter_employee_id IS NOT NULL` | 「我提的 Bug」（`verify` 的候选人与四眼比对） | |
| `idx_task_cycle`（`tenant_id, project_id, cycle_id`）`WHERE cycle_id IS NOT NULL` | 迭代看板 | |
| `idx_task_due`（`tenant_id, project_id, due_date`）`WHERE status NOT IN ('DONE','CANCELLED','VERIFIED') AND due_date IS NOT NULL` | 「即将到期」（只看未完成） | **部分索引的 `WHERE` 必须与全局终态集合一致**（§4.4.1） |
| `idx_task_work_log_task`（`tenant_id, task_id, work_date DESC`） | 任务详情的工时列表 | |
| `idx_task_work_log_employee`（`tenant_id, employee_id, work_date DESC`） | 「我的工时」（M13 的输入） | |
| `uk_task_requirement_link`（`task_id, requirement_id`）+ `idx_..._req`（`tenant_id, requirement_id`） | 关联去重 + **反查「这个需求有哪些任务」** | 反查索引是必需的：M09/M13 会从需求侧问 |
| `uk_task_label`（`task_id, label_id`）+ `idx_..._label`（`tenant_id, label_id`） | 同上 | |

### 6.3 编码序列（`task_seq`，照抄 M07 的 D48）

```sql
INSERT INTO project.task_seq (tenant_id, next_seq) VALUES (?, 1)
ON CONFLICT (tenant_id) DO UPDATE SET next_seq = project.task_seq.next_seq + 1
RETURNING next_seq;
```

- **不用 `CREATE SEQUENCE`**：租户是运行期数据，要为每个租户建序列就得在「创建租户」时执行 DDL
  → 无法被 Flyway 管理，失败会留下孤儿序列。
- **不用「查最大值 + 1」**：并发下会重复。
- **不跳号**：生成编码的事务回滚时 `next_seq` 的更新一并回滚（`SEQUENCE` 做不到）。
- `task_seq` 与 `task` **放在同一个迁移脚本**：两者在同一个事务里被写入，分开会导致
  回滚后出现「序列表已建、主表未建」的中间态（M07 的原话）。

### 6.4 关于特殊类型列（**00-scope §5 坑 #5 的落点**）

**M08 的所有表都不含 `jsonb` / 数组 / `inet` 列。** 这是刻意的，与 M07 的
`RequirementEntity` 注释（「没有特殊类型列」）一致。

| 问题 | 回答 |
|---|---|
| 那 00-scope 坑 #5（「jsonb 列用 varchar 写 → PostgreSQL 静默拒绝」）在 M08 怎么测？ | **M08 没有 jsonb 列，所以该坑在本模块不适用**。但**同一族问题**（Java 类型 ↔ 列类型不匹配）在 M08 的落点是**枚举列**（`varchar` + `CHECK`）与**数值/日期列**：`numeric(7,2)` 的 `estimated_hours`、`numeric(5,2)` 的 `hours`、`date` 的 `due_date` / `work_date`、`timestamptz` 的四个时间戳。`09-test-plan.md` §3.5 会**专门**测这些列的写入（含**故意写错类型**的负例）。 |
| 为什么不干脆加一个 jsonb 列？ | **不为测试而造列。** M08 没有任何「形状随数据变化」的字段：标签是引用（`label_id`）、关联需求是引用（`requirement_id`）、自定义字段由 M04 存（M08 只编排）、附件元数据是固定 5 个字段（照抄 M07）。**引入一个用不到的 jsonb 列，等于为了覆盖一个测试项而给生产表加一个永远为空的列。** |
| 那 M08 会不会因此漏掉这个坑？ | 不会。**坑的本质是「类型不匹配的写入没有被发现」**，而 M08 有一个更贴近自身的实例：`task.status` 的 `CHECK` 列表与 `TaskStatus` 枚举必须一一对应。若有人给枚举加了值却没改 CHECK，**写入会被库层拒绝**（这正是 M07 用 `ck_requirement_status` 挡住的东西）。`09-test-plan.md` §3.5 会断言「枚举值与 CHECK 列表一一对应」。 |

---

## 7. 依赖关系

### 7.1 上游依赖（M08 依赖谁）

| 依赖 | 用到的能力 | 状态 |
|---|---|---|
| `Nexora_Core` | `Result` / `PageSlice` / `Degradation` / `CommandSupport` / `TenantContext` / `ModuleGuardInterceptor` / `NexoraException` / `ErrorCode` | **已交付** |
| M02 `organization.api` | `EmployeeQueryFacade`（校验负责人/报告人是本租户的在职员工） | 已交付 |
| M03 `iam.api` | `IamQueryFacade`（数据范围，**M08 不直接用**——见下）；`@RequiresPermission` / `PermissionChecker` | 已交付 |
| M04 `system.api` | `DictionaryFacade`（`PRIORITY` 字典）、`CustomFieldFacade`（读定义与取值）、`CustomFieldWriteFacade`（整体替换取值） | 已交付 |
| M06 `project.api` | `ProjectVisibilityFacade`（可见性）、`ProjectQueryFacade`（`findById` / `projectRoleOf` / `isProjectWritable` / `membersOf` / `labelsOf` / `cyclesOf`） | 已交付 |
| M07 `requirement.api` | `RequirementQueryFacade`（`findById` / `findByProject` / `isRequirementWritable`） | 已交付 |

> **M08 不直接用 M03 的 `IamQueryFacade.resolveDataScope`。** 与 M07 相反（M07 是第一个
> 真正自己拼数据范围条件的模块），M08 的可见性**完全**由 M06 的
> `ProjectVisibilityFacade` 提供——因为任务的可见性**就是**项目的可见性（§4.2）。
> **M08 少一条自己翻译数据范围的路径，就少一类越权。**

### 7.2 下游依赖（谁依赖 M08）

| 依赖方 | 用到什么 | 本稿要为它准备什么 |
|---|---|---|
| M09 TestCase | `TaskQueryFacade`（`findById` / `findByProject` / `isTaskWritable`）——用例挂任务 | `api` 包 + `TaskSnapshot` + `isTaskWritable`（**fail-closed**，与 M07 的 `isRequirementWritable` 同构） |
| M13 Report | `TaskQueryFacade.workLogsOf(...)`（工时明细取数）、`countByProject(...)` | 只读门面方法，**不带写能力** |
| M19 Notification | 订阅 M08 的事件（`TaskAssignedEvent` / `TaskStatusChangedEvent` / `TaskCommentAddedEvent` 等） | 事件的载荷**只含值类型**、字段用 `String` 不用枚举（§`06-event-contract.md`） |
| M08 前端 | — | — |

### 7.3 `com.nexora.task.api` 的内容（对外契约边界）

```text
com.nexora.task.api
├── package-info.java              @NamedInterface("api")
├── TaskQueryFacade.java           只读门面（唯一对外能力）
├── TaskSnapshot.java              任务只读快照（record，字段用 String/基本类型）
├── TaskWorkLogSnapshot.java       工时明细只读快照（供 M13 汇总）
└── TaskApiErrorCode.java          门面的参数防御错误码
```

**门面设计的三条硬规则**（逐条照抄 M06/M07 的 Javadoc 精神）：

1. **所有方法显式带 `tenantId`**，不提供「不带租户查全部」的重载
2. **不做可见性（数据范围）过滤**，也不做权限判定 —— 调用方拿到数据后自行决定要什么级别
3. **参数防御**：`tenantId` / `taskId` / `projectId` 非正数、集合为空、`limit` 非正数
   一律抛 `TaskApiErrorCode.API_DEPENDENCY_MISSING` —— 当作 0 / 当作空结果会让调用方
   把「参数写错了」看成「这个项目没有任务」，而这类问题不会有人报障

### 7.4 模块内部分层目录树（编码时的骨架）

```text
backend/modules/Nexora_Task/src/main/java/com/nexora/task/
├── package-info.java                    @ApplicationModule
├── api/                                 对外契约（@NamedInterface("api")）
├── domain/
│   ├── TaskErrorCode.java
│   ├── model/                           Task / TaskType / TaskStatus / TaskPriority /
│   │                                    TaskCode / TaskPath / TaskComment /
│   │                                    TaskAttachment / TaskWorkLog / TaskChangeLog / ChangeSet
│   ├── repository/                      仓储接口（TaskRepository / TaskCommentRepository /
│   │                                    TaskAttachmentRepository / TaskWorkLogRepository /
│   │                                    TaskChangeLogRepository / TaskLinkRepository）
│   ├── service/                         TaskStatusPolicy / TaskHierarchyPolicy /
│   │                                    TaskCodePolicy / TaskAccessGuard /
│   │                                    TaskTransitionService / TaskWorkLogPolicy /
│   │                                    TaskVerificationPolicy
│   └── event/                           领域事件（@NamedInterface("events")）
├── application/
│   ├── command/                         命令对象 + 命令服务
│   └── query/                           查询对象 + 查询服务
├── adapter/
│   ├── input/web/                       Controller + DTO
│   └── output/persistence/              Entity + Mapper + 仓储实现
└── infrastructure/
    ├── TaskModuleConfiguration.java     bean 名必须是 taskModuleConfiguration
    └── TaskWebConfiguration.java        注册 ModuleGuardInterceptor
```

---

## 8. 缓存策略

### 8.1 M08 **不做缓存**（与 M07 一致）

| 候选 | 缓存吗 | 理由 |
|---|---|---|
| 任务详情 / 列表 | **否** | 写操作频繁（状态流转），缓存失效的成本高于收益 |
| 项目可写性（`isProjectWritable`） | **否** | 写路径本来就是「一次请求一次落库」，多一次跨模块查询不改变数量级；缓存它就要订阅 `ProjectArchivedEvent`（§4.9 的连锁），复杂度不划算 |
| 项目标签（`labelsOf`） | **否** | 只在**写关联**与**详情渲染**时调；调频低 |
| 迭代（`cyclesOf`） | **否** | 看板每次请求调一次；项目内迭代数是个位数 |
| 需求快照（`RequirementQueryFacade`） | **否** | 详情接口实时查；**不落库、不缓存** → 不需要订阅 M07 的事件（§4.9） |
| 字典（`PRIORITY`） | **M04 已缓存** | M08 只是消费方，不自己再缓存一层 |

### 8.2 一条必须写下的判断

> **「不做缓存」是一个决策，不是一个遗漏。** 它的代价是「每个请求多几次跨模块查询」，
> 收益是**没有失效逻辑**——而失效逻辑是 M04 的主要缺陷源（M04 的测试重心就是缓存失效）。
> M08 的数据量（§6.1）与调频（写多读少）不支持「缓存 + 失效」这套复杂度。

---

## 9. 非功能要求

| 项 | 要求 | 依据 |
|---|---|---|
| **响应时间（读）** | 项目内任务列表 P95 ≤ 300ms（单页 50 条） | §49 |
| **响应时间（写）** | 状态流转 P95 ≤ 400ms（含跨模块校验与审计） | §49 |
| **分页上限** | `pageSize` ≤ 100；**不接受** `pageSize = -1`（不提供全量导出） | §45 |
| **排序** | **不接受客户端排序**（与 M07 决策 D62 一致）：固定 `updated_at DESC, id DESC` | 客户端排序会让索引失效 |
| **并发** | 状态流转与更新走 `version` 乐观锁；冲突返回 `TASK_VERSION_CONFLICT` | 与 M07 一致 |
| **幂等** | 状态流转接口**不提供幂等键**；重复调用第二次会因状态机判定被拒（`TASK_STATUS_TRANSITION_INVALID`） | 与 M07 一致 |
| **列表接口的请求体** | 列表用 `GET` + query 参数；**`PUT` 类整体替换接口必须带 `version`** | `ModuleGuardInterceptor` 把 `PUT` 当写请求 |
| **超时** | 跨模块调用（M02/M04/M06/M07 的门面）在**同一进程内**，无网络超时；但**依赖不可用时必须降级**（§`04-api-contract.md` §1.7） | §4.2 |
| **降级** | M06 不可用 → 任务池返回**空列表 + `degradations`**（**不是「全部」**）；写操作 **fail-closed**（拒绝） | 与 M07 的 §4.1.5 同源 |
| **可观测** | 状态流转写审计；跨模块依赖失败写 WARN 日志（含 `dependency` 与 `taskId`） | §10 |
| **数据保留** | `task_change_log` / `task_work_log` 无自动清理；**不提供物理删除接口** | 与 M07 一致 |

---

## 10. 审计

### 10.1 审计走**端口**（`AuditEventPublisher`），不走事件

**与 M07 的 `06-event-contract.md` §2 逐字同源**：审计**不走领域事件**，
而是由命令服务在持久化**之后**调 `CommandSupport.audit(...)`（内部走 `AuditEventPublisher` 端口）。
理由：审计是**合规要求**，不能因为「事件订阅方挂了」而丢；且审计写入必须在同一事务语义下完成。

### 10.2 审计动作清单（`resource_type = "task"`）

| # | action | 触发点 | 高危 |
|---|---|---|---|
| 1 | `task.create` | 创建任务 / 缺陷 | 否 |
| 2 | `task.update` | 修改基本信息（标题/描述/优先级/截止/预估工时） | 否 |
| 3 | `task.type.change` | 变更 `task_type`（仅 `TODO` 时） | **是** |
| 4 | `task.assign` | 分配 / 变更负责人 | 否 |
| 5 | `task.cycle.assign` | 挂到迭代 / 从迭代移除 | 否 |
| 6 | `task.move` | 移动层级（改父，**会批量改后代路径**） | **是** |
| 7 | `task.status.start` | `TODO`/`REOPENED` → `IN_PROGRESS` | 否 |
| 8 | `task.status.submit-review` | `IN_PROGRESS` → `REVIEW` | 否 |
| 9 | `task.status.complete` | `REVIEW` → `DONE` | 否 |
| 10 | `task.status.request-changes` | `REVIEW` → `IN_PROGRESS` | 否 |
| 11 | `task.status.cancel` | `→ CANCELLED` | **是** |
| 12 | `task.status.reopen` | `DONE` → `REOPENED`（Bug） | 否 |
| 13 | `task.status.verify` | `DONE` → `VERIFIED`（Bug） | 否 |
| 14 | `task.requirement.link` | 整体替换关联需求（**记录前后集合的差**） | 否 |
| 15 | `task.label.replace` | 整体替换标签 | 否 |
| 16 | `task.comment.add` | 添加评论 | 否 |
| 17 | `task.comment.delete` | 删除评论（**含他人评论**） | **是** |
| 18 | `task.attachment.add` | 登记 / 更新附件元数据 | 否 |
| 19 | `task.attachment.delete` | 删除附件 | **是** |
| 20 | `task.worklog.add` | 登记工时 | 否 |
| 21 | `task.worklog.update` | 修改工时 | 否 |
| 22 | `task.worklog.delete` | 删除工时 | **是** |
| 23 | `task.custom-field.update` | 写任务级自定义字段取值 | 否 |

**23 个动作，高危 6 个**（#3 / #6 / #11 / #17 / #19 / #22）。

### 10.3 高危判定与二次确认

| 高危动作 | 二次确认 | 理由 |
|---|---|---|
| `task.type.change` | `confirmed` 必填 | 类型决定状态机，改错会让任务的可达状态集合变化 |
| `task.move` | `confirmed` 必填 | 一次改动会影响整棵子树（与 M07 的 `requirement:move` 同因） |
| `task.status.cancel` | `confirmed` 必填 | 终态，不可逆（与 M07 的 `requirement:cancel` 同因） |
| `task.comment.delete` | **不要求** | 软删除，可追溯（`deleted_at` 保留）；M07 也未对它要求二次确认 |
| `task.attachment.delete` | `confirmed` 必填 | 物理删除元数据，且外部对象键会失效 |
| `task.worklog.delete` | `confirmed` 必填 | 工时是报表的输入，删掉会让 M13 的数字变小且不可追溯 |

**二次确认的实现**：`CommandSupport.requireConfirmed(confirmed, action)`（**Core 已提供，不自己实现**），
失败抛 `ErrorCode.CONFIRMATION_REQUIRED`（HTTP 428）。

### 10.4 审计明细的内容禁令（**照抄 M07 的禁令**）

`CommandSupport.audit` 的 `detail` 参数**禁止**写入：

| ✗ 禁止 | 理由 |
|---|---|
| 任务描述正文 | 上限 20000 字符，写进审计会被截断，截断后的「旧值」比没有更误导 |
| 评论正文 | 可能含个人评价或敏感信息（与 M07 的 `reject_reason` 同因） |
| 附件 `storage_key` | 它虽不是 URL（库层 CHECK 已禁止 `:`），但仍是内部对象标识，写进审计等于多一处凭据落点 |
| 自定义字段的值 | 脱敏只认键值形态，认不出「一段看起来正常的敏感信息」 |
| 任何密码 / 散列 / 密钥 | §57 |

✓ 允许：任务 `code`、`title`、状态名、`task_type`、优先级 code、员工 id、日期、标签 id、需求 id。

---

## 11. 本阶段交付范围

### 11.1 交付（M08 = 开发顺序第 9 步）

```text
后端
  · 模块骨架补齐（pom 依赖 M02/M03/M04/M06/M07）
  · 迁移 V800–V802（project schema，目录 db/migration/task/）
  · domain / application / adapter / infrastructure 四层
  · api 包（TaskQueryFacade + TaskSnapshot + TaskWorkLogSnapshot + TaskApiErrorCode）
  · 23 个审计动作 + 6 个二次确认
  · 事件发布（见 06-event-contract.md），订阅 0 个
  · 权限点 15 个（05-permission-matrix.md §3）
前端
  · modules/task/{module.ts, permissions.ts, routes.tsx, task-tabs.ts, task-routes.tsx}
  · 登记 REGISTERED_MODULES + 贡献 2 个 Tab（board=5 / issues=25）+ **3 条子路由**（board / issues / tasks/tree）
  · 页面：项目内看板 / 项目内缺陷列表 / 任务详情 / 任务池 / 子任务树
  · hooks + components
文档
  · 本 9 份 + PROGRESS.md 的 M08 章节
```

### 11.2 明确**不交付**

| 不做 | 归属 | 依据 |
|---|---|---|
| TestCase / 测试套件 / 测试目录树 | **M09** | 00-scope「不纳入」 |
| 工时统计报表 / 燃尽图 / 速率图 | **M13 Report** | 00-scope「不纳入」 |
| 迭代 / 里程碑的**管理** | **M06** | M08 只引用 |
| 任务模板 | **不做** | §18 未列（§3 已说明） |
| 「需求 → 任务」自动生成 | **不做** | M07 `08-reference-projects.md` §3.5 第 6 条 |
| 任务依赖（`blocked by` / `blocks`） | **不做** | §18 未列；`04-api-contract.md` §11 会写明「明确不提供」 |
| 任务物理删除 | **不做** | 与 M07 一致；用 `CANCELLED` 表达 |
| 文件内容存储 | **M19 Storage** | 只存元数据 + 对象键 |
| 通知 / 提醒 | **M19 Notification** | M08 只发事件 |
| 任务导出（CSV / Excel） | **M13** | §45 |

### 11.3 一个必须写下的判断

> **M08 不提供「任务」与「缺陷」两套接口。** 缺陷列表
> （`GET /api/v1/projects/{projectId}/issues`）是**任务列表加一个 `taskType` 过滤条件**的
> 语义别名，**不是**另一个资源。前端有两个 Tab（`board` / `issues`），后端只有一个资源。
> 理由：两套接口意味着两套 DTO、两套权限点、两套状态机 —— 而它们是同一张表。

---

## 12. 需要同步修改的其它模块

### 12.1 `IamPermissionCatalog`（**三处，缺一不可**）

| # | 位置 | 改动 | 不改的后果 |
|---|---|---|---|
| 1 | `TENANT_COMMON_CROSS` | 追加 `"task:"` | `TENANT_OWNER` / `TENANT_ADMIN` 进不去任务页且**不报错**（菜单不显示、接口 403） |
| 2 | `PLATFORM_ADMIN.crossModulePrefixes` | 追加 `"task:"` | 平台管理员缺 `task:*` → **守卫测试直接红**（`IamPermissionCatalogTest` 断言「平台管理员持有全部已注册权限点」）——**这是唯一会主动报错的一处** |
| 3 | `TENANT_MEMBER.crossModulePrefixes` | 追加 `"task:view"` | 普通成员默认看不到任务（**静默**）。**注意：只加 `task:view`，不加 `"task:"`**（§4.10：默认指向更严） |

### 12.2 前端（**M08 只改自己的文件 + 一处登记**）

| 文件 | 改动 | 是否「改别人的文件」 |
|---|---|---|
| `frontend/src/app/module-registry.ts` | `REGISTERED_MODULES` 追加 `taskModule` | **是**（这是模块注册中心，**登记是它的用途**，与 M07 交付时同样） |
| `frontend/src/modules/project/project-tabs.ts` | **不改** | 否——M08 的 `board`(5) / `issues`(25) 已在 M06 预留（文件注释原文） |
| `frontend/src/modules/requirement/permissions.ts` | **不改** | 否——M08 从 `@/modules/project/permissions` 直接导入等级比较（与 M07 完全一致），**并把「上提 `role-levels.ts`」这个跨模块待办再挂一轮** |

### 12.3 `docs/CHECKLIST.md`

新增两条：

1. **`issue` 模块的处置**（§4.8）：`application.yml` order 90 的注册与
   `backend/modules/Nexora_Issue/` 骨架保留为占位，待 M09 交付后一并决定。
   ✅ **已结清（2026-09-30）：执行了方案 B —— 注册与骨架全部移除，见 §4.8.5。**
2. **`JsonbStringTypeHandler` 的三份副本**（§2 事实基线）：
   `com.nexora.{system,project,requirement}.adapter.output.persistence` 各有一份，
   **M08 不需要它**（无 jsonb 列）→ 但它是「同一实现三份副本」的现存事实，
   建议某次重构时上提到 Core。

### 12.4 不需要改的（**必须写清，避免后人误改**）

| 文件 | 为什么不改 |
|---|---|
| `V1__init_schemas.sql` | `project` schema 的注释已覆盖「任务、缺陷」（M06–M09）；**M08 不新增 schema** |
| `application.yml` 的 `nexora.modules.task` | 已注册（order 80），直接用 |
| `application.yml` 的 `nexora.modules.issue` | §4.8 决定保留 |
| `backend/pom.xml` | `Nexora_Task` 已在 `<modules>`（第 51 行）与 `dependencyManagement`（第 174–178 行） |
| `Nexora_Core` | M08 需要的横切能力（`CommandSupport` / `Result` / `PageSlice` / `Degradation` / `ModuleGuardInterceptor`）**全部已交付** |
| M06 / M07 的后端代码 | M08 需要的能力**已被 M06/M07 预置**（§2 事实基线的 4 条「供 M08」） |

---

## 13. 与既有代码的对齐检查

| 检查项 | 结论 |
|---|---|
| 模块名与 `application.yml` 一致？ | ✅ `Nexora_Task` ↔ `nexora.modules.task.artifact` |
| 包名与 `package-info.java` 一致？ | ✅ `com.nexora.task` |
| schema 与 `V1__init_schemas.sql` 一致？ | ✅ `project` |
| 迁移号段与 M07 的号段表衔接？ | ✅ M07 = V700–V799，**M08 = V800–V899** |
| 权限点命名符合 `PermissionCode` 正则（2–3 段）？ | ✅ 15 个权限点全部为 `task:xxx` 或 `task:xxx:yyy`（`05-permission-matrix.md` §3 逐条核对） |
| 对外契约放在 `api` 包且标 `@NamedInterface`？ | ✅ 与 M06/M07 同构 |
| `ModuleConfiguration` 显式 bean 名？ | ✅ `taskModuleConfiguration` |
| 前端 Tab order 与 M06 预留一致？ | ✅ `board` = 5、`issues` = 25 |
| 复用而非重实现（9 项机制）？ | ✅ 逐项见 §4.2.4 与 `05-permission-matrix.md` §1 |
| 分页字段名对了吗？ | ✅ **普通分页列表用 `records`**（`PageResult`，与实施文档 §45 及前端一致）；**嵌套集合（评论 / 任务树）用 `items`**。**二者并存，不是二选一**（决策 D60 当时判反了，见 `04-api-contract.md` §1.2 的更正与 `Nexora_Requirement/04-api-contract.md` §14） |
| `Result.failure` 不带 `data` 的约束被承认？ | ✅ §2 事实基线；受影响的场景（乐观锁冲突要回传当前状态）在 `04-api-contract.md` §2.4 记录为「当前做不到」 |

---

## 14. 待评审确认（D11 起，D1–D10 见 §4）

| # | 事项 | 本稿的倾向 | 需要谁定 |
|---|---|---|---|
| **D11** | `REVIEW → IN_PROGRESS`（`request-changes`）这条边加不加 | **加**（§4.4.2 的 ①） | 业务 |
| **D12** | `VERIFIED` 的入口是 `DONE`（本稿）还是 `REVIEW` | `DONE`（§4.4.2 的 ②） | 业务 |
| **D13** | `task_type` 仅 `TODO` 时可改，还是完全不可改 | 仅 `TODO` 时可改（§4.1 D1a） | 业务 |
| **D14** | `project_id NOT NULL` 是否接受「没有私人待办」 | 接受（§4.3） | 产品 |
| **D15** | 工时明细是否需要**独立读权限点** `task:worklog:view` | **暂不**（与 M07 一致，工时属任务详情的一部分）；**登记为备选** | 产品 |
| **D16** | `verify` 的四眼原则是否可配置 | 可配置，**默认开启**（§4.4.4） | 业务 |
| **D17** | 关联需求「必须同项目」是否太严（跨项目协作的场景？） | 保持严格（§4.7 D7c） | 产品 |
| **D18** | 任务池是否需要「只看我负责的 / 只看我提的」两个固定视图 | 需要（`assigneeEmployeeId` / `reporterEmployeeId` 过滤参数），**不加新权限点** | 产品 |
| **D19** | 看板视图是否需要在后端算「列」（按状态分组）还是返回扁平列表由前端分组 | **后端返回扁平列表**（`items`），前端按 `status` 分组；**列的 order 由前端常量给出**（不引入「看板配置」这一新概念） | 技术 |
| **D20** | `task_change_log` 是否需要（M07 有，M05 有） | 需要（§4.9 之外的独立理由：状态流转的「谁在什么时候改的」是合规要求） | 技术 |
| **D21** | 是否接受「M08 订阅 0 个事件」（与 M06/M07 的预期不同） | 接受（§4.9） | 技术 |
| **D22** | `issue` 模块保留为占位（方案 A）是否接受 | 接受（§4.8） | 技术 |
| **D23** | 任务编码前缀统一 `TASK`（缺陷也叫 `TASK000123`）是否接受 | 接受（§4.1 D1b） | 产品 |
| **D24** | `task_work_log` 是否允许同一人同一天同一任务多条 | 允许（便于区分不同活动），**不加唯一约束** | 技术 |

---

## 15. 本稿的三处主动收缩

M07 的 `01-module-design.md` §15 有同样的章节，记录「本稿主动缩小了什么范围」。
M08 有三处：

### 15.1 不做「任务模板」

M07 有 `RequirementTemplate`（§17 明确列了「需求模板」）。
**§18 没有列「任务模板」** → M08 **不因为 M07 有就补一个**。
理由：模板是「减少重复录入」的便利功能，不是流程必需；且它的价值依赖「任务字段足够多」
（M08 的任务字段比需求少）。**如果将来要，它应当是租户级配置（与 M07 同构），
而不是任务表的一部分。**

### 15.2 不做「任务依赖」（`blocked by` / `blocks`）

「A 被 B 阻塞」是任务管理器的常见能力，但 **§18 未列**。
它与「子任务」不同：子任务是**层级**（父子，有唯一归属），依赖是**图**（可多对多、可有环）。
引入它意味着：一张新表 + 环检测 + 一个「阻塞中」的派生状态 ——
而 §18 的状态机里**没有**「阻塞」这个状态。
**不做。** `04-api-contract.md` §11 会写明「明确不提供」。

### 15.3 不做「看板配置」

看板需要「哪些状态作为列」「列的顺序」「每列 WIP 上限」。
M06 已经有 `project_view`（含 `filter_json`），**视图配置归 M06**。
M08 的看板接口只返回**扁平任务列表**，列由前端常量给出（D19）。
理由：引入「看板配置」会让 M08 多一个聚合、多一张表、多一套权限点，
而收益只是「用户能拖列」——**第一阶段不值得**。

---

## 附：本稿引用的既有代码（核对日期 2026-09-24）

| 文件 | 引用了什么 |
|---|---|
| `Nexora_App/src/main/resources/application.yml:141-148` | `nexora.modules.task` / `nexora.modules.issue` 的注册 |
| `Nexora_App/src/main/resources/db/migration/V1__init_schemas.sql` | `project` / `core` schema 的注释 |
| `backend/pom.xml:51-52, 174-183` | `Nexora_Task` / `Nexora_Issue` 的构建与依赖管理 |
| `Nexora_Project/src/main/java/com/nexora/project/api/ProjectQueryFacade.java` | `projectRoleOf` / `isProjectWritable` / `membersOf` / `labelsOf` / `cyclesOf`；「不做可见性过滤」的 Javadoc |
| `Nexora_Project/.../api/ProjectVisibilityFacade.java` | `visibleProjects` / `isProjectVisible` |
| `Nexora_Project/.../api/ProjectLabelSnapshot.java` | 「`code` 不可变更：它会被 M08 引用」 |
| `Nexora_Project/.../api/ProjectCycleSnapshot.java` | 「供 M08 的迭代看板」 |
| `Nexora_Project/.../domain/event/ProjectLabelChangedEvent.java` | 「预期订阅方：M08（标签引用校验）」 |
| `Nexora_Project/.../domain/event/ProjectCycleStatusChangedEvent.java` | 「预期订阅方 M08（迭代看板刷新）」 |
| `Nexora_Requirement/.../api/RequirementQueryFacade.java` | `findByProject`（「供 M08 在项目内批量关联」）/ `isRequirementWritable`（「供 M08 / M09」）/ 「没有写方法」 |
| `Nexora_Requirement/.../api/RequirementSnapshot.java` | 「供 M08（任务归属）」 |
| `Nexora_Requirement/src/main/resources/db/migration/requirement/V700__requirement_core_tables.sql` | 主表 DDL / `requirement_seq` / 两步插入 / 索引 / CHECK |
| `Nexora_Requirement/src/main/resources/db/migration/requirement/V701__requirement_collaboration.sql` | 评论 / 附件 / 变更记录三张表的形状 |
| `Nexora_Requirement/src/main/java/com/nexora/requirement/adapter/output/persistence/entity/RequirementEntity.java` | 「没有特殊类型列」 |
| `Nexora_IAM/src/main/java/com/nexora/iam/infrastructure/IamPermissionCatalog.java` | `TENANT_COMMON_CROSS` / `PLATFORM_ADMIN` / `TENANT_MEMBER` 的现状（**均无 `task:`**） |
| `Nexora_IAM/src/main/java/com/nexora/iam/domain/model/PermissionCode.java` | 正则 `^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*){1,2}$`、`MAX_LENGTH = 96` |
| `Nexora_Core/src/main/java/com/nexora/core/application/CommandSupport.java` | `requireConfirmed` / `publish` / `audit` |
| `Nexora_Core/src/main/java/com/nexora/core/common/response/Result.java` | `failure` 硬编码 `data = null`（第 133–137 行） |
| `frontend/src/app/module-registry.ts` | `REGISTERED_MODULES` / `ProjectTab` / `ProjectSubRoute` / 三个 `resolve*` |
| `frontend/src/modules/project/project-tabs.ts:11-12` | 「给 M08 的 `board`(5) / `issues`(25) 留位」 |
| `frontend/src/modules/requirement/permissions.ts:65-79` | 「登记为跨模块待办：M08/M09 也需要同一套等级比较」 |
| `docs/CHECKLIST.md` | D-1（O-14 不阻塞 M08）/ D-2（`Result.failure`）/ O-13 / O-25 / O-26 / O-27 |
| `docs/modules/Nexora_Task/00-scope.md` | 第 0 步的范围与 5 项建议 |

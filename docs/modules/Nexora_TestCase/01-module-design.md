# Nexora_TestCase 模块设计

> 模块编号：M09　优先级：P1
> 依据：实施文档 §19（M09 TestCase）、§4（模块化原则）、§13（M03 权限命名）、
> §14（M04 自定义字段）、§30（配置与租户规则）、§36（数据库总体分区）、
> §44/§45（API 与返回规范）、§49/§50（测试与质量门禁）、§56（数据隔离）
> 参考项目（§9 模块总表）：**QA Studio**（注意：与 M06–M08 的 Plane 不同）
> 同层：`Nexora_Task/01-module-design.md`（**主要格式基准**）、`Nexora_Requirement/01-module-design.md`
> 上游：`docs/modules/Nexora_TestCase/00-scope.md`（第 0 步：范围与待决事项）
> 状态：设计稿，待评审后进入编码

---

## 1. 模块定位

Nexora_TestCase 是**企业内部「怎么验证一件事是对的」的权威来源**，负责回答四类问题：

1. **要验证什么，验证到什么程度算对**（测试项目的范围、套件的分组、用例的主体）
2. **具体怎么验**（前置条件、步骤序列、每步的预期结果）
3. **这条用例验的是哪件事**（关联需求、关联任务/缺陷）
4. **这条用例本身变过什么**（版本快照、变更记录、标签、附件）

实施文档 §19 列出的业务范围：

```text
【业务】测试项目 / 测试套件 / 测试目录树 / 测试用例 / 前置条件 / 测试步骤 /
        预期结果 / 优先级 / 标签 / 用例状态 / 用例版本 / 附件 /
        需求关联 / Issue 关联 / 项目关联
【核心表】test_project / test_suite / test_case / test_case_step /
          test_case_version / test_case_tag / test_case_link / test_case_attachment
【不实现】Test Runner / 自动化测试执行 / 测试环境管理 / 性能测试 /
          E2E 执行 / 测试结果采集
```

**它与 M08 的根本区别**：M08 是**第一个「一条记录要同时挂到两个外部对象上」的模块**；
M09 是**第一个「只做静态内容、明确不做执行」的模块**，也是**第一个必须用 `jsonb` 的模块**：

```text
M09 依赖 M06（项目）   ← 用例的可见性、项目角色、标签定义全部来自 M06
M09 依赖 M07（需求）   ← 可选的关联目标（test_case.requirement_id）
M09 依赖 M08（任务）   ← 可选的关联目标（test_case.task_id）
M09 被 M13 / M19 依赖  ← 报表要「用例覆盖率」、通知要「用例变更」
```

这带来四条硬约束：

> **① M09 不得被 M07 / M08 依赖。** §19 的「需求关联 / Issue 关联」由 **M09 反向写入**
> （M09 的 `test_case.requirement_id` / `test_case.task_id`）。M07 / M08 的文档里
> **明文承诺了这一点**（M07 `01-module-design.md:118`、M08 `01-module-design.md:139`：
> 「M09 的 `test_case.task_id`。**M08 不建关联表，也不查 M09**」）。
> 违反它会让 M07 / M08 的交付被未交付模块阻塞。
>
> **② M09 不得自行实现数据范围解析、可见性判定、治理者规则。**
> 用例可见性 = 「用例所属项目」的可见性，唯一可信实现是 M06 的 `ProjectVisibilityFacade`
> （与 M07 §4.1、M08 §4.2 逐字同源）。
>
> **③ M09 不得依赖 M07 / M08 的写接口，且写关联前必须校验目标可写。**
> 两个 Facade 都**没有写方法**，且**都为 M09 准备了判定方法**
> （`isRequirementWritable` / `isTaskWritable`，两者 Javadoc 都明写「供 M08 / M09 在写关联前快速判定」）。
> **这是本模块最重要的跨模块纪律**：写关联前不校验 = 往一个已归档项目下的只读需求挂用例，
> **且不会报错**。
>
> **④ M09 不执行脚本，但已实现执行控制面与测试项目报告。** 主应用通过唯一的 `HttpTestProvider` 调用外部执行服务，维护执行轮次与执行关联，接收并归一化签名 Webhook；Runner/Agent 仍由独立进程部署。测试项目报告由本模块按全部轮次明细聚合，需求维度报告暂未提供。执行相关表由 V906 引入。

---

## 2. 事实基线：M09 在现有代码中的确切位置

设计不能凭记忆。以下是本稿写作时仓库里的**既有事实**（均已核对源码，**核对日期 2026-09-27**）：

| 事实 | 位置 | 对设计的影响 |
|---|---|---|
| **M09 已注册进模块配置** | `Nexora_App/src/main/resources/application.yml:149-151` → `nexora.modules.testcase`（`artifact: Nexora_TestCase`、`display-name: 测试用例`、`order: 100`） | 模块守卫直接用短名 `testcase`，**不需要改配置** |
| **M09 模块骨架已存在但为空** | `backend/modules/Nexora_TestCase/` 只有 `pom.xml`（**仅依赖 `Nexora_Core`**）与 `package-info.java`（`@ApplicationModule`，包 `com.nexora.testcase`） | 本轮为设计阶段不写代码；编码时 pom 需补 M02/M03/M04/M06/M07/M08 依赖 |
| **M09 已被父 pom 声明** | `backend/pom.xml:53` `<module>modules/Nexora_TestCase</module>`；`:186` dependencyManagement 里的 `Nexora_TestCase` | 不需要改 pom 的模块声明（**这是与 M08 不同的地方**：M08 当时的骨架已建但注册不全） |
| `project` schema **注释已明确覆盖 M09** | `V1__init_schemas.sql`：`COMMENT ON SCHEMA project IS '项目、需求、任务、缺陷、测试用例（M06-M09）'` | **M09 的表落 `project` schema**（00-scope §3.2），零迁移成本 |
| **M09 无任何设计文档** | `docs/modules/` 下**没有** `Nexora_TestCase` 目录 | 本稿是 M09 的第一份文档 |
| **M07 明文承诺 `test_case.requirement_id`** | `Nexora_Requirement/01-module-design.md:118`「需求关联测试用例 \| **M09（反向）** \| M09 的 `test_case.requirement_id`」；`:1240`「**M08 / M09** \| 交付时通过 `com.nexora.requirement.api` 引用需求（`task.requirement_id` / `test_case.requirement_id`）\| 依赖方向正确」 | **关联形态定为单值外键**（00-scope §3.3）。改成中间表要回改 M07 的文档 |
| **M08 明文承诺 `test_case.task_id`** | `Nexora_Task/01-module-design.md:139`「TestCase / 测试套件 / 测试目录树 \| **M09（反向）** \| M09 的 `test_case.task_id`。**M08 不建关联表，也不查 M09**」；`:112`「被依赖：M09（用例挂任务）」；`:717`「M09 TestCase \| `TaskQueryFacade`（`findById` / `findByProject` / `isTaskWritable`）——用例挂任务 \| `api` 包 + `TaskSnapshot` + `isTaskWritable`（**fail-closed**，与 M07 的 `isRequirementWritable` 同构）」 | 同上。**M08 把要给 M09 的三个方法都列出来了** |
| **M08 的 `00-scope.md` 明确「TestCase 是独立模块，不要混进来」** | `Nexora_Task/00-scope.md:32`「TestCase / 测试套件 / 测试目录树 \| **M09** \| 实施文档 §19 是独立模块，**不要混进来**」 | M09 的边界在 M08 的文档里已经被划清 |
| **M07 的 `RequirementQueryFacade.isRequirementWritable` 存在且为 M09 而写** | Javadoc 原文「**供 M08 / M09 在写关联前快速判定**」；**M06 不可用时返回 `false`（fail-closed）**；需求不存在时返回 `false`（与「存在但不可写」同一值） | 写 `requirement_id` 前**必须**调它（§4.5） |
| **M08 的 `TaskQueryFacade.isTaskWritable` 存在且为 M09 而写** | Javadoc 原文「**供 M09 在写关联前快速判定**。三个边界见类注释第 5 条」——三个边界：任务不存在 → `false`；**M06 不可用 → `false`（fail-closed）**；「可写」= **状态不是终态 且 项目未归档** | 写 `task_id` 前**必须**调它（§4.5） |
| **M08 的 `findByRequirement` 是为 M09 / M13 反查而加的** | Javadoc 原文「查某需求关联的任务快照（**供 M09 / M13 反查**）」 | M09 的「这个需求挂了哪些任务」可走它，**不必自己查 M08 的表** |
| **`TaskSnapshot` 刻意不含 `labelIds` / `requirementIds`** | 其 Javadoc：「关联是**另一张表**；快照带集合会让它的查询变重。需要的一方用 `TaskQueryFacade.findByRequirement` 反查」 | M09 若要展示「关联的任务标题」，只能拿到快照的 `title`，**拿不到任务的需求列表**（这是刻意的） |
| M06 已交付 `ProjectVisibilityFacade` | `com.nexora.project.api.ProjectVisibilityFacade`：`visibleProjects(tenantId, userId, limit)` / `isProjectVisible(tenantId, userId, projectId)` | **M09 的可见性判定完全复用它**（§4.3） |
| **M06 的 `ProjectQueryFacade` 刻意不做可见性过滤** | 其 Javadoc 原文：「本门面刻意不做可见性（数据范围）过滤——这一点调用方必须知道」 | 两个门面的分工必须在 M09 的守卫里体现：**可见性走 `ProjectVisibilityFacade`，项目角色走 `ProjectQueryFacade`** |
| `ProjectLabelSnapshot` 的 `code` 被声明为「会被 M08 引用」 | `ProjectLabelSnapshot` Javadoc：「`code` 不可变更：它会被 M08 引用」 | M09 的标签同 M08：**只存 `label_id`**，展示时用 `code` 解析 |
| **M03 的 `IamPermissionCatalog` 不含 `testcase:`** | `TENANT_COMMON_CROSS`（`List.of("tenant:", …, "project:", "requirement:", "task:")`）、`PLATFORM_ADMIN.crossModulePrefixes`、`TENANT_MEMBER.crossModulePrefixes` | **必须同步扩表**，否则「权限点注册了但没人有」——**不报错**，见 §12.1 |
| 权限点编码**最多三段** | `PermissionCode` 正则 `^[a-z][a-z0-9-]*(:[a-z][a-z0-9-]*){1,2}$`（**2–3 段**）、`MAX_LENGTH = 96` | M09 的权限点必须是 `testcase:xxx` 或 `testcase:xxx:yyy`，**四段无法注册**（`05-permission-matrix.md` §3） |
| **`OPEN-DECISIONS.md` O-13** | 内置角色默认权限点**不随升级刷新**（`BuiltInRoleProvisioner` 刻意「已存在则跳过」） | M09 的默认授权**发出去就改不回来** → 默认值必须指向更严（§4.9） |
| Core 已提供 `CommandSupport` | `com.nexora.core.application.CommandSupport`：`requireConfirmed` / `publish` / `audit` | 二次确认、事件发布、审计**一律走它**。⚠️ `requireConfirmed` 收**包装类型 `Boolean`**（O-31） |
| Core 已提供 `Result` / `PageResult` / `PageSlice` / `Degradation` | `Result<T>(code, message, data, traceId, degradations)`；**「上线」分页类型是 `PageResult<T>(records, page, pageSize, total)`**（实施文档 §45）；`PageSlice<T>(items, total, pageNumber, pageSize)` 是**应用层内部类型** | M09 的**接口响应**用 `PageResult`（`records`）；服务层内部可用 `PageSlice`。**二者并存，不是二选一**（00-scope §4.1） |
| **`Result.failure` 支持带 `data`** | O-16 已修复（`0a5fc22` 之后），`NexoraException → GlobalExceptionHandler` 链路已打通 | M09 可以在「操作被拒」时返回当前状态，**不必再塞进 `message`** |
| Core 已提供 `ModuleGuardInterceptor` | `com.nexora.core.module.ModuleGuardInterceptor(moduleName, moduleRegistry)`；`isWriteRequest` **只放行 `GET`/`HEAD`/`OPTIONS`/`TRACE`** | M09 用短名 `testcase`；**`PUT` 也算写**（步骤整体替换接口要留意） |
| M03 已提供 `TenantContextInterceptor` | 租户从请求头进 `TenantContext`（ThreadLocal），`afterCompletion` 清理 | M09 **不自己解析请求头** |
| **M08 明确写「没有 `jsonb` / 数组 / `inet` 列」** | `Nexora_Task/03-database-design.md` §2.4 | **M09 必须破这一条**（`test_case_version.snapshot` 用 `jsonb`），见 §4.4；`09-test-plan.md` 必须有 jsonb 专项用例（00-scope §5 坑 #5） |
| `JsonbStringTypeHandler` 在 M04 / M06 / M07 / M08 **已有四份** | `com.nexora.{system,project,requirement,task}.adapter.output.persistence.JsonbStringTypeHandler` | ⚠️ **M09 会是第 5 份**。**本稿的处置：上提到 Core**，见 §12.5（M04 已踩过「jsonb 列用 varchar 写」的坑，第 5 份副本只会让「正确的写法」再漂移一次） |
| 迁移号段已排到 V800–V899 | M08 `03-database-design.md` §1 的号段表 | **M09 用 V900–V999**，目录 `db/migration/testcase/` |
| **M08 的 `00-scope.md` 里 `issue` 模块的处置「待 M09 交付后一并决定」** | `Nexora_Task/01-module-design.md:949`（原话：`issue` 模块骨架保留为占位「**待 M09 交付后一并决定**」） | **M09 交付时要把这个待决项一并处理**（见 §4.10）——但**不是 M09 的职责**，是 M09 交付后**触发**的一次决议 |
| 前端 `REGISTERED_MODULES` 未含 M09 | `module-registry.ts`：`tenant / organization / iam / system / audit / project / requirement / task` | M09 需新增 `modules/testcase/module.ts` 并登记（`07-ui-pages.md` §2） |
| **前端角色等级比较仍是跨模块待办** | `frontend/src/modules/requirement/permissions.ts:65-79` 注释原文：「**登记为跨模块待办**：M08/M09 也需要同一套等级比较，届时一并上提」；M08 的 `07-ui-pages.md` §7.3 已「**再挂一轮**」 | M09 的取舍见 `07-ui-pages.md` §7.3：**与 M07/M08 完全一致**（从 `@/modules/project/permissions` 导入）。⚠️ **这是第三次登记，本稿建议：M09 交付时一并上提，不再挂第四次**（见 §15） |
| M07 的附件表**只存元数据** | `V701__requirement_collaboration.sql` 的 `requirement_attachment`：`file_name` / `file_size` / `content_type` / `storage_key` / `upload_status` | M09 的附件表**照抄该形状**（M19 Storage 未交付，不做文件存储） |
| **`ProjectArchivedEvent` 已存在** | M06 的事件契约 | M09 **不订阅它**（§4.7 的 D9，与 M08 同一判断） |
| 模块内的 `ModuleConfiguration` 必须显式指定 bean 名 | M06/M08 都踩到默认 `moduleConfiguration` 的 `ConflictingBeanDefinitionException` | M09 用 `testcaseModuleConfiguration` |
| 错误码按模块各自定义 | 各模块 `XxxErrorCode implements NexoraError`；M06/M07/M08 另有 `api` 层的 `XxxApiErrorCode` | `TestCaseErrorCode` 在 `com.nexora.testcase.domain`；`TestCaseApiErrorCode` 在 `com.nexora.testcase.api` |
| **M08 的 `API_DEPENDENCY_MISSING` 取 503（M06/M07 取 500）** | `TaskApiErrorCode` 类注释详细说明了两者不一致且「不应只改一处」 | M09 **取 503，与 M08 一致**（00-scope §4.3），并登记为待评审项（§14） |
| 路由注册守卫测试已有先例 | M08 的 `RouteRegistrationTest` | M09 照建（`09-test-plan.md` §4） |
| **前端 `project-tabs.ts` 的 `order` 预留里有 M09 吗？** | `Nexora_Task/01-module-design.md` 引用原文：「`order` 留了间隔（10/30/40/60/70/90），给 **M07 的 `requirements`(20)** 与 **M08 的 `board`(5) / `issues`(25)** 留位」——**没有给 M09 留位** | ⚠️ **M09 若要往项目详情页加 Tab，需要动 M06 的 `project-tabs.ts`**。本稿的判定见 §11.2：**不加 Tab**（用例挂在测试项目下，不是挂在项目详情页的平级 Tab） |

**结论（本模块的边界）**：

```text
拥有：测试项目、测试套件（树，含「测试目录树」）、测试用例、测试步骤、
      用例版本快照、用例 ↔ 项目标签关联、用例 ↔ 需求关联（反向写入 M07 的引用）、
      用例 ↔ 任务/缺陷关联（反向写入 M08 的引用）、用例外部链接、
      用例附件元数据、用例变更记录
不拥有：项目 / 项目标签定义 / 迭代（M06）、需求（M07）、任务与缺陷（M08）、
        员工与部门（M02）、数据范围解析（M03）、自定义字段定义与取值存储（M04）、
        报表（M13）、通知（M19）、文件存储（M19 Storage）、
        **任何测试执行 / 结果采集能力（§19 明列不实现）**
被依赖：M13（用例覆盖率报表）、M19（用例变更通知）
依赖：Nexora_Core、M02 organization.api、M03 iam.api、M04 system.api、
      M06 project.api、M07 requirement.api、M08 task.api
```

---

## 3. §19 业务范围逐项归属（**先划清，再设计**）

| §19 原文 | 归属 | 落点 |
|---|---|---|
| 测试项目 | **M09** | `TestProject` 聚合，`project.test_project` |
| 测试套件 | **M09** | `TestSuite` 聚合，树形（`parent_id` + `path` + `depth`） |
| 测试目录树 | **M09**，但**不独立建模** | 就是 `TestSuite` 的层级（§4.2 D2） |
| 测试用例 | **M09** | `TestCase` 聚合（主实体） |
| 前置条件 | **M09** | `TestCase.precondition`（长文本）**＋** `TestCaseStep.precondition`（步骤级，可空） |
| 测试步骤 | **M09** | `TestCaseStep` —— **`TestCase` 的内嵌集合**（§4.3 D3） |
| 预期结果 | **M09** | `TestCaseStep.expectedResult`（每步一个）**＋** `TestCase.expectedResult`（用例级，可空） |
| 优先级 | **M09** | `TestCase.priority` = M04 `PRIORITY` 字典的 item code（**不新增字典**） |
| 标签 | **M09**（引用 M06 的定义） | `test_case_tag` 中间表，**只存 `label_id`** |
| 用例状态 | **M09** | 四态状态机 `DRAFT / ACTIVE / DEPRECATED / ARCHIVED`（§4.6 D5） |
| 用例版本 | **M09** | `TestCaseVersion` 独立聚合（只追加），`snapshot` 用 **`jsonb`**（§4.4） |
| 附件 | **M09**（元数据） | `TestCaseAttachment` 独立聚合。**上传能力归 M19** |
| 需求关联 | **M09 反向写入** | `test_case.requirement_id`（可空单值外键，**跨模块不建 FK**） |
| Issue 关联 | **M09 反向写入** | `test_case.task_id`（可空单值外键，**跨模块不建 FK**） |
| 项目关联 | **M09** | `test_case.project_id` **NOT NULL** |
| **Test Runner** | **不做** | §19 明列 |
| **自动化测试执行** | **不做** | §19 明列 |
| **测试环境管理** | **不做** | §19 明列 |
| **性能测试** | **不做** | §19 明列 |
| **E2E 执行** | **不做** | §19 明列 |
| **测试结果采集** | **控制面已实现** | `TestRunController` 接收带 HMAC、timestamp、eventId 幂等和租户/Provider/外部运行/明细校验的 Webhook；外部执行服务另行部署 |
| 外部测试项目接入 | **HTTP 适配已实现** | `TestProvider` 位于 `api` 包，唯一实现为 `HttpTestProvider`；配置由 `TestExecutionSettings` 按租户读取 |

---

## 4. 十个关键设计决策

### 4.1 决策 D1：**测试项目与项目（M06）是两层，不是一层**

**§19 有「测试项目」这一项业务，而 M06 的「项目」是另一层。** 「测试项目」是什么？
三种可能：

| 方案 | 说明 | 取舍 |
|---|---|---|
| A | **「测试项目」= M06 的项目**（不另建实体） | 但 §19 的**核心表里有 `test_project`**，且业务清单把它单列成第 1 项。**不采纳** |
| **B（采纳）** | **「测试项目」是 M09 自己的容器**，通过 `project_id` 挂在 M06 的项目下 | 与 §19 的核心表一致；且**一个 M06 项目可以有多个测试项目**（如「回归测试」「冒烟测试」「兼容性测试」） |
| C | 「测试项目」对应 M06 的「迭代」 | 迭代是时间盒，测试项目是范围划分，**语义不同**。不采纳 |

**结论**：

```text
M06 项目（可见性边界）
  └── M09 测试项目（test_project）          ← 业务容器，如「回归测试套件集」
        └── M09 测试套件（test_suite）      ← 树形分组，如「登录模块 / 密码相关」
              └── M09 测试用例（test_case）
                    └── M09 测试步骤（test_case_step）
```

**`test_case` 上的三列**（§3 的落点）：

| 列 | 可空 | 为什么 |
|---|---|---|
| `project_id` | **否** | 决定**可见性**（M06 的判定以项目为粒度）。用例不属于项目 → **无法保护它** |
| `test_project_id` | **否** | §19 第 1 项。一个 M06 项目下的用例必然属于其中一个测试项目 |
| `test_suite_id` | **是** | 用例**可以还没分组**（§4.2 D2 的代价） |

> **为什么不让 `test_project_id` 可空**：那会出现「不属于任何测试项目的用例」，
> 而它们**在 UI 上没有入口**（所有页面都从测试项目进入）——即
> `00-scope.md` §5 坑 #13 的形态（「功能有，但没有路径能到达」）。
> **可空的外键若没有页面承载，就是死数据。**

### 4.2 决策 D2：测试套件是**树**，且**照抄 M07/M08 的物化路径**

`TestSuite` 用 `parent_id` + `path` + `depth`，**逐字照抄 M07 的 `RequirementPath`
与 M08 的 `TaskPath`**（「测试目录树」就是这棵树）。

**必须照抄的三件细节**（M07/M08 的既有经验）：

| # | 细节 | 为什么 |
|---|---|---|
| 1 | `path` **首尾都有斜杠**（`/12/45/`），正则 `^/(\d+/)+$` | **尾斜杠防误匹配**：`'/1/5%'` 会命中 `'/1/50/'`（M07 踩过，`00-scope.md` §5 坑 #4） |
| 2 | `depth` **0-based，根 = 0** | M07 踩过差 1 的坑（坑 #2） |
| 3 | **两步插入**：先插 `path = '/0/'` 占位，同一事务内回填 | `path` 末段必须等于自身 `id`，而 `id` 由序列在 INSERT 时生成。**`'/0/'` 是合法中间态，不要写拒绝它的 `CHECK`** |

**与 M07/M08 的一处**关键差异**：`test_case.test_suite_id` 用 `ON DELETE SET NULL`**

M07/M08 的树结构**不提供物理删除**（只有层级移动），因此它们的自引用外键
`ON DELETE CASCADE` 是「正常路径不触发」的兜底。而 M09 的套件**需要能删除**
（「这个套件不要了」比「把整棵需求树删掉」常见得多），且**其下用例不能随之消失**。

```sql
CONSTRAINT fk_test_case_suite
    FOREIGN KEY (test_suite_id) REFERENCES project.test_suite (id)
    ON DELETE SET NULL,     -- ← 套件删除后用例退回「未分组」
```

> ⚠️ **这带来一个必须处理的状态**：「用例的 `test_suite_id` 为 `null`」有两种原因：
> ① 从未分组；② 所属套件被删除。
> **本稿的判定：不区分**（不在用例上加「原套件名」这类痕迹）。
> 理由：区分它需要额外的列与额外的语义，而**用途只有一个** ——
> 「告诉用户他的用例被移出来了」。**而套件删除是显式操作**，
> 执行者在删除时已看到「该套件下有 N 条用例」的确认提示（§4.8 的二次确认）。
> **把提示放在操作前，比在数据里留痕更有效。**
>
> **但套件删除必须**：① 二次确认；② **在确认信息里给出「其下 N 条用例会被移到未分组」**；
> ③ 写审计。三者都在 `05-permission-matrix.md` §9 与 `09-test-plan.md` §3 有落点。

**树深上限：`depth BETWEEN 0 AND 3`**（即**最多 4 层**）。

| 模块 | 树深上限 | 理由 |
|---|---|---|
| M07 需求 | 3 层（`0..2`） | 需求的层级是「史诗 → 故事 → 子任务」 |
| M08 任务 | 4 层（`0..3`） | 任务有「子任务」概念，比需求多一层 |
| **M09 套件** | **4 层（`0..3`）** | 测试套件的真实分组是「测试项目 → 模块 → 功能 → 场景」，**4 层刚好** |

配置项 `testcase.suite.max-depth` 与库层 `ck_test_suite_depth_range` **必须耦合**
（`03-database-design.md` §9 会列出；M07/M08 同）。

### 4.3 决策 D3：`TestCaseStep` 是**内嵌集合**，**整组替换**

| 方案 | 说明 | 取舍 |
|---|---|---|
| **A（采纳）** | **整组替换**：`PUT /testcases/{id}/steps` 一次性提交完整步骤列表 | 步骤的顺序是语义的一部分（`step_no` 连续无空洞），且「步骤完整性」是用例的不变式。**整组替换让「顺序 + 完整性」在一个事务里一次校验完** |
| B | 逐步增删改（`POST` / `PATCH` / `DELETE` 单步） | 5 步以上的用例要发 5 次请求；且**中间态不满足不变式**（删到第 3 步时用例只剩 2 步，「至少 1 步」的约束在中间态被破坏） |
| C | 每步独立聚合（独立表 + 独立仓储） | 步骤没有独立生命周期与权限点（`00-scope.md` §1.3） |

**整组替换的三条实现要求**：

1. **`step_no` 由服务端重排**（按请求体里的数组顺序，从 1 开始连续编号）。
   **不接受客户端传 `stepNo`** → 否则会出现 `1, 2, 5` 这种带空洞的序列
2. **删除 + 重插，而不是 diff**（步骤数最多几十条，diff 的复杂度不值得）
3. **替换后必须重算 `TestCaseVersion`**（§4.4 D4b：步骤变更**是**关键变更）

> **与 M08 的「整体替换」同构**：M08 的「关联需求」「标签」也是
> `PUT` 整体替换（`Nexora_Task/04-api-contract.md` §8.2/§8.4）。
> **M09 沿用同一形态**，理由相同：**避免中间态破坏不变式**。

### 4.4 决策 D4：用例版本 = **`jsonb` 全量快照**（**M09 必须破 M08 的「无 jsonb」纪律**）

`test_case_version` 存**用例的完整快照**（含步骤），**只追加、不可变**。

```sql
test_case_version (
    id              bigserial PRIMARY KEY,
    tenant_id       bigint      NOT NULL,
    test_case_id    bigint      NOT NULL,
    version_no      integer     NOT NULL,     -- 用例内的递增版本号，从 1 开始
    snapshot        jsonb       NOT NULL,     -- ← M09 唯一的 jsonb 列
    change_summary  varchar(500),
    created_at      timestamptz NOT NULL DEFAULT now(),
    created_by      varchar(64)
)
```

**D4a　为什么用 `jsonb` 而不是结构化列**

快照的**列集合会随用例字段演进**（今天加一个「自动化状态」、明天加一个「用例类型」）。
用结构化列意味着**每加一个用例字段就要改一次快照表**，
而**历史快照的语义会因此改变**（「上一版有没有这个字段」变成「上一版创建于哪个表结构之前」）。
`jsonb` 让每一版快照**自带它的字段集合**。

> ⚠️ **`00-scope.md` §5 坑 #5 的正面命中**：M04 曾把 jsonb 列**用 varchar 写**，
> **PostgreSQL 静默拒绝**，功能从交付起就是坏的且**无任何报错**。
> **M09 的处置（三条，缺一不可）**：
> 1. 用 `JsonbStringTypeHandler`（**上提到 Core，见 §12.5**），
>    并在其 Javadoc 里写明「PostgreSQL 的 jsonb 列必须用 `PGobject` 或显式 `::jsonb` 写入」
> 2. `09-test-plan.md` §3.5 必须有**「写一版快照 → 读回来 → 断言字段完整」**的集成用例
> 3. 加一条**库层校验**：`CHECK (jsonb_typeof(snapshot) = 'object')`
>    —— 一个非对象的 snapshot 是写错了的，**让它失败在库层而不是在读取时**
>    ⚠️ 注意：**这条 `CHECK` 不能替代 TypeHandler 的正确性**
>    （varchar 写入 jsonb 列会**在到达 CHECK 之前**就被拒或静默变形）

**D4b　什么算「关键变更」（触发新版本）**

| 触发 | 记版本 | 理由 |
|---|---|---|
| 步骤增删改 | ✅ | 步骤是**执行语义**，改了步骤等于换了一条用例 |
| 用例级 `expectedResult` 变更 | ✅ | 同上 |
| 用例级 `precondition` 变更 | ✅ | 同上 |
| 标题 / 描述 / 优先级 / 标签 / 关联变更 | ❌ | **元数据**。`test_case_change_log` 能回答「谁改了什么」；为此生成版本会让版本数爆炸 |

> **这条边界必须写死**（`00-scope.md` §3.4 已说）：不写死的话，
> 「每次保存都生成一版」是**最容易实现**的做法，**而它会在一周内把表撑成热表**。
> 落到 `09-test-plan.md` 的断言：「改标题**不**产生新版本；改步骤**产生**新版本」。

**D4c　版本号与发布语义**

`version_no` 是**用例内**的递增号（从 1 开始），**不是全局号**。
它**不是「用例版本」这个概念的唯一答案** —— 用例本身还有一个**乐观锁 `version` 列**
（`TestCase.version`）。**两个 `version` 必须在文档与代码里区分清楚**：

| 名字 | 位置 | 语义 |
|---|---|---|
| `test_case.version` | 用例主表 | **乐观锁**，每次更新 +1，用于并发控制 |
| `test_case_version.version_no` | 版本快照表 | **业务版本号**，只在关键变更时 +1，用于「回看历史」 |

> **本稿的命名取舍**：**保留两个名字，但在 API 契约里分别叫
> `version`（乐观锁）与 `versionNo`（业务版本）**，并在契约里**显式写一段说明它们的区别**。
> 理由：把乐观锁改名成 `lockVersion` 会更清晰，但**M07/M08 都叫 `version`**，
> 改名会让三个模块的契约不一致（而一致性对调用方更重要）。

### 4.5 决策 D5：**写关联前必须校验目标可写**（**fail-closed，本模块最重要的跨模块纪律**）

M09 是**唯一反向写入 M07 / M08 关联的模块**。写 `requirement_id` / `task_id` 之前：

```java
// 写 requirement_id 前
if (!requirementQueryFacade.isRequirementWritable(tenantId, requirementId)) {
    throw new NexoraException(TestCaseErrorCode.TEST_CASE_LINK_TARGET_NOT_WRITABLE);
}

// 写 task_id 前
if (!taskQueryFacade.isTaskWritable(tenantId, taskId)) {
    throw new NexoraException(TestCaseErrorCode.TEST_CASE_LINK_TARGET_NOT_WRITABLE);
}
```

**为什么不能省（三条，逐条对应一个真实故障形态）**：

| 若省略 | 后果 |
|---|---|
| 不校验 M07 | 往**已归档项目下的只读需求**挂用例 —— **不会报错**，数据写进去了，而那个需求在 M07 的界面上是不可改的。两个模块对「这条需求能不能关联新东西」有**两套答案** |
| 不校验 M08 | 往**终态任务**（`DONE` / `CANCELLED` / `VERIFIED`）挂用例。`isTaskWritable` 的 Javadoc 明确「状态不是终态 且 项目未归档」是**两个条件一起满足** |
| 不处理「依赖不可用」 | `isTaskWritable` **在 M06 不可用时返回 `false`（fail-closed）**。若把 `false` 当成「目标不存在」而返回 404，会把「依赖暂时不可用」误报成「你的任务没了」 |

**三条实现要求**：

1. **必须先校验、再写**（顺序不可调换）。**反对**的写法：写完之后再校验然后回滚
   —— 中间态已被其它事务看到
2. **`false` 的响应文案不能声称「目标不存在」**（M07 的 O-27 教训：
   错误消息指向错误的字段）。契约里给出的文案见 `04-api-contract.md` §2.2
3. **同项目校验是本地校验，不是跨模块调用**：
   「关联的需求必须与用例同项目」要查**需求的项目**，而 `RequirementSnapshot` **含 `projectId`**
   （已核实，与 `TaskSnapshot` 同）→ **一次 `findById` 同时回答「可写」与「同项目」两个问题**，
   不需要第二次调用

> ⚠️ **但 `isRequirementWritable` 与「同项目」是两个不同的问题**，
> 不能因为「都调 `findById`」就把两者合并成一个 `if`。
> **`isRequirementWritable` 覆盖「需求只读态 + 项目已归档」，`projectId` 相等覆盖「同项目」。**
> **两个判断都要有独立的错误码**（`TEST_CASE_LINK_TARGET_NOT_WRITABLE` / `TEST_CASE_LINK_CROSS_PROJECT`），
> 否则用户看到「不能关联」而不知道是不能关联**这条**还是不能关联**跨项目的**（O-41 的形态）。

### 4.6 决策 D6：状态机**只有 4 态，且只有 1 个终态**

```
DRAFT ─▶ ACTIVE ─▶ DEPRECATED
   └────────┴──────────▶ ARCHIVED
```

| 状态 | 终态 | 含义 |
|---|---|---|
| `DRAFT` | ❌ | 草稿，**还没准备好被别人用**。可自由改 |
| `ACTIVE` | ❌ | 生效，可作为执行轮次的用例范围；实际脚本由外部 Runner/Agent 执行 |
| `DEPRECATED` | ❌ | 已过时，**保留可查**（历史测试记录要能追溯）。**可回到 `ACTIVE`** |
| `ARCHIVED` | ✅ | 归档，**从默认列表消失**，只能显式查 |

**四条理由（为什么比 M07/M08 少）**：

1. §19 的业务清单里**没有任何工作流项**（没有「评审」「批准」「驳回」）
2. §19 的**不实现清单**里有「测试结果采集」—— 没有执行，就没有「通过 / 失败」
   这类**由执行结果驱动的状态**
3. **不为「看起来也应该」而加状态**（M08 §2.2.2 的同一纪律：`INCIDENT` 不支持
   `REOPENED`/`VERIFIED`，因为 §18 只点名了 Bug）
4. **`DEPRECATED` 不是终态**：真实场景是「过时的用例在需求回归时被重新启用」

**流转表**：

| 从 → 到 | 允许 | 说明 |
|---|:---:|---|
| `DRAFT` → `ACTIVE` | ✅ | 提交生效。**要求：至少 1 个步骤、有预期结果** |
| `DRAFT` → `ARCHIVED` | ✅ | 弃稿 |
| `ACTIVE` → `DEPRECATED` | ✅ | 标记过时 |
| `ACTIVE` → `ARCHIVED` | ✅ | 直接归档 |
| `DEPRECATED` → `ACTIVE` | ✅ | 重新启用 |
| `DEPRECATED` → `ARCHIVED` | ✅ | 归档 |
| `ARCHIVED` → 任何 | ❌ | **归档是终态**。要恢复就新建一条 |
| 自我流转（`ACTIVE` → `ACTIVE`） | ❌ | 与 M07/M08 同：**同状态流转一律拒绝**（它会让「谁在什么时候点了什么」变得无法从状态历史推断） |

### 4.7 决策 D7：M09 **订阅 0 个事件**（与 M08 的 D9 同一判断）

| 候选 | 为什么不订阅 |
|---|---|
| M07 的 `RequirementCancelledEvent` | **看起来应该**「需求取消了，它的用例怎么办」。但：① 自动改动用例状态是**代替用户做决定**；② 用例可以**没有**关联需求；③ §19 未要求。**改为在详情接口的 `allowedActions` 里体现**，让用户自己决定 |
| M08 的 `TaskCompletedEvent` | 同上。且「缺陷修复了，用例要重跑」的前提是**有执行能力** —— §19 明确不做 |
| M06 的 `ProjectArchivedEvent` / `ProjectUnarchivedEvent` | **看起来应该**「项目归档了，用例只读」。但 M09 的**每个写路径都实时调 `isTestCaseWritable`**（内部经 M06 判定），**不需要事件同步状态**（M08 同一判断） |
| M06 的 `ProjectLabelChangedEvent` | **看起来应该**「标签被删了，用例的标签引用怎么办」。但：① M09 **只存 `label_id`**，标签被删后**引用会悬空**（与 M08 的同一问题）；② **这是 M08 就已经存在的取舍**（M08 也订阅 0 个），M09 单独订阅会让两个模块对同一件事有两套行为 |

> **已核实：M07 / M08 的事件契约里都没有承诺 M09 订阅任何事件。**
> **本节的结论与它们一致。**
>
> ⚠️ **但有一个必须显式登记的缺口**：标签引用悬空。
> M08 的 `03-database-design.md` §11.3 有**运维巡检 SQL**「标签的孤儿行」。
> **M09 必须照建同一条巡检**（`03-database-design.md` §11），
> 而不是假装它不存在。**「不订阅」不等于「不处理」** ——
> 处理方式是**巡检 + 界面降级显示**（引用不存在时显示「标签已删除」）。

### 4.8 决策 D8：`TestProvider` 留在 `api` 包，主应用只实现控制面适配器

> 2026-12-18 调整：解除“零实现”限制，但不在 M09 主应用内执行脚本。唯一实现是配置化的 HTTP Provider 适配器；真正 Runner/Agent 运行在独立执行服务。

实施文档 §19 的原文（逐字照抄，**不增不减**）：

```java
public interface TestProvider {
    void createRun(...);
    void getRun(...);
    void cancelRun(...);
}
```

| 决策点 | 结论 |
|---|---|
| 放哪个包 | **`com.nexora.testcase.api`** —— 它是**对外契约**（§19 说它服务于「**外部**测试项目接入」） |
| 有没有实现 | **有且仅有 `HttpTestProvider`**；它只发起 HTTP 请求，不在主应用执行脚本 |
| 三个方法的参数 | **原文是 `...`，不是可推导的签名** → **本稿保留 `...` 的意图但给出最小签名**，见下方「一处必须说明的取舍」 |
| 谁会用 | `TestRunService` 通过 `TestProvider` 发起/查询/取消；当前由 `HttpTestProvider` 适配外部执行服务 |
| 主应用边界 | 只负责控制面、租户隔离、签名请求和 Webhook 归一化；不执行脚本，Runner/Agent 独立部署 |

**当前执行控制面契约（2026-12-18）**

> 以下旧版 `String` 示例仅保留为历史设计记录，**不再是当前契约**。当前生产接口为结构化 `TestProvider`，唯一实现是 `HttpTestProvider`；主应用只调用独立执行服务，不执行脚本。Webhook 负责 HMAC、重放保护、租户/Provider/外部运行绑定、幂等和结果归一化；Runner/Agent 与报告聚合仍在本阶段之外。


§19 的 `createRun(...)` 字面是**省略号**，不是可编译的 Java。**本稿的处置**：

```java
/**
 * 外部测试执行平台接入契约；主应用通过 {@code HttpTestProvider} 适配 HTTP，Runner/Agent 独立部署，不执行脚本。
 * ...
 */
public interface TestProvider {

    /** 触发一次测试运行。 */
    String createRun(long tenantId, long testProjectId, List<Long> testCaseIds);

    /** 查询一次运行的状态。 */
    String getRun(long tenantId, long testProjectId, String runId);

    /** 取消一次运行。 */
    void cancelRun(long tenantId, long testProjectId, String runId);
}
```

**三条理由说明为什么这样写而不是留空**：

1. **留空无法编译** —— 一个只有 `...` 的接口在 Java 里不存在
2. **签名必须能表达「M09 要交出什么」**：`tenantId` 是**强制**的
   （与所有 Facade 同源：不提供不带租户的方法）；`testProjectId` 是**本模块的容器**
3. **返回值用 `String`**（运行标识）而**不是自定义类型** —— 一旦引入
   `TestRunSnapshot` 之类的类型，就等于**暗示 M09 要存运行数据**，
   执行结果由签名 Webhook 归一化后写入执行轮次记录；测试项目报告由本模块按全部轮次明细聚合，需求维度报告暂未实现。

> ⚠️ **这一签名是「对 §19 的解读」，不是原文** —— 已登记为 §14 的待评审项。
> **若评审认为「应严格留空」，替代做法是把该接口移进 `10-open-questions.md` 之类的占位文件**，
> 而不是写一个编译不过的类。
>
> **关于「零调用方」的处置（守卫测试）**：
> ```java
> @Test
> @DisplayName("TestProvider 本阶段刻意无实现：容器里不应存在它的 bean")
> void 测试提供者无实现() {
>     assertThat(context.getBeanNamesForType(TestProvider.class)).isEmpty();
> }
> ```
> **这条测试的价值**：将来若有人加了一个「只实现一半」的 `TestProvider` bean
> （例如只做了 `getRun` 而 `createRun` 抛 `UnsupportedOperationException`），
> **它会让构建变红**，从而迫使那次改动显式回答「现在到底做不做执行」。
> 这正是 `ROADMAP.md` §5.2.1 第 3 条要防的形态（O-37）。

### 4.9 决策 D9：默认授权**指向更严**（O-13 的教训，第三次应用）

`IamPermissionCatalog` 的 `TENANT_MEMBER.crossModulePrefixes` 加什么？

**结论：只加 `testcase:view`。**

理由（与 M08 §4.10 逐字同源）：**内置角色的默认权限点不随升级刷新**
（`BuiltInRoleProvisioner` 刻意「已存在则跳过」，见 `OPEN-DECISIONS.md` O-13）
—— 默认值**发出去就改不回来**。因此：

| 若默认给 | 风险 |
|---|---|
| 只给 `testcase:view` | 普通成员**能看用例**，改动要显式授权。**改宽容易**（给角色加权限点是常规操作） |
| 也给 `testcase:create` / `testcase:update` | 一旦发出去，**普通成员就能改全公司的用例**，而收紧要**逐个租户手动改**。**改窄极难** |

> **M08 的原话**：「默认授权**指向更严**」。M09 沿用。
> 具体矩阵见 `05-permission-matrix.md` §4。

### 4.10 决策 D10：`issue` 模块骨架的**归属边界**（M09 交付时触发的一次决议，**不由 M09 决定**）

M08 的 `01-module-design.md` §4.8 记录了「`issue` 模块被注册为独立模块」
与「Issue 建模为 Task 的类型」的冲突，处置是**保留占位，「待 M09 交付后一并决定」**
（`:949` 原话）。

**本稿的立场（只是提示，不是决定）**：

- **M09 不做这个决定** —— 它超出 §19 的范围，且 **M09 的交付不依赖它**
- **但 M09 交付时会触发它** —— 因为开发顺序第 9 步「Task / Issue / TestCase」
  到 M09 就**全部走完**了，`Nexora_Issue` 若仍为空，P1 的「已开坑未填」清单里
  就只剩它一个
- **本稿建议的方向**（写在 `00-scope.md` §1.2 的同一处判断里）：
  **M08 的 `task_type` 已经覆盖了 Bug / Incident / Improvement / Technical Debt，
  `Nexora_Issue` 骨架的存在与 M08 的实现是矛盾的** —— 这个矛盾要么
  「删掉 `Nexora_Issue` 骨架（承认 Issue 是 Task 的类型）」，要么
  「补 `Nexora_Issue` 并把 M08 的 Issue 部分迁出去」。**两条路都要动已交付的代码**，
  因此**必须在 M09 交付后立刻决策，不能拖**（拖下去 M09 的「关联 Issue」也要跟着改）

> ⚠️ **对 M09 的实际影响**：M09 的「Issue 关联」字段叫 `task_id`
> （依据 M07/M08 的明文承诺）。**若将来 Issue 独立成模块，这个列名要改** ——
> **本稿不改列名**（既有事实优先），但把这条**风险如实登记**在 §14。

---

## 5. 租户与企业双层隔离

### 5.1 租户隔离（强制）

- 所有表都有 `tenant_id bigint NOT NULL`，**无 `DEFAULT 0`**（M07/M08 同）
- 所有 Facade 方法**显式带 `tenantId`**，**不提供不带租户的重载**
- **不读 `TenantContext`**（在 Facade 实现里）——
  读上下文会让「跨模块调用恰好发生在某个用户请求线程里」时**静默使用那个用户的租户**（M08 的规则原话）

### 5.2 企业维度（**M09 刻意不建 `organization_id`**）

与 M07 §5.2、M08 §5.2 同：**企业维度由「项目可见性」传递**。
用例必属于项目（§4.1），项目必属于企业 —— **建冗余的 `organization_id` 会引入第二个真相**。

---

## 6. 数据量与索引策略

### 6.1 容量估算

| 表 | 单租户 3 年估算 | 单行大小 | 备注 |
|---|---|---|---|
| `test_project` | 100 | ~0.5 KB | 一个 M06 项目 2–5 个测试项目 |
| `test_suite` | 5 000 | ~0.5 KB | 树，4 层 |
| `test_case` | **100 000** | ~2 KB | 一个有测试文化的团队，一个项目 1 000–3 000 条 |
| `test_case_step` | **600 000** | ~0.6 KB | 平均 6 步/用例 |
| **`test_case_version`** | **300 000** ⚠️ | **~10 KB（jsonb）** | **约 3 GB** —— **本模块最大的表**，见 §6.2 |
| `test_case_tag` | 300 000 | ~0.05 KB | 平均 3 标签/用例 |
| `test_case_link` | 30 000 | ~0.3 KB | 外部链接，低 |
| `test_case_attachment` | 200 000 | ~0.4 KB | 平均 2 附件/用例（**只存元数据**） |
| `test_case_change_log` | 1 000 000 | ~0.3 KB | 只追加 |

> ⚠️ **`test_case_version` 是本模块唯一需要注意增长的表**：它是**唯一含长内容（jsonb）**
> 且**行数会累积**的表。**但 100 KB 级/租户/3 年的量级是可控的** ——
> 前提是 D4b 的「关键变更」边界不被放宽。

### 6.2 索引清单（完整 DDL 见 `03-database-design.md` §3）

| 表 | 索引 | 支撑的查询 |
|---|---|---|
| `test_case` | `(tenant_id, project_id, status)` | 项目内用例列表（按状态筛）· **最热** |
| `test_case` | `(tenant_id, test_project_id, test_suite_id)` | 测试项目 → 套件下的用例 |
| `test_case` | `(tenant_id, requirement_id)` **部分索引**（`WHERE requirement_id IS NOT NULL`） | **反查「这个需求有哪些用例」**（覆盖率报表，M13） |
| `test_case` | `(tenant_id, task_id)` **部分索引**（`WHERE task_id IS NOT NULL`） | 反查「这个缺陷有哪些用例」 |
| `test_case` | `uk_test_case_code (tenant_id, code)` | 编码唯一 |
| `test_suite` | `(tenant_id, project_id, parent_id)` + `path varchar_pattern_ops` | 树查询与子树前缀匹配 |
| `test_case_step` | `(test_case_id, step_no)` | 按用例取步骤（**必然命中**） |
| `test_case_version` | `(test_case_id, version_no DESC)` | 「取最新一版」· **最热** |
| `test_case_tag` | `(tenant_id, label_id)` | 反查「这个标签下有哪些用例」（**孤儿行巡检也用它**） |
| `test_case_change_log` | `(test_case_id, created_at DESC)` | 变更记录 |

> **两条必须写成 `EXPLAIN` 断言的**（`09-test-plan.md` §3.3 会执行）：
> 1. 「查某需求下的用例」**必须走** `(tenant_id, requirement_id)` 的**部分索引**，
>    **不得全表扫**（这是 M13 覆盖率报表的取数路径）
> 2. 「取用例最新一版」**必须走** `(test_case_id, version_no DESC)`，
>    **不得排序全表**

### 6.3 编码序列（`testcase_seq`，照抄 M07 的 D48 / M08 §6.3）

用例编码 `TC` + 6 位零填充（`TC000123`），**租户内唯一**。
用「计数行 + `ON CONFLICT DO UPDATE ... RETURNING`」，**不跳号**。

> **测试套件 / 测试项目 / 步骤 / 版本不需要编码** ——
> 它们**不被外部引用**（编码的价值是「人能念出来」，而套件用名字、步骤用序号）。
> 这与 M08「只有 `task` 有编码」同。

### 6.4 关于特殊类型列（**00-scope §5 坑 #5 的落点**）

**M09 有一列 `jsonb`：`test_case_version.snapshot`。**

这与 M07/M08 的「没有 jsonb / 数组 / `inet`」**不同**，且**是刻意的**（§4.4 D4a）。

| 检查项 | 做法 |
|---|---|
| TypeHandler | **用上提到 Core 的 `JsonbStringTypeHandler`**（§12.5），不用 varchar |
| 库层约束 | `CHECK (jsonb_typeof(snapshot) = 'object')` |
| 集成测试 | **「写一版 → 读回来 → 断言字段完整」**（`09-test-plan.md` §3.5 的专项用例） |
| 巡检 | 断言不存在 `jsonb_typeof(snapshot) != 'object'` 的行 |

**没有数组列、没有 `inet` 列。**

---

## 7. 依赖关系

### 7.1 上游依赖（M09 依赖谁）

| 依赖 | 用什么 | 为什么不能自己实现 |
|---|---|---|
| **Nexora_Core** | `CommandSupport` / `Result` / `PageResult` / `PageSlice` / `Degradation` / `NexoraException` / `TenantContext` / `ModuleGuardInterceptor` | 平台契约，**同一规则只能有一个可信实现** |
| **M02** `organization.api` | 员工姓名解析（用例的创建人 / 负责人展示） | 员工是 M02 的实体 |
| **M03** `iam.api` | 权限点判定 | 权限的唯一实现 |
| **M04** `system.api` | `PRIORITY` 字典（用例优先级）、自定义字段 | 字典与自定义字段的唯一权威 |
| **M06** `project.api` | `ProjectVisibilityFacade`（可见性）· `ProjectQueryFacade`（项目角色、标签定义、`isProjectWritable`） | **可见性的唯一可信实现**（§4.3 硬约束 ②） |
| **M07** `requirement.api` | `RequirementQueryFacade.findById`（拿 `projectId` 做同项目校验）· **`isRequirementWritable`（写关联前判定，fail-closed）** | 需求的写权限只能在 M07 判定 |
| **M08** `task.api` | `TaskQueryFacade.findById`（同项目校验）· **`isTaskWritable`（写关联前判定，fail-closed）** | 任务的写权限只能在 M08 判定 |

> ⚠️ **注意 M09 的上游比 M08 多一个**：M08 依赖 M06 + M07；
> **M09 依赖 M06 + M07 + M08**。这是「反向写入两个外部对象」的直接结果。

### 7.2 下游依赖（谁依赖 M09）

| 依赖方 | 用什么 | 状态 |
|---|---|---|
| **M13 Report** | 用例覆盖率（「这个需求有多少条用例」）、用例统计 | ⬜ 未交付。**M09 必须先交付**（否则 M13 无法接真实实现） |
| **M19 Notification** | 用例变更通知 | ⬜ 未交付 |
| M07 / M08 | **不依赖 M09**（数据所有权在 M09，通过 `test_case.requirement_id` / `test_case.task_id` 反向引用） | ✅ 已交付，**且文档明文承诺了反向关系** |

> ⚠️ **「M09 被 M13 / M19 依赖」这件事有一个必须先解决的缺口**：
> M13 / M19 **都还没交付**，因此 **M09 的对外 Facade 的调用方目前为零**。
> 这与 M08 的情况不同（M08 的 `isTaskWritable` **已有真实调用方 = 未来的 M09**）。
> **处置**：M09 照 M07/M08 的做法提供 Facade，**并在 `06-event-contract.md` §8.3
> 写明「给 M13 / M19 交付时的要求」**；同时按 `ROADMAP.md` §5.2.1 第 3 条，
> **Facade 的每个方法要么有调用方、要么有守卫测试断言它存在且契约完整**。

### 7.3 `com.nexora.testcase.api` 的内容（对外契约边界）

```
api/
  TestCaseQueryFacade.java      用例查询门面（供 M13 覆盖率报表）
  TestCaseSnapshot.java         用例只读快照
  TestCaseCoverageSnapshot.java 覆盖率聚合的输入？（见下方「一处必须说明」）
  TestProvider.java             ★ 外部测试平台接入契约（无实现，§4.8）
  TestCaseApiErrorCode.java     门面专用错误码
  package-info.java
```

**一处必须说明：要不要现在就给 M13 造覆盖率快照类型？**

| 方案 | 取舍 |
|---|---|
| **A（采纳）** | **不造。** 只提供 `TestCaseQueryFacade.countByRequirement(tenantId, requirementId)` 与 `countByProject(...)` —— **M13 要的「覆盖率」是一个比值，它的分母（需求总数）来自 M07**，M09 造一个「覆盖率快照」等于**替 M13 决定分母** |
| B | 造 `TestCaseCoverageSnapshot(requirementId, caseCount, ...)` | 引入一个**只有一个消费者、且消费者还没交付**的类型。M13 交付时会发现它需要的是另一种聚合 |

> **M08 的经验**：M08 的 `TaskWorkLogSnapshot` 是**为 M13 造的**，
> 但它是**原始数据快照**（工时明细），不是**聚合结果**。
> **M09 沿用这个原则：只暴露原始数据与计数，不暴露聚合。**

### 7.4 模块内部分层目录树（编码时的骨架）

```
com.nexora.testcase/
  api/                        对外契约（其它模块唯一可见的包）
  domain/
    model/                    聚合、值对象、枚举
    service/                  领域服务（树策略、状态机、编码策略、版本策略）
    repository/               仓储接口（不依赖持久化技术）
    event/                    领域事件
  application/
    command/                  命令对象
    query/                    查询对象与读模型
    （XxxCommandService / XxxQueryService）
  adapter/
    input/web/                Controller 与 DTO
    output/persistence/       实体、Mapper、仓储实现、TypeHandler 引用
  infrastructure/             装配（ModuleConfiguration）、跨模块适配器
  ModuleConfiguration.java
```

**与 M08 完全同构**（AGENTS.md 的分层约定 + §4.2 模块内分层）。

---

## 8. 缓存策略

### 8.1 M09 **不做缓存**（与 M07/M08 一致）

理由：

1. **测试用例不是「每个页面都读」的实体** —— 它的读频率**低于**需求与任务
2. **失效路径难以穷尽**：用例的显示依赖 ① 用例自身 ② 测试套件树 ③ 项目标签定义
   ④ 关联需求的标题 ⑤ 关联任务的标题。**缓存哪一层，就要维护哪一层的失效**
3. **`test_case_version` 已经承担了「历史可查」的职责** —— 它不是缓存，是数据

### 8.2 一条必须写下的判断

> **若将来要加缓存，先回答「失效路径全不全」，而不是「加在哪里」。**
> M08 §8.2 的同一判断。**未穷尽失效路径的缓存 = 一个会随机返回旧数据的接口**，
> 而它的表现是「用户说改了他看到的还是旧的」，**且无从复现**。

---

## 9. 非功能要求

| 项 | 要求 | 说明 |
|---|---|---|
| 列表接口分页 | **必填**，上限 100 | 与 M07/M08 同 |
| 单次请求的步骤数 | 上限 **200** 步/用例 | 超过 200 步的用例是**用例拆分不当**，不是技术问题 |
| 标签数/用例 | 上限 **20** | 与 M08 同 |
| 关联数/用例 | `requirement_id` / `task_id` **各 1**（单值外键） | §4.3 D3 |
| 长文本上限 | `precondition` / `expectedResult` / `description` **20 000** 字符 | 与 M07/M08 同 |
| 快照大小 | 单版 **≤ 1 MB**（库层 `CHECK`） | 超过说明用例本身就异常 |
| 树深 | **≤ 4 层**（`/0..3`） | §4.2 D2 |
| 编码 | `TC` + 6 位起 | §6.3 |

---

## 10. 审计

### 10.1 审计走**端口**（`AuditEventPublisher`），不走事件

与 M07 §10.1、M08 §10.1 **逐字同源**：审计是**平台横切能力**，
`CommandSupport.audit(...)` 是唯一入口。**M09 不自己发事件来“顺便审计”**。

### 10.2 审计动作清单（`resource_type = "testcase"`）

| 动作 | 高危 | 二次确认 |
|---|:---:|:---:|
| `testcase.project.create` | ❌ | ❌ |
| `testcase.project.update` | ❌ | ❌ |
| `testcase.project.delete` | ✅ | ✅ |
| `testcase.suite.create` | ❌ | ❌ |
| `testcase.suite.move` | ✅ | ❌ |
| **`testcase.suite.delete`** | ✅ | **✅** | ← 会改变其下用例的归属（§4.2 D2） |
| `testcase.create` | ❌ | ❌ |
| `testcase.update` | ❌ | ❌ |
| `testcase.steps.replace` | ❌ | ❌ |
| `testcase.status.change` | ❌ | ❌ |
| **`testcase.archive`** | ✅ | ✅ |
| `testcase.link.requirement` | ❌ | ❌ |
| `testcase.link.task` | ❌ | ❌ |
| `testcase.version.create` | ❌ | ❌ | ← 由关键变更**自动触发**，不是用户动作 |
| `testcase.attachment.add` | ❌ | ❌ |
| `testcase.attachment.delete` | ✅ | ✅ |
| `testcase.tag.replace` | ❌ | ❌ |

> **`testcase.version.create` 的审计是系统动作**（`created_by` 是触发它的用户），
> 与 M07/M08 的 `*_changed` 类审计同一形态。

### 10.3 高危判定与二次确认

**六个高危动作**：`project.delete` / `suite.move` / `suite.delete` / `archive` /
`attachment.delete`，以及**状态流转里的直接归档**（`→ ARCHIVED`）。

实现**一律走 `CommandSupport.requireConfirmed(Boolean, String)`**
（⚠️ **收包装类型**，O-31 的修复；**不要**自己 `Boolean.TRUE.equals(...)` 归一）。

### 10.4 审计明细的内容禁令（**照抄 M07/M08 的禁令**）

**审计的 `detail` 里不得写入**：

- 用例的**完整步骤**（可能含客户数据 / 测试账号密码）
- `precondition` / `expectedResult` 的**全文**
- 附件内容或 `storage_key` 的**可访问 URL**
- **`snapshot`（jsonb）的任何内容**

**只记**：「用例编码 + 标题（截断 100 字符）+ 变更的字段名清单」。
理由：审计的目的是**可追溯**，不是**可复制**。**审计表是全平台可检索的表**，
把用例正文写进去等于给所有审计读者开了一个绕过用例可见性的读路径。

---

## 11. 本阶段交付范围

### 11.1 交付（M09 = 开发顺序第 9 步的最后一环）

**后端**：
- `Nexora_TestCase` 模块的完整分层（domain / application / adapter / api / infrastructure）
- 迁移 **V900–V903**（四个脚本，见 `03-database-design.md`）
- 权限点登记进 `IamPermissionCatalog`（**三处**，§12.1）
- `TestCaseQueryFacade`（供 M13）
- `TestProvider`（**仅接口**）

**前端**：
- `frontend/src/modules/testcase/`（types / api / permissions / lib / hooks / components / pages）
- 登记进 `REGISTERED_MODULES`

**文档**：本目录 9 份 + `PROGRESS.md` 章节 + `ROADMAP.md` / `CHECKLIST.md` 同步

### 11.2 明确**不交付**

| 项 | 理由 |
|---|---|
| 报告聚合 / 报告查询 | 当前未实现；执行控制面、执行记录与 Webhook 归一化已实现 |
| 附件**上传** | M19 Storage 未交付 |
| **项目详情页的新 Tab** | ⚠️ 见下方说明 |
| 用例的拖拽排序 / 看板 | §19 未列 |
| 用例评审流 | §19 未列 |
| 自定义字段的**前端**完整支持 | 与 M07/M08 同：后端支持（M04 提供），前端本阶段只做**展示** |

> ⚠️ **「项目详情页的新 Tab」为什么不加**：
> M06 的 `project-tabs.ts` 的 `order` 预留里**只有 M07（20）与 M08（board=5 / issues=25）**，
> **没有给 M09 留位**（`Nexora_Task/01-module-design.md` 引用的原文如此）。
> 而且**语义上也不该加**：用例的层级是「M06 项目 → 测试项目 → 套件 → 用例」，
> 它**不挂在项目详情页的平级 Tab 上**（那是「需求 / 看板 / 缺陷 / 任务树」的层级）。
> **M09 的入口是 M09 自己的页面**（`07-ui-pages.md` §3），
> 通过**测试项目列表**进入 —— 与 M07 的「模板管理」页面同一形态（不在项目详情页）。
>
> **代价如实登记**：用户要从侧边栏进 M09，**多一次点击**。
> **若评审要求加 Tab**，代价是**改 M06 的文件**（`project-tabs.ts`），
> 且需要为它分配一个不与既有值冲突的 `order`。

### 11.3 一个必须写下的判断

> **M09 是 P1 里第一个「交付后立刻没有调用方」的模块。**
> M07 交付时 M08 已经在等；M08 交付时 M09 已经在等；
> **而 M09 交付时，M13 / M19 都还没交付**（`ROADMAP.md` §4.2 把存储与通知排在 P2 第一批）。
>
> 这意味着 **M09 的 Facade 在交付后的一段时间内是「写好了但没人用」的状态** ——
> 正是 `ROADMAP.md` §5.2.1 第 3 条要防的形态。
> **本稿的处置**：不是删掉 Facade（M13 确实需要），
> 而是 **① 给每个 Facade 方法写清「谁会用、用来做什么」的 Javadoc；
> ② 用守卫测试断言 Facade 的形状（方法签名 + 参数校验行为）**，
> 这样 M13 交付时**契约已经被钉住**，不会出现「M09 改了签名而 M13 不知道」。

---

## 12. 需要同步修改的其它模块

### 12.1 `IamPermissionCatalog`（**三处，缺一不可**）

| 位置 | 改什么 |
|---|---|
| `TENANT_COMMON_CROSS` | 加 `"testcase:"` |
| `PLATFORM_ADMIN.crossModulePrefixes` | 加 `"testcase:"` |
| `TENANT_MEMBER.crossModulePrefixes` | 加 `"testcase:view"`（**只给 view**，§4.9 D9） |

> **只有 `PLATFORM_ADMIN` 那处会被守卫测试主动发现**（`IamPermissionCatalogTest`
> 断言「每个已注册权限点至少被一个内置角色持有」）。另两处漏了**不报错**
> —— 表现为「普通成员进不去 M09 的页面」，**且无从排查**（O-13 的形态）。

### 12.2 前端（**M09 只改自己的文件 + 一处登记**）

| 文件 | 改什么 |
|---|---|
| `frontend/src/app/module-registry.ts` | `REGISTERED_MODULES` 加 `testcase` |

**不改** `project-tabs.ts`（§11.2 的说明）。

### 12.3 `docs/CHECKLIST.md` / `ROADMAP.md` / `PROGRESS.md`

- `ROADMAP.md` §2 的表格：M09 从「⬜ 未开始」→「✅ 完成」
- `ROADMAP.md` §4.1：P1 缺口从 3 项减为 2 项
- `ROADMAP.md` §3.2 的 **D2**（`Nexora_Issue` / `Nexora_TestCase` 骨架已建未实现）：
  **M09 完成后应改为只剩 `Nexora_Issue`**
- `PROGRESS.md`：追加 M09 章节
- `CHECKLIST.md`：M09 相关的待决项

### 12.4 不需要改的（**必须写清，避免后人误改**）

| 文件 | 为什么不改 |
|---|---|
| `backend/pom.xml` 的 `<modules>` | **M09 早已声明**（`:53`） |
| `backend/pom.xml` 的 dependencyManagement | **早已有 `Nexora_TestCase`**（`:186`） |
| `application.yml` 的模块注册 | **早已注册**（`:149-151`，order 100） |
| `V1__init_schemas.sql` | `project` schema 的注释**已覆盖 M09**；**且它是已应用的迁移，绝不修改**（`ROADMAP.md` §5.2.1 纪律 2） |
| M07 / M08 的设计文档 | 它们的「M09 反向写入」的表述**本来就是对的**（§2 表格有原文） |

### 12.5 ⚠️ **一处建议的跨模块改动**：`JsonbStringTypeHandler` 上提到 Core

**已核实（2026-09-30 重新实测）：`JsonbStringTypeHandler` 在 M04 / M06 / M07 各有 1 份，
共 3 份副本。**

```bash
find backend/modules -name JsonbStringTypeHandler.java
# → Nexora_Project/.../JsonbStringTypeHandler.java
# → Nexora_Requirement/.../JsonbStringTypeHandler.java
# → Nexora_System/.../JsonbStringTypeHandler.java
```

> ⚠️ **本行原文写的是「M04 / M06 / M07 / M08 各有第 1/2/3/4 份副本」——
> 已于 2026-09-30 更正。** 实际 **M08 没有**这份副本：
> 它的 `TaskEntity` Javadoc 明写「没有特殊类型列」，整个 M08 的迁移脚本里
> **没有一个 jsonb 列**。原文把 M08 算进来是**凭印象补的**。
>
> 这个更正的价值：**「几份副本」决定了「上提的收益」**——
> 3 份时上提是「省两份」，4 份时是「省三份」。
> 数字错了，成本收益的结论就是错的。

M09 需要它（`test_case_version.snapshot` 是 **M09 唯一的 jsonb 列**），
**若照抄就是第 4 份**。

**本稿建议：上提到 `Nexora_Core`**（与 M04 时代的 `PageSlice` / `CommandSupport` /
`ModuleGuardInterceptor` 三次上提同一做法）。理由：

- 它是**平台机制**（PostgreSQL 的 jsonb 与 JDBC 的类型映射），**不含任何业务语义**
- **M04 已经踩过「jsonb 列用 varchar 写 → 静默拒绝」这个坑**，
  而「正确的写法」**每抄一次就多一次漂移机会** —— 这正是 `PageSlice` 上提时的原话：
  「照抄只会让含义随抄写次数漂移」
- 第 4 份副本之后，M10–M23 里还会有更多（M15 Deployment 的环境变量、M14 CI/CD 的构建配置）

**代价**：需要同时改 M04 / M06 / M07 的 **3 个文件**（删副本 + 改 import），
**且这 3 个模块的测试必须重跑**。

> **备选（若评审认为改动面太大）**：**M09 写第 4 份副本，但登记为跨模块待办**，
> 并在本模块 `08-reference-projects.md` §4 里**如实记录这是第 4 份**。
> **本稿倾向第 1 种（上提）** —— 因为「3 份之后就该上提」这个阈值已经越过了。

---

## 13. 与既有代码的对齐检查

| 检查项 | 结论 |
|---|---|
| 模块只通过 Public API / Event / Adapter 通信 | ✅ M09 的跨模块访问全在 `api` 包；**反向写入通过外键列而不是调用 M07/M08 的写方法** |
| 同一规则只有一个可信实现 | ✅ 可见性走 M06、权限走 M03、字典走 M04、写权限判定走 M07/M08 的 Facade |
| 按开发顺序推进 | ✅ §4.1 第 1 步 |
| 不新增重复的 TypeHandler | ⚠️ **需上提，见 §12.5** |
| 权限点命名 ≤ 3 段 | ✅ `testcase:xxx` / `testcase:xxx:yyy` |
| 不为可能性付复杂度 | ✅ 单值外键（D3）、4 态（D5）、不订阅事件（D7） |
| 不做 §19 明列的不实现项 | ✅ 全部 6 项 + 核心表清单佐证 |

---

## 14. 待评审确认（本稿的判断项）

| # | 判断 | 依据强度 | 若判反的代价 |
|---|---|---|---|
| P1 | `test_case_link` 指**外部链接**（URL），不是「需求/Issue 关联表」 | 中（§19 业务清单与核心表清单的交叉推断） | 建错一张表，改造要迁移 |
| P2 | `test_case_version.snapshot` 用 **`jsonb` 全量快照** | 中高（§19 把「用例版本」列为独立业务） | 若改 diff，读一版要重放历史 |
| P3 | `TestProvider` 的方法签名与 HTTP Provider 响应字段 | 中（原文是省略号，当前以结构化 record 契约实现） | 外部 Provider 兼容性需随契约演进 |
| P4 | 用例状态机 4 态；执行轮次状态由 V906 扩展 | 高（当前领域模型与迁移约束） | 扩展执行状态需同步迁移与契约 |
| P5 | `TestCaseApiErrorCode.API_DEPENDENCY_MISSING` 取 **503**（与 M08 一致，M06/M07 是 500） | 高（已核实的既有不一致，M08 已如此） | 若统一为 500，要**四个模块一起改** |
| P6 | **`JsonbStringTypeHandler` 上提到 Core**（而非写第 5 份副本） | 中高（与三次上提同一判据） | 若不上提，本模块多一份副本 |
| P7 | 「Issue 关联」的列名用 `task_id`（**不改**） | 高（M07/M08 的明文承诺） | ⚠️ **若将来 `Nexora_Issue` 独立成模块，此列名要改** —— 见 §4.10 |
| P8 | 套件删除后**不区分**「从未分组」与「原套件已删」 | 中（§4.2 D2 的取舍说明） | 若需区分，加一列即可（向后兼容） |
| P9 | **不加项目详情页 Tab**（M06 未预留 `order`） | 中高（M06 的预留注释里确实没有 M09） | 若加，要改 M06 的文件并分配新 `order` |
| P10 | 前端角色等级比较**第三次沿用**（不本次上提） | 中（可上提，但会同时动 M07/M08 的 4 个文件） | 若上提，是一次独立的跨模块重构 |

---

## 15. 本稿的三处主动收缩

### 15.1 不做「用例评审工作流」

§19 的业务清单里没有评审。**且评审流会引入「谁有资格批准」这个权限问题**，
而 M09 的权限矩阵（`05-permission-matrix.md`）里**没有「评审者」这个角色** ——
把它加进去等于给每个租户增加一个必须配置的角色。

### 15.2 不做「用例 ↔ 用例」的关联（依赖 / 组合）

真实需求存在（「用例 A 前置依赖用例 B」）。**但**：

- §19 未列
- 它会引入**执行顺序**的概念，而 §19 明确不做执行
- 单值外键的表达力不足以承载它（需要一张新表 + 环检测）

**登记在未来方向，不在本阶段。**

### 15.3 不做「测试数据集 / 测试账号管理」

§19 未列，且它是**测试环境管理**的一部分（§19 明列不实现）。

---

## 16. 本稿对 P1 的一个建议（**与 M09 本身无关，但 M09 交付时该做**）

`frontend/src/modules/requirement/permissions.ts:65-79` 的「角色等级比较」待办
**已经挂了三次**（M07 提出、M08 再挂、M09 是第三次）。

**本稿建议：M09 交付时一并上提到 `frontend/src/shared/` 或
`frontend/src/modules/project/permissions.ts` 的基础层，不再挂第四次。**

理由：三次登记意味着**三个模块都在从 M06 的文件里导入一个「本该共享的」函数** ——
这正是 O-24 / O-25 / O-33 那一串「两份来源」问题的**上游条件**
（一个东西被三处依赖，却住在其中一处）。**再挂一轮的代价高于现在上提。**

> ⚠️ **但这不属于 M09 的交付范围**（它会同时改 M07/M08 的文件）。
> **本稿把它登记为「M09 交付后立刻做」的独立改动**，而不是塞进 M09。

---

## 附：本稿引用的既有代码（核对日期 2026-09-27）

| 事实 | 来源 |
|---|---|
| M09 已注册（order 100） | `backend/Nexora_App/src/main/resources/application.yml:149-151` |
| M09 已声明进父 pom | `backend/pom.xml:53`、`:186` |
| M09 骨架仅 `pom.xml` + `package-info.java` | `backend/modules/Nexora_TestCase/` |
| `project` schema 覆盖 M06-M09 | `V1__init_schemas.sql` 的 `COMMENT ON SCHEMA project` |
| M07 承诺 `test_case.requirement_id` | `docs/modules/Nexora_Requirement/01-module-design.md:118`、`:1240` |
| M08 承诺 `test_case.task_id` | `docs/modules/Nexora_Task/01-module-design.md:112`、`:139`、`:717` |
| M08 不建关联表、不查 M09 | `docs/modules/Nexora_Task/01-module-design.md:139` |
| M08 的 `00-scope` 说 TestCase 归 M09 | `docs/modules/Nexora_Task/00-scope.md:32` |
| `issue` 模块处置「待 M09 交付后一并决定」 | `docs/modules/Nexora_Task/01-module-design.md:949` |
| `TaskQueryFacade.isTaskWritable` 供 M09 | `backend/modules/Nexora_Task/src/main/java/com/nexora/task/api/TaskQueryFacade.java:82-91` |
| `TaskQueryFacade.findByRequirement` 供 M09 / M13 | 同上 `:93-102` |
| `TaskSnapshot` 刻意不含 `labelIds` / `requirementIds` | `backend/modules/Nexora_Task/src/main/java/com/nexora/task/api/TaskSnapshot.java` 类注释 |
| `RequirementQueryFacade.isRequirementWritable` 供 M08 / M09 | `backend/modules/Nexora_Requirement/src/main/java/com/nexora/requirement/api/RequirementQueryFacade.java` |
| `ProjectVisibilityFacade` / `ProjectQueryFacade` 分工 | `com.nexora.project.api` |
| `PageResult`（上线）/ `PageSlice`（内部） | `backend/Nexora_Core/src/main/java/com/nexora/core/common/{response,pagination}/` |
| `CommandSupport.requireConfirmed(Boolean, String)` | `backend/Nexora_Core/src/main/java/com/nexora/core/application/CommandSupport.java` |
| `NexoraError` 契约 | `backend/Nexora_Core/src/main/java/com/nexora/core/common/exception/NexoraError.java` |
| `Degradation(dependency, impact, hint)` | `backend/Nexora_Core/src/main/java/com/nexora/core/common/response/Degradation.java` |
| M08 的 `API_DEPENDENCY_MISSING` 取 503 | `backend/modules/Nexora_Task/src/main/java/com/nexora/task/api/TaskApiErrorCode.java` 类注释 |
| M08 明确「没有 jsonb / 数组 / inet 列」 | `docs/modules/Nexora_Task/03-database-design.md` §2.4 |
| M08 的迁移号段是 V800–V899 | `docs/modules/Nexora_Task/03-database-design.md` §1.1 |
| M06 的 Tab `order` 预留（无 M09） | `docs/modules/Nexora_Task/01-module-design.md` 事实基线表（引用 `project-tabs.ts:11-12`） |
| 前端角色等级比较待办（第三次） | `frontend/src/modules/requirement/permissions.ts:65-79`；`Nexora_Task/07-ui-pages.md` §7.3 |

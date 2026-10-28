# Nexora_Requirement 模块设计

> 模块编号：M07　优先级：P1
> 依据：实施文档 §17（M07 Requirement）、§4（模块化原则）、§13（M03 权限命名）、
> §14（M04 自定义字段）、§30（配置与租户规则）、§36（数据库总体分区）、
> §44/§45（API 与返回规范）、§49/§50（测试与质量门禁）、§56（数据隔离）、§57（Secrets）
> 参考项目（§9 模块总表）：Plane（§54，License AGPL-3.0）
> 状态：设计稿，待评审后进入编码

---

## 1. 模块定位

Nexora_Requirement 是**企业内部需求从「提出」到「落地」的全流程权威来源**，负责回答四类问题：

1. **有哪些需求、谁提的、谁负责**（需求主体、创建者、负责人、截止时间）
2. **需求现在走到哪一步了**（八态生命周期与流转轨迹）
3. **需求之间是什么关系**（史诗 → 需求 → 子需求的层级，以及需求与项目的归属）
4. **需求上还挂了哪些扩展属性与协作痕迹**（自定义字段、评论、附件、变更记录）

实施文档 §17 列出的业务范围：

```text
新建需求 / 需求模板 / 需求提交 / 需求评审 / 需求驳回 / 需求确认 / 需求拆解
需求优先级 / 需求负责人 / 需求截止时间 / 需求关联项目 / 需求关联任务
需求关联测试用例 / 需求变更记录 / 需求评论 / 附件
```

**它与 M06 的根本区别**：M06 是**被依赖方**（M07/M08/M09 都要引用项目），
M07 是**第一个既依赖别人、又被别人依赖的模块**：

```text
M07 依赖 M06（项目）          ← 需求的可见性完全派生自项目可见性（§4.1）
M07 被 M08 / M09 依赖（反向）  ← 任务 / 缺陷 / 测试用例要挂到需求上
```

这带来两条硬约束：

> **① M07 不得依赖 M08 / M09 / M10–M23。** §17 的「需求关联任务」「需求关联测试用例」
> 必须由 **M08 / M09 反向写入**，而不是 M07 主动去查它们。理由与 M06 不依赖 M07 完全一致：
> §47 的开发顺序是 `Project → Requirement → Task → Issue → TestCase`，
> 一旦 M07 依赖 M08，M07 的交付就被未交付模块阻塞。
>
> **② M07 不得自行实现数据范围解析。** 需求的可见性 = 「需求所属项目」的可见性，
> 而项目可见性的**唯一可信实现**是 M06 的 `ProjectVisibilityResolver`。
> M07 若自己实现一套，就会出现「同一个用户在项目页看得到、在需求页看不到」
> 这类两套真相的故障（§4.1）。

---

## 2. 事实基线：M07 在现有代码中的确切位置

设计不能凭记忆。以下是本稿写作时仓库里的**既有事实**（均已核对源码）：

| 事实 | 位置 | 对设计的影响 |
|---|---|---|
| M07 已注册进模块配置 | `Nexora_App/src/main/resources/application.yml` → `nexora.modules.requirement`（`artifact: Nexora_Requirement`，`display-name: 需求`，`order: 70`） | 模块守卫可直接用 `requirement` 短名，**不需要改配置** |
| M07 模块骨架已存在但为空 | `backend/modules/Nexora_Requirement/` 只有 `pom.xml`（仅依赖 `Nexora_Core`）与 `package-info.java` | 本轮为设计阶段，不写代码；编码时 pom 需补 M02/M03/M04/M06 依赖 |
| `project` schema **注释已明确覆盖 M07** | `V1__init_schemas.sql`：`COMMENT ON SCHEMA project IS '项目、需求、任务、缺陷、测试用例（M06-M09）'` | **M07 的表落 `project` schema**，与任务说明的「用 `requirement`」冲突，见 §14 D1 与 `03-database-design.md` §0 |
| `core` schema 注释**止于 M05** | `V1__init_schemas.sql`：`COMMENT ON SCHEMA core IS '租户、组织人员、IAM、系统、审计（M01-M05）'` | 再次确认 M07 不进 `core` |
| M06 已交付 `ProjectQueryFacade` | `com.nexora.project.api.ProjectQueryFacade`（133 行） | M07 用它校验项目存在性 / 可写性 / 项目角色 |
| **M06 的 `ProjectQueryFacade` 刻意不做可见性过滤** | 其 Javadoc 原文：「本门面刻意不做可见性（数据范围）过滤——这一点调用方必须知道」 | **M07 无法通过它拿到「可见项目」**，这是 §4.1 要解决的核心缺口 |
| M06 的 `ProjectVisibilityResolver` 在 `domain.service` 包 | `com.nexora.project.domain.service.ProjectVisibilityResolver` | **跨模块不可引用**（只能引用 `com.nexora.project.api`）→ 必须由 M06 通过 api 包暴露能力 |
| M06 的 `ProjectVisibility` 有 `unrestricted()` | `com.nexora.project.domain.model.ProjectVisibility`（`ProjectAccessGuard.governor()` 依赖它） | `ALL` 数据范围有「不受限」语义，M07 可借此避免 `IN (数千 id)`，见 §4.1.4 |
| 各模块**只能**依赖对方的 `api` 包 | `com.nexora.{tenant,organization,iam,system,audit,project}.api` 均已存在并标 `@NamedInterface("api")` | M07 的对外契约放 `com.nexora.requirement.api` 并同样标注 |
| 企业上下文**只覆盖 `/api/v1/organizations/{id}` 路径** | M03 `infrastructure/OrganizationContextInterceptor`（正则 `^/api/v1/organizations/(\d+)(/|$)`） | **`/api/v1/requirements/**` 下 `OrganizationContext.get()` 恒为 `0`**，见 §4.5.1 |
| 权限判定会读企业上下文 | M03 `PermissionCheckerImpl.hasPermission` → `OrganizationContext.get()` | 企业级（`ORG_*`）角色**不参与**需求接口的权限判定，见 §4.5.1 |
| 数据范围由业务模块**自行拼条件** | `IamQueryFacade.resolveDataScope(tenantId, userId, organizationId)` 返回 `DataScopeSnapshot` | **M07 不自己拼**（与 M06 相反），见 §4.1.3 |
| M03 的 `DataScopeResolver` 把 `CUSTOM` 折叠为 `SELF` | 2026-09-18 提交 `7091bbe`（fail-closed） | M07 永远看不到 `CUSTOM`；保留 `REQUIREMENT_DATA_SCOPE_UNSUPPORTED` 作防御 |
| M03 的 `IamPermissionCatalog` **不含 `requirement:`** | `TENANT_COMMON_CROSS` / `PLATFORM_ADMIN.crossModulePrefixes` / `TENANT_MEMBER.crossModulePrefixes` | 必须同步扩表，否则「权限点注册了但没人有」，见 §12 |
| **`OPEN-DECISIONS.md` O-13** | 内置角色默认权限点**不随升级刷新**（`BuiltInRoleProvisioner` 刻意「已存在则跳过」） | M07 的默认授权**发出去就改不回来**，因此默认值必须指向更严（§4.5.4） |
| M04 的 `CustomFieldFacade` 只读 | `com.nexora.system.api.CustomFieldFacade`：`definitions` / `values` | 读取值走它 |
| **M04 的 `CustomFieldWriteFacade` 已交付** | `com.nexora.system.api.CustomFieldWriteFacade.replaceValues(tenantId, entityType, entityId, values)`——**整体替换而非增量** | M07 的写路径可用它（与 M06 交付时「需 M04 新增」不同，**M07 无需再要求 M04 改动**） |
| M04 的 `DictionaryFacade` 已有 `PRIORITY` 字典 | `SystemBootstrapInitializer` 建立 `PRIORITY`（低/中/高/紧急） | M07 的优先级**复用**，不新增字典 |
| Core 已提供 `Degradation` / `Result.degradations` | `com.nexora.core.common.response.Degradation`、`Result.success(data, degradations)` | M07 的降级响应可直接用，**无需改 Core** |
| Core 已提供 `PageSlice` / `PageResult` | `PageSlice<T>(items, total, pageNumber, pageSize)` 是**应用层内部类型**（`com.nexora.core.common.pagination`）；**上线类型是 `PageResult<T>(records, page, pageSize, total)`**（`core.common.response`，沿用实施文档 §45） | M07 服务层可用 `PageSlice`，**但接口响应必须是 `PageResult`**（`records`）。**这是 2026-09-26 更正的**——原文写「M07 分页统一用它」，把内部类型当成了线上形状，见 `04-api-contract.md` §1.1 与 §14 |
| Core 已提供 `CommandSupport.audit(...)` | `com.nexora.core.application.CommandSupport` | M07 的审计走端口，**不依赖 M05** |
| Core 已提供 `ModuleGuardInterceptor` | `com.nexora.core.module.ModuleGuardInterceptor(moduleName, moduleRegistry)` | M07 用短名 `requirement`，路径 `/api/v1/requirements/**` |
| M06 的 `ModuleConfiguration` 必须显式指定 bean 名 | 默认 `moduleConfiguration` 会 `ConflictingBeanDefinitionException` | M07 用 `requirementModuleConfiguration` |
| 前端侧栏由**编译期模块注册表**驱动 | `frontend/src/app/module-registry.ts` 的 `REGISTERED_MODULES`（6 个模块） | M07 需新增 `modules/requirement/module.ts` 并登记，见 `07-ui-pages.md` §2 |
| **前端已有 `projectTabs` 贡献机制** | `module-registry.ts` 的 `ProjectTab` / `resolveProjectTabs()`；注释已写明「`/projects/:id/requirements` 属于 M07」 | **M07 的入口是项目内的 Tab**，无需新造机制，见 `07-ui-pages.md` §2.4 |
| M06 已交付前端项目容器 | `frontend/src/modules/project/`（基础层 / components / pages / hooks） | M07 复用 `ProjectLayout` 的 Tab 渲染与 `Can` 权限判定 |
| 错误码按模块各自定义 | 各模块 `XxxErrorCode implements NexoraError`；M06 另有 `api` 层的 `ProjectApiErrorCode` | `RequirementErrorCode` 定义在 `com.nexora.requirement.domain`；`RequirementApiErrorCode` 在 `com.nexora.requirement.api` |
| 迁移号段已排到 V600–V699 | M06 `03-database-design.md` §1 的号段表 | **M07 用 V700–V799**，目录 `db/migration/requirement/` |

**结论（本模块的边界）**：

```text
拥有：需求、需求层级、需求状态机、需求模板、需求评论、需求附件、
      需求变更记录、需求自定义字段的读写编排
不拥有：项目（M06）、任务/缺陷（M08）、测试用例（M09）、员工与部门（M02）、
        数据范围解析（M03）、自定义字段定义与取值存储（M04）
被依赖：M08 / M09 通过 com.nexora.requirement.api 引用需求
依赖：Nexora_Core、M02 organization.api、M03 iam.api、M04 system.api、M06 project.api
```

---

## 3. §17 业务范围逐项归属（**先划清，再设计**）

§17 列了 16 项业务。其中**两项（需求关联任务、需求关联测试用例）容易被误认为 M07 的实现**，
实际它们的数据在 M08 / M09。先把归属说清，否则 M07 会为不存在的数据造表。

| §17 业务 | 归属 | 说明 |
|---|---|---|
| 新建需求 | **M07** | 聚合根 `Requirement` |
| 需求模板 | **M07** | 聚合 `RequirementTemplate`：预置字段默认值，**不建独立表结构**（§4.4） |
| 需求提交 | **M07** | 状态机 `DRAFT → SUBMITTED` |
| 需求评审 | **M07** | 状态机 `SUBMITTED/REVIEWING → APPROVED/REJECTED` |
| 需求驳回 | **M07** | 状态机 `→ REJECTED`，必须带驳回理由 |
| 需求确认 | **M07** | 状态机 `APPROVED → IN_PROGRESS`（「确认要做了」） |
| 需求拆解 | **M07** | 层级结构 `parent_id` + 物化路径（§4.2） |
| 需求优先级 | **M07（存字段）+ 复用 M04 字典** | 取值为 M04 `PRIORITY` 字典的 item code，**不新增字典**（§4.4） |
| 需求负责人 | **M07** | `owner_employee_id`（锚定员工，与 M06 成员锚定一致） |
| 需求截止时间 | **M07** | `due_date`（`date`） |
| 需求关联项目 | **M07** | `project_id`，**可空**（草稿阶段可以不选项目，§4.3） |
| 需求关联任务 | **M08（反向）** | M08 的 `task.requirement_id`。**M07 不建关联表，也不查 M08** |
| 需求关联测试用例 | **M09（反向）** | M09 的 `test_case.requirement_id`。同上 |
| 需求变更记录 | **M07** | 聚合 `RequirementChangeLog`：字段级变更的**追加式**流水（§4.6） |
| 需求评论 | **M07** | 聚合 `RequirementComment` |
| 附件 | **M07（仅元数据）** | 只存**附件元数据 + 外部对象键**，**不做文件存储**（M19 Storage 未交付，§4.4） |

> **「需求关联任务 / 测试用例」的归属是本模块最容易搞错的一处。**
> §17 的「核心关系」图写的是 `Requirement ├── Task / Issue / TestCase`，
> 这个箭头**不表示 M07 依赖它们**，只表示「存在关联关系」。
> 关联的**数据所有权**在 M08 / M09 侧，M07 只在 api 包里暴露 `RequirementSnapshot`，
> 让它们能填 `requirement_id`。**M07 主动去查 M08 的任务列表 = 依赖方向反了**（§1）。
>
> **代价**：需求详情页的「关联任务」区块，第一阶段**由 M08 的接口提供**（前端分别请求），
> 或者**整块不显示**。M07 不提供 `/requirements/{id}/tasks` 这样的接口——
> 那会让 M07 必须认识「任务」这个概念。

---

## 4. 六个关键设计决策

### 4.1 决策 D2：需求可见性**完全复用 M06 的数据范围**（**本模块最重要的决策**）

#### 4.1.1 问题

需求挂在项目下。于是「谁能看见这条需求」与「谁能看见它所属的项目」是**同一个问题**。

但 M06 在交付时**刻意关闭了一条路**：

```java
// com.nexora.project.api.ProjectQueryFacade 的 Javadoc（原文）
// <p><strong>本门面刻意不做可见性（数据范围）过滤</strong>——这一点调用方必须知道，
// 否则会以为「Facade 已经过滤过了」：
// M07 的「这个需求属于哪个项目」是内部调用，不是用户请求。
// 若 M06 在这里做数据范围过滤，M07 就必须把「当前用户 + 数据范围」传进来，
// 而 M07 的用户可能根本没有项目权限（例如他只是需求的处理人）。
// 可见性是入口（HTTP 层）的职责，不是 Facade 的职责。
```

**M06 的理由是对的**（内部调用不该做用户可见性过滤），但它留下了一个 M07 无法自行填补的缺口：

| 数据范围 | 判定依据 | M07 能不能自己算 |
|---|---|---|
| `ALL` | 无条件 | ✅ 能 |
| `ORGANIZATION` | `project.organization_id IN (...)` | ⚠️ 需要读 `project` 表——**跨模块读表，禁止** |
| `DEPARTMENT` | `project_member.department_id IN (...)` | ❌ **完全做不到**：`project_member` 是 M06 的表 |
| `DEPARTMENT_AND_SUB` | `project_member.department_path LIKE '/1/5/%'` | ❌ 同上 |
| `SELF` | 我是项目成员 / 负责人 / 创建者 | ❌ 同上 |

**所以「M07 自己实现一套可见性」这条路在技术上不成立**——不是「不该做」，是「做不到」。

#### 4.1.2 三条候选路径

| 方案 | 做法 | 判定 |
|---|---|---|
| **A（本稿）** | **M06 在 api 包新增 `ProjectVisibilityFacade`**，返回「该主体可见的项目 id 集合」或「不受限」标记；M07 消费它 | ✅ 合规，且可见性规则**仍只有一处实现**（M06 的 `ProjectVisibilityResolver`） |
| B | M07 自己写 `RequirementVisibilityResolver` | ❌ **技术上不可行**：`DEPARTMENT` 维度需要 `project_member` 表。若强行实现，只能退化为「按需求自己的部门列」——而需求**没有**部门列，且即使加了也不是「项目成员所属部门」 |
| C | M07 的 SQL 里 `EXISTS (SELECT 1 FROM project.project p WHERE ...)` 直接读 M06 的表 | ❌ **跨模块读表**，违反 §4.2（模块间只允许 Public API / Domain Event / Infrastructure Adapter 三种通信） |

> **B 与 C 都必须被显式否决并写进文档**，因为它们是「看起来能跑通」的捷径：
> B 在单元测试里会全绿（因为测试数据里部门总是能对上），只在真实数据下表现为
> 「需求页看不见项目页看得见的东西」；C 会让 M06 改表时 M07 静默崩溃。

#### 4.1.3 本稿方案 A 的接口形状（**M06 需要新增的能力**）

```java
// com.nexora.project.api（M06 新增，标 @NamedInterface("api")）
public interface ProjectVisibilityFacade {

    /**
     * 返回指定主体在租户内可见的项目范围。
     *
     * <p>这是项目可见性的<strong>唯一对外出口</strong>：M07/M08/M09 不得自行
     * 实现数据范围解析（它们拿不到 project_member 表，也拿不到 M03 的子树语义）。
     *
     * @param tenantId 租户标识，必须为正数
     * @param userId   当前用户标识，必须为正数
     * @param limit    项目 id 集合的上限（防止大租户下 IN 列表爆炸）
     * @return 可见范围描述
     */
    VisibleProjects visibleProjects(long tenantId, long userId, int limit);

    /**
     * 单个项目是否对指定主体可见。
     *
     * @return 项目不存在、或存在但不在可见范围内，均返回 false
     */
    boolean isProjectVisible(long tenantId, long userId, long projectId);
}

/**
 * 可见项目范围。
 *
 * @param unrestricted {@code true} 表示数据范围为 {@code ALL}——
 *                     调用方<strong>不要</strong>加项目过滤条件，等价于「本租户全部项目」
 * @param projectIds   可见项目 id（当 {@code unrestricted = false} 时有效，已按 limit 截断）
 * @param truncated    {@code true} 表示可见项目数超过 {@code limit}，集合不完整，
 *                     调用方<strong>必须降级</strong>并告知用户
 */
public record VisibleProjects(boolean unrestricted, List<Long> projectIds, boolean truncated) {
}
```

**M06 侧的实现是零新逻辑的**：它复用现有的 `ProjectVisibilityResolver.resolve(...)`
与 `ProjectRepository.listVisibleIds(tenantId, visibility, limit)`。
`unrestricted` 直接来自 `ProjectVisibility.unrestricted()`（`ProjectAccessGuard.governor()` 已经在用它）。

#### 4.1.4 M07 怎么用（**三种分支，必须都实现**）

```text
M07 的跨项目需求列表（GET /api/v1/requirements）：
  ① 调 ProjectVisibilityFacade.visibleProjects(tenantId, userId, limit)
     ├── unrestricted = true  → 不加项目过滤（WHERE tenant_id = ?）
     │                           ← 租户管理员 / 平台管理员走这条，**永不降级**
     ├── truncated = true     → 降级为「我相关的需求」
     │                           WHERE (created_by = :me OR owner_employee_id = :myEmployeeId)
     │                           + degradations 提示「可见项目过多，已按『与我相关』过滤」
     └── 否则                  → WHERE (project_id IN (:ids)
                                       OR created_by = :me
                                       OR owner_employee_id = :myEmployeeId)
                                 ← OR 的两个分支是必须的：
                                   「我提的草稿还没选项目」「我负责的需求」不因项目过滤而消失

M07 的项目内需求列表（GET /api/v1/projects/{projectId}/requirements）：
  ① ProjectVisibilityFacade.isProjectVisible(tenantId, userId, projectId)
     不可见 → 404 REQUIREMENT_PROJECT_NOT_FOUND（**不泄露项目存在性**）
  ② 再查该项目的需求（无需再加可见性条件）
```

**`truncated` 为什么不是「报错」而是「降级」**：M06 已确立「读可降级、写必须失败」的原则
（`01-module-design.md` §4.6.3 的两条硬规则）。需求列表是**读**，
返回一个「按更严条件过滤后的列表 + 明确的降级提示」比返回 500 更有用。

> **这条降级的诚实说明**：一个可见项目数超过 `limit`（默认 1000，可配）的用户，
> 在「需求池」视图里**看不到别人项目里与他无关的需求**。这个取舍必须在评审时被看见。
> 缓解手段：① `ALL` 范围用户不受影响（走 `unrestricted`）；② 需求池支持按项目筛选，
> 选定项目后走「项目内列表」这条**不受 limit 影响**的路径。

#### 4.1.5 为什么这不构成「同一规则两套实现」

AGENTS.md 的编码纪律是「同一规则、状态机、事件流、权限判定、配置读取逻辑只能有一个可信实现」。
本稿的分工是：

| 规则 | 唯一可信实现 | M07 的角色 |
|---|---|---|
| **数据范围 → 项目可见性** | M06 `ProjectVisibilityResolver`（纯函数） | **不实现**，只消费 |
| **项目可见性 → 需求可见性** | 「需求属于项目」这一事实本身 | M07 只做「把 M06 给的项目 id 拼进 `WHERE`」 |
| **需求状态机** | M07 `RequirementStatusPolicy` | 唯一实现（M06 无对应概念） |
| **需求层级不变式** | M07 `RequirementHierarchyPolicy` | 唯一实现 |
| **需求评审权限** | M07 `RequirementReviewPolicy` | 唯一实现 |

> **一句话**：M07 **没有**「数据范围解析」这个概念的实现，它只有「消费可见项目集合」。
> 这与会话摘要里担心的「两套可见性」不是一回事——**两套的前提是两边都能算，而 M07 算不出来**。

#### 4.1.6 与 M06「Facade 不做可见性过滤」的关系（**看似矛盾，实为分工**）

| 调用形态 | 谁提供 | 是否做可见性过滤 | 理由 |
|---|---|---|---|
| `ProjectQueryFacade.findById(...)` | M06 | ❌ 不做 | **内部调用**：M07 问「这条需求属于哪个项目」，与「当前用户能否看」无关（事件处理、批量刷新等场景没有当前用户） |
| `ProjectVisibilityFacade.visibleProjects(...)` | M06 | ✅ 做 | **用户请求**：M07 的 HTTP 入口问「当前用户能看到哪些项目」 |

两者**不冲突**：前者是「实体读取」，后者是「可见性判定」。
M06 的 Javadoc 说的是「Facade 不该替调用方**决定**权限」，而不是「M06 不该提供可见性能力」。
**记为决策 D2，需评审确认 M06 接受新增这个 Facade**（§12）。

---

### 4.2 决策 D3：需求的层级结构（**史诗 → 需求 → 子需求**）

#### 4.2.1 §17 只说了「需求拆解」，没说拆几层

本稿定义三级，并用 `requirement_type` 显式标注：

| 层级 | `requirement_type` | `depth` | 典型含义 |
|---|---|---|---|
| 第 1 层 | `EPIC` | 0 | 史诗：一个大方向（如「支持多租户计费」） |
| 第 2 层 | `STORY` | 1 | 需求：可评审、可排期的最小单元（§17 的「需求」） |
| 第 3 层 | `SUBTASK` | 2 | 子需求：拆解出来的执行项（§17 的「需求拆解」） |

**为什么是 3 层而不是无限层**：

| 理由 | 说明 |
|---|---|
| 无限层的树最终会被当成「任务列表」用 | 那是 M08 的职责。需求树的作用是**表达范围**，不是**排期**。层数一深，用户就会往里塞任务 |
| 移动时的子树批量更新代价随深度与广度增长 | 见 §4.2.4。3 层 + 单项目数百需求的规模下，一次移动最多更新几百行，在事务内可接受 |
| 3 层已经能表达「方向 → 需求 → 执行项」 | 表达力已够。~~与 Plane 的 Epic/Issue 两级 + 子 Issue 一致（`08-reference-projects.md` §3.3）~~<br>**⚠️ 2026-09-21 已查证并改写（P7）**：原句不成立——**Plane 没有独立 Epic 实体**，「Epic」只是工作区级可配置 `IssueType` 上的布尔标记 `is_epic`，工作项层级**只有 `Issue.parent` 自引用这一条机制**且**无深度限制（无限层）**（一手源码：`db/models/issue_type.py` 的 `is_epic = BooleanField(default=False)`、`db/models/issue.py` 的 `parent = ForeignKey("self", ...)`）。<br>**正确表述**：「**与 Plane 的『工作项可自引用成树』这一机制一致；本项目把它收紧为 3 层——3 层是本项目的主动收缩，不是跟随 Plane**」（`08-reference-projects.md` §3.3 第二分支；完整核对记录见 `10-open-questions.md` §2.1 与 §6 E1） |

#### 4.2.2 物化路径（**复用 M02 部门子树踩坑后的成熟方案**）

```sql
-- 需求表的关键列（完整 DDL 见 03-database-design.md §3）
parent_id  bigint,          -- 可空，NULL = 根
path       varchar(512) NOT NULL,   -- 物化路径，形如 '/12/45/78/'（**首尾都有斜杠**，末段是自身 id）
depth      smallint     NOT NULL,   -- 0 / 1 / 2，冗余存储，用于快速过滤与约束
```

**路径格式与 M02 的 `DepartmentSnapshot.path` 完全一致**（`^/(\d+/)+$`），
因此 M06 交付时踩过的两个坑在这里**有现成的答案**：

| 坑 | M06 的教训 | M07 的落地 |
|---|---|---|
| **尾斜杠** | `LIKE '/1/5%'` 会误匹配 `/1/50/`（**跨部门越权**） | 路径**必须**以 `/` 结尾；前缀拼接由 `RequirementHierarchyPolicy` 在 Java 里强制，**不在 SQL 里拼**（可单测） |
| **`varchar_pattern_ops`** | 默认操作符类下 `LIKE 'prefix%'` 用不上 btree 索引，**不报错只是慢** | `idx_requirement_path (tenant_id, path varchar_pattern_ops)` |

**但 M07 的路径比 M02/M06 多一个语义**：M06 的 `department_path` 是**快照**
（员工调离后要刷新），而 M07 的 `path` 是**自身结构**（移动时**必须**更新，不是「可选刷新」）。

#### 4.2.3 移动时的环检测（**必须在领域层强制，不能靠调用方自觉**）

```text
移动需求 45 到新父 78：
  ① newParentId == selfId                    → 拒绝（不能成为自己的父）
  ② newParent.path 以 self.path 为前缀        → 拒绝（新父在自己的子树里，会形成环）
     例：self.path = '/12/45/'，newParent.path = '/12/45/78/'
         → '/12/45/78/'.startsWith('/12/45/') = true → 拒绝 ✅
     反例：newParent.path = '/12/450/'（编号相邻的兄弟）
         → '/12/450/'.startsWith('/12/45/') = false → 放行 ✅
         ← **这正是尾斜杠必须存在的原因**：没有尾斜杠时 '/12/450/' 会误判为环，
           把一个合法的移动拒绝掉（方向是「过严」，但会表现为「莫名其妙的报错」）
  ③ newDepth = newParent.depth + 1 > 2        → 拒绝（超过树深上限）
  ④ 移动后所有后代的 depth 都要重算           → 见下
```

**环检测的判定只有一处实现**：`RequirementHierarchyPolicy.canMove(requirement, newParent)`，
返回 `boolean` + 失败原因（不抛异常），由命令服务翻译成 `REQUIREMENT_HIERARCHY_CYCLE`（409）。

> **为什么用字符串前缀判断而不是递归 CTE**：① 纯函数、可单测、无 IO；
> ② 与 M02/M06 的既有做法一致；③ 递归 CTE 需要 `WITH RECURSIVE`，
> 而 MyBatis-Flex 对递归 CTE 的支持需要手写 SQL（M06 已确立「可见性过滤进 SQL」
> 但也确立了「领域规则留在 Java」——环检测属于**领域规则**）。

#### 4.2.4 移动后的子树批量更新（**本稿最需要评审的一处**）

```sql
-- 移动需求 45（path '/12/45/'）到需求 78 下（newPath '/12/7/78/45/'）
-- 同一事务内两步：
-- ① 改自己
UPDATE project.requirement
   SET parent_id = 78, path = '/12/7/78/45/', depth = 3   -- 深度校验已在领域层做过
 WHERE tenant_id = ? AND id = 45;

-- ② 改所有后代（前缀替换）
UPDATE project.requirement
   SET path  = '/12/7/78/45/' || substring(path FROM length('/12/45/') + 1),
       depth = depth + :depthDelta
 WHERE tenant_id = ?
   AND path LIKE '/12/45/%'          -- ← 带尾斜杠，不误伤 '/12/450/'
   AND id <> 45;
```

| 项 | 说明 |
|---|---|
| **为什么在同一事务** | 路径是**查询依据**。若异步更新，中间窗口里「查子需求」会返回错误结果（有的用新前缀、有的用旧前缀），且**不报错** |
| **代价** | 移动一个后代很多的需求会锁多行。3 层树 + 单项目数百需求 → 单次最多几百行，可接受 |
| **与 M02 部门移动的差异** | M02 的部门移动走**事件 + 异步刷新**（`DepartmentMovedEvent` → M06 的 `refreshDepartmentPathByPrefix`），因为部门路径是**跨模块快照**，且部门移动是低频运维动作。**M07 的路径是本模块自身的结构，必须同步** |
| **备选方案** | 不用物化路径，只用 `parent_id` + 递归 CTE 查子树。**优点**：移动只改一行。**缺点**：子树查询要递归、环检测要递归（或额外维护）、与 M02/M06 的既有做法不一致 |

**记为决策 D4（物化路径 vs 递归 CTE），需评审**。本稿选物化路径。

#### 4.2.5 子需求可见性是否随父（**结论：随，但不是「额外规则」，而是「同一项目的必然结果」**）

```text
不变式：子需求的 project_id 必须等于父需求的 project_id
  （父无项目时子也无项目；父有项目时子必须同项目）
```

**因为 `project_id` 相同，而可见性只取决于 `project_id`（§4.1），
所以「父可见 ⇔ 子可见」自动成立——不需要任何额外规则。**

| 场景 | 结论 | 说明 |
|---|---|---|
| 父在项目 A，子在项目 A | 可见性必然一致 | 由不变式保证 |
| 父无项目（草稿），子无项目 | 可见性 = 创建者 + 负责人 | 两者都按「我提的/我负责的」判定 |
| 父在项目 A，试图把子移到项目 B | **拒绝** | 违反不变式（子必须与父同项目）。**跨项目移动 = 先解除父子关系再移动** |
| 父被取消（`CANCELLED`），子 | **不级联**（§4.3.5） | 状态不级联，可见性仍一致 |

**「不变式写在库层还是应用层」**：库层**无法**表达（CHECK 看不到另一行）。
应用层在**同一事务内**校验（`RequirementHierarchyPolicy.requireSameProject(parent, child)`）。
**这与 M06 的「至少一个负责人」同一处境**（`03-database-design.md` §3.5），
是关系模型的真实限制，不是设计遗漏。

> **一个容易被忽略的推论**：因为子需求与父同项目，
> 「按 `path` 前缀查子树」的结果**天然在同一个可见性范围内**。
> 若将来允许跨项目挂父子（例如「把 A 项目的需求挂到 B 项目的史诗下」），
> 那么子树查询就必须**叠加可见性过滤**，否则会泄露。**本稿禁止跨项目父子**，
> 正是为了消除这个隐患。记为决策 D5。

---

### 4.3 决策 D6：需求的状态机（**先校验状态，再产生副作用**）

#### 4.3.1 八个状态与流转图

§17 定义了 8 个状态，本稿的流转：

```text
                  submit                start-review
   DRAFT ──────────────▶ SUBMITTED ──────────────▶ REVIEWING
                            │  │                     │  │
                            │  │  approve            │  │  approve
                            │  └──────────┐          │  │
                            │  reject     ▼          │  ▼
                            └────────▶ APPROVED ◀────┘
                                 │   ▲
                    start        │   │  reopen（二次确认）
                                 ▼   │
                           IN_PROGRESS
                                 │   ▲
                    complete     │   │  reopen（二次确认）
                                 ▼   │
                                DONE

   REJECTED ──resubmit──▶ SUBMITTED

   DRAFT / SUBMITTED / REVIEWING / REJECTED / APPROVED / IN_PROGRESS
        └──────────────cancel（二次确认）──────────────▶ CANCELLED（终态）
```

#### 4.3.2 完整流转表（**这是唯一可信来源，实现与测试都对照它**）

| # | 从 | 到 | 动作 | 权限点 | 项目角色 | 二次确认 |
|---|---|---|---|---|---|---|
| 1 | `DRAFT` | `SUBMITTED` | `submit` | `requirement:submit` | ≥ `MEMBER` | — |
| 2 | `SUBMITTED` | `REVIEWING` | `start-review` | `requirement:review` | ≥ `MEMBER` | — |
| 3 | `SUBMITTED` | `APPROVED` | `approve` | `requirement:approve` | ≥ `MEMBER` | — |
| 4 | `SUBMITTED` | `REJECTED` | `reject` | `requirement:reject` | ≥ `MEMBER` | — |
| 5 | `REVIEWING` | `APPROVED` | `approve` | `requirement:approve` | ≥ `MEMBER` | — |
| 6 | `REVIEWING` | `REJECTED` | `reject` | `requirement:reject` | ≥ `MEMBER` | — |
| 7 | `REJECTED` | `SUBMITTED` | `resubmit` | `requirement:submit` | ≥ `MEMBER` | — |
| 8 | `APPROVED` | `IN_PROGRESS` | `start` | `requirement:update` | ≥ `MEMBER` | — |
| 9 | `IN_PROGRESS` | `DONE` | `complete` | `requirement:update` | ≥ `MEMBER` | — |
| 10 | `DONE` | `IN_PROGRESS` | `reopen` | `requirement:update` | ≥ `MEMBER` | ✅ |
| 11 | 除 `DONE`/`CANCELLED` 外的六态 | `CANCELLED` | `cancel` | `requirement:cancel` | ≥ `MEMBER` | ✅ |

**表中没有的组合一律拒绝**（`REQUIREMENT_STATUS_TRANSITION_INVALID`，409）。

#### 4.3.3 「是否允许跳步」——**不允许，但有两条刻意的例外**

| 组合 | 是否算跳步 | 本稿 |
|---|---|---|
| `DRAFT → APPROVED` | 跳过 `SUBMITTED` | ❌ **拒绝** |
| `DRAFT → IN_PROGRESS` | 跳过三个阶段 | ❌ **拒绝** |
| `DRAFT → DONE` | 同上 | ❌ **拒绝** |
| `SUBMITTED → APPROVED` | 跳过 `REVIEWING` | ✅ **允许**（例外一） |
| `SUBMITTED → REJECTED` | 跳过 `REVIEWING` | ✅ **允许**（例外二） |
| `APPROVED → DONE` | 跳过 `IN_PROGRESS` | ❌ **拒绝** |
| `CANCELLED → 任何` | 终态复活 | ❌ **拒绝**（`CANCELLED` 是终态，不可逆） |
| `DONE → CANCELLED` | 完成后再取消 | ❌ **拒绝**（已完成的成果不应被抹掉；若确实作废，用 `reopen` 回 `IN_PROGRESS` 再取消） |

**为什么允许 `SUBMITTED → APPROVED` 跳过 `REVIEWING`**：

| 论点 | 内容 |
|---|---|
| 语义 | `REVIEWING` 表达的是「**评审人已接单，正在看**」——它是一个**过程状态**，不是一个**必经过的关卡** |
| 现实 | 小团队里「提交即批准」是常态。强制经过 `REVIEWING` 会产生大量「瞬间穿过」的中间态记录，让变更记录噪音化 |
| 一致性 | 这与 M05 的教训**不冲突**：M05 的问题是「**跳步能让『没校验就删了』生效**」（先删后判）。这里是「跳过一个过程状态」，**所有校验（四眼原则、驳回理由必填）仍然执行** |

> **关键区别**：M05 的跳步是「绕过校验」，M07 的例外是「合并两个相邻的合法状态」。
> 两者的分界线是：**跳步后是否还有未执行的校验**。本稿的例外不绕过任何校验。

#### 4.3.4 谁能流转（**四眼原则，本模块最重要的内控规则**）

```text
规则：需求创建者不能批准 / 驳回自己创建的需求。
     即 approve / reject 动作要求：actor.employeeId ≠ requirement.createdByEmployeeId
```

| 项 | 内容 |
|---|---|
| 理由 | 需求评审的全部意义是「**别人看过**」。若创建者能自批，评审环节就退化为一个形式化的点击 |
| 与「治理者」的关系 | 治理者（`ALL` 数据范围）**也受这条约束**。治理者能接管「无人负责的项目」，但**不能替别人自批需求**——后者不是「死锁恢复」，而是「内控绕过」 |
| 唯一例外 | 需求创建者**已离职**（`INACTIVE`）且无人可批时，**治理者可代批**，但必须：① 二次确认；② 审计 `highRisk = true`；③ `detail.asRole = "GOVERNOR"` |
| 创建者的标识 | `created_by_employee_id`（**不是** `created_by` 账号字符串）。理由：M06 的成员锚定员工，M07 的负责人也锚定员工（`owner_employee_id`），内控比对应统一在**员工**这个标识空间 |
| `start-review` / `submit` 是否受限 | ❌ 不受限。提交与开始评审不是「批准」，创建者可以自己做 |

**`created_by_employee_id` 为什么必须单独存**：

| 若只用 `created_by`（账号字符串） | 后果 |
|---|---|
| 内控比对要拿 `created_by` 与「当前操作人的员工 id」比 | 两者是**不同标识空间**（账号 vs 员工）。M06 已查证 `created_by` 是「用户数字主键的字符串」，而 `owner_employee_id` 是员工主键——**比对会永不相等或错误相等** |
| 员工换过账号 | 比对失效 |

> 这是 M06 踩过的「`user_id` 可空 + 标识空间」问题的**同构问题**（M06 `03-database-design.md` §3.4）。
> 本稿的解法是**两个标识都存**：`created_by`（审计用，字符串）+ `created_by_employee_id`（内控用，`bigint` 可空）。
> `created_by_employee_id` 可空的原因：创建者可能没有员工档案（平台管理员代建）。此时内控规则**放行**
> （因为无法判定「他是不是创建者」），但审计里记 `highRisk = true`。
>
> ⚠️ **可空只有这一个原因（2026-10-28 补）**：**「M02 不可用」不是可空的原因**。
> 实现曾用读路径的 `currentEmployeeId()` 取创建者标识，M02 运行期故障时它降级为空 →
> `created_by_employee_id` 写成 `null` 而**创建照常成功**，于是
> `RequirementReviewPolicy` 对该需求**永久放行**四眼原则——一次几秒的依赖抖动会留下
> 一条**永远可以自批**的需求，且无任何报错。
> 现在的做法：创建走写路径的 `requireCurrentEmployeeId()`，M02 **抛出**时返回
> `REQUIREMENT_ORGANIZATION_UNAVAILABLE`（503）；门面**返回空**（确实没有员工档案）仍照常创建。
> 判据与第八十九轮一致：**只有抛出才算模块不可用**。

**记为决策 D7，需评审**。

#### 4.3.5 状态变更**不级联**（父子之间的状态关系）

| 场景 | 本稿 | 理由 |
|---|---|---|
| 父需求 `CANCELLED`，子需求仍是 `IN_PROGRESS` | **允许**（不级联） | 级联取消会**静默改掉别人正在做的事**。需求树是「范围分解」，不是「执行单元」 |
| 父需求 `DONE`，子需求未完成 | **拒绝**（`REQUIREMENT_CHILDREN_NOT_DONE`，409） | 「父做完了但子没做完」在语义上矛盾。**这是唯一的状态级联约束，方向是「不允许完成」而不是「强制完成」** |
| 父需求 `APPROVED`，子需求还在 `DRAFT` | **允许** | 批准父需求时子需求尚未拆解完是正常的 |
| 关闭（`CANCELLED`）一个有未关闭子需求的父 | **要求二次确认 + `cascadeCancel: true`** | 显式让操作者知道「这会留下未取消的子需求」。若传 `cascadeCancel: true`，则**同事务内**把未终态的子需求一并 `CANCELLED`（**并逐条写变更记录与审计**） |

**「父 DONE 要求子全 DONE」为什么不用库层约束**：与「至少一个负责人」同理（§4.2.5），
CHECK 看不到其它行。应用层在**同一事务内**判定，且判定要在**状态变更之前**（§4.3.6）。

#### 4.3.6 「先校验状态，再产生副作用」——**M05 教训的直接落地**

M05 的 `02-domain-model.md` 原文（不变式 3）：

> **不允许跳步**（`PENDING` 直接到 `DETACHED` 被拒绝）——跳步意味着「没校验就删了」
> **「先校验再删」必须由状态机强制，而不是靠操作顺序的约定**

**M07 的具体风险点**（这些是「如果写错就会静默生效」的地方）：

| 动作 | 若先做副作用会怎样 |
|---|---|
| `cancel` + `cascadeCancel` | 先级联取消子需求，再校验「父是否可取消」→ 父校验失败时**子需求已经被改了**（若事务边界写错或用了 `REQUIRES_NEW`） |
| `complete` | 先改状态为 `DONE`，再检查子需求 → 检查失败抛异常，若异常被吞掉（例如在 `@ApplicationModuleListener` 里），状态已落库 |
| `approve` | 先写变更记录 + 发事件，再做四眼校验 → 校验失败时变更记录已经追加 |
| `submit` | 先校验「负责人必填」，若顺序反了会先改状态 |

**强制结构（写进实现约束）**：

```text
命令服务的执行顺序（不可调换）：
  ① 加载聚合 + 可见性判定        不可见 → 404 REQUIREMENT_NOT_FOUND
  ② 加载关联聚合（父需求 / 子需求）不存在 → 404 / 409
  ③ **状态机校验**                非法流转 → 409 REQUIREMENT_STATUS_TRANSITION_INVALID
  ④ **其它不变式校验**            四眼原则 / 子需求未完成 / 树深 / 环检测 → 409
  ⑤ 执行变更（改聚合字段）
  ⑥ 持久化（乐观锁 version）      0 行 → 409 REQUIREMENT_CONCURRENT_MODIFICATION
  ⑦ 发布领域事件（AFTER_COMMIT）
  ⑧ 写审计（CommandSupport.audit，**持久化之后**）
```

**双重保险（领域层也要校验）**：

```java
// 领域层的方法自己先校验，再改字段（不依赖应用层记得调用 Policy）
public void transitionTo(RequirementStatus target) {
    this.status.requireTransitionTo(target);   // ← 内部抛 REQUIREMENT_STATUS_TRANSITION_INVALID
    this.status = target;                      // ← 校验通过才改
}
```

| 为什么两层都要 | 说明 |
|---|---|
| 应用层的 Policy 调用 | 给出**明确的失败原因**（用于错误码与响应 message） |
| 领域层的自校验 | 防止**新增的命令服务忘记调用 Policy**。领域对象是最后一道防线，它自己不允许进入非法状态 |

> **AGENTS.md 的纪律在这里的具体含义**：状态机是「唯一可信实现」，
> 它必须**住在领域层**（`RequirementStatus` 值对象 + `RequirementStatusPolicy` 领域服务），
> 而不是散落在各命令服务里。任何「命令服务里写 `if (status == DRAFT && target == APPROVED) throw`」
> 的代码都是设计走偏。

**记为决策 D8（状态机位置与副作用顺序），需评审**。

---

### 4.4 决策 D9：需求模板与附件（**两处主动收缩**）

#### 4.4.1 需求模板

§17 有「需求模板」。本稿的实现**不建独立表结构**，只存**默认值组合**：

```sql
-- 完整 DDL 见 03-database-design.md §7
CREATE TABLE project.requirement_template (
    id                  bigserial,
    tenant_id           bigint NOT NULL,
    project_id          bigint,              -- 可空：租户级模板（全租户可用）
    name                varchar(128) NOT NULL,
    default_type        varchar(16),         -- EPIC / STORY / SUBTASK
    default_priority    varchar(32),         -- M04 PRIORITY 字典的 item code
    default_owner_employee_id bigint,
    default_due_offset_days   int,           -- 相对创建日的偏移（不是绝对日期）
    default_custom_fields     jsonb,         -- {定义id: 值}
    ...
);
```

| 项 | 本稿选择 | 备选 | 理由 |
|---|---|---|---|
| 模板内容 | **默认值组合**（类型 / 优先级 / 负责人 / 截止偏移 / 自定义字段默认值） | 模板含正文结构（如「用户故事格式」的 Markdown 骨架） | 正文结构是**内容规范**，属知识库范畴（实施文档未规划文档模块，M06 已查证）。默认值组合是**数据结构**，M07 能表达 |
| 模板作用域 | 项目级（`project_id` 非空）+ 租户级（`project_id` 为空） | 只做项目级 | 租户级模板让「全公司统一的提需求格式」可表达，成本只是多一个可空列 |
| 从模板创建 | `POST /requirements` 带 `templateId`，后端把默认值**合并**进请求（请求显式给的字段优先） | 前端拉模板后自己拼请求 | 后端合并才能保证「模板里的自定义字段默认值」也被应用（前端不知道自定义字段的校验规则） |

**「请求显式给的字段优先」的判定**：靠**字段是否为 `null`**，而不是「是否有值」。
即请求里 `"priority": null` 表示「我要显式设为空」，而**不传** `priority` 表示「用模板默认值」。
**这两者在 Java 的 `record` 里无法区分**（都是 `null`）→ 因此请求 DTO **必须用 `Optional` 包装**
或**用独立的 `CreateRequirementFromTemplateRequest`**。
本稿选**后者**（独立 DTO，字段名带 `override` 语义），因为 `Optional` 在 JSON 反序列化里容易踩坑。

#### 4.4.2 附件（**只存元数据，不存文件**）

§17 有「附件」。M19 Storage 未交付，因此本稿**只存附件元数据 + 外部对象键**：

| 存什么 | 不存什么 |
|---|---|
| 文件名、大小、MIME 类型、上传者、上传时间、`storage_key`（外部对象存储的键） | **文件内容本身**、预签名 URL、访问凭据 |

```sql
CREATE TABLE project.requirement_attachment (
    id            bigserial     PRIMARY KEY,
    tenant_id     bigint        NOT NULL,
    requirement_id bigint       NOT NULL,
    file_name     varchar(256)  NOT NULL,
    file_size     bigint        NOT NULL,
    content_type  varchar(128),
    storage_key   varchar(512)  NOT NULL,   -- 外部对象键，**不是 URL**
    upload_status varchar(16)   NOT NULL DEFAULT 'PENDING',  -- PENDING / READY / FAILED
    created_at    timestamptz   NOT NULL DEFAULT now(),
    created_by    varchar(64),
    ...
    -- 大小上限（由配置项控制，库层兜底 100MB）
    CONSTRAINT ck_requirement_attachment_size
        CHECK (file_size > 0 AND file_size <= 104857600),
    -- 文件名不允许路径分隔符（防路径穿越）
    CONSTRAINT ck_requirement_attachment_name_no_path
        CHECK (file_name !~ '[/\\]' AND file_name !~ '\.\.'),
    -- storage_key 只允许安全的字符集（**不允许是 URL**：含 :// 的一律拒绝）
    CONSTRAINT ck_requirement_attachment_key_format
        CHECK (storage_key ~ '^[A-Za-z0-9][A-Za-z0-9/_.-]{0,510}$')
);
```

**为什么 `storage_key` 不允许是 URL**：

| 理由 | 说明 |
|---|---|
| 凭据泄漏 | 预签名 URL 带签名，写进库就等于**把访问凭据持久化**（§57） |
| 可伪造 | 若存的是完整 URL，攻击者可以通过改库把附件指向任意外部地址（SSRF 的变体） |
| 与 M06 的 `project_doc_link.url` 的区别 | 文档链接**就是**一个外部 URL（用户提供的参考链接），所以 M06 用 `CHECK (url ~* '^https?://')` **要求**它是 URL。附件的 `storage_key` 是**对象存储内部键**，不是 URL。**同一个「URL 字段」，两个模块的约束方向相反——这是有意的** |

**`upload_status` 的存在理由**：第一阶段的上传流程是「前端直传对象存储 → 回调 M07 登记元数据」。
`PENDING` 表示「元数据已登记，但对象可能还没上传完」。**M07 不校验对象是否存在**
（那需要 M19），因此**列表页对 `PENDING` 的附件显示「处理中」而不是「可下载」**。

> **诚实标注**：`storage_key` 的生成规则、上传流程、以及 M19 交付后的对接方式，
> **本阶段未定义**。本稿只保证「元数据可登记、可查询、可删除」。
> 记为决策 D10，需评审确认「附件是否应该整体推迟到 M19 交付后」。

---

### 4.5 决策 D11：跨模块依赖与降级（**模块可关闭是架构基线**）

#### 4.5.1 一个必须先承认的既有约束：需求接口上企业上下文恒为 0

M03 的企业上下文来自**按 URL 正则匹配**的拦截器（与 M06 完全同一处代码）：

```java
private static final Pattern ORGANIZATION_PATH =
        Pattern.compile("^/api/v1/organizations/(\\d+)(/|$)");
```

`/api/v1/requirements/**` 与 `/api/v1/projects/**` **都不匹配**，因此：

```text
需求接口上的 OrganizationContext.get() 恒为 0
   → PermissionCheckerImpl.hasPermission 用 organizationId = 0 解析有效权限
      → UserRole.effectiveIn(tenantId, 0) 对 ORGANIZATION 作用域的角色返回 false
         → 企业级角色（ORG_OWNER / ORG_ADMIN / ORG_MEMBER）不参与需求接口的权限判定
   → IamQueryFacade.resolveDataScope(tenantId, userId, 0) 也只合并租户级分配
```

| 后果 | 说明 |
|---|---|
| `requirement:*` 权限点**只对平台级与租户级角色生效** | 给 `ORG_*` 授予 `requirement:*` 是**无效授予**——配了也进不去，**而且不报错** |
| 数据范围的解析基准是「租户级分配」 | 想实现「某企业的人只看本企业需求」，正确做法是**租户级角色 + `ORGANIZATION` 数据范围** |

**M07 与 M06 在这一处完全同构**（同一个拦截器、同一个后果、同一套推荐配置）。
**记为决策 D12**，并在 §12 要求 M03 文档**一次写清两个模块**。

#### 4.5.2 允许的依赖

```
Nexora_Requirement
   ├── Nexora_Core                     （上下文、权限端口、审计端口、模块守卫、统一响应与异常）
   ├── Nexora_Project    (M06) api     （项目存在性/可写性/项目角色、**可见项目范围**）
   ├── Nexora_Organization (M02) api   （员工在职、部门路径、员工姓名）
   ├── Nexora_IAM        (M03) api     （用户快照、有效权限；**数据范围快照不直接消费**，见 §4.1.3）
   └── Nexora_System     (M04) api     （自定义字段读写、字典、配置、Feature Flag）
```

| 依赖 | 用途 | 合法性 |
|---|---|---|
| `Nexora_Core` | `TenantContext` / `PermissionChecker` / `RequiresPermission` / `CommandSupport` / `AuditEventPublisher` / `ModuleGuardInterceptor` / `ModuleRegistry` / `Result` / `PageSlice` / `Degradation` / `NexoraError` | §4.2 Public API |
| M06 `project.api` | `ProjectQueryFacade`（项目存在性 / 可写 / 项目角色）、**`ProjectVisibilityFacade`（新增，§4.1.3）** | §4.2 Public API。M06 先交付，依赖方向与 §47 的开发顺序一致 |
| M02 `organization.api` | `OrganizationQueryFacade.findEmployee`（在职、主部门）、`DepartmentSnapshot.path`（部门路径，用于**展示**需求负责人的部门，**不用于可见性**） | §4.2 Public API |
| M03 `iam.api` | `IamQueryFacade.findUser`（显示名）、`effectivePermissions`（**可选**，用于详情页按钮级渲染） | §4.2 Public API。**M07 不调 `resolveDataScope`**——数据范围解析已由 M06 的 `ProjectVisibilityFacade` 封装（§4.1.5） |
| M04 `system.api` | `CustomFieldFacade`（定义与取值）、`CustomFieldWriteFacade`（写入）、`DictionaryFacade`（优先级）、`SystemConfigFacade`（需求配置项）、`FeatureFlagFacade` | §4.2 Public API |

#### 4.5.3 明确禁止

| 禁止 | 原因 |
|---|---|
| 依赖 M08 / M09 / M10–M23 | **依赖方向必须是「任务依赖需求」**，反过来会让 M07 的交付被未交付模块阻塞（§1） |
| 依赖 M05 | 审计走端口（`CommandSupport.audit`），**不需要编译期依赖 M05**。依赖它会让「M05 出问题时需求模块不可用」，而 M05 出问题时恰恰最需要继续记录 |
| **M07 自行调 `IamQueryFacade.resolveDataScope` 并拼可见性条件** | 技术上做不到 `DEPARTMENT` 维度（§4.1.1），且会造成两套可见性真相 |
| M07 的 SQL 引用 `project.*` 表 | 跨模块读表（§4.2）。唯一例外是**同 schema 不构成豁免**——`project` schema 被 M06–M09 共用，但**表的所有权仍在模块**（`V1__init_schemas.sql` 的注释「模块自持数据库对象，禁止跨模块直接修改他方表」） |
| 被其它模块引用 Entity / Mapper | 只能通过 `com.nexora.requirement.api` 或 HTTP |
| 其它模块直接写需求表 | 唯一写入口是本模块的命令服务 |

#### 4.5.4 降级策略（**逐依赖给出「对方不可用时怎么办」**）

「不可用」的三类（沿用 M06 的定义）：

| 类别 | 含义 | 判定方式 |
|---|---|---|
| **① 模块被禁用** | `nexora.modules.<name>.enabled=false` | M00 `ModuleRegistry.isEnabled(name)` |
| **② Facade Bean 不存在** | 对方模块未装配（裁剪部署 / 启动失败） | `ObjectProvider.getIfAvailable()` 返回 null |
| **③ 运行期调用失败** | 对方 Facade 抛异常 / 超时 | try-catch |

| 依赖 | ① 禁用 | ② Bean 不存在 | ③ 调用失败 |
|---|---|---|---|
| **M06** | 对方的**写**被拒，但 Facade **是读**、不受守卫影响 → 正常 | **M07 必须能启动**：用 `ObjectProvider` 注入；缺失时进入「无项目模式」 | **写操作拒绝**（`REQUIREMENT_PROJECT_UNAVAILABLE`，503）：拿不到项目归属就不能建/改需求。**读操作降级**：`visibleProjects` 拿不到 → **返回空列表 + degradations**（不是全部！见下） |
| **M02** | 同上 | 员工姓名显示为 `#<id>`；**部门路径拿不到时不影响可见性**（可见性不依赖它，§4.5.2） | 读降级显示；写：`owner_employee_id` 的**在职校验**跳过（记 WARN），因为「M02 挂了」不该阻止「改需求标题」 |
| **M03** | 同上（`PermissionChecker` 端口实现在 M03，禁用不等于卸载 Bean） | 权限判定端口缺失 → **拒绝所有需要权限的操作**（`UNAUTHORIZED`） | 同上，**失败方向必须指向最小可见范围** |
| **M04** | 同上 | 自定义字段/字典/配置**全部降级为「无」**：详情页不渲染自定义字段区、优先级显示原始 code、配置读默认值 | 同②；**不阻断需求本身的读写**（自定义字段是增强，不是核心）。**例外**：写自定义字段取值时若 M04 不可用 → **拒绝**（不能假装写成功） |

**两条硬规则（与 M06 完全一致）**：

1. **降级方向永远指向「更严 / 更少」，不指向「更宽」**。
2. **降级必须可见**：任何进入降级模式的接口都在响应里带 `degradations`，并记 WARN 日志 + 指标。

**M06 不可用时的读降级为什么是「空列表」而不是「全部」**：

```text
若 M06 不可用 → 拿不到可见项目集合
   → 「当作全部可见」会变成：任何登录用户都能看到全租户的需求 ← **静默越权**
   → 「当作空」会变成：需求列表为空 ← 用户会以为「系统没有需求」，但**不会泄露数据**
```

**「空列表」的可用性问题由 `degradations` 解决**：响应里带
`Degradation.of("project", "可见范围不可用", "需求列表已暂停，请稍后重试或联系管理员")`，
前端显示提示条。**这比静默越权好得多**。

**M07 自己的禁用语义**（沿用 M01–M06 已确立的口径）：

| 操作 | 模块禁用后 |
|---|---|
| 写（创建/更新/提交/评审/批准/驳回/取消/评论/附件/自定义字段/模板） | 拒绝 → `MODULE_DISABLED` |
| 读（列表/详情/评论/附件/变更记录/模板） | **放行**（与 M05/M06 同理：查不了自己的需求比模块被禁用更糟；且读放行才能查清「为什么写不进去」） |

---

### 4.6 决策 D13：需求变更记录（**追加式流水，不是审计的替代品**）

#### 4.6.1 需求变更记录与审计的区别（**两者都要，不能只做一样**）

| 维度 | 需求变更记录（`requirement_change_log`） | 审计（M05，走 `CommandSupport.audit`） |
|---|---|---|
| **面向谁** | **业务用户**（在需求详情页的「历史」标签里看） | **安全与合规**（平台管理员 / 租户管理员在审计页看） |
| **粒度** | **字段级**（「优先级 中 → 高」「负责人 张三 → 李四」） | **动作级**（「某人更新了需求 R-123」） |
| **可见性** | **受需求可见性约束**（看不见的需求，历史也看不见） | **不受业务可见性约束**（审计是独立的数据范围模型，M05 已有自己的规则） |
| **可变性** | 追加式，**不修改不删除** | 追加式，不可变 |
| **保留期** | 随需求生命周期（需求归档后仍保留） | 按 M05 的保留策略（可归档到 `audit` schema） |
| **包含内容** | 字段名、旧值、新值、操作人、时间 | 动作、资源类型、资源 id、高危标记、操作人、时间 |

**为什么不能只做变更记录**：变更记录**只记业务字段的变化**，
不记「谁提交了」「谁批准了」「谁取消了」这类**状态动作**（虽然状态也是字段，但动作语义丢失）。
且变更记录受可见性约束，**看不见需求的人也能看到变更记录**——那不是审计。

**为什么不能只做审计**：审计的 `detail` 是字符串（M05 的 `CommandSupport.audit(...)` 签名如此），
前端要渲染成「优先级 中 → 高」的对比视图，需要**结构化**的旧值/新值。
把 JSON 塞进审计的 `detail` 会让 M05 的脱敏逻辑失效（M05 的脱敏只认**键值形态**，
认不出「一段看起来正常的 JSON」——M06 已就此立过规矩）。

#### 4.6.2 表结构要点

```sql
CREATE TABLE project.requirement_change_log (
    id              bigserial    PRIMARY KEY,
    tenant_id       bigint       NOT NULL,
    requirement_id  bigint       NOT NULL,
    change_type     varchar(16)  NOT NULL,   -- FIELD / STATUS / HIERARCHY / LINK
    field_name      varchar(64),             -- change_type = FIELD 时必填
    old_value       varchar(512),            -- 不存自定义字段的值（见下）
    new_value       varchar(512),
    operator_id     varchar(64)  NOT NULL,   -- 账号标识（与 created_by 同空间）
    operator_employee_id bigint,             -- 员工标识（可为空）
    as_role         varchar(16)  NOT NULL,   -- OWNER / MEMBER / GOVERNOR（治理者，§4.7）
    changed_at      timestamptz  NOT NULL DEFAULT now(),

    CONSTRAINT fk_requirement_change_log_requirement
        FOREIGN KEY (requirement_id) REFERENCES project.requirement (id) ON DELETE CASCADE,
    CONSTRAINT ck_requirement_change_log_type
        CHECK (change_type IN ('FIELD', 'STATUS', 'HIERARCHY', 'LINK')),
    CONSTRAINT ck_requirement_change_log_field
        CHECK ((change_type = 'FIELD') = (field_name IS NOT NULL)),
    CONSTRAINT ck_requirement_change_log_as_role
        CHECK (as_role IN ('OWNER', 'MEMBER', 'VIEWER', 'GOVERNOR', 'SYSTEM'))
);

CREATE INDEX idx_requirement_change_log_req
    ON project.requirement_change_log (tenant_id, requirement_id, changed_at DESC);
```

**`old_value` / `new_value` 的禁令**：

| 可以写 | 不可以写 |
|---|---|
| 状态名、优先级 code、负责人员工 id、截止日期、标题 | **自定义字段的值**、**需求正文（`description`）**、附件内容、任何凭据 |

> **为什么正文不进变更记录**：正文可能几千字，写进 `varchar(512)` 会被截断
> （截断后的「旧值」比没有更误导）。正文的变更只记 `change_type = FIELD, field_name = 'description'`
> 与 `old_value = NULL, new_value = NULL`——即**「正文变了」这个事实**，不记内容。
> **为什么自定义字段的值不进**：与 M06 的审计禁令同一理由——自定义字段由租户自由定义，
> `text` 类型可以放任何东西，而脱敏只认键值形态。**只记「改了哪几个字段」。**

#### 4.6.3 变更记录的写入时机（**与审计同一处，避免两套实现**）

```text
命令服务：
  ⑤ 执行变更（改聚合）  ← 聚合内部**记录**本次变更（返回 ChangeSet）
  ⑥ 持久化（乐观锁）
  ⑦ 发事件
  ⑧ 写审计（CommandSupport.audit）
  ⑨ 写变更记录（RequirementChangeLogRepository.append(changeSet)）
```

| 项 | 说明 |
|---|---|
| **谁产生 ChangeSet** | **聚合自己**（`Requirement.updateBasicInfo(...)` 返回 `ChangeSet`），而不是命令服务对比新旧对象 | 理由：命令服务对比新旧对象需要**再查一次旧值**，两次读之间可能被改（且容易漏字段）。聚合内部知道「哪个 setter 被调了」 |
| **为什么在 ⑧ 之后** | 审计与变更记录都是**追加式**的，顺序不影响正确性；但**都在持久化之后**保证「事务回滚时不会留下记录」 |
| **在同一事务内** | 变更记录与需求在**同一事务**（否则「需求改了但历史没记」） |
| **批量操作** | 一个命令改 N 条需求（如批量改优先级）→ 产生 N 组 ChangeSet，逐条 append（**不做批量 SQL**，因为要按 `requirement_id` 分别写） |

**记为决策 D14（变更记录是否独立表 + 与审计的分工），需评审**。

---

### 4.7 决策 D15：治理者规则在 M07 的适用（**继承 M06，但有一处例外**）

M06 引入了治理者规则（M06 的决策 D78）：**数据范围为 `ALL` 的用户在项目内等同 `OWNER`**，
用于解开两处死锁（看得见改不了 / 唯一负责人离职后项目冻结）。

**M07 继承这条规则**（否则会有同构的死锁）：

```text
死锁（M07 版本）：
  租户管理员（TENANT_ADMIN，数据范围 ALL，权限 requirement:* 全有）
    想批准一条别人提的需求 R-123
      ① requirement:approve ✅
      ② 可见性：visibleProjects.unrestricted = true → 看得见 ✅
      ③ 状态 SUBMITTED，可批准 ✅
      ④ 四眼原则：创建者不是他 ✅
      ⑤ 项目角色：他不是项目成员 → 若要求 ≥ MEMBER 则 ❌ 403
         → 想加自己为成员？那是 M06 的操作，且同样要求 ≥ OWNER
            → **无路可走**
```

**M07 的治理者判定**：与 M06 完全一致 —— `ProjectVisibilityFacade.visibleProjects(...).unrestricted() == true`
即视为「在所有项目上拥有 `OWNER`」。

| 项 | 内容 |
|---|---|
| 判定输入 | `RequirementAccessContext(ProjectRole actualRole, boolean governor)` |
| 判定方法 | `canActAs(required)` = `governor \|\| actualRole.atLeast(required)` |
| **唯一例外** | **治理者不能批准/驳回自己创建的需求**（§4.3.4 的四眼原则）——这条**不受治理者豁免**，因为它是**内控**而不是**权限** |
| 治理者的第二个例外 | 治理者代批「创建者已离职」的需求时，**必须二次确认 + `highRisk = true` 审计**（§4.3.4 的唯一例外） |
| 审计 | `detail.asRole = "GOVERNOR"`；治理者执行写操作记 **WARN** 日志 + 指标 `requirement.governor.write` |
| 变更记录 | `as_role = 'GOVERNOR'` |

**为什么治理者不豁免四眼原则（这是一个容易搞反的地方）**：

| 说法 | 正确表述 |
|---|---|
| ❌ 「治理者等同 OWNER，所以能做 OWNER 能做的一切」 | ✅ 「治理者等同 OWNER **在权限维度上**。四眼原则是**内控规则**，不是权限规则——它约束的是『这个人不能批自己提的东西』，与他的角色无关」 |
| 若豁免会怎样 | 租户管理员可以自提自批，评审环节彻底失效。而 M06 的治理者豁免（可归档别人的项目）**不涉及内控**——归档是管理动作，不是审批 |

**记为决策 D16**。

---

## 5. 租户与企业双层隔离

| 层 | 强制手段 |
|---|---|
| 租户级 | 仓储方法**签名强制带 `tenantId`**，由 `TenantContext.requireId()` 提供；不提供「不带租户查全部」的重载 |
| 项目级（M07 特有的「第二层」） | **需求不直接带 `organization_id`**（§5.1），企业维度的隔离**完全由项目可见性传递**（§4.1）。单条详情不在可见范围内 → 返回 **404** 而不是 403（不泄露「需求存在但你看不到」，与 M06 的同类决策一致） |

### 5.1 为什么需求表**不存** `organization_id`（**一个必须说清的取舍**）

| 方案 | 优点 | 缺点 |
|---|---|---|
| **A（本稿）：不存 `organization_id`** | 单一真相：需求的归属 = 项目的归属。项目换企业时需求**自动跟随**，不会出现「需求表里是旧企业、项目表里是新企业」的不一致 | 按企业筛选需求需要 `JOIN`（但 M07 **不能 JOIN M06 的表**）→ 只能通过「可见项目集合」过滤，即「企业级需求列表」实际上是「企业级项目可见性」的下游 |
| B：存 `organization_id` 快照 | 企业级筛选可以单表完成 | ① **必须靠事件刷新**（项目换企业 → M06 发事件 → M07 更新），刷新失败就静默不一致；② 与「可见性完全派生自项目」的决策（§4.1）**冲突**——存在两个真相来源 |

**本稿选 A**，理由：**「单一真相」比「查询方便」重要**。
且 B 的快照刷新需要一个 M06 的「项目换企业」事件——而 M06 的 `ProjectUpdatedEvent` 是否携带
`organizationId` 的变化~~**需查证**~~（记为需查证事项）。**✅ 已查证（2026-09-21）：`ProjectUpdatedEvent` 不携带 `organizationId` 的变化**（载荷为 `tenantId / projectId / changedFields / occurredAt`，而 `ProjectCommandService` 只会往 `changedFields` 里加 `name` / `description` / `startDate` / `targetDate` / `leadEmployeeId`）；且 **M06 没有「项目改归属」能力**（`ProjectController` 无该端点）。详见上方 §5.1 的标注与 `10-open-questions.md` §6 E3。

> **✅ 已查证（2026-09-21）**：**M06 没有「项目改归属」的能力，`ProjectUpdatedEvent` 也不携带 `organizationId`。**
> ① `ProjectController` 的端点全集为 `GET /projects`、`GET /projects/my`、`GET /projects/{id}`、
> `POST /projects`、`PATCH /projects/{id}`、`POST /projects/{id}/transfer-lead`、
> `POST /projects/{id}/archive`、`POST /projects/{id}/unarchive` —— **无改归属端点**；
> ② `Project` 领域模型中 `organizationId` 只在**构造/重建**路径出现，**无变更方法**；
> ③ `ProjectUpdatedEvent` 的载荷是 `(tenantId, projectId, changedFields, occurredAt)`，
> 而 `ProjectCommandService` 只会往 `changedFields` 里加 `name` / `description` / `startDate` /
> `targetDate` / `leadEmployeeId` —— **`organizationId` 从不出现**。
>
> **对本节的影响**：**选 A 的结论不变，且理由更强**——不只是「单一真相更好」，
> 而是「**B 方案要依赖的事件在 M06 不存在**」。但**必须诚实记录代价**：
> 若评审要求「按企业维度统计需求」而选 B，**需先扩展 M06**（新增改归属命令 +
> 在 `ProjectUpdatedEvent.changedFields` 中登记该字段），**成本高于本稿的估计**。
> 完整核对记录见 `10-open-questions.md` §3 R6 与 §6 E3。

> **A 的代价必须被看见**：「某企业下所有需求」这个视图，在 M07 侧只能表达为
> 「我可见的项目里的需求」（当我的数据范围恰好是 `ORGANIZATION + [该企业]` 时等价）。
> **若评审要求「按企业维度统计需求」，那必须选 B**，并接受快照刷新的复杂度。
> 记为决策 D17。

### 5.2 `project_id` 可空（**草稿阶段的需求没有项目**）

§17 是「**企业内部需求发布**」模块——需求的来源是「任何人都可以提」。
因此草稿阶段**允许不选项目**：

| 状态 | `project_id` | 可见性 |
|---|---|---|
| `DRAFT` | **可空** | 若为空：仅创建者 + 负责人可见（按 `created_by` / `owner_employee_id` 匹配） |
| `DRAFT` | 非空 | 按项目可见性（§4.1） |
| `SUBMITTED` 及之后 | **必须非空** | 按项目可见性 |

```sql
-- 库层约束（完整 DDL 见 03-database-design.md §3）
CONSTRAINT ck_requirement_project_required_after_draft
    CHECK (status = 'DRAFT' OR project_id IS NOT NULL)
```

| 项 | 说明 |
|---|---|
| 为什么用 CHECK 而不是应用层 | 与 M06 的 `ck_project_archived_consistency` 同一思路：**把领域不变式变成库层拒绝**。应用层的代码会随重构演进，CHECK 不会 |
| 提交时要求选项目的理由 | 「提交」意味着「进入评审流程」。评审需要**有人能看见它**——而可见性的唯一依据是项目（§4.1）。**没有项目的需求提交后，除了创建者没人看得见**，评审无法进行 |
| 错误码 | `REQUIREMENT_PROJECT_REQUIRED`（409），提示「提交前必须关联项目」 |

**「无项目草稿」的可见性为什么不用 `visibleProjects`**：

```text
无项目草稿的可见条件：created_by = :me OR owner_employee_id = :myEmployeeId
  → 这个条件**不依赖 M06**，因此即使 M06 不可用，草稿仍可见 ✅
     ← 这很重要：「我提的草稿在 M06 挂掉后还能看到」是合理的降级
```

**记为决策 D18**。

---

## 6. 数据量与索引策略

M07 的数据特征：**中高写入、高频列表查询、树形结构、按项目聚合**。

| 特征 | 后果 |
|---|---|
| 写入：需求数中等（单项目数百～数千，单租户数万） | 索引可以比 M05 多，但树结构带来额外索引 |
| 查询：**几乎总带 `tenant_id`**，且**大量查询带「项目内」语义** | `(tenant_id, project_id, ...)` 复合索引前导列固定 |
| **可见性过滤依赖「可见项目 id 集合」** | 项目维度必须有索引（`(tenant_id, project_id, status, ...)`），否则 `IN` 列表会全表扫 |
| **树结构查询**（子树、祖先链） | 物化路径前缀索引（§4.2.2） |
| 状态流转是高频写 | 状态列不建单列索引（低基数），走 `(tenant_id, project_id, status)` |

### 6.1 关键索引与它们支撑的查询

| 索引 | 支撑的查询 |
|---|---|
| `uk_requirement_code (tenant_id, code)` | 需求编码唯一性 + 按编码查找 |
| `idx_requirement_project (tenant_id, project_id, status, updated_at DESC)` | 项目内需求列表（**最热路径**） |
| `idx_requirement_project_type (tenant_id, project_id, requirement_type, depth)` | 按类型/层级过滤（「只看史诗」） |
| `idx_requirement_path (tenant_id, path varchar_pattern_ops)` | 子树前缀匹配（`LIKE '/12/45/%'`） |
| `idx_requirement_parent (tenant_id, parent_id)` | 直接子需求 |
| `idx_requirement_owner (tenant_id, owner_employee_id, status)` | 「我负责的需求」 |
| `idx_requirement_due (tenant_id, project_id, due_date) WHERE status NOT IN ('DONE','CANCELLED')` | 到期需求（**部分索引**） |
| `idx_requirement_creator (tenant_id, created_by_employee_id)` | 「我提的需求」（内控与 SELF 降级路径） |
| `uk_requirement_change_log`（无唯一约束） | 变更记录只追加，见 §4.6.2 的 `idx_requirement_change_log_req` |
| `idx_requirement_comment_req (tenant_id, requirement_id, created_at)` | 评论列表 |
| `idx_requirement_attachment_req (tenant_id, requirement_id)` | 附件列表 |

**`varchar_pattern_ops` 是刻意的**（§4.2.2）：`LIKE '/12/45/%'` 只有在 `pattern_ops` 操作符类下
才能用 btree 索引做前缀扫描；用默认操作符类会退化成顺序扫描。

### 6.2 刻意不建的索引

| 不建 | 替代 |
|---|---|
| `requirement.title` 全文/模糊索引 | 关键字搜索走 `ILIKE '%kw%'`，单租户数万需求下可接受。量级上来再上 `pg_trgm`（与 M06 同一取舍） |
| `requirement.description` 索引 | 不用于过滤（且正文不进变更记录，§4.6.2） |
| `requirement.status` 单列索引 | 低基数（8 值），走 `(tenant_id, project_id, status, ...)` 后过滤 |
| `requirement.priority` 单列索引 | 低基数（M04 `PRIORITY` 字典 4 项） |
| `requirement.path` 的 GIN 索引 | 前缀匹配用 btree 前缀扫描已足够（与 M06 的 `department_path` 同一取舍） |

---

## 7. 依赖关系

### 7.1 对外暴露（`com.nexora.requirement.api`，标 `@NamedInterface("api")`）

```
com.nexora.requirement.api
   RequirementQueryFacade       需求查询（供 M08 / M09 引用需求）
   RequirementSnapshot          需求只读快照
   RequirementStatus            需求状态枚举（对外共享契约类型）
   RequirementType              需求类型枚举（对外共享契约类型）
   RequirementApiErrorCode      api 层可抛的错误码（沿用 M05/M06 的做法）
```

**签名纪律**（沿用 M02/M04/M06 已确立的做法）：

| 纪律 | 理由 |
|---|---|
| 所有方法**显式带 `tenantId`** | 不提供「不带租户」的重载，否则调用方很容易写出跨租户查询 |
| 引用需求**一律用 `requirementId`** | 与 M06 的 `projectId` 同理：主键是稳定标识，编码是给人看的 |
| **不做可见性过滤** | 与 M06 的 Facade 同一原则：M08/M09 的「这个任务属于哪条需求」是内部调用，不是用户请求。可见性是入口（HTTP 层）的职责 |
| 快照**不含** `description` 等长文本 | M08/M09 需要的是「需求标识 + 标题 + 状态 + 项目」，长文本会让快照变成实体搬运 |
| 快照**不含**自定义字段取值 | 需要的一方走 M04 的 `CustomFieldFacade`（M07 不代理） |
| **快照含 `projectId`**（可空） | M08 需要「这条需求属于哪个项目」来决定任务归属；`DRAFT` 无项目时为 `null` |

### 7.2 本模块内部分层（依据 §6）

```text
Nexora_Requirement/
├── api/                                   对外契约
│   ├── RequirementQueryFacade / RequirementSnapshot
│   ├── RequirementStatus（枚举）/ RequirementType（枚举）
│   └── RequirementApiErrorCode
├── application/
│   ├── command/                           RequirementCommandService（增改删 + 移动）
│   │                                      RequirementWorkflowCommandService（八态流转）
│   │                                      RequirementCommentCommandService
│   │                                      RequirementAttachmentCommandService
│   │                                      RequirementTemplateCommandService
│   │                                      RequirementCustomFieldCommandService
│   └── query/                             RequirementQueryService、RequirementTreeQueryService、
│                                          RequirementChangeLogQueryService、
│                                          RequirementCommentQueryService、RequirementStatisticsService
│   └── RequirementAccessGuard            访问守卫（可见性 → 项目可写 → 项目角色 → 状态）
├── domain/
│   ├── model/                             Requirement、RequirementComment、RequirementAttachment、
│   │                                      RequirementChangeLog、RequirementTemplate（聚合）
│   │                                      RequirementCode / RequirementTitle / RequirementStatus /
│   │                                      RequirementType / RequirementPriority / RequirementPath /
│   │                                      RequirementAccessContext / ChangeSet（值对象）
│   ├── repository/                        RequirementRepository、RequirementCommentRepository、
│   │                                      RequirementAttachmentRepository、
│   │                                      RequirementChangeLogRepository、RequirementTemplateRepository
│   ├── service/                           RequirementStatusPolicy（状态机唯一实现）、
│   │                                      RequirementHierarchyPolicy（层级/环检测/树深唯一实现）、
│   │                                      RequirementReviewPolicy（四眼原则唯一实现）、
│   │                                      RequirementCodePolicy、RequirementCustomFieldValidator、
│   │                                      RequirementAccessPolicy（项目角色 + 治理者判定）
│   └── event/                             RequirementCreatedEvent、RequirementUpdatedEvent、
│                                          RequirementSubmittedEvent、RequirementApprovedEvent、
│                                          RequirementRejectedEvent、RequirementStartedEvent、
│                                          RequirementCompletedEvent、RequirementCancelledEvent、
│                                          RequirementMovedEvent、RequirementOwnerChangedEvent、
│                                          RequirementCommentAddedEvent、RequirementAttachmentAddedEvent
├── adapter/
│   ├── input/
│   │   ├── web/                           RequirementController、RequirementWorkflowController、
│   │   │                                  RequirementCommentController、RequirementAttachmentController、
│   │   │                                  RequirementTemplateController、RequirementCustomFieldController、
│   │   │                                  RequirementChangeLogController、DTO
│   │   └── event/                         （无：本模块不订阅任何跨模块事件，见 06-event-contract.md §4）
│   └── output/
│       ├── persistence/                   Entity、Mapper、仓储实现、RequirementBootstrapInitializer
│       └── external/                      （无）
├── infrastructure/
│   ├── ProjectFacadeAdapter               M06 两个 Facade 的可选依赖包装 + 降级（§4.5.4）
│   ├── OrganizationFacadeAdapter          M02 Facade 的可选依赖包装 + 降级
│   ├── SystemFacadeAdapter                M04 Facade 的可选依赖包装 + 降级
│   ├── RequirementMenuCatalogContributor  菜单贡献（若有独立菜单，见 07-ui-pages.md §2.3）
│   ├── RequirementConfigKeys              本模块配置键常量
│   └── RequirementModuleGuardInterceptor  模块启停守卫（Core 实现 + 模块短名 requirement）
└── ModuleConfiguration.java               **bean 名必须显式指定为 requirementModuleConfiguration**
```

> **`RequirementAccessGuard` 是本模块最重要的一个类**（对应 M06 的 `ProjectAccessGuard`）。
> 它把「可见性 → 项目可写 → 项目角色（含治理者）→ 需求状态」这四步的**唯一实现**收在一处。
> **顺序不可调换**，理由见 `05-permission-matrix.md` §6.2（与 M06 完全同构）。

---

## 8. 缓存策略

| 项 | 选择 | 理由 |
|---|---|---|
| 需求详情读 | **不缓存** | 详情页包含评论、附件、变更记录的聚合视图，变更频繁；缓存收益低、失效面大 |
| 需求列表读 | **不缓存** | 列表带可见性过滤（可见项目集合因用户而异）→ 缓存键会退化成「按用户」，命中率低 |
| **可见项目集合** | **不缓存** | 与 M06 的「数据范围快照不缓存」同一理由：缓存会让「权限变更后旧范围继续生效」。M03 的 `EffectivePermissionResolver` 尚无缓存（`OPEN-DECISIONS.md` O-7），M07 再缓存一层会放大窗口 |
| **员工快照**（负责人显示名） | **不缓存**（第一阶段） | 需求列表一次最多 100 条，逐个调 `findEmployee` 是 N+1 但可接受；**建议 M02 补批量接口**（§12）。缓存员工名会让「改名后显示旧名」持续存在 |
| **项目快照**（项目名/编码） | **不缓存** | 走 M06 的 `ProjectQueryFacade.findAllByIds`（批量，一次拿到一页所需的全部项目）。M06 自己也不缓存项目详情 |
| 字典 / 自定义字段定义 | 走 M04 的缓存 | M04 已有缓存与失效链路（`SysCacheInvalidationListener`） |
| 需求模板 | **不缓存**（第一阶段） | 模板数量少（单租户几十个），且修改低频；缓存收益低于「改了模板但新建需求还用旧默认值」的风险 |

> **M07 全表不缓存**（与 M06 只缓存企业快照形成对比）：M07 的**每一个读路径都带用户维度**
> （可见项目集合），缓存键会退化成按用户。**唯一与用户无关的是模板与字典，但两者都走 M04 的缓存。**

---

## 9. 非功能要求

| 项 | 要求 |
|---|---|
| 唯一性 | 需求编码在 `(tenant_id, code)` 唯一；模板名在 `(tenant_id, project_id, name)` 唯一（`project_id` 为 `NULL` 时是租户级模板，见 `03-database-design.md` §7 的部分唯一索引） |
| 并发 | 需求更新用乐观锁（`version` 列）——两人同时改需求时，后者收到 `REQUIREMENT_CONCURRENT_MODIFICATION`（409），而不是静默覆盖 |
| 分页 | 列表默认 `pageSize = 20`，上限 100；评论列表上限 200；变更记录上限 200 |
| 默认排序 | 需求列表 `updated_at DESC`；树视图按 `path` 升序（保证父子相邻）；评论按 `created_at ASC`（对话顺序）；变更记录按 `changed_at DESC` |
| 树深上限 | **3 层**（`depth` 0–2），由配置项 `requirement.tree.max-depth` 控制（默认 3） |
| 子需求上限 | 单父需求最多 `requirement.children.max-count`（默认 100）个子需求 |
| 取消态 | `CANCELLED` 与 `DONE` 是**只读**状态：所有写接口返回 `REQUIREMENT_STATUS_TRANSITION_INVALID`（409）或专用错误码，但评论/附件**仍可查看** |
| 二次确认 | 取消需求、重开需求、级联取消、治理者代批、删除模板需 `confirmed: true` |
| 审计 | 所有写操作走 `CommandSupport.audit`（§10） |
| 变更记录 | 所有**字段级**变更走 `RequirementChangeLogRepository.append`（§4.6.3） |
| 模块守卫 | 写拒绝、读放行（§4.5.4） |
| 启动初始化 | 不预置任何业务需求；**菜单**通过 Core 的 `MenuCatalogContributor` 贡献（若有，见 `07-ui-pages.md` §2.3）；**平台默认配置**由 M04 的初始化器统一写入（M07 只贡献配置键清单） |
| 敏感值 | 需求表**不存任何凭据**。若自定义字段被用来存凭据，属**使用方违规**——M07 在写入自定义字段时对 `text` / `string` 类型做**敏感值形态检测**并拒绝（与 M06 同一做法） |
| 正文长度 | `description` 上限 20000 字符（比 M06 的 `project.description` 长，因为需求描述是主体内容） |
| 富文本 | **第一阶段只支持 Markdown 纯文本**，前端渲染时转义（不做 HTML 注入）。理由：HTML 白名单是持续的安全负担，而 Markdown 覆盖了 95% 的需求描述场景 |

---

## 10. 审计：哪些动作要审计、哪些算高危

**机制**：全部走 `CommandSupport.audit(auditPublisher, "requirement", action, resourceId, highRisk, detail)`，
调用点位于**持久化之后**。

**M07 不订阅任何事件来落审计**，也不发布「需要 M05 订阅」的事件——
因为 M07 的所有写操作都有命令服务调用点（M05 的 `06-event-contract.md` §3.3 判定流程的路径 A）。
这一点必须写清，否则会重复落库（M05 已明确该风险）。详见 `06-event-contract.md` §2。

| 动作 | action | 高危 | 二次确认 |
|---|---|:---:|:---:|
| 创建需求 | `requirement.create` | ❌ | — |
| 从模板创建需求 | `requirement.create-from-template` | ❌ | — |
| 更新需求基本信息 | `requirement.update` | ❌ | — |
| 变更需求负责人 | `requirement.owner-change` | ✅ | — |
| 提交需求 | `requirement.submit` | ❌ | — |
| 开始评审 | `requirement.review-start` | ❌ | — |
| 批准需求 | `requirement.approve` | ✅ | — |
| 驳回需求 | `requirement.reject` | ❌ | — |
| 开始开发 | `requirement.start` | ❌ | — |
| 完成需求 | `requirement.complete` | ❌ | — |
| 重开需求 | `requirement.reopen` | ✅ | ✅ |
| 取消需求 | `requirement.cancel` | ✅ | ✅ |
| 级联取消子需求 | `requirement.cancel-cascade` | ✅ | ✅ |
| 移动需求（改父） | `requirement.move` | ✅ | ✅ |
| 添加 / 删除评论 | `requirement.comment.add` / `.delete` | ❌ | — |
| 添加 / 删除附件 | `requirement.attachment.add` / `.delete` | ❌ | — |
| 更新自定义字段取值 | `requirement.custom-field.update` | ❌ | — |
| 创建 / 更新 / 删除模板 | `requirement.template.save` / `.delete` | ❌ | — |
| 治理者代批（创建者已离职） | `requirement.approve-as-governor` | ✅ | ✅ |

> **本表共 19 个动作**（其中高危 **7** 个、需二次确认 **4** 个）。
> **刻意没有 `requirement.delete`**：本稿**不提供物理删除**（§14 D11），
> 因此既没有该动作、也没有该审计行——**一个不存在的动作出现在审计清单里，
> 会让实现者以为「有个删除动作要接审计」**。这条与 `04-api-contract.md` §3.6 必须一致。
>
> **动作数与接口数不相等**（19 个动作 / 31 个接口），原因有三类：
> ① 一个动作对应多个接口（如 `requirement:update` 覆盖 `PATCH` 与 `start`/`complete`/`reopen`）；
> ② 一个接口触发多个动作（如 `POST /requirements` 携带 `templateId` 时走 `create-from-template`）；
> ③ 纯读接口不产生审计（15 个读接口）。

**高危判定的依据**（每条都要能说清「为什么它比别的动作危险」）：

| 高危动作 | 为什么 |
|---|---|
| `requirement.approve` | 批准意味着**需求正式进入研发**（会消耗研发资源）。误批的影响面是「一个团队的工作量」，不只是「一条数据」 |
| `requirement.owner-change` | 换负责人等于**转移责任**。且负责人通常是唯一有权限推进该需求的人 |
| `requirement.reopen` | 重开一个已完成的需求会让「已完成」这个结论失效——**它推翻了一个已经对外宣布的事实** |
| `requirement.cancel` / `cancel-cascade` | 取消会**终止工作**，级联取消还会**一次终止多条**（影响面是子树） |
| `requirement.move` | 移动会**改变可见性归属**（若将来允许跨项目挂父子）且**批量改后代的 path**。当前禁止跨项目移动，但移动仍会改变树结构 |
| `requirement.approve-as-governor` | **绕过了四眼原则**（§4.3.4 的唯一例外）。这是内控的例外通道，必须留下最强痕迹 |

> **「物理删除」为什么不在上表**：它**不存在**（§14 D11）。
> 若将来评审改为「提供删除」，需**同时**做三件事：
> ① 在 `04-api-contract.md` 加 `DELETE` 接口；② 在本表加 `requirement.delete` 行（高危 + 二次确认）；
> ③ 在 `05-permission-matrix.md` §3.3 把 `requirement:delete` 从「刻意不定义」移到「定义」。
> **三处必须一起改**——这正是「同一规则只能有一个可信实现」在文档层面的体现。

**`detail` 的内容禁令**（§57 + `CommandSupport.audit` 的 Javadoc）：

| 可以写 | 不可以写 |
|---|---|
| 需求编码、标题、状态名、优先级 code、负责人员工 id、变更前后的状态 | 需求**正文**、自定义字段的**值**、附件内容、任何凭据、驳回理由的**全文**（只记长度或「已填」） |

> **「驳回理由不进审计」是刻意的**：驳回理由可能包含对个人的评价（「张三的方案不行」）。
> 审计表是**长期保留**的，把主观评价写进去会让它在半年后被翻出来。
> 理由存在 `requirement.reject_reason` 字段里（受需求可见性约束），**审计只记「填了理由」这个事实**。

**`detail` 必须包含 `asRole`**（与 M06 同一约定，§4.7）：
`"asRole": "GOVERNOR" / "OWNER" / "MEMBER" / "SYSTEM"`。

---

## 11. 本阶段交付范围

| 交付物 | 本阶段 |
|---|---|
| 9 份设计文档 | 本次 |
| 领域模型与仓储 | 编码阶段 |
| 数据库迁移（V700–V702） | 编码阶段 |
| 后端 API + `RequirementQueryFacade` | 编码阶段 |
| 前端页面（需求池 / 项目内需求列表 / 需求详情 / 树视图 / 模板管理） | 编码阶段 |
| 单元 / 集成 / 架构测试 | 编码阶段 |
| **M06 新增 `ProjectVisibilityFacade`**（§4.1.3） | 编码阶段（**含 M06 改动**） |
| 菜单贡献 | 编码阶段（依赖 Core 的 `MenuCatalogContributor`，M06 已提出） |
| 需求关联任务 / 测试用例 | **不在本阶段**（属 M08 / M09 反向写入，§3） |
| 附件文件存储 | **不在本阶段**（只存元数据 + 外部对象键，§4.4.2；M19 Storage 未交付） |
| 需求模板的正文结构 | **不在本阶段**（只做默认值组合，§4.4.1） |
| 富文本 / HTML 描述 | **不在本阶段**（只支持 Markdown 纯文本，§9） |
| 需求导入导出 | **不在本阶段**（§17 未要求） |
| 需求的跨项目统计（按企业 / 按部门） | **不在本阶段**（§5.1 的 A 方案下无法单表表达） |
| 需求审批流可配置（自定义状态机） | **不在本阶段**（§17 给了固定 8 态，与 M06 不做自定义状态同一取舍） |

---

## 12. 需要同步修改的其它模块（**必做，编码时一并做**）

| 模块 | 改动 | 原因 |
|---|---|---|
| **M06** `com.nexora.project.api` | ~~**新增 `ProjectVisibilityFacade`**（`visibleProjects` / `isProjectVisible`）+ `VisibleProjects` record~~ **✅ 已交付（2026-09-21，提交 `07d3404`）**：`ProjectVisibilityFacade.java` 含 `visibleProjects(long,long,int)` / `isProjectVisible(long,long,long)`，`VisibleProjects.java` 为 `record VisibleProjects(boolean unrestricted, List<Long> projectIds, boolean truncated)`——**与本节 §4.1.3 的假设逐字一致** | M07 无法自行实现 `DEPARTMENT` 维度的可见性（§4.1.1）。~~**这是 M07 交付的硬前置**~~ **该硬前置已解除**（核对记录：`10-open-questions.md` §3 R1） |
| **M06** `ProjectRepository` | ~~新增 `listVisibleIds(...)`（或复用现有方法）~~ **✅ 已随 `07d3404` 一并交付**（由 `ProjectVisibilityFacadeImpl` 内部使用） | 支撑上面那个 Facade |
| **M06** 文档 `04-api-contract.md` §10 | 补 `ProjectVisibilityFacade` 的契约；并在 `ProjectQueryFacade` 的「不做可见性过滤」说明旁**加一句指引**：「需要可见性请用 `ProjectVisibilityFacade`」 | 否则 M08/M09 的作者会重复踩同一个坑。<br>**⚠️ 2026-09-21 核对：M06 侧仍未做**——`grep "ProjectVisibilityFacade\|VisibleProjects"` 于 `docs/modules/Nexora_Project/04-api-contract.md` **命中 0 处**（**代码已交付、文档未同步**）。**M07 不阻塞**，但应作为 M06 的待办继续登记 |
| **M03** `IamPermissionCatalog` | ① `PLATFORM_ADMIN.crossModulePrefixes` 补 `"requirement:"`；② `TENANT_COMMON_CROSS` 补 `"requirement:"`；③ `TENANT_MEMBER.crossModulePrefixes` 由 `List.of("project:view", "project:member:view")` 改为**追加** `"requirement:view"` | 否则「权限点注册了但没人有」——管理员进不去需求页且**不报错**（M04/M05/M06 连续踩过）。**`ORG_*` 一律不补**，理由见 §4.5.1 |
| **M03** 文档 `05-permission-matrix.md` | 在「项目接口上企业上下文为 0」那条说明里**一次写清 M06 与 M07**（`/api/v1/requirements/**` 同样不匹配） | 避免两处各写一遍而漂移；也避免使用者「配了 `ORG_ADMIN` 却不生效」而无从排查 |
| **M03** 测试 `IamPermissionCatalogTest` | 第四个测试（企业级角色不持有系统管理权限）**扩展为**「不持有 `system:*` 与 `project:*` 与 `requirement:*`」 | M06 已登记该需求但未落地；M07 交付时一并做，让约束变成可执行的。<br>**✅ 2026-09-21 核对现状**：该测试**存在**（`backend/Nexora_App/src/test/java/com/nexora/iam/IamPermissionCatalogTest.java:112-130`，第 4 个 `@Test`，`@DisplayName("企业级角色不持有任何系统管理权限")`），但**未扩展**——断言仍是 `noneMatch(code -> code.startsWith("system:"))`，**只覆盖 `system:`**，因此 `requirement:*` 与 `project:*` **同样没有测试保护**（与 M06 `05-permission-matrix.md` §8.4 的判断一致）。<br>**⚠️ 建议改进**：与其把断言写成「不持有 `system:*` 与 `project:*` 与 `requirement:*`」（**每加一个模块都要改一次**），不如改为 **「企业级角色只持有 `organization:*`」**——它与 `IamPermissionCatalog.ORG_LEVEL_CROSS = List.of("organization:")`（`IamPermissionCatalog.java:96`）**同源**，**新增模块时自动覆盖**（`10-open-questions.md` §4.3 Q3 与 §8 A9） |
| **M04** | **无需改动** | `CustomFieldFacade` / `CustomFieldWriteFacade` / `DictionaryFacade` / `SystemConfigFacade` 均已交付（M06 时补齐） |
| **M05** | **无需改动** | M07 的审计走端口，M05 不需要认识需求 |
| **M00** `Nexora_Core` | **无需改动**（`MenuCatalogContributor` 由 M06 提出，若已落地则直接用；未落地则与 M06 一起做） | M07 需要的 `Degradation` / `PageSlice` / `CommandSupport` / `ModuleGuardInterceptor` 都已存在 |
| **前端** `frontend/src/app/module-registry.ts` | `REGISTERED_MODULES` 追加 `requirementModule` | 否则需求 Tab 不出现 |
| **M08 / M09** | 交付时通过 `com.nexora.requirement.api` 引用需求（`task.requirement_id` / `test_case.requirement_id`） | 依赖方向正确 |

---

## 13. 与既有代码的对齐检查

| 项 | M00–M06 现状 | M07 的对齐动作 |
|---|---|---|
| Schema | M01–M05 在 `core`；M06 在 `project` | **`project`**（`V1__init_schemas.sql` 的注释已明确覆盖 M06–M09）。**与任务说明的「`requirement`」冲突，见 §14 D1** |
| 迁移号段 | V100 / V200 / V300 / V400 / V500 / V600 | **V700–V799**，目录 `db/migration/requirement/` |
| 错误码 | 各模块 `XxxErrorCode implements NexoraError`；M06 另有 api 层 `ProjectApiErrorCode` | `RequirementErrorCode` 在 `com.nexora.requirement.domain`；`RequirementApiErrorCode` 在 `com.nexora.requirement.api` |
| 事件可见性 | `domain.event` + `@NamedInterface("events")` | 同（M07 发布事件需导出给 M08/M09） |
| 模块守卫 | 各模块 `XxxModuleGuardInterceptor`（Core 实现 + 模块短名） | 用 Core 的 `ModuleGuardInterceptor`，短名 `requirement`，路径 `/api/v1/requirements/**` |
| ModuleConfiguration bean 名 | M06 显式指定 `projectModuleConfiguration`（否则 `ConflictingBeanDefinitionException`） | 显式指定 `requirementModuleConfiguration`，`proxyBeanMethods = false` |
| 操作人解析 | Core 的 `CurrentOperatorResolver` | 用 Core 版本 |
| 审计 | `CommandSupport.audit(...)` | 新增 19 个调用点（§10），**不改 Core** |
| 降级响应 | Core 的 `Degradation` + `Result.success(data, degradations)` | 直接用，**不改 Core** |
| 分页 | Core 的 `PageSlice` | 直接用 |
| 租户隔离 | 仓储签名带 `tenantId` | 同，且**额外强制项目可见性**（§4.1） |
| 乐观锁 | M06 首次引入 `version` 列（仅 `project` 表） | M07 沿用（`requirement` 表） |
| 数据范围 | M06 接入（自行拼条件） | **M07 接入但不自行拼条件**——消费 M06 的 `ProjectVisibilityFacade`（§4.1.5）。**这是 M07 与 M06 的关键差异** |
| 物化路径 | M02 `department.path`、M06 `project_member.department_path` | M07 `requirement.path`（**同一格式 `^/(\d+/)+$`**，复用尾斜杠与 `varchar_pattern_ops` 两条经验） |
| 缓存 | M04 Redis + 事件失效；M05/M06 刻意几乎不缓存 | M07 **全表不缓存**（§8） |
| 前端模块注册 | `REGISTERED_MODULES`（编译期，6 个） | 新增 `modules/requirement/module.ts` 并登记 |
| 项目内 Tab | `projectTabs` 机制已存在（`resolveProjectTabs`） | M07 **贡献 `projectTabs`**，无需新造机制（`07-ui-pages.md` §2.4） |
| 菜单 | M04 硬编码清单 + Core `MenuCatalogContributor` | M07 若有独立菜单则走贡献端口；**主入口是项目内 Tab**（§3） |

---

## 14. 待评审确认的设计决策

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D1 | **Schema 归属** | **`project`**（`V1__init_schemas.sql` 注释明确覆盖 M06–M09；无需改已应用迁移） | `requirement`（与任务说明一致，但需新增迁移建 schema，且与 §36 的示例冲突）**——阻塞项，需裁决**（详见 `03-database-design.md` §0） |
| D2 | 需求可见性的实现路径 | **M06 新增 `ProjectVisibilityFacade`**，M07 消费可见项目范围（§4.1） | M07 自己实现（**技术上不可行**：拿不到 `project_member`）／M07 直接读 M06 的表（违反模块边界） |
| D3 | 需求的层级结构 | **3 层 + 物化路径**（`EPIC`/`STORY`/`SUBTASK`，`depth` 0–2） | 无限层（会被当成任务列表）／2 层（表达不了「拆解」） |
| D4 | 树结构用物化路径还是递归 CTE | **物化路径**（与 M02/M06 一致，子树查询走索引） | 递归 CTE（移动只改一行，但子树查询与环检测都变复杂） |
| D5 | 是否允许跨项目挂父子 | **禁止**（子需求必须与父同项目） | 允许（子树查询必须叠加可见性过滤，否则泄露） |
| D6 | 状态机是否允许跳步 | **不允许**，但允许 `SUBMITTED → APPROVED/REJECTED`（跳过过程状态 `REVIEWING`，不绕过任何校验） | 完全不允许任何跳步（小团队「提交即批准」会变得很啰嗦）／允许 `DRAFT → APPROVED`（绕过提交，**不可接受**） |
| D7 | 四眼原则（创建者不能自批） | **强制**；治理者**不豁免**；唯一例外是「创建者已离职」+ 二次确认 + 高危审计（§4.3.4） | 不强制（评审环节形式化）／治理者豁免（内控失效） |
| D8 | 状态校验与副作用的顺序 | **先校验状态再产生任何副作用**（§4.3.6）；领域层与应用层**双重校验** | 靠调用顺序约定（M05 已踩过：先删后判导致跳步也能生效） |
| D9 | 需求模板的范围 | **只做默认值组合**（类型/优先级/负责人/截止偏移/自定义字段默认值），不做正文结构 | 模板含 Markdown 骨架（属知识库范畴，实施文档未规划文档模块） |
| D10 | 附件是否本阶段实现 | **只做元数据 + 外部对象键**（`storage_key` 不允许是 URL） | 整体推迟到 M19 交付后（**若评审倾向此项，本阶段删掉整张表更干净**） |
| D11 | 是否提供物理删除需求 | **不提供**，只提供取消（`CANCELLED`） | 提供 `DELETE`（会连带删除评论/附件/变更记录，且 M08 的任务会失去关联目标） |
| D12 | 企业级角色能否操作需求 | **不能**（需求接口上 `OrganizationContext` 为 0）；企业级隔离靠**数据范围** | 扩展 M03 的 `OrganizationContextInterceptor`（需查库，破坏边界） |
| D13 | 需求变更记录是否独立表 | **独立表**（业务用户可见、字段级、受可见性约束），与审计**并存** | 只做审计（前端无法渲染字段级对比）／只做变更记录（不是审计，且受可见性约束） |
| D14 | 变更记录的写入时机 | 与审计同在**持久化之后**、**同一事务内**；`ChangeSet` 由**聚合自己产生** | 命令服务对比新旧对象（需要再查一次旧值，两次读之间可能被改） |
| D15 | 治理者规则是否适用于 M07 | **适用**（继承 M06 的 M06-D78），但**四眼原则不豁免**（§4.7） | 不适用（会出现「看得见批不了」的死锁） |
| D16 | 治理者的例外通道 | 「创建者已离职」时代批，**必须二次确认 + 高危审计** | 完全禁止代批（该需求永久卡在 `SUBMITTED`） |
| D17 | 需求表是否存 `organization_id` 快照 | **不存**（单一真相：归属 = 项目的归属） | 存（企业级筛选可单表完成，但需要事件刷新，且与 §4.1 的「可见性唯一来源」冲突） |
| D18 | `DRAFT` 状态是否允许无项目 | **允许**（`project_id` 可空，库层 CHECK 保证非 `DRAFT` 必须有项目） | 不允许（「企业内部需求发布」的「任何人可提」语义会丢失） |
| D19 | 需求编码的格式与唯一性 | `^[A-Z][A-Z0-9]{1,9}$`，`(tenant_id, code)` 唯一（与 M06 的项目编码同格式） | 仅唯一不校验格式（会出现大小写/特殊字符不一致） |
| D20 | 需求详情不在可见范围内时返回 | **404**（不泄露存在性，与 M05/M06 一致） | 403（可枚举需求数量） |

---

## 15. 本稿的三处主动收缩（**已明确标注，不是遗漏**）

| # | 收缩项 | §17 原文 | 收缩理由 | 何时可恢复 |
|---|---|---|---|---|
| 1 | 需求关联任务 / 测试用例 | 「需求关联任务」「需求关联测试用例」 | 数据所有权在 M08 / M09；M07 依赖它们会让交付被未交付模块阻塞（§1、§3） | M08 / M09 交付后，由它们反向写入 `requirement_id` |
| 2 | 附件的文件存储 | 「附件」 | M19 Storage 未交付；只存元数据 + 外部对象键（§4.4.2） | M19 交付后接入上传/下载 |
| 3 | 需求模板的正文结构 | 「需求模板」 | 正文结构属知识库范畴，实施文档未规划文档模块（M06 已查证） | 有文档模块规划后 |

> **三处收缩都不是「做不完」，而是「现在做会做歪」**。
> 把它们写进文档的目的，是让评审看见边界在哪、以及恢复的条件是什么——
> 而不是让后来的人以为「这里忘了做」。

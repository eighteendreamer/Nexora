# Nexora_Project 模块设计

> 模块编号：M06　优先级：P1
> 依据：实施文档 §16（M06 Project）、§4（模块化原则）、§13（M03 权限命名）、
> §14（M04 自定义字段）、§30（配置与租户规则）、§36（数据库总体分区）、
> §44/§45（API 与返回规范）、§49/§50（测试与质量门禁）、§56（数据隔离）、§57（Secrets）
> 参考项目（§9 模块总表）：Plane（§54，License AGPL-3.0）
> 状态：设计稿，待评审后进入编码

---

## 1. 模块定位

Nexora_Project 是**研发项目的容器与协作骨架的权威来源**，负责回答四类问题：

1. **有哪些项目、属于谁**（项目主体、归属企业、生命周期）
2. **谁能进这个项目、以什么身份进**（项目成员与项目内角色）
3. **项目的推进节奏怎么组织**（迭代 / 里程碑 / 标签 / 视图）
4. **项目上还挂了哪些扩展属性**（自定义字段的读取与校验）

实施文档 §16 列出的业务范围：

```text
创建项目 / 项目归档 / 项目成员 / 项目角色 / 项目状态 / 项目标签
项目视图 / 项目看板 / Sprint/Cycle / Milestone / 项目时间线
项目文档入口 / 项目统计
```

**它与其它模块的根本区别**：M07 需求、M08 Task/Issue、M09 TestCase 都要挂到项目上，
因此 M06 是**第一个「被依赖方」业务模块**（M00–M05 的依赖方向都是单向的）。
这带来一条硬约束：

> **M06 不得依赖 M07 / M08 / M09**，哪怕只是为了做「项目统计」。
> 依赖方向一旦反过来，M06 的交付会被 M07/M08 阻塞，而 §47 的开发顺序明确是
> Project → Requirement → Task → Issue → TestCase。

---

## 2. 事实基线：M06 在现有代码中的确切位置

设计不能凭记忆。以下是本稿写作时仓库里的**既有事实**（均已核对源码）：

| 事实 | 位置 | 对设计的影响 |
|---|---|---|
| M06 已注册进模块配置 | `Nexora_App/src/main/resources/application.yml` → `nexora.modules.project`（`artifact: Nexora_Project`，`order: 60`） | 模块守卫可直接用 `project` 短名，**不需要改配置** |
| M06 模块骨架已存在但为空 | `backend/modules/Nexora_Project/` 只有 `pom.xml` 与 `package-info.java` | 本轮为设计阶段，不写代码 |
| 各模块**只能**依赖对方的 `api` 包 | `com.nexora.{tenant,organization,iam,system,audit}.api` 均已存在并标 `@NamedInterface("api")` | M06 的对外契约放 `com.nexora.project.api` 并同样标注 |
| 企业上下文**只覆盖 `/api/v1/organizations/{id}` 路径** | M03 `infrastructure/OrganizationContextInterceptor`（正则 `^/api/v1/organizations/(\d+)(/|$)`） | **`/api/v1/projects/**` 下 `OrganizationContext.get()` 恒为 `0`**，见 §4.1 |
| 权限判定会读企业上下文 | M03 `PermissionCheckerImpl.hasPermission` → `OrganizationContext.get()` | 企业级（`ORG_*`）角色**不参与**项目接口的权限判定，见 §4.1 |
| 数据范围由业务模块**自行拼条件** | `IamQueryFacade.resolveDataScope(tenantId, userId, organizationId)` 返回 `DataScopeSnapshot` | M06 必须自己实现项目可见性过滤，见 §4.2 |
| 数据范围在 `organizationId = 0` 时只取租户级分配 | M03 `DataScopeResolver.resolve` → `UserRole.effectiveIn(tenantId, organizationId)` | 见 §4.1 的结论 |
| `DEPARTMENT_AND_SUB` 在**租户级分配**下**不做子树展开** | M03 `DataScopeResolver.resolveDepartmentAndSubScope`（租户级分支只返回声明值） | M06 必须支持**按物化路径前缀**匹配，见 §4.2 |
| M02 的表是**双层隔离**（`tenant_id` + `organization_id`） | M02 `01-module-design.md` §6 | 项目归属企业，表结构带 `organization_id` |
| M02 提供部门物化路径 | `DepartmentSnapshot.path`（形如 `/1/5/`）与 `level` | M06 落库部门路径快照，见 §4.2 |
| M02 **已发布**员工/部门事件且事件包已导出 | `com.nexora.organization.domain.event`（`@NamedInterface("events")`），含 `EmployeeResignedEvent` / `EmployeeDepartmentChangedEvent` / `DepartmentMovedEvent` / `OrganizationDisabledEvent` | M06 需要订阅它们（§4.6） |
| M02 的事件契约**明确要求 M06 订阅** | `Nexora_Organization/06-event-contract.md` §2.4 与 §4：「M06 Project（回收项目成员）」 | 这是**跨模块既有约定**，M06 必须落实 |
| M04 的 `CustomFieldFacade` **只读** | `com.nexora.system.api.CustomFieldFacade` 只有 `definitions` / `values` | 自定义字段的**写入**缺一条合规路径，见 §4.4 |
| M04 的 `sys_custom_status` / `sys_custom_tag` **只有定义、没有 Facade、没有取值存储** | M04 `03-database-design.md` §6；`com.nexora.system.api` 无对应 Facade | M06 **不复用**这两套机制，见 §4.4 |
| M04 的 `JsonbStringTypeHandler` 在 `adapter` 包内 | `com.nexora.system.adapter.output.persistence.JsonbStringTypeHandler` | 跨模块不可复用（§4.2 禁止引用非 api 类型），见 §12 |
| M04 的菜单初始数据是**硬编码在 M04 里的清单** | `SystemBootstrapInitializer.INITIAL_MENUS`（只含 M04 自己的页面） | M06 的菜单如何登记需要决策，见 §4.5 |
| M03 的 `VisibleMenuAssembler` 按 `permissionCode` + 角色勾选裁剪菜单树 | `com.nexora.iam.application.VisibleMenuAssembler` | 菜单只要带对权限点，**M03 侧无需改动**即可生效 |
| M03 的 `IamPermissionCatalog` 目前**不含 `project:`** | `TENANT_COMMON_CROSS` / `PLATFORM_ADMIN.crossModulePrefixes` | 必须同步扩表，否则「权限点注册了但没人有」，见 §12 |
| 前端侧栏由**编译期模块注册表**驱动 | `frontend/src/app/module-registry.ts` 的 `REGISTERED_MODULES` | M06 需新增 `modules/project/module.ts` 并登记，见 `07-ui-pages.md` §2 |
| 错误码按模块各自定义 | 各模块 `XxxErrorCode implements NexoraError` | `ProjectErrorCode` 定义在本模块，不堆进 Core |

**结论（本模块的边界）**：

```
拥有：项目、项目成员与项目内角色、标签、迭代、里程碑、视图、项目级自定义字段的读写编排
不拥有：需求（M07）、任务/缺陷（M08）、测试用例（M09）、看板的业务数据（M08）
被依赖：M07 / M08 / M09 通过 com.nexora.project.api 引用项目
依赖：Nexora_Core、M02 organization.api、M03 iam.api、M04 system.api
```

---

## 3. §16 业务范围逐项归属（**先划清，再设计**）

§16 列了 12 项业务。其中两项（**项目看板**、**项目时间线**）容易被误认为 M06 的实现，
实际它们展示的是 M08 的任务/缺陷数据。先把归属说清，否则 M06 会为不存在的数据造表。

| §16 业务 | 归属 | 说明 |
|---|---|---|
| 创建项目 | **M06** | 聚合根 `Project` |
| 项目归档 | **M06** | `status: ACTIVE → ARCHIVED`，**不提供物理删除**（§4.3） |
| 项目成员 | **M06** | 聚合 `ProjectMember` |
| 项目角色 | **M06** | 固定枚举 `ProjectRole`（OWNER / MEMBER / VIEWER），**不建表**（§4.7 D） |
| 项目状态 | **M06**（生命周期）+ **不做**（自定义状态） | `ACTIVE` / `ARCHIVED` 由 M06 拥有；M04 的自定义状态机制**不可用**（§4.4） |
| 项目标签 | **M06** | 聚合 `ProjectLabel`，**项目内私有**（Plane 的 Label 模型） |
| 项目视图 | **M06** | 聚合 `ProjectView`：只保存**视图定义**（布局 + 筛选 + 分组 + 排序），不含业务数据 |
| 项目看板 | **M08**（展示层） | 看板渲染的是任务/缺陷。M06 只提供维度（迭代、标签、成员）与项目壳层 |
| Sprint / Cycle | **M06** | 聚合 `ProjectCycle` |
| Milestone | **M06** | 聚合 `ProjectMilestone` |
| 项目时间线 | **M08**（展示层） | 时间线数据来自任务/缺陷的起止时间；M06 提供里程碑与迭代作为刻度 |
| 项目文档入口 | **M06（仅入口）** | 第一阶段只存**外部链接**（`project_doc_link`），**不做文档存储**（M19 Storage 未交付，且文档正文属知识库范畴，实施文档未规划模块） |
| 项目统计 | **M06（自有数据）+ 明确不做（跨模块）** | 只统计 M06 拥有的数据（成员数、迭代数、里程碑完成率、自定义字段完整度）。任务/需求维度的统计**属于 M07/M08**，见 §4.6 |

> **「项目文档入口」需要评审确认**：§16 把它列为 M06 的业务，但实施文档**没有**文档/知识库模块
> （§3.1 的 Business Modules 列表里没有 docs / wiki）。
> 本稿按「只存链接」实现，并把它记为决策 D6。~~**需查证**：项目方是否计划做文档存储。~~
> **已查证（2026-09-18）：实施文档的模块清单（M00–M23）中无文档/知识库模块**（`企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md:366-389`；全文搜索 `知识库`/`文档模块`/`Wiki` 0 命中）→ **D6 有据**。见 `10-open-questions.md` Q17。

---

## 4. 六个关键设计决策

### 4.1 决策 D1：项目与组织的关系（**本模块最重要的决策**）

#### 4.1.1 问题

一个项目属于租户，但成员来自企业/部门。于是「只能看本部门项目的人，项目列表怎么过滤」
有两个候选依据：

| 依据 | 表达 | 问题 |
|---|---|---|
| **项目的 `organization_id`** | `project.organization_id IN (...)` | 项目**不属于部门**。一个跨部门项目的「部门」没有唯一答案，部门级范围**无法表达** |
| **成员关系** | `EXISTS (project_member ...)` | 企业级范围**会漏**：本企业项目里如果我不在成员表（如刚创建、或我是企业管理员但未加入），就看不到 |

**两者都不完整。** 而且更麻烦的是第三件事：

#### 4.1.2 一个必须先承认的既有约束：企业上下文在项目接口上是 0

M03 的企业上下文来自一个**按 URL 正则匹配**的拦截器：

```java
// M03 OrganizationContextInterceptor（真实代码）
private static final Pattern ORGANIZATION_PATH =
        Pattern.compile("^/api/v1/organizations/(\\d+)(/|$)");
```

`/api/v1/projects/**` **不匹配**这个正则，因此：

```text
项目接口上的 OrganizationContext.get() 恒为 0
   → PermissionCheckerImpl.hasPermission 用 organizationId = 0 解析有效权限
      → UserRole.effectiveIn(tenantId, 0) 对 ORGANIZATION 作用域的角色返回 false
         → 企业级角色（ORG_OWNER / ORG_ADMIN / ORG_MEMBER）不参与项目接口的权限判定
   → IamQueryFacade.resolveDataScope(tenantId, userId, 0) 也只合并租户级分配
```

**这不是缺陷，是既有实现的必然结果**，但它有两个直接后果，必须在设计阶段就写清：

| 后果 | 说明 |
|---|---|
| `project:*` 权限点**只对平台级与租户级角色生效** | 给 `ORG_*` 授予 `project:*` 是**无效授予**——配了也进不去，而且不报错 |
| 数据范围的解析基准是「租户级分配」 | 想实现「某企业管理员只看本企业项目」，正确做法是把这个人配成**租户级角色 + `ORGANIZATION` 数据范围**，而不是给他企业级角色 |

**三条备选路径**（决策 D1a，需评审）：

| 方案 | 做法 | 代价 |
|---|---|---|
| **A（本稿）** | 遵循 §44 的 `/api/v1/{module}/...` 与 §16 的 `/projects/:id/...`，项目权限只给租户级/平台级角色；企业级隔离靠**数据范围**而非企业级角色 | 「企业级角色直接管本企业项目」第一阶段不支持 |
| B | 扩展 M03 的 `OrganizationContextInterceptor` 支持项目路径 | 项目 → 企业的映射**需要查库**，纯正则做不到；且 M03 要了解「项目」概念，破坏边界 |
| C | 把项目 API 挂在 `/api/v1/organizations/{orgId}/projects/**` 下，复用现有拦截器 | 与 §44/§16 的 URL 约定冲突；且「不带企业上下文的项目查询」（我的所有项目）没有自然的 URL |

**本稿选 A**，理由：A 不需要任何跨模块改动就能落地，且 B/C 的收益（企业级角色直管项目）
可以用「租户级角色 + ORGANIZATION 数据范围」等价表达。**A 的代价必须在评审时被看见**：
如果项目方要求 `ORG_ADMIN` 能直接管理本企业项目，则必须选 B 或 C。

#### 4.1.3 本稿的判定依据：**两个维度各管一段，不是二选一**

```text
功能权限（能不能进「项目」这个功能）
   ← M03 权限点（project:view 等），@RequiresPermission
   ← 在项目接口上只由 平台级 / 租户级 角色提供（§4.1.2）

可见范围（能看见哪些项目）
   ← M03 数据范围快照（DataScopeSnapshot），由 M06 自行拼条件
   ← 按 DataScopeType 分支，不同分支用不同依据：
        ALL                     → 无附加条件
        ORGANIZATION            → project.organization_id IN (:organizationIds)      ← 靠项目归属
        DEPARTMENT              → EXISTS 成员关系，department_id IN (:departmentIds)  ← 靠成员关系
        DEPARTMENT_AND_SUB      → 成员关系，按 department_path 前缀匹配               ← 靠成员关系
        SELF                    → 成员关系（user_id = 自己）或 project.created_by = 自己
        CUSTOM                  → 第一阶段不支持 → PROJECT_DATA_SCOPE_UNSUPPORTED
```

**为什么 ORGANIZATION 走项目归属、DEPARTMENT 走成员关系**：

| 维度 | 为什么不能用另一种 |
|---|---|
| 企业级不能用成员关系 | 企业管理员看本企业全部项目是**职责**，而不是「我参与过的项目」。且新建项目时成员表可能还没写（创建者先落项目、再加成员），用成员关系会出现「刚建的项目自己看不见」 |
| 部门级不能用项目归属 | `project` 表**没有 `department_id` 列**（也不该有：项目不属于某个部门）。要加就得回答「跨部门项目归哪个部门」——这个问题没有正确答案 |

**这是本模块表结构与索引设计的直接来源**：`project.organization_id`（企业维度）
与 `project_member.department_id / department_path`（部门维度）**两套都要**，且都要有索引。

#### 4.1.4 部门路径前缀为什么必须支持（一个容易漏的细节）

M03 的 `DataScopeResolver` 在**企业级分配**下会调 `departmentSubtreePort` 展开子树；
但在**租户级分配**下**不展开**，只返回声明的部门标识，并在注释里写明
「由消费方按 path 前缀自行匹配」。而 §4.1.2 已经说明：项目接口上只有租户级分配生效。

```text
租户级角色 + DEPARTMENT_AND_SUB(departmentIds = [5])
   → M03 返回 departmentIds = [5]（未展开）
   → M06 必须自己判断「部门 5 及其子树」
   → 因此 project_member 必须落 department_path 快照，用 LIKE '/5/%' 前缀匹配
```

**若不落 `department_path`**：M06 只能对每个候选部门再调 M02 展开子树，
而「部门 5 的子树」可能包含几百个部门，于是每次列表查询都会产生几百次跨模块调用。
这是**必须落库快照**而不是「查询时实时解析」的决定性理由。

---

### 4.2 决策 D2：项目角色与 M03 权限点的分工（**避免「两种答案」**）

#### 4.2.1 问题

项目内的角色（负责人 / 成员 / 观察者）与 M03 的租户级角色**不是一回事**。
如果混用，会出现「这个人在项目里是什么身份」有两种答案：

```text
答案 1：他在租户里的角色是 TENANT_ADMIN
答案 2：他在项目 A 里是 VIEWER、在项目 B 里是 OWNER
```

#### 4.2.2 本稿的分工（**一条线各管一段，AND 关系**）

| 问题 | 唯一答案来源 | 机制 |
|---|---|---|
| 「这个人能不能使用**项目这个功能**」（横向能力） | **M03 权限点** | `@RequiresPermission("project:update")` |
| 「这个人**在这个项目里**是什么身份」 | **M06 的 `project_member.member_role`** | 领域服务 `ProjectMembershipPolicy` |
| 「这个人能不能**对这个项目**执行某个动作」 | **两者 AND** | 先过权限点（拦截器），再过项目角色（应用层） |

```text
删除项目成员（示例）：
  ① @RequiresPermission("project:member:manage")   ← 横向：你会不会「管成员」这件事
  ② ProjectMembershipPolicy.requireOwner(项目, 当前用户) ← 纵向：你在这个项目里是不是负责人
  两者都过才执行
```

**核心规则（写入契约）**：

> **项目角色不产生权限点，也不映射到权限点。**
> 项目角色只表达「业务语义上的三级身份」，其能力判定**只有一处实现**
> （`ProjectMembershipPolicy`），不注册进 M03 的 `iam_permission`。

#### 4.2.3 为什么不把项目角色做成「项目级权限点」

| 备选 | 为什么否决 |
|---|---|
| 为每个项目注册一组权限点（`project:{id}:member:manage`） | 权限点会随项目数量爆炸；且 M03 的权限点是**代码常量**（`IamPermissionCatalog` 的注释明确「若让租户在库里自定义，会出现同码不同义」），项目是运行期数据，两者本质冲突 |
| 把项目角色写进 M03 的角色表（scope = PROJECT） | 需要 M03 了解「项目」概念，破坏边界；且 `iam_user_role.scope_type` 只有 PLATFORM / TENANT / ORGANIZATION 三值 |
| 让项目角色直接携带权限位 | 等于在 M03 之外**再造一套权限定义**——AGENTS.md 明令禁止「同一规则两套实现」。而且两套权限一旦冲突，没有裁决者 |

#### 4.2.4 三级项目角色的能力定义（**唯一一处实现**）

| 项目角色 | 能力（业务语义） | 说明 |
|---|---|---|
| `OWNER`（负责人） | 管理成员与角色、改项目设置、归档项目、管理迭代/里程碑/标签/视图 | 一个项目**至少一个** OWNER |
| `MEMBER`（成员） | 查看项目全部内容、维护自己负责的内容、维护自定义字段取值 | 不能改成员与项目设置 |
| `VIEWER`（观察者） | 只读 | 用于跨部门旁听、外部协作方只读 |

**不变式**：

1. 一个项目**至少有一个 `ACTIVE` 状态的 `OWNER`**（最后一个负责人不可移除、不可降级、不可退出）
2. `project.lead_employee_id` 与「该项目的 OWNER」**不要求一致**，但**转移负责人**会同时改两者
3. 项目角色只对 `ACTIVE` 成员生效（`INACTIVE` 成员不参与任何判定）

> **第 2 条容易被当成冗余**：`lead_employee_id` 是「项目负责人」这个**展示与通知用的单一指向**
> （列表页要显示一行，不该为此聚合成员表）；`member_role = OWNER` 是**权限判定用的集合**。
> 两者允许不一致（例如临时共同负责），但**转移负责人**这个动作会同时更新，避免出现
> 「列表显示 A 是负责人、实际只有 B 能改设置」这种不一致。

#### 4.2.5 与 M07/M08 的关系（**留给它们，不由 M06 兜底**）

M07/M08 的写操作也要判定「我在这个项目里能不能写」。M06 通过 api 包提供：

```java
public interface ProjectQueryFacade {
    Optional<ProjectSnapshot> findById(long tenantId, long projectId);
    /** 判定某员工在某项目内的项目角色；不是成员时返回空。 */
    Optional<String> projectRoleOf(long tenantId, long projectId, long employeeId);
    boolean isProjectWritable(long tenantId, long projectId);   // 未归档且模块启用
}
```

**但 M06 不替 M07/M08 做权限判定**：`ProjectMembershipPolicy` 是 M06 的内部领域服务，
不对外暴露。M07/M08 拿到 `projectRoleOf` 的结果后**自己决定**要什么角色
（它们可能允许 `VIEWER` 评论，而 M06 不允许）。这是「机制归 M06、策略归消费方」。

---

### 4.3 决策 D3：不提供物理删除，只提供归档

§16 只要求「项目归档」，未要求删除。本稿**不提供 `DELETE /api/v1/projects/{id}`**。

| 理由 | 说明 |
|---|---|
| 跨模块孤儿数据 | 项目下会有 M07 需求、M08 任务/缺陷、M09 测试用例。M06 物理删除项目时，这些模块的数据**没有清理路径**（M06 不得依赖它们，无法联动） |
| 归档已能覆盖真实需求 | 「项目结束了」的正确表达是 `ARCHIVED`（可查、可恢复、只读），而不是「从系统里消失」 |
| 与 M05 的不可变思路一致 | 删掉一个项目会让它的历史协作痕迹消失，而「谁在这个项目里做过什么」正是审计要回答的 |

**代价**：误建的项目只能归档，列表里会积累。**缓解**：列表默认过滤 `ACTIVE`，
并提供 `status=ARCHIVED` 的独立视角；归档是**可逆**的（`unarchive`）。

> **§13 的权限命名示例里列了 `project:delete`**。本稿**不声明该权限点**，
> 理由如上。这是对 §13 示例的**有意偏离**，记为决策 D3，需评审确认。
> 若评审要求提供删除，正确做法是「软删除 + 归档」而不是 `DELETE`，
> 且必须同步评估 M07/M08 的数据处置。

---

### 4.4 决策 D4：自定义字段的读写路径（**M04 只给了读**）

#### 4.4.1 事实

| 能力 | M04 现状 |
|---|---|
| 读定义 / 读取值 | ✅ `CustomFieldFacade.definitions(tenantId, "project")` / `.values(tenantId, "project", entityId)` |
| 写定义 | ✅ 但只在 HTTP（`POST /api/v1/system/custom-fields`，权限 `system:custom-field:manage`） |
| **写取值** | ⚠️ **只在 HTTP**（`PUT /api/v1/system/custom-field-values`，同样要求 `system:custom-field:manage`），**没有 Facade** |

#### 4.4.2 三条候选写入路径

| 方案 | 合规性 | 问题 |
|---|---|---|
| A. M06 直接写 `core.sys_custom_field_value` | ❌ **禁止**（跨模块直接改数据库，§4.2） | — |
| B. M06 后端调 M04 的 HTTP 接口 | ❌ 不属 §4.2 允许的三种通信方式（Controller 调 Controller 的同构问题） | — |
| C. **M04 新增写入 Facade**，M06 通过 `com.nexora.system.api` 调用 | ✅ 合规 | 需要 M04 改动（§12） |
| D. **前端直连 M04 的 `PUT /custom-field-values`** | ✅ 合规（前端到后端本来就是 HTTP） | 权限语义错位：填自己项目的字段却要 `system:custom-field:manage`（那是**定义管理**权限）；且绕过了项目角色判定 |

**本稿选 C**，并**同时提供 D 作为只读兜底**（不，见下）：

```text
写路径（唯一）：
  前端 → PUT /api/v1/projects/{id}/custom-fields
       → M06 CustomFieldValueCommandService
          ① @RequiresPermission("project:custom-field:manage")
          ② ProjectMembershipPolicy.requireOwnerOrMember(项目, 当前用户)
          ③ ProjectCustomFieldValidator 校验（类型 + 引用完整性 + 必填）
          ④ 调 M04 新增的 CustomFieldWriteFacade.replaceValues(...)
```

**为什么必须新增 M06 自己的写入口，而不是让前端直连 M04**：

| 理由 | 说明 |
|---|---|
| 权限语义 | 「维护自定义字段**定义**」与「填自定义字段**取值**」是两个风险级别完全不同的动作。用同一个权限点会让任何能改定义的人自动能改所有项目的取值 |
| 项目角色 | 取值写入必须受项目角色约束（`VIEWER` 不能写）。M04 不知道项目角色，也无法知道 |
| 校验责任 | M04 明确声明「取值语义不由本模块校验」（`CustomFieldFacade` 的 Javadoc）。`user` / `department` 引用是否有效**必须由 M06 校验**，而校验只能在 M06 的命令服务里做 |

**因此 `PUT /api/v1/system/custom-field-values` 与 `PUT /api/v1/projects/{id}/custom-fields`
会成为两条写入同一张表的路径**。这不是「两套真相」（数据只有一份、都在 M04），
但是两条**权限口径不同**的入口。需要评审确认口径：

| 项 | 本稿建议 |
|---|---|
| M04 的通用接口 | 保留，定位为「系统管理员的批量维护通道」（`system:custom-field:manage`） |
| M06 的项目接口 | 定位为「业务用户的日常填写通道」（`project:custom-field:manage` + 项目角色） |
| 建议 M04 侧 | 在文档中写明二者分工，避免使用者以为「两个接口随便用哪个」 |

#### 4.4.3 明确**不复用** M04 的自定义状态与自定义标签

| M04 机制 | M06 是否复用 | 理由 |
|---|---|---|
| `sys_custom_field_definition` / `_value` | ✅ 复用（`entityType = "project"`） | 这是**通用扩展机制**，正是为业务模块准备的 |
| `sys_custom_status` | ❌ **不复用** | 它**只有定义、没有 Facade、没有取值存储**。M06 若要用，必须自建 `custom_status_code` 列并**自己校验 code 合法性**——而校验需要读 M04 的定义，却没有 Facade。~~**需查证/需 M04 补 Facade**~~ **已查证（2026-09-18）：结论成立**——`core.sys_custom_status` 无取值列/表（`V403__system_custom_fields.sql:70-89`），`com.nexora.system.api` 下**无 `CustomStatusFacade`**；但**存在定义管理的 HTTP 接口** `/api/v1/system/custom-statuses`（`CustomStatusController.java:49-50`），**M06 不得走 HTTP 跨模块调用**。见 `10-open-questions.md` Q18 |
| `sys_custom_tag` | ❌ **不复用** | 同上。且 M06 的标签（`project_label`）**需要取值**（项目挂哪些标签），M04 的表结构表达不了 |

**本稿的替代方案**：

- 「项目状态」第一阶段只提供**固定生命周期**（`ACTIVE` / `ARCHIVED`），不提供自定义状态
- 「项目标签」由 M06 **自有实体** `core.project_label` 提供（项目内私有，与 Plane 的 Label 模型一致）

> 这两条都是**从 §16 的业务清单里主动收缩**（§16 有「项目状态」「项目标签」）。
> 标签收缩得很少（自己实现）；状态收缩得多（不做自定义状态）。
> 记为决策 D7，理由与备选见 §14。

---

### 4.5 决策 D5：菜单如何登记进 M04（**模块自治 vs 集中清单**）

#### 4.5.1 问题

§4.3 要求「前端菜单动态注册」，菜单目录的权威在 M04（决策 D-1 已把菜单迁到 M04）。
但 M04 的 `SystemBootstrapInitializer.INITIAL_MENUS` 是**硬编码在 M04 里的清单，只含 M04 自己的页面**。
M06 的菜单怎么进去？

| 方案 | 做法 | 问题 |
|---|---|---|
| A. M06 迁移脚本直接 `INSERT core.sys_menu` | 跨模块直接改数据库 | ❌ 禁止（§4.2） |
| B. M06 后端调 M04 的 `POST /api/v1/system/menus` | 跨模块 HTTP | ❌ 不属允许的通信方式；且需要 `system:menu:manage` 这个运行期权限，启动初始化时拿不到 |
| C. 把 M06 的菜单加进 M04 的 `INITIAL_MENUS` | 改 M04 一处 | ⚠️ 可行但**每加一个模块都要改 M04**——M04 变成「全平台菜单的知识中心」，与模块自治冲突 |
| D. **Core 定义 `MenuCatalogContributor` 端口，各模块实现自己的菜单清单，M04 启动时统一收集入库** | 新增一个平台扩展点 | 需要 Core + M04 改动（小） |

**本稿选 D**，理由：这正是 §4.3「前端菜单动态注册」的落地形态；
且 C 的代价会随模块数量线性增长（还有 17 个模块要加菜单）。

```java
// com.nexora.core.module.MenuCatalogContributor（Core 新增）
public interface MenuCatalogContributor {
    /** 模块短名，用于日志与冲突提示。 */
    String moduleName();
    /** 本模块要登记的菜单项（幂等补齐，不覆盖已有值）。 */
    List<MenuItemSpec> menus();
}
```

**M04 侧的改动**：`SystemBootstrapInitializer` 注入 `List<MenuCatalogContributor>`，
把 `INITIAL_MENUS` 与本模块贡献的清单合并后统一走现有的 `ensureInitialMenus()` 逻辑。
**M04 现有的「不覆盖已有值」「上级未建立则跳过」两条纪律保持不变**。

**M06 侧**：`ProjectMenuCatalogContributor` 声明 M06 的菜单（见 `07-ui-pages.md` §3），
每个菜单带 `permissionCode`（`project:view` 等）。这样 M03 的 `VisibleMenuAssembler`
**无需任何改动**就能正确裁剪 M06 的菜单。

> **备选 C 作为降级方案**：若评审认为第一阶段不宜新增 Core 扩展点，
> 可以先用 C（在 M04 的清单里加 M06 的菜单），并把 D 列为第二阶段。
> 代价是 M06 交付时必须改 M04——这本身就是耦合，但改动可控（加几行常量）。

#### 4.5.2 前端侧栏的两套菜单源（**一个必须说清的不一致**）

| 菜单源 | 现状 | 用途 |
|---|---|---|
| 前端编译期注册表 `REGISTERED_MODULES` | 已有（`frontend/src/app/module-registry.ts`） | **当前侧栏的实际数据源**，按后端模块启停过滤 |
| 后端 `core.sys_menu` + M03 `visibleMenus` | 已有接口，**前端侧栏尚未消费** | 为动态菜单、角色-菜单配置页服务 |

**两者并存是既有事实**。M06 必须**两边都做**：登记前端模块（侧栏可见）
+ 贡献后端菜单（角色配置页可勾选、模块禁用时前端入口消失）。

**记为待评审项**：是否统一为「以后端 `sys_menu` 为唯一来源」。
若统一，前端 `REGISTERED_MODULES` 的定位会退化为「路由与组件的编译期映射」，
而不再决定侧栏内容。~~**需查证**：实施文档未规定这两套菜单源如何收敛。~~
**已查证（2026-09-18）：实施文档确实未规定收敛方式；「两套菜单源并存」属实**——前端 `REGISTERED_MODULES` 是编译期数组（`frontend/src/app/module-registry.ts:45-51`），后端 `IamQueryFacade.visibleMenus`（`IamQueryFacade.java:80`）**未被前端消费**（全前端搜索 0 命中）。**建议**：把「统一为以后端 `sys_menu` 为唯一来源」列为平台级待评审项（由 M03/M04 主导）。见 `10-open-questions.md` Q19。

---

### 4.6 决策 D6：跨模块依赖与降级（**模块可关闭是架构基线**）

#### 4.6.1 允许的依赖

```
Nexora_Project
   ├── Nexora_Core                     （上下文、权限端口、审计端口、模块守卫、统一响应与异常）
   ├── Nexora_Organization (M02) api   （企业存在性/可用性、员工在职、部门路径）
   ├── Nexora_IAM (M03) api            （数据范围快照、用户快照、有效权限）
   └── Nexora_System (M04) api         （自定义字段、字典、配置、Feature Flag）
```

| 依赖 | 用途 | 合法性 |
|---|---|---|
| `Nexora_Core` | `TenantContext` / `PermissionChecker` / `RequiresPermission` / `CommandSupport` / `AuditEventPublisher` / `ModuleGuardInterceptor` / `ModuleRegistry` / `Result` / `PageResult` / `NexoraError` | §4.2 Public API |
| M02 `organization.api` | `OrganizationQueryFacade.findOrganization`（企业是否存在/停用）、`findEmployee`（在职、主部门）、`listSubtree`（部门路径） | §4.2 Public API。M06 在 M02 之后交付，依赖方向与 §47 的开发顺序一致 |
| M03 `iam.api` | `IamQueryFacade.resolveDataScope`（数据范围）、`findUser`（成员显示名）、`effectivePermissions`（**可选**，用于详情页按钮级渲染） | §4.2 Public API |
| M04 `system.api` | `CustomFieldFacade`（字段定义与取值）、`DictionaryFacade`（优先级等）、`SystemConfigFacade`（项目配置项）、`FeatureFlagFacade`（项目级开关） | §4.2 Public API |

#### 4.6.2 明确禁止

| 禁止 | 原因 |
|---|---|
| 依赖 M07 / M08 / M09 | **依赖方向必须是「业务对象依赖项目」**，反过来会让 M06 的交付被未交付模块阻塞（§1） |
| 依赖 M05 | 审计走端口（`CommandSupport.audit`），**不需要编译期依赖 M05**。依赖它会让「M05 出问题时项目模块不可用」，而 M05 出问题时恰恰最需要继续记录 |
| 被其它模块引用 Entity / Mapper | 只能通过 `com.nexora.project.api` 或 HTTP |
| 其它模块直接写项目表 | 唯一写入口是本模块的命令服务 |
| M06 直接读 `core.sys_custom_field_value` / `core.sys_menu` | 必须走 Facade / 贡献端口 |

#### 4.6.3 降级策略（**逐依赖给出「对方不可用时怎么办」**）

**先把「不可用」分三类**，否则降级讨论会变成一团浆糊：

| 类别 | 含义 | 判定方式 |
|---|---|---|
| **① 模块被禁用** | `nexora.modules.<name>.enabled=false` | M00 `ModuleRegistry.isEnabled(name)` |
| **② Facade Bean 不存在** | 对方模块未装配（如裁剪部署、启动失败） | `ObjectProvider.getIfAvailable()` 返回 null |
| **③ 运行期调用失败** | 对方 Facade 抛异常 / 超时 | try-catch |

| 依赖 | ① 禁用 | ② Bean 不存在 | ③ 调用失败 |
|---|---|---|---|
| **M02** | 对方的**写**被拒，但 Facade **是读**、不受守卫影响 → 正常 | **M06 必须能启动**：Facade 注入用 `ObjectProvider`，缺失时进入「降级模式」 | 写操作**拒绝**（`PROJECT_ORGANIZATION_UNAVAILABLE`，503）：拿不到企业归属就不能建项目。读操作**降级显示**：企业名与员工名显示为 `#<id>`，并给出「组织模块不可用」提示条 |
| **M03** | 同上（`PermissionChecker` 端口实现在 M03，禁用不等于卸载 Bean） | 权限判定端口缺失 → **拒绝所有需要权限的操作**（`UNAUTHORIZED`），因为无法判定就不能放行 | 同上，**失败方向必须指向最小可见范围** |
| **M04** | 同上 | 自定义字段/字典/配置**全部降级为「无」**：详情页不渲染自定义字段区、字典下拉为空并提示、配置读默认值 | 同②；**不阻断项目本身的读写**（自定义字段是增强，不是核心） |

**两条硬规则**：

1. **降级方向永远指向「更严 / 更少」，不指向「更宽」**。
   拿不到数据范围就当作 `SELF`（M03 的 `DataScopeResolver` 在无分配时也是给 `SELF`），
   拿不到权限就不放行。**宁可让用户看不到，也不能让用户看到不该看的**。
2. **降级必须可见**：任何进入降级模式的接口都在响应里带提示（前端显示提示条），
   并记 WARN 日志 + 指标。静默降级会让「组织模块挂了」表现为「项目列表里企业名都是数字」，
   而没人知道为什么。

**M06 自己的禁用语义**（沿用 M01–M05 已确立的口径）：

| 操作 | 模块禁用后 |
|---|---|
| 写（创建/更新/归档/成员/迭代/里程碑/标签/视图/自定义字段） | 拒绝 → `MODULE_DISABLED` |
| 读（列表/详情/成员/迭代/里程碑/标签/视图） | **放行**（与 M05 同理：查不了自己的项目比模块被禁用更糟；且读放行才能查清「为什么写不进去」） |

#### 4.6.4 「项目统计」为什么第一阶段不做跨模块维度

§16 有「项目统计」。但任务数、完成率、缺陷数都在 M08，需求进度在 M07——而 M06 **不得依赖它们**。

| 阶段 | 统计内容 |
|---|---|
| 第一阶段（本稿） | **只统计 M06 自有数据**：成员数、迭代数、进行中迭代、里程碑完成率、自定义字段填写完整度、最近活跃时间 |
| 第二阶段 | 由 **M07/M08 反向提供**：它们订阅 M06 的 `ProjectCreatedEvent` 后，把「项目 → 任务数」的计数**推**给 M06（或 M06 提供 `ProjectMetricPort` 由它们实现）。方向仍是「消费方写、M06 读」 |
| 明确不做 | M06 主动调 M07/M08 的 Facade 拉统计（依赖方向反了，见 §1） |

> 这条决策的意义是**防止 M06 为了「统计好看」而破坏依赖方向**。
> 一旦 M06 依赖 M08，M06 就无法在 M08 之前交付——而 §47 的顺序是先 Project。

---

### 4.7 决策 D7：项目角色不建表（**对 §16 实体清单的一处偏离**）

§16 的「核心实体」列了 7 个，本稿落 **6 张表**，缺的是 `project_role`：

```text
§16 核心实体：project / project_member / project_role / project_label
              / project_cycle / project_milestone / project_view
本稿落库：    project / project_member /           project_label
              / project_cycle / project_milestone / project_view
              + project_doc_link（§3「项目文档入口」，§16 未列实体）
```

| 项 | 本稿选择 | 备选 |
|---|---|---|
| 项目角色 | **固定枚举 `ProjectRole`（OWNER / MEMBER / VIEWER），不建表** | 建 `core.project_role` 表（内置三条 + 允许租户自定义） |

**不建表的理由**：

1. 一旦建表并允许自定义，就必须回答「自定义项目角色能干什么」。答案只有两种：
   给它**权限位**（→ 在 M03 之外再造一套权限定义，违反 AGENTS.md）或
   给它**无权限**（→ 自定义角色没有意义）。**两个答案都不成立，所以问题本身不成立。**
2. Plane（§16 指定的参考项目）的项目角色也是**固定枚举**（Admin / Member / Viewer / Guest），
   没有可自定义的项目角色表。
3. 角色能力判定集中在一个领域服务里（`ProjectMembershipPolicy`），
   「只有一处实现」比「可配置」更重要——前者可测、可审计，后者只会带来配置漂移。

**代价**：租户不能自定义项目角色。**缓解**：三级角色已覆盖「负责人 / 执行者 / 旁观者」，
真实需求通常是「更细的成员分组」，那应该用**标签 + 视图**表达，而不是角色。

> **这是对 §16 实体清单的有意偏离，必须在评审时被看见**。
> 若评审坚持建表，代价是必须同时定义「自定义角色的能力来源」——本稿不建议。

---

## 5. 租户与企业双层隔离

| 层 | 强制手段 |
|---|---|
| 租户级 | 仓储方法**签名强制带 `tenantId`**，由 `TenantContext.requireId()` 提供；不提供「不带租户查全部」的重载 |
| 企业级 | 项目的 `organization_id` + 数据范围过滤（§4.1.3）。**注意：这不是「拒绝访问」，而是「列表里看不见」** —— 单条详情按 id 查询时若不在可见范围内，返回 **404 而不是 403**（不泄露「项目存在但不属于你」，与 M05 的同类决策一致） |

**平台级项目（`organization_id = 0`）本稿不支持**：

- 项目是**研发协作单元**，必然属于某个企业；`organization_id = 0` 语义上是「平台的项目」，
  而平台方没有研发项目，只有租户有。
- 因此 `project.organization_id` 是 `NOT NULL` 且 `CHECK (organization_id > 0)`。
- 这与 M05 的 `tenant_id = 0`（平台级审计）刻意不同：审计的**平台级动作真实存在**
  （平台管理员运维），项目的平台级动作不存在。

> **M03 的 `resolveDataScope` 在 `ORGANIZATION` 分支里有一种情况返回**「`organizationIds` 为空」
> （租户级角色声明了企业范围但没给具体企业），此时语义是「企业上下文本身即是范围」。
> **M06 在 `organizationId = 0` 的场景下无法解释这个空集合** → 本稿的处理是
> **把空集合视为「本租户全部项目」**（因为该用户是租户级角色，其企业范围声明在没有企业上下文时无意义），
> 并在响应里不提示。记为决策 D8，**需评审确认这个解释是否与 M03 的意图一致**。

---

## 6. 数据量与索引策略

M06 的数据特征与 M01–M05 都不同：**中等写入、高频列表查询、按项目聚合**。

| 特征 | 后果 |
|---|---|
| 写入：项目数少（单租户数百～数千），成员数中等（单项目数十～数百） | 索引可以比 M05 多，但仍要克制 |
| 查询：**几乎总带 `tenant_id`，且大量查询带「我的项目」语义** | `(tenant_id, ...)` 复合索引前导列固定为租户 |
| 可见性过滤是**所有列表查询的必经之路** | 部门维度的过滤必须能走索引（`project_member(tenant_id, department_id, project_id)`） |

### 6.1 关键索引与它们支撑的查询

| 索引 | 支撑的查询 |
|---|---|
| `uk_project_code (tenant_id, code)` | 项目编码唯一性 + 按编码查找 |
| `idx_project_tenant_org (tenant_id, organization_id, status, updated_at DESC)` | 企业级数据范围的项目列表 |
| `idx_project_tenant_status (tenant_id, status, updated_at DESC)` | 租户级（ALL）的项目列表 |
| `idx_project_lead (tenant_id, lead_employee_id)` | 「我负责的项目」 |
| `uk_project_member (tenant_id, project_id, employee_id)` | 成员唯一性 |
| `idx_project_member_user (tenant_id, user_id, member_status)` | 「我参与的项目」（`SELF` 数据范围） |
| `idx_project_member_department (tenant_id, department_id, project_id)` | 部门级数据范围（精确部门） |
| `idx_project_member_dept_path (tenant_id, department_path varchar_pattern_ops, project_id)` | 部门级数据范围（**子树前缀匹配**，§4.1.4） |

**`varchar_pattern_ops` 是刻意的**：`LIKE '/5/%'` 只有在 `pattern_ops` 操作符类下
才能用 btree 索引做前缀扫描；用默认操作符类会退化成顺序扫描。
这类「索引建了但用不上」的问题不会报错，只会在数据量上来后表现为「列表偶尔很慢」。

### 6.2 刻意不建的索引

| 不建 | 替代 |
|---|---|
| `project.name` 全文/模糊索引 | 关键字搜索走 `ILIKE '%kw%'`，数据量（单租户数千项目）下可接受。量级上来再上 `pg_trgm` |
| `project.description` 索引 | 不用于过滤 |
| `project_view.filter_json` 的 GIN 索引 | M06 不对视图的筛选条件做反向检索（筛选条件由前端解释） |
| `project_member.member_role` 单列索引 | 低基数（3 值），走 `(tenant_id, project_id, employee_id)` 或 `(tenant_id, employee_id, member_status)` 后过滤 |

---

## 7. 依赖关系

### 7.1 对外暴露（`com.nexora.project.api`，标 `@NamedInterface("api")`）

```
com.nexora.project.api
   ProjectQueryFacade        项目查询（供 M07/M08/M09 引用项目）
   ProjectSnapshot           项目只读快照
   ProjectMemberSnapshot     项目成员只读快照
   ProjectCycleSnapshot      迭代只读快照
   ProjectMilestoneSnapshot  里程碑只读快照
   ProjectLabelSnapshot      标签只读快照
   ProjectRole               项目角色枚举（对外共享契约类型）
   ProjectApiErrorCode       api 层可抛的错误码（沿用 M05 的做法）
```

**签名纪律**（沿用 M02/M04 已确立的做法）：

| 纪律 | 理由 |
|---|---|
| 所有方法**显式带 `tenantId`** | 不提供「不带租户」的重载，否则调用方很容易写出跨租户查询 |
| 引用项目**一律用 `projectId`**，不提供「按 code 查」给跨模块 | 编码是给人用的稳定标识，但项目可能被重建；跨模块引用用主键，与 M04 的 `menu_code` 决策相反——因为菜单**会被重建**，而项目**不会**（无物理删除，§4.3） |
| 快照**不含** `description` 等长文本 | M07/M08 需要的是「项目标识 + 名称 + 状态」，长文本会让快照变成实体搬运 |
| 快照**不含**自定义字段取值 | 需要的一方走 M04 的 `CustomFieldFacade`（M06 不代理，避免多一层无权限校验的读路径，与 M05 的 `AuditLogSnapshot` 不含 IP 同理） |

### 7.2 本模块内部分层（依据 §6）

```text
Nexora_Project/
├── api/                                   对外契约
│   ├── ProjectQueryFacade / ProjectSnapshot / ProjectMemberSnapshot
│   ├── ProjectCycleSnapshot / ProjectMilestoneSnapshot / ProjectLabelSnapshot
│   ├── ProjectRole（枚举）
│   └── ProjectApiErrorCode
├── application/
│   ├── command/                           ProjectCommandService、ProjectMemberCommandService、
│   │                                      ProjectCycleCommandService、ProjectMilestoneCommandService、
│   │                                      ProjectLabelCommandService、ProjectViewCommandService、
│   │                                      ProjectCustomFieldCommandService、ProjectDocLinkCommandService
│   └── query/                             ProjectQueryService、ProjectMemberQueryService、
│                                          ProjectStatisticsService
├── domain/
│   ├── model/                             Project、ProjectMember、ProjectCycle、ProjectMilestone、
│   │                                      ProjectLabel、ProjectView、ProjectDocLink（聚合）
│   │                                      ProjectCode / ProjectName / ProjectStatus / ProjectRole /
│   │                                      MemberStatus / CycleStatus / MilestoneStatus / ViewLayout /
│   │                                      ViewFilter / DepartmentRef / DateRange（值对象）
│   ├── repository/                        ProjectRepository、ProjectMemberRepository、
│   │                                      ProjectCycleRepository、ProjectMilestoneRepository、
│   │                                      ProjectLabelRepository、ProjectViewRepository、
│   │                                      ProjectDocLinkRepository
│   ├── service/                           ProjectMembershipPolicy（项目角色唯一实现）、
│   │                                      ProjectLifecyclePolicy、ProjectVisibilityResolver（数据范围 → 查询条件）、
│   │                                      ProjectCustomFieldValidator、ProjectCodePolicy
│   └── event/                             ProjectCreatedEvent、ProjectUpdatedEvent、
│                                          ProjectArchivedEvent、ProjectUnarchivedEvent、
│                                          ProjectMemberAddedEvent、ProjectMemberRemovedEvent、
│                                          ProjectMemberRoleChangedEvent、ProjectLeadChangedEvent、
│                                          ProjectCycleStatusChangedEvent、ProjectMilestoneCompletedEvent、
│                                          ProjectLabelChangedEvent、ProjectViewChangedEvent
├── adapter/
│   ├── input/
│   │   ├── web/                           ProjectController、ProjectMemberController、
│   │   │                                  ProjectCycleController、ProjectMilestoneController、
│   │   │                                  ProjectLabelController、ProjectViewController、
│   │   │                                  ProjectCustomFieldController、DTO
│   │   └── event/                         OrganizationEventListener（M02 事件：离职/部门变更/企业停用）
│   └── output/
│       ├── persistence/                   Entity、Mapper、仓储实现、ProjectBootstrapInitializer
│       └── external/                      （无）
├── infrastructure/
│   ├── ProjectMenuCatalogContributor      菜单贡献（§4.5）
│   ├── ProjectModuleGuardInterceptor      模块启停守卫（Core 实现 + 模块短名）
│   ├── ProjectConfigKeys                  本模块配置键常量
│   └── OrganizationFacadeAdapter          M02 Facade 的可选依赖包装 + 降级（§4.6.3）
└── ModuleConfiguration.java
```

---

## 8. 缓存策略

| 项 | 选择 | 理由 |
|---|---|---|
| 项目详情读 | **不缓存** | 详情页包含成员、迭代、里程碑的聚合视图，变更频繁；缓存收益低、失效面大 |
| 项目列表读 | **不缓存** | 列表带数据范围过滤，不同用户结果不同 → 缓存键会退化成「按用户」，命中率低 |
| **企业快照**（名称 + 可用状态） | **Redis 缓存**，key `nexora:project:org:{tenantId}:{orgId}`，**由 M02 的组织事件失效** | 列表页每行要显示企业名。一页 20 个项目通常只涉及 1–2 个企业，但仍应缓存以避免每次请求都打 M02 |
| **员工快照**（成员显示名） | **不缓存**（第一阶段） | 成员列表一次最多 100 人，逐个调 `findEmployee` 是 N+1 但可接受；**建议 M02 补批量接口**（§12）。缓存员工名会让「改名后显示旧名」持续存在，而姓名变更比企业状态变更频繁 |
| 字典 / 自定义字段定义 | 走 M04 的缓存 | M04 已有缓存与失效链路（`SysCacheInvalidationListener`） |
| 数据范围快照 | **不缓存** | M03 的 `EffectivePermissionResolver` 尚无缓存（`OPEN-DECISIONS.md` O-7）；M06 再缓存一层会让「权限变更后旧范围继续生效」，而权限变更必须立刻生效 |

> **与 M04「配置是热路径所以要缓存」的差异是有意的**：M06 的读路径都带
> **用户维度**（数据范围），缓存键会退化成按用户，命中率低而失效面大。
> 唯一值得缓存的是**与用户无关的元数据**（企业快照）。

---

## 9. 非功能要求

| 项 | 要求 |
|---|---|
| 唯一性 | 项目编码在 `(tenant_id, code)` 唯一；成员在 `(tenant_id, project_id, employee_id)` 唯一；标签编码在 `(tenant_id, project_id, code)` 唯一 |
| 并发 | 项目更新用乐观锁（`version` 列）——两人同时改项目设置时，后者收到 `PROJECT_CONCURRENT_MODIFICATION`（409），而不是静默覆盖 |
| 分页 | 列表默认 `pageSize = 20`，上限 100；成员列表上限 200 |
| 默认排序 | 项目列表 `updated_at DESC`（最近活跃的在前）；成员列表 `member_role` 等级 + `joined_at` |
| 归档项目 | 归档后**内容只读**：所有写接口返回 `PROJECT_ARCHIVED`（409），但成员/迭代/里程碑**仍可查看** |
| 二次确认 | 归档、转移负责人、移除成员、**降级最后一个负责人**需 `confirmed: true` |
| 审计 | 所有写操作走 `CommandSupport.audit`（§10） |
| 模块守卫 | 写拒绝、读放行（§4.6.3） |
| 启动初始化 | 不预置任何项目数据；**菜单**通过 `MenuCatalogContributor` 贡献（§4.5）；**平台默认配置**由 M04 的初始化器统一写入（M06 只贡献配置键清单） |
| 敏感值 | 项目表**不存任何凭据**（无 SSH / 无 Token / 无密码）。若自定义字段被用来存凭据，属**使用方违规**——M06 在写入自定义字段时对 `text` / `string` 类型做**敏感值形态检测**并拒绝（与 M05 的脱敏同一思路，但这里是**拒绝写入**，因为业务数据不该含凭据） |

---

## 10. 审计：哪些动作要审计、哪些算高危

**机制**：全部走 `CommandSupport.audit(auditPublisher, "project", action, resourceId, highRisk, detail)`，
调用点位于**持久化之后**。

**M06 不订阅任何事件来落审计**，也不发布「需要 M05 订阅」的事件——
因为 M06 的所有写操作都有命令服务调用点（M05 的 `06-event-contract.md` §3.3 判定流程的路径 A）。
这一点必须写清，否则会重复落库（M05 已明确该风险）。

| 动作 | action | 高危 | 二次确认 |
|---|---|:---:|:---:|
| 创建项目 | `project.create` | ❌ | — |
| 更新项目基本信息 | `project.update` | ❌ | — |
| 归档项目 | `project.archive` | ✅ | ✅ |
| 恢复归档 | `project.unarchive` | ❌ | — |
| 转移负责人 | `project.transfer-lead` | ✅ | ✅ |
| 添加成员 | `project.member.add` | ❌ | — |
| 移除成员 | `project.member.remove` | ✅ | ✅ |
| 变更成员项目角色 | `project.member.role-change` | ✅ | — |
| 创建 / 更新迭代 | `project.cycle.save` | ❌ | — |
| 关闭迭代 | `project.cycle.close` | ❌ | — |
| 创建 / 更新 / 删除里程碑 | `project.milestone.save` / `.delete` | ❌ | — |
| 完成里程碑 | `project.milestone.complete` | ❌ | — |
| 创建 / 更新 / 删除标签 | `project.label.save` / `.delete` | ❌ | — |
| 创建 / 更新 / 删除视图 | `project.view.save` / `.delete` | ❌ | — |
| 更新自定义字段取值 | `project.custom-field.update` | ❌ | — |
| 维护文档链接 | `project.doc-link.save` / `.delete` | ❌ | — |

**高危判定的依据**（三条，都要能说清「为什么它比别的动作危险」）：

| 高危动作 | 为什么 |
|---|---|
| `project.archive` | 归档会让**整个项目的所有写操作失效**（影响面是「一个项目」而不是「一条数据」），且 M07/M08 的数据会一并进入只读 |
| `project.transfer-lead` | 转移负责人等于**转移项目控制权**（新负责人可改成员与设置）。与 M03 的「授予 `PLATFORM_ADMIN`」同级 |
| `project.member.remove` | 移除成员会**同时收窄他的数据范围**（他可能因此看不到项目里的历史内容）。这是「隐性权限变更」，必须留痕 |
| `project.member.role-change` | 同上。降级 `OWNER → MEMBER` 与移除成员的影响相同 |

**`detail` 的内容禁令**（§57 + `CommandSupport.audit` 的 Javadoc）：

| 可以写 | 不可以写 |
|---|---|
| 项目编码、项目名、成员姓名、角色名、变更前后的角色 | 任何凭据、Token、连接串、自定义字段的**值**（值可能含敏感信息，且 M06 不保证其内容安全） |

> **「自定义字段的值不进审计」是刻意的**：自定义字段由租户自由定义（`text` 类型可以放任何东西）。
> 审计 detail 里放它，等于把「租户的任意文本」写进审计表，而 M05 的脱敏只认**键值形态**，
> 认不出「一段看起来正常的敏感信息」。**只记「改了哪几个字段」，不记「改成了什么」。**

---

## 11. 本阶段交付范围

| 交付物 | 本阶段 |
|---|---|
| 9 份设计文档 | 本次 |
| 领域模型与仓储 | 编码阶段 |
| 数据库迁移（V600–V699） | 编码阶段 |
| 后端 API + `ProjectQueryFacade` | 编码阶段 |
| 前端页面（项目列表 / 概览 / 迭代 / 里程碑 / 成员 / 设置 / 视图） | 编码阶段 |
| 单元 / 集成 / 架构测试 | 编码阶段 |
| M02 事件订阅（离职回收成员、部门变更刷新快照、企业停用失效缓存） | 编码阶段 |
| 自定义字段读写编排（**依赖 M04 新增写入 Facade**） | 编码阶段（含 M04 改动） |
| 菜单贡献（**依赖 Core 的 `MenuCatalogContributor` + M04 的收集逻辑**） | 编码阶段（含 Core/M04 改动） |
| 项目看板 / 项目时间线 | **不在本阶段**（属 M08 展示层，§3） |
| 跨模块项目统计（任务数 / 完成率） | **不在本阶段**（依赖方向约束，§4.6.4） |
| 项目文档存储（正文 / 附件） | **不在本阶段**，只存外部链接（§3，~~**需查证**~~ **已查证：实施文档未规划文档模块 → 有据**，`10-open-questions.md` Q17） |
| 自定义项目状态（`sys_custom_status`） | **不在本阶段**（M04 无 Facade，§4.4.3） |
| 项目模板 / 从模板创建 | **不在本阶段**（§16 未要求） |
| 项目导入导出 | **不在本阶段**（§16 未要求） |

---

## 12. 需要同步修改的其它模块（**必做，编码时一并做**）

| 模块 | 改动 | 原因 |
|---|---|---|
| **M03** `IamPermissionCatalog` | ① `PLATFORM_ADMIN.crossModulePrefixes` 补 `"project:"`；② `TENANT_COMMON_CROSS` 补 `"project:"`（OWNER 与 ADMIN 共用）；③ `TENANT_MEMBER` 的 `crossModulePrefixes` 由 `List.of()` 改为 `List.of("project:view", "project:member:view")` | 否则「权限点注册了但没人有」——管理员进不去项目页且**不报错**（M04/M05 已连续踩过）。**`ORG_*` 一律不补**，理由见 §4.1.2 |
| **M03** 文档 `05-permission-matrix.md` | 补一条说明：项目接口上企业上下文为 0，企业级角色不参与 `project:*` 判定 | 避免使用者「配了 `ORG_ADMIN` 却不生效」而无从排查 |
| **M00** `Nexora_Core` | ① 新增 `com.nexora.core.module.MenuCatalogContributor`（§4.5）；② **上提** `JsonbStringTypeHandler` 到 `com.nexora.core.persistence`（M06 的 `project_view.filter_json` 需要 `jsonb` 绑定，而 M04 的实现位于 `adapter` 包内、跨模块不可引用） | 两者都是平台级基础设施，与已上提的 `CommandSupport` / `ModuleGuardInterceptor` / `CurrentOperatorResolver` 同一先例 |
| **M04** `SystemBootstrapInitializer` | 注入 `List<MenuCatalogContributor>`，把本模块 `INITIAL_MENUS` 与各模块贡献的菜单合并后统一走现有 `ensureInitialMenus()` | 落地 §4.3 的「菜单动态注册」，避免 M04 成为全平台菜单清单的中心（§4.5） |
| **M04** `com.nexora.system.api` | 新增**自定义字段写入** Facade（如 `CustomFieldWriteFacade.replaceValues(long tenantId, String entityType, long entityId, Map<Long,String> values)`），并明确它与现有 HTTP 接口的分工 | M06 需要一条合规的取值写入路径（§4.4.2） |
| **M04** `JsonbStringTypeHandler` | 迁移到 Core 后，M04 侧改为引用 Core 版本（删除副本） | 避免两份实现（AGENTS.md：同一规则只能有一个可信实现） |
| **M04** 文档 `06-event-contract.md` §4 | 「`Nexora_Audit` (M05) 订阅本模块全部事件」→ **不订阅**（M05 已提出该修正，尚未落地） | 避免 M06 的作者照抄该表，误以为「发事件就算审计」 |
| **M02** 文档 `06-event-contract.md` §4 | 「`Nexora_Audit` (M05) 订阅本模块全部事件」→ **不订阅**；同时把 M06 的订阅行补上实际动作（见 §13） | 同上；并让 M06 的订阅契约有据可依 |
| **M05** | **无需改动** | M06 的审计走端口，M05 不需要认识项目 |
| **M07 / M08 / M09** | 交付时通过 `com.nexora.project.api` 引用项目 | 依赖方向正确 |

---

## 13. 与既有代码的对齐检查

| 项 | M00–M05 现状 | M06 的对齐动作 |
|---|---|---|
| Schema | M01–M05 全在 `core` | **`core`**（`V1__init_schemas.sql` 的 `core` 注释覆盖 M01–M05，需确认是否扩到 M06，见 §14 D12） |
| 迁移号段 | V100 / V200 / V300 / V400 / V500 | **V600–V699**，目录 `db/migration/project/` |
| 错误码 | 各模块 `XxxErrorCode implements NexoraError` | `ProjectErrorCode` 定义在 `com.nexora.project.domain` |
| 事件可见性 | `domain.event` + `@NamedInterface("events")` | 同（M06 发布事件需导出给 M07/M08/M09） |
| 模块守卫 | 各模块 `XxxModuleGuardInterceptor`（Core 实现 + 模块短名） | 用 Core 的 `ModuleGuardInterceptor`，短名 `project` |
| 操作人解析 | Core 的 `CurrentOperatorResolver` | 用 Core 版本 |
| 审计 | `CommandSupport.audit(...)`（14 个调用点） | 新增 16 个调用点（§10），**不改 Core** |
| 租户隔离 | 仓储签名带 `tenantId` | 同，且**额外强制数据范围**（§4.1.3） |
| 乐观锁 | M01–M05 未使用 `version` 列 | M06 **首次引入**（§9），仅用于 `project` 表；需确认是否与其它模块的约定冲突（§14 D13） |
| 数据范围 | M03 提供 `DataScopeSnapshot`；M05 **不接入** | M06 **接入**（这是 M06 与 M05 的关键差异：项目数据**有**企业/部门维度） |
| 缓存 | M04 Redis + 事件失效；M05 刻意不缓存 | M06 只缓存企业快照（§8） |
| 前端模块注册 | `REGISTERED_MODULES`（编译期） | 新增 `modules/project/module.ts` 并登记 |
| 菜单 | M04 硬编码清单 | 走 `MenuCatalogContributor`（§4.5） |

---

## 14. 待评审确认的设计决策

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D1 | 项目可见性的判定依据 | **两个维度各管一段**：企业级靠 `project.organization_id`，部门/个人级靠成员关系（§4.1.3） | 只用项目归属（部门级无法表达）／只用成员关系（企业级会漏） |
| D2 | 企业级角色能否管理项目 | **不能**（项目接口上 `OrganizationContext` 为 0，`ORG_*` 不参与判定）；企业级隔离靠**数据范围** | 扩展 M03 的 `OrganizationContextInterceptor`（需查库，破坏边界）／项目 API 挂到 `/organizations/{id}/projects`（与 §44/§16 冲突） |
| D3 | 是否提供物理删除项目 | **不提供**，只提供归档（可逆） | 提供 `DELETE`（跨模块孤儿数据无清理路径；§13 示例中的 `project:delete` 未被采纳） |
| D4 | 项目角色与权限点的关系 | **职责分离 + AND 判定**：权限点管横向能力，项目角色管纵向范围；项目角色**不产生权限点** | 项目角色映射到权限点（两套权限真相） |
| D5 | 自定义字段取值的写入路径 | **M04 新增写入 Facade**，M06 提供项目级写入口并做校验与项目角色判定 | 前端直连 M04 的通用接口（权限语义错位、绕过项目角色） |
| D6 | 项目文档入口的实现 | 只存**外部链接**（`project_doc_link`），不做文档存储 | 做文档存储（需 M19 + 实施文档未规划文档模块，~~**需查证**~~ **已查证：模块清单无文档模块 → 本决策有据**） |
| D7 | 是否复用 M04 的自定义状态/标签 | **不复用**（无 Facade、无取值存储）；标签由 M06 自有实体实现，自定义状态第一阶段不做 | 复用（需 M04 补 Facade 与取值约定） |
| D8 | `resolveDataScope` 返回空 `organizationIds` 时的语义 | 视为「本租户全部项目」（§5） | 视为「无可见项目」（更严但会让企业级角色看不到任何项目，**需确认 M03 意图**） |
| D9 | 项目角色是否建表 | **不建表**，固定枚举（对 §16 实体清单的有意偏离，§4.7） | 建 `project_role` 表并允许自定义（必须回答「自定义角色能干什么」，两个答案都不成立） |
| D10 | 菜单登记机制 | **Core 新增 `MenuCatalogContributor`**，各模块贡献自己的菜单（§4.5） | 把 M06 菜单加进 M04 的 `INITIAL_MENUS`（每加模块都改 M04） |
| D11 | 部门级范围用快照列还是实时解析 | **落 `department_id` + `department_path` 快照**，由 M02 事件刷新 | 查询时实时调 M02 展开子树（单次列表查询可能几百次跨模块调用） |
| D12 | `core` schema 的注释是否扩到 M06 | **不改已应用迁移**（硬约束）；在本模块文档中说明「`core` 实际已承载 M06」 | 新增迁移修改 schema 注释（改注释需新迁移，收益为零） |
| D13 | 是否引入乐观锁 `version` 列 | **引入**（仅 `project` 表） | 不引入（并发编辑静默覆盖） |
| D14 | 项目列表是否支持关键字搜索 | 支持（`ILIKE '%kw%'`，不建索引） | 不支持（体验差）／建 `pg_trgm` 索引（第一阶段不必要） |
| D15 | 项目编码的格式与唯一性 | `^[A-Z][A-Z0-9]{1,9}$`，`(tenant_id, code)` 唯一 | 仅唯一不校验格式（会出现大小写/特殊字符不一致） |
| D16 | 跨模块项目统计 | **不做**；第二阶段由 M07/M08 **反向推**计数（§4.6.4） | M06 调 M07/M08 的 Facade（依赖方向反了，会让 M06 被未交付模块阻塞） |
| D17 | 归档项目是否允许读取 | **允许**（只读） | 完全隐藏（「项目消失了」比「项目只读」更糟） |
| D18 | 最后一个负责人的移除/降级 | **拒绝**（`PROJECT_LAST_OWNER_REMOVAL`） | 允许（项目会失去唯一能改设置的人） |
| D19 | 成员身份锚定在员工还是账号 | **锚定员工**（`employee_id NOT NULL` + `user_id` 可空） | 只存 `user_id`（M02 的离职事件按 `employeeId` 发布，需额外解析且离职后可能无账号） |
| D20 | 项目详情不在可见范围内时返回 | **404**（不泄露存在性，与 M05 一致） | 403（可枚举项目数量） |

---

## 15. 本稿的三处主动收缩（**已明确标注，不是遗漏**）

| # | 收缩项 | §16 原文 | 收缩理由 | 何时可恢复 |
|---|---|---|---|---|
| 1 | 自定义项目状态 | 「项目状态」 | M04 的 `sys_custom_status` 只有定义、无 Facade、无取值存储（§4.4.3） | M04 补 Facade 与取值约定后 |
| 2 | 项目文档存储 | 「项目文档入口」 | 实施文档未规划文档/知识库模块；M19 Storage 未交付（§3） | 有文档模块规划后（~~**需查证**~~ **已查证：确无规划**） |
| 3 | 跨模块项目统计 | 「项目统计」 | M06 不得依赖 M07/M08（§4.6.4） | M07/M08 交付后，由它们反向推送计数 |

> **三处收缩都不是「做不完」，而是「现在做会做歪」**。
> 把它们写进文档的目的，是让评审看见边界在哪、以及恢复的条件是什么——
> 而不是让后来的人以为「这里忘了做」。

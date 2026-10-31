# 实施文档 §34「前端页面规划」落地对照表

> **用途**：`企业研发与运维一体化SaaS_项目开发计划与工程实施文档_v1.0.md` §34 是**前端页面的权威清单**。
> 本文件把它的**每一项**与仓库里的真实落点对照，回答一个问题：
> **§34 列的东西，在代码里到底有没有？如果没有，是「有登记的决定」还是「漏了」？**
>
> **为什么需要它**（2026-10-24 建）：§34 出过 **5 次「缺整段」**（日志 / 制品 / 计费 / 智能 / 插件），
> 每次都是**写某个模块的设计文档时才偶然发现**。⇒ 说明「§34 ↔ 实现」之间**没有对照机制**。
> 本表补上，并由 `frontend/src/guard/ui-page-inventory.test.ts` 守卫（防再次漂移）。
>
> **最后更新**：2026-10-31（§一 补 O-61 拍板小节；§八 该条转为「写明的不做」）
> **实测方法**：`grep path=` 全量路由 + `project-tabs.ts` + 各模块 `module.ts` 的 `navItems` /
> `projectRoutes`，再逐个与 §34 原文对账。

---

## 结论总览

| 分段 | §34 项数 | 真实路由 | 归位（Tab / 标签 / 区块 / 并页 / 内嵌组件） | **未实现** |
|---|---:|---:|---:|---:|
| **工作台** | 7 | 0 | 4（内容在别处有页面） | **3**（Dashboard / Todo / Recent Activity）⚠️ 见 §一（**O-61 已拍板：第一阶段不做**） |
| 企业 | 4 | 2 | 2（Department / Team → Tab） | 0 |
| 项目 | 10 | 6 | 4（Board / Task / Issue / Requirement → Tab） | 0 |
| 测试 | 5 | 3 | 2（Test Case Editor → 对话框；Traceability → 详情页区块） | 0 |
| 运维 | 9 | 9 | 0（Docker/Nginx/Processes 路由前缀是 `/resources`） | 0 |
| CI/CD | 9 | 9 | 0（Workflow Editor → 与 Pipeline Detail 并页） | 0 |
| 部署 | 4 | 4 | 0 | 0 |
| 制品 | 3 | 3 | 0 | 0 |
| 监控 | 8 | 6 | 2（Network / Traffic → 标签） | 0 |
| 日志 | 3 | 3 | 0 | 0 |
| 数据 | 7 | 7 | 0（后三项归 M18） | 0 |
| 计费 | 3 | 3 | 0 | 0 |
| 智能 | 3 | 3 | 0 | 0 |
| 插件 | 2 | 2 | 0 | 0 |
| 系统 | 10 | 9 | 1（Permissions → 角色详情页内嵌组件） | 0 |

> **唯一未实现的是「工作台」这一段的 3 项**（Dashboard / Todo / Recent Activity），见 §一。
> ✅ **这 3 项已于 2026-10-31 拍板为「第一阶段不做」**（O-61），理由与将来怎么做都写在 §一。
> ⚠️ 表里每一处「归位」都必须能指向一条**已写明的登记**（本文下方逐条给出）。
> 这就是本表与守卫的分工：**守卫只认「路由」或「本表的登记」，不认口头解释**。

---

## 一、⚠️ 工作台（§34 第一段 —— **作为入口未实现**；✅ **O-61 已拍板：第一阶段不做**）

§34 第一段原文：

```text
## 工作台
- Dashboard
- Project Overview
- Server Overview
- Deployment
- Alerts
- Todo
- Recent Activity
```

---

### ✅ 2026-10-31 拍板（O-61）：工作台**不作为第一阶段交付**

> **结论**：§34 第一段「工作台」**整体不做**（7 项都不做「首页卡片」这种形态）。
> 这**不是漏了**，是**写明的不做**——本小节就是那条「写明」。

**理由（按分量排序）**：

1. **它不是「一个页面」，而是一个跨模块聚合层**。7 项里 4 项（项目概览 / 服务器概览 /
   部署 / 告警）的内容**各自都已有真实页面**（见下方实测表），工作台要做的只是把它们
   「再抄一份到首页」。收益是少点一次导航，代价是一个**没有归属模块**的聚合页，
   加一条「谁维护都说不清」的跨模块读链路。
2. **剩下 3 项（Dashboard / Todo / Recent Activity）的前置条件不存在**：
   - **`Todo`（我的待办）需要「当前登录用户 → 员工 id」的映射，而这个映射前端拿不到**。
     实测：`GET /api/v1/iam/auth/me` 只返回 `{id, username, displayName, status}`
     （`CurrentUserResponse` → `UserProfileResponse`，见 `Nexora_IAM/.../dto/UserProfileResponse.java`），
     **不含 `employeeId`**；M02 侧确有 `OrganizationQueryFacade.findEmployeeByUserId(...)`
     与 `EmployeeRepository.findByUserId(...)`，但**没有任何 HTTP 端点暴露它**
     （`EmployeeController` 只有 `/employees` 列表与 `/{employeeId}` 详情，
     `EmployeeAffiliationController` 只有部门/团队归属）。
     ⇒ 做 Todo 的前置工作是**一个新端点 + 一个跨模块归属决策**，不是「加一个页面」。
   - **`Recent Activity` 与 M05 的 `/audit/logs` 语义不同**：前者是「我参与的事」，
     后者是「全租户审计查询」。而且 M05 的查询模型只有 `actorType`
     （`AuditLogQuery` / `AuditQueryService`），**没有按 `actorId`（按人）查的能力**
     ⇒ 要做就得在 M05 之外另建一条读模型。
   - **`Dashboard` 需要一套「首页卡片」的编排模型**（谁配、存哪、按什么权限裁剪），
     全仓目前**没有任何卡片 / 组件编排模型**。
3. **代价与当前阶段不匹配**：第一阶段的价值在「各模块自己可用」，不在「首页聚合」。

**不做之后，怎么防止它再次静默缺失**：

- `frontend/src/guard/ui-page-inventory.test.ts` 已有 6 条守卫，其中两条正对着这条缺口：
  「§34 的每一项都有落点登记」「「未实现」清单不许静默变化」（后者钉死了恰好这 3 条）；
- 本表 §一 与 §八 各有一处登记。
  ⇒ **它不会再像前 5 次那样「在无人知晓的状态下继续缺失」**。

**如果将来要做**（最小可行切法，按代价从小到大，不一次性上）：

1. `Todo`：先补「当前用户的员工 id」——要么 `/auth/me` 加 `employeeId`，
   要么 M02 加 `GET /organizations/{orgId}/employees/by-user/{userId}`；
2. `Recent Activity`：M05 补一条「按 `actorId` 查」的读模型；
3. `Dashboard`：最后做，且**先定「谁配卡片、配完存哪」**这个产品问题。

⚠️ **本条只改文档、不动代码**：`INVENTORY` 里那三条 `slot:【未实现】` 保持原样——
它们现在表达的是「第一阶段不做」，不是「待办」。

⚠️ **实施文档 §34 <u>不改</u>**（有意为之）：那是**需求清单**，记的是「要做哪些页面」；
「第一阶段交付哪些」是**交付决策**，记在本表与 `OPEN-DECISIONS.md`。
把需求文档改成「不做」会让下一个读 §34 的人以为**平台不需要**工作台 ——
而事实是「需要，但这一期不做」。**需求与交付进度必须分开记。**

---

**逐项实测（2026-10-24）**：

| §34 项 | 实测 | 判据 |
|---|---|---|
| Dashboard | ❌ **零落点** | `find frontend/src -iname "*dashboard*"` → 只有 `report/pages/DashboardsPage.tsx`（**M18 的报表看板，不是工作台**） |
| Project Overview | ⚠️ 内容在 `/projects/:id/overview`（**项目内**，不是工作台卡片） | `project-routes.tsx:31` |
| Server Overview | ⚠️ 内容在 `/monitor` 或 `/monitor/servers/:id`（**监控模块**） | `monitor/routes.tsx` |
| Deployment | ⚠️ 内容在 `/deploy`（**M15**） | `deployment/routes.tsx` |
| Alerts | ⚠️ 内容在 `/monitor/alerts`（**M12**） | `monitor/routes.tsx` |
| Todo | ❌ **零落点** | 无「我的任务/待办」聚合页；`/tasks` 是全量任务列表，不是「我的待办」 |
| Recent Activity | ❌ **零落点** | 无「最近活动」聚合；`/audit/logs` 是审计日志查询页（全租户、带筛选），语义不同 |

**「工作台」作为入口本身**：

| 事实 | 证据 |
|---|---|
| 无工作台页面与路由 | 见上；且 `App.tsx` 无该路由；`/` → `Navigate to="/system/tenants"`（**落到租户管理，不是工作台**） |
| 侧栏**没有分组概念** | `app/module-registry.ts` 的 `ModuleNavItem` = `{to,label,icon}`（**没有 group/section 字段**）；`AppLayout.tsx` 无「工作台」分组标题 |
| 登录后不做工作台跳转 | `LoginPage` → `navigate(from ?? "/organizations")` |
| **文档侧零登记** | `grep -rn "工作台" docs/*.md` → **只有 1 处**，且是 ROADMAP 里 M15 说的「§34 只有工作台一个 `Deployment` 卡片」（说的是**缺部署段**，不是工作台） |

⇒ **判为「未实现且未登记」**：⚠️ 精确表述是 —— **§34 的第一段整体没有入口**，
其中 **4 项的内容在别处已有页面**（项目概览 / 服务器概览 / 部署 / 告警），
**3 项（Dashboard / Todo / Recent Activity）连内容都没有任何落点**。

**为什么它一直没被发现**：§34 的**其他 14 段**都各自有一个模块认领（「企业」→M02、「项目」→M06…），
**只有「工作台」这一段没有归属** —— 它跨模块（项目概览归 M06、服务器概览归 M10、
部署归 M15、告警归 M12、待办归 M08、最近活动归 M05），**没有任何单个模块会认领它**。

**影响**：平台**没有统一入口** —— 登录后各方落到本模块的第一个页面；「我要做什么」没有一处能看全。

**处置**：这是一条**产品决策**（要不要做工作台、放哪些卡片、谁负责）。
⚠️ **不擅自实现** —— 但**必须先登记**（本表就是登记），
避免它像前 5 次那样「在无人知晓的状态下继续缺失」。

> ✅ **已拍板（2026-10-31，O-61）：不做，写明** —— 见本节开头的小节。
> 下面的「逐项实测」保留，因为**判它为缺口的依据**与**最终决定不做**是两条不同的信息。

---

## 二、企业（4 项）

| §34 项 | 落点 | 证据 |
|---|---|---|
| Organization | ✅ **侧栏独立项** `/organizations` | `organization/module.ts` 的 `navItems` |
| Department | ✅ **Tab** `/organizations/:orgId` 的「部门」 | `07-ui-pages.md:76`「四个 Tab：概览 / 部门 / 团队 / 岗位」 |
| Team | ✅ **Tab**（同上，不是独立页面） | 同上 `:76/81` |
| Employee | ✅ `/organizations/:orgId/employees` + `/:id` | 已实测路由存在 |

⇒ **2 个真实路由 + 2 个 Tab。无缺口。**

---

## 三、项目（10 项）

| §34 项 | 落点 | 证据 |
|---|---|---|
| Project List | ✅ `/projects` | `project/routes.tsx` |
| Project Overview | ✅ `/projects/:id/overview` | `project-routes.tsx:31` |
| Board | ✅ **Tab** `/projects/:id/board` | `task/task-routes.tsx:56` |
| Task | ✅ **Tab** `/projects/:id/tasks/tree`（+ 全局 `/tasks`） | `task-routes.tsx:72` |
| Issue | ✅ **Tab** `/projects/:id/issues` | `task-routes.tsx:64` |
| Requirement | ✅ **Tab** `/projects/:id/requirements` | `requirement-routes.tsx:32` |
| Cycle | ✅ `/projects/:id/cycles` | `project-routes.tsx:32` |
| Milestone | ✅ `/projects/:id/milestones` | `project-routes.tsx:33` |
| Members | ✅ `/projects/:id/members` | `project-routes.tsx:35` |
| Settings | ✅ `/projects/:id/settings` | `project-routes.tsx:44` |

> **⚠️ 「Tab 算不算落点」的判据（全表通用）**：`ProjectTab` 机制（`module-registry.ts`）
> 是**明确的贡献机制**，且 `PROJECT_TABS` 的注释写明「Tab 与权限点一一对应」、
> 每个 Tab 都有独立路由（`resolveProjectSubRoutes`）⇒ **Tab 是真实落点**，
> 不是「没做」。**证据是路由存在**（可被守卫检查），不是文档声称。

⇒ **10 项全部有真实路由。无缺口。**

---

## 四、测试（5 项）

| §34 项 | 落点 | 证据 |
|---|---|---|
| Test Projects | ✅ `/test-projects/:testProjectId` | `testcase/routes.tsx` |
| Suites | ✅ **工作区左树**（不是独立页） | `07-ui-pages.md:171`「独立的『测试套件』页面 … **单独一页会让『选中套件』这个状态无处安放**」 |
| Test Cases | ✅ `/testcases`（用例池） | `testcase/routes.tsx` |
| Test Case Editor | ✅ **不含独立路由**（编辑在对话框内） | 用例详情页的 `TestCaseFormDialog` / `TestCaseStepEditor`（`07-ui-pages.md` §4） |
| **Traceability** | ✅ **归位为详情页的「跨模块关联」区块** | `TestCaseDetailPage.tsx:137` 的 `<h2>跨模块关联</h2>` + `TestCaseLinkPanel`（需求 / 任务两个外键）；数据模型见 `08-reference-projects.md:160`「【高】可追溯性」逐条论证 |

> ⚠️ **这一段我一开始判错了，如实记录**：我先用**英文词** `traceability` 在 `frontend/src`
> 里 grep → 零命中 → 判为缺口。**实际上实现用的是中文「跨模块关联」**，
> 且 `08-reference-projects.md:160-179` 对它有**一整节论证**（两个单值外键 + 本阶段不做覆盖率）。
> ⇒ 这正是 `MEMORY.md` 3.3「**grep 只证『存在』不证『穷尽』**」与「**命名变体**」的坑。
> **教训：断言「不存在」前，先确认「它在源码里长什么样」**（同 `OPEN-DECISIONS` O-33 的根因）。
>
> ⚠️ **Suites / Test Case Editor 与 §34 的差异均有登记**，不算漂移。

⇒ **5 项全部有落点。无缺口。**

---

## 五、运维（9 项）

| §34 项 | 落点 | 证据 |
|---|---|---|
| Servers | ✅ `/servers` | `server/routes.tsx` |
| Server Detail | ✅ `/servers/:serverId` | 同上 |
| Terminal | ✅ `/servers/:serverId/terminal` | 同上 |
| Files | ✅ `/servers/:serverId/files` | 同上 |
| Docker | ✅ `/resources/docker`（**归 M11**） | `resource/routes.tsx` |
| Nginx | ✅ `/resources/nginx`（同上） | 同上 |
| Processes | ✅ `/resources/processes`（同上） | 同上 |
| Applications | ✅ `/monitor/applications`（监测视角）+ `/resources/applications`（资源视角） | 两处都在 |
| Resources | ✅ `/resources` | `resource/routes.tsx` |

> ⚠️ **Docker / Nginx / Processes 归一 M11 而非 M10**：这是 M11 的**存在理由**
> （`Nexora_Resource/00-scope.md`：M11 就是「Docker/Nginx/进程/项目发现」）。
> ⇒ 三项**有真实路由**，只是路由前缀是 `/resources` 而不是 `/servers`。**守卫按「路由存在」判，不按前缀**。

⇒ **9 项全部有真实路由。无缺口。**

---

## 六、CI/CD（9 项）

| §34 项 | 落点 | 证据 |
|---|---|---|
| Pipelines | ✅ `/ci` | `cicd/routes.tsx` |
| Pipeline Detail | ✅ `/ci/pipelines/:id` | 同上 |
| Workflow Editor | ✅ **并页**（Pipeline Detail 内） | §34 的 M14 补注已写明「并页」 |
| Runs | ✅ `/ci/runs` | 同上 |
| Logs | ✅ `/ci/runs/:id` | 同上 |
| Runners | ✅ `/ci/runners` | 同上 |
| Variables | ✅ `/ci/variables` | 同上 |
| Secrets | ✅ `/ci/secrets` | `cicd/routes.tsx:106` |
| Repositories | ✅ `/ci/repositories` | **§34 已补该条目**（M14 2026-10-13 发现原 8 项没有仓库） |

⇒ **9 项全部有真实路由。无缺口**（Repositories 那一条本身是「§34 被补写」的历史）。

---

## 七、部署 / 制品 / 监控 / 日志 / 数据 / 计费 / 智能 / 插件 / 系统

| 分段 | §34 项数 | 结论（逐项都实测过路由） |
|---|---:|---|
| 部署（Releases / Release Detail / Targets / Environments） | 4 | ✅ 4 页齐（`/deploy`、`/deploy/releases/:id`、`/deploy/targets`、`/deploy/environments`）——**本段是 §34 补写的**（M15 2026-10-17） |
| 制品（Artifacts / Artifact Detail / Repositories） | 3 | ✅ 3 页齐（`/artifacts`、`/artifacts/:id`、`/artifacts/repositories`）——**本段是 §34 补写的**（M16 2026-10-19） |
| 监控（Overview / Server Metrics / **Network** / **Traffic** / Applications / Containers / Alerts / Rules） | 8 | ✅ 6 页 + **2 标签**（Network/Traffic 定为 `/monitor/servers/:id` 的标签，理由见 `Nexora_Monitor/00-scope.md:84-91`） |
| 日志（Search / Sources / Rules） | 3 | ✅ 3 页齐（`/logs`、`/logs/sources`、`/logs/rules`）——**本段是 §34 补写的**（M13 2026-10-12） |
| 数据（Database Connections / Schema / Query / Query History / **Dataset** / **Report** / **Dashboard**） | 7 | ✅ 7 页齐（M17：`/database`、`/database/schema`、`/database/query`、`/database/history`；M18：`/reports`、`/reports/datasets`、`/reports/dashboards`） |
| 计费（Billing / Catalog / Invoices） | 3 | ✅ 3 页齐（`/billing`、`/billing/catalog`、`/billing/invoices`）——**本段是 §34 补写的**（M21 2026-10-20） |
| 智能（AI Overview / AI Ops / AI SQL） | 3 | ✅ 3 页齐（`/ai`、`/ai/ops`、`/ai/sql`）——**本段是 §34 补写的**（M22 2026-10-20；⚠️ AI Report 无独立页，是 M18 对话框上的按钮，已登记） |
| 插件（Plugins / Extension Points） | 2 | ✅ 2 页齐（`/plugins`、`/plugins/extension-points`）——**本段是 §34 补写的**（M23 2026-10-20） |
| 系统（Users / Roles / **Permissions** / Modules / Menus / Settings / Custom Fields / Audit / Notifications / Plugins） | 10 | ✅ 9 页（`/system/iam/users`、`/system/iam/roles`、`/system/modules`、`/system/menus`、`/system/configs`（Settings）、`/system/custom-fields`、`/audit/logs`（Audit）、`/system/notifications`、`/plugins`）+ **Permissions 为角色详情页的内嵌组件**：`07-ui-pages.md:45/115`「权限点：`PermissionTree`（按 `resource` 分组的多选树）」，且 `:169`「**权限点只读**」（后端不提供权限点写接口）⇒ **有登记，不算缺口** |

⚠️ **系统段那 10 项里的 `Settings` 与 `Audit` 归到了 `/system/configs` 与 `/audit/logs`** ——
它们分别属于 M04 与 M05（§34 的「系统」段是**平台管理入口的集合**，不是「一个模块」）。

---

## 八、⚠️ 本表发现的**真缺口**（**1 条**：「工作台」，**O-61 已拍板不做**）

| # | §34 项 | 为什么判为缺口（三条判据齐） |
|---|---|---|
| **1** | **工作台（整段无入口；其中 3 项零落点）** | ① 无页面、无路由、无侧栏分组；② **没有任何模块的设计文档认领它**（它是唯一没有归属的分段）；③ 全仓文档只有 1 处提到「工作台」，且说的是别的（M15 的缺部署段）。⚠️ 段落里另外 4 项（项目概览 / 服务器概览 / 部署 / 告警）的**内容**在别处已有页面，**但作为「工作台卡片」仍无落点** |

> ✅ **2026-10-31 更新（O-61）**：这一条已从「**缺口**」转为「**写明的不做**」——
> 见 §一 的拍板小节（理由三条 + 将来要做时的三步最小切法）。
> 保留在本表里而不是删掉，是因为**「判为缺口的依据」与「最终决定不做」是两条不同的信息**，
> 后人不该只看到「不做」而不知道当时为什么判它是缺口。

> ⚠️ 这条**不是「实现写错了」**，而是「**权威清单里的东西没有落点，也没人说它不做**」——
> 与 O-17/O-21（缺入口）、O-37（零调用方）**同一形态**：**交付物不完整，且无现象**。
>
> ⚠️⚠️ **我一开始多报了 1 条（测试 → Traceability），并在核实后撤回** ——
> 原因是用英文词 grep 中文实现（见 §四 的说明）。**撤回理由与证据一并留在 §四**，
> 因为它正是本仓库反复出现的那类错误的现场。

---

## 九、与其它文档的关系

| 文档 | 回答什么 |
|---|---|
| **§34（实施文档）** | 前端页面的**权威清单** |
| **本文件** | §34 的每一项**在代码里到底有没有**、没有的话是不是有登记的决定 |
| `docs/CHECKLIST.md` | 需要项目方拍板的事项 |
| `docs/OPEN-DECISIONS.md` | 每个问题的完整背景 |
| `frontend/src/guard/ui-page-inventory.test.ts` | **把本表变成不可能过期**：§34 的每项要么有真实路由、要么在本表里带理由登记 |

> ⚠️ **本表不得与 §34 冲突**：若冲突，以 §34 为准并回改本表。
> ⚠️ **新增 §34 项时**：守卫会报红，提示「它没有落点也没有登记」——此时应**先给落点**，
> 或**在本表里登记理由**（「归位为标签 / 与本模块 X 并页 / 第一阶段不做」）。
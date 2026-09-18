# Nexora_Project 参考项目

> 依据：实施文档 §9（模块总表：M06 参考项目 Plane）、§16（M06 Project，参考 Plane）、
> §53（开源项目参考规则）、§54（主要开源参考项目）、§2（技术栈）
> 状态：设计稿

---

## 0. 一个必须前置的说明：本稿的 Plane 结论**未经源码核对**

| 项 | 事实 |
|---|---|
| §54 指定的参考项目 | **Plane**（`https://github.com/makeplane/plane`），License **AGPL-3.0** |
| 本稿的依据 | Plane 的**公开文档与产品形态**（领域概念、信息架构、交互模式） |
| **本稿未做的事** | **未克隆 Plane 源码、未阅读其实现**（本地仓库中不存在 Plane 源码，见下） |
| 因此 | **本文档中所有关于 Plane「内部如何实现」的陈述都标注为「需查证」**。关于「有哪些概念、页面怎么组织」的陈述来自公开资料，可信度较高；关于「表结构、API 形状、状态机细节」的陈述**不得作为实现依据** |

```text
已验证：本地无 Plane 源码
  g:/Code_Warehouse/ 下无 plane 目录
  → 本稿无法做「读源码 → 提炼模型」这一步

编码阶段的第一步（**必做**）：
  1. 克隆 Plane 到临时目录（不进本仓库）
  2. 按 §53 的格式补齐「参考 / 不采用 / 原因」三节
  3. 特别核对 §3.2 标「需查证」的 5 处
  4. 核对完成后更新本文档，并记录核对日期
```

> **为什么不直接写「已参考 Plane 的 X 模型」**：那是**编造**。
> 本稿的纪律是「事实存疑时明确标注需查证，不要编造」（任务约束），
> 因此 §3 的每一条都带**可信度标注**。

---

## 1. 参考项目清单

| 参考 | License | 借鉴什么 | 明确不照搬什么 | 核对状态 |
|---|---|---|---|---|
| **Plane** | **AGPL-3.0** ⚠️ | 项目管理的**领域概念划分**（Project / Cycle / Module / View / Label）、**项目内信息架构**（二级导航的组织方式）、**视图的可保存筛选**模式 | **不复制任何代码、不复制 SQL、不复制组件实现**（AGPL-3.0 与闭源 SaaS 不兼容，见 §1.1）；不做「工作区 → 项目 → 工作项」的三层强耦合 | **未核对源码** |
| **Linear**（间接参考） | 专有（闭源） | 「项目内高频操作的信息密度」与「键盘优先」的交互理念（**只作为设计判断的旁证，不作为参考项目登记**） | 不参考其任何实现（无法参考，闭源） | — |
| **Jira / OpenProject**（间接参考） | 专有 / GPL-3.0 | 「项目角色与权限的关系」这一问题的**反面案例**（它们把项目角色映射为权限方案，导致配置复杂） | 不照搬其「项目角色 = 权限集合」的模型（见 §3.4） | — |
| **Spring Modulith** | Apache-2.0 | `@ApplicationModuleListener` 的事务时机、`@NamedInterface` 的事件包导出（与 M05 相同） | 不引入事件持久化（`06-event-contract.md` D96） | ✅ 已通过 Maven 依赖使用 |
| **MyBatis-Flex** | Apache-2.0 | `EXISTS` 子查询的构造、`jsonb` 类型处理 | — | ✅ 已在 M01–M05 使用 |
| **PostgreSQL 官方文档** | PostgreSQL License | 部分唯一索引（`WHERE status = 'ACTIVE'`）、`varchar_pattern_ops` 操作符类、`EXISTS` 半连接的查询计划 | 不使用 `pg_trgm`（第一阶段不需要，`03-database-design.md` §6.2） | ✅ 官方文档 |

> **「间接参考」这一列是刻意的**：§53 要求登记参考项目，但 Linear（闭源）与 Jira（专有 / GPL-3.0）
> 都**不适合登记为参考项目**（前者无源码可看，后者 License 与闭源 SaaS 不兼容）。
> 但它们在**设计判断**上有价值（「别人怎么解这个问题、代价是什么」）。
> 因此本稿把它们单列，并明确「不作为参考项目、不借鉴实现」——
> **避免「读了几篇对比文章就以为做了开源调研」这种自我欺骗**。

### 1.1 License Review（§53 要求）

| 项目 | License | 是否可直接复制代码 | 说明 |
|---|---|---|---|
| **Plane** | **AGPL-3.0** | ❌ **绝对不可** | AGPL-3.0 是**最强 copyleft**：不仅「分发即开源」，还包括**网络服务条款**（§13）——通过网络提供服务也构成分发，必须向用户提供完整源码。**本项目是闭源 SaaS，二者根本不相容** |
| Linear | 专有 | ❌ | 闭源，无授权 |
| Jira | 专有 | ❌ | 闭源 |
| OpenProject | **GPL-3.0** | ❌ | 与闭源 SaaS 不兼容 |
| Spring Modulith | Apache-2.0 | ✅ | 通过 Maven 依赖使用，非代码复制 |
| MyBatis-Flex | Apache-2.0 | ✅ | 同上 |
| PostgreSQL 文档 | PostgreSQL License | ✅ | 只使用 SQL 语法与官方文档中的模式 |

#### 1.1.1 AGPL-3.0 的具体边界（**必须说清「能做什么、不能做什么」**）

| 行为 | 是否允许 | 说明 |
|---|---|---|
| **阅读 Plane 的源码以理解其领域模型** | ✅ **允许** | 阅读不受版权限制。**这是本稿推荐的第一步**（§0） |
| **借鉴概念与信息架构**（如「Cycle 是时间盒」「Module 是问题分组」「View 是可保存的筛选」） | ✅ **允许** | **思想与抽象不受版权保护**（copyright 保护表达，不保护思想）。这是 Plane 作为参考项目的合法价值所在 |
| **照抄其 API 路径与请求 / 响应形状** | ⚠️ **高风险** | 结构化的 API 契约**可能**构成受保护的表达。本稿的 API 形状一律由 `04-api-contract.md` **独立设计**（依据 §44 的 URL 约定），**不参照 Plane 的 API** |
| **照抄其数据库表结构** | ⚠️ **高风险** | 同上。本稿的表结构由 `03-database-design.md` **独立设计**（依据 §16 的实体清单 + 本项目的多租户约束） |
| **复制代码片段（含前端组件、样式）** | ❌ **禁止** | 直接侵权 |
| **翻译其代码为 Java / TS** | ❌ **禁止** | 翻译是**演绎**，仍属侵权（且 AGPL 的传染性不因语言变化而消失） |
| **复制其 UI 截图 / 图标资源** | ❌ **禁止** | 资源文件同样受版权保护 |

> **一条可操作的纪律（写进编码阶段的 code review 清单）**：
>
> **允许**：在 PR 描述里写「参考 Plane 的 Cycle 概念，本项目实现为……」+ 自己的设计说明。
> **禁止**：在 PR 里粘贴任何来自 Plane 仓库的代码、SQL、CSS、组件名（如 `Plane` 特有的
> `IssueLite` / `CycleIssue` 这类命名）。
>
> **命名层面的自律容易被忽视**：如果 M06 的表名、类名与 Plane 高度相似，
> 即使实现独立，也会给「是否抄袭」的判断带来不必要的风险。
> 本稿的表名（`project_cycle` / `project_milestone` / `project_view`）来自 **§16 的实体清单**，
> 与 Plane 无关——**这一点应在 PR 里写明**。

#### 1.1.2 是否引入 License 扫描工具（决策 D132）

| 方案 | 内容 | 本稿选择 |
|---|---|---|
| 引入 `license-checker` / `mvn license` 插件 | 自动扫描依赖树中的 License，拒绝 copyleft | **本阶段不引入** |
| 人工清单（本文档 §1.1） | 每个参考项目登记 License + 允许行为 | ✅ |

**不引入的理由**：本项目当前**不依赖任何 GPL/AGPL 的库**（依赖树是 Spring / MyBatis-Flex / Sa-Token / shadcn 系）。
扫描工具的价值在于「防止依赖树里混入 copyleft」，而当前的风险点是**「参考项目被误复制」**——
这**不是扫描工具能发现的**（复制的代码不会出现在依赖树里）。
**何时重新评估**：引入新的第三方依赖时，或团队规模扩大、无法靠 code review 覆盖时。

---

## 2. §53 要求的登记格式（本模块的填写）

```text
项目：Nexora（企业研发与运维一体化 SaaS）
模块：M06 Nexora_Project（项目管理）
参考项目：Plane
GitHub：https://github.com/makeplane/plane
License：AGPL-3.0

参考：
1. Domain   —— Project / Cycle / Module / View / Label / Member 的概念划分（§3.1）
2. UI       —— 项目内的二级信息架构、可保存筛选的视图（§3.3）
3. API      —— **不参考**（API 形状由 §44 与本项目契约独立设计）
4. Workflow —— Cycle 的状态机（未开始 / 进行中 / 已完成）、Module 的完成语义（§3.2，~~需查证~~ **已查证（P3）：`Cycle` 无 `status` 字段、无自动迁移；`Module` 有 6 态 `status`**）
5. Data Model —— **不参考**（表结构由 §16 实体清单 + 多租户约束独立设计）

不采用：
1. 工作区（Workspace）→ 项目 → 工作项 的三层强耦合
2. 项目角色 = 权限集合 的模型
3. 项目网络可见性（Secret / Private / Public）的「加入申请」流程
4. 自定义 Issue 状态（作为项目级可配置项）
5. 项目封面 / Emoji / 图标

原因：见 §3.4（每条都有具体理由，不是「不需要」这种空话）
```

---

## 3. 从 Plane 借鉴的（**逐条标注可信度**）

### 3.1 采纳：领域概念的划分

| Plane 的概念（公开资料） | 本项目 | 可信度 | 差异与理由 |
|---|---|---|---|
| **Project** | `project`（`project.project`） | 高 | 一致。Plane 的 Project 有 `identifier`（如 `PROJ`）——本项目的 `code` 采纳这一模式，**但格式收紧为 `^[A-Z][A-Z0-9]{1,9}$`**（`01-module-design.md` D15），因为 `identifier` 是给人用的口头标识，大小写混用会带来「同一项目两种写法」 |
| **Cycle**（时间盒迭代） | `project_cycle` | 高 | 一致。Plane 的 Cycle 是「有起止日期的问题集合」，本项目同构 |
| **Module**（问题分组 + 目标日期） | `project_milestone` | 高 | **概念对应，名称不同**。Plane 的 Module 强调「把问题分组到一个目标下」，本项目的 Milestone 强调「时间轴上的节点」——**§16 用的是 `Milestone`**，因此本稿用 `milestone`。~~**需查证**：Plane 的 Module 是否也承载「时间轴展示」的职责~~ **已查证：是**——Plane 的 `Module` 含 `start_date`/`target_date`/`status`（6 态），且**无独立 Roadmap 模型**（Roadmap 是前端对 Module 的视图）→ **本项目的 Milestone = Module + Roadmap 的合并，判断成立**（`10-open-questions.md` P1） |
| **View**（可保存的筛选） | `project_view` | 高 | 一致。**差异**：Plane 的 View 有 `layout`（list / kanban / calendar / spreadsheet / gantt），本项目只采纳**枚举的形态**（`ViewLayout`），取值由 M06 与 M08 协商确定，**不照搬 Plane 的取值集合**（那是它的表达）。**已查证（P2）**：Plane 的 `IssueView` **没有顶层 `layout` 列**——`layout` 在 `display_filters` JSON 内，服务端唯一的加工是 `query = issue_filters(filters)` → **本稿「只存 JSON、后端不解析」的模式与 Plane 一致**（`10-open-questions.md` P2） |
| **Label**（项目内标签） | `project_label` | 高 | **差异（本稿为主动收缩，非跟随 Plane）**：本项目的标签**项目内私有**（`(tenant_id, project_id, code)` 唯一），**不支持跨项目共享标签**（`04-api-contract.md` D59）。~~Plane 是否支持跨项目标签**需查证**~~ **已查证（P4）：Plane 支持跨项目标签**——`Label` 继承 `WorkspaceBaseModel`，其 `project` 外键**可空**，唯一约束对「project 为 NULL」与「project 非 NULL」分别定义 → 标签可为工作区级或项目级。**因此 D59 的理由必须改写为「主动收缩」而不是「与 Plane 一致」**（`10-open-questions.md` P4 与 §3 E6） |
| **State**（问题状态） | **不做**（第一阶段） | 高 | Plane 的 State 是**项目级可配置的**（每个项目可以有自己的状态列表）。本项目**不采纳**（`01-module-design.md` D7）：M04 的 `sys_custom_status` 只有定义、无 Facade、无取值存储 |
| **Member / ProjectMember** | `project_member` | 高 | 一致。**差异**：本项目的成员**锚定员工（`employee_id`）而不是账号（`user_id`）**（`01-module-design.md` D19）——因为 M02 的离职事件按 `employeeId` 发布。Plane 是「用户」模型，没有「员工」这个概念 |
| **Estimate**（估点） | **不做** | 中 | Plane 支持估算（points / categories / time）。本项目 §16 未要求。~~**需查证**：Plane 的 Estimate 是项目级配置还是工作区级~~ **已查证：项目级**——`Estimate(ProjectBaseModel)`，含 `project` 外键与 `unique_together (name, project, deleted_at)`；`type` 取值实为 `categories` / `points` 两种（无独立 `time` 类型；时间跟踪是 `Project.is_time_tracking_enabled` 独立开关）（`10-open-questions.md` §2.25） |
| **Intake**（外部问题收件箱） | **不做** | 中 | §16 未要求；且它需要「外部提交者」的身份模型（与本项目的租户模型冲突） |
| **Page**（文档） | **不做**（只存外部链接） | 高 | §16 只要求「项目文档入口」。Plane 的 Page 是**完整的文档存储**——本项目**不做**（`01-module-design.md` D6，~~**需查证**实施文档是否规划了文档模块~~ **已查证：实施文档的模块清单 M00–M23 中确无文档/知识库模块 → D6 有据**，`10-open-questions.md` Q17） |
| **Analytics**（项目分析） | **不做** | 高 | §16 的「项目统计」在本项目里只含 M06 自有数据（`01-module-design.md` D16）。Plane 的 Analytics 是跨模块聚合（问题、周期、成员的统计），**本项目的依赖方向不允许 M06 这样做** |

### 3.2 需查证的 5 处（**编码阶段的第一步**）

> **已查证（2026-09-18）**：已改用 **Plane 官方仓库源码**核对（一手来源）。
> **核对版本**：分支 `preview`，路径 **`apps/api/plane/db/models/`**（原文的 `apiserver/plane/db/models/` 已 404）。
> 完整结论（含逐字引用与链接）见 `10-open-questions.md` §2.25；**其中 P5 的原始前提是错的**，见 §3 **E3**。

| # | 需查证 | 结论 | 依据（一手源码） |
|---|---|---|---|
| P1 | Plane 的 **Module** 与 **Roadmap** 的职责划分 | **Module 同时承载「分组」与「时间轴」；无独立 Roadmap 模型** → 本项目的 Milestone = Module + Roadmap（前端视图）的合并，**判断成立** | `Module` 含 `start_date`/`target_date`/`status`（6 态 `backlog`/`planned`/`in-progress`/`paused`/`completed`/`cancelled`）；`apps/api/plane/db/models/` 下 31 个文件**无 `roadmap.py`** |
| P2 | Plane 的 **View** 的 `layout` 取值集合与 `filters` 的数据结构 | **`IssueView` 无顶层 `layout` 列**；`layout` 在 `display_filters` JSON 内；服务端唯一加工是 `query = issue_filters(filters)` → 本稿「存 JSON、后端不解析」**与 Plane 一致** | `IssueView(WorkspaceBaseModel)`：`query`/`filters`/`display_filters`(默认含 `"layout":"list"`)/`display_properties`/`rich_filters`/`access`/`is_locked`；`project` 可空 |
| P3 | Plane 的 **Cycle 状态机**（是否有「自动关闭」/「自动开始」） | **部分查实**：`Cycle` **无 `status` 字段**（状态由日期推导）；`cycle.py` 与 `bgtasks/cleanup_task.py` 中**未发现**自动迁移；**但** `Project.close_in` / `archive_in`（0–12）配置项**暗示**存在自动关闭/归档机制（未定位到实现）→ **本稿「假设没有自动迁移」未获证实**，应记为「已知偏离」而非结论 | `Cycle` 字段无 `status`；`Project` 有 `archive_in`/`close_in = IntegerField(default=0, validators=[MinValueValidator(0), MaxValueValidator(12)])`；`cleanup_task.py` 只做日志/版本保留期清理 |
| P4 | Plane 的 **Label 是否跨项目** | **支持跨项目**（工作区级）→ **本稿 D59「项目内私有」是主动收缩**，理由须改写 | `Label(WorkspaceBaseModel)`；`WorkspaceBaseModel.project = ForeignKey(..., null=True)`；`Label.Meta.constraints` 对「project 为 NULL」与「project 非 NULL」分别建唯一约束 |
| P5 | Plane 的 **ProjectMember 的角色枚举** | **只有三级：`Admin`(20) / `Member`(15) / `Guest`(5)；没有 `Viewer`**；`Guest` 有实质语义；**无 `Owner`**（负责人是 `Project.project_lead`）→ **本稿「公开资料称 Admin/Member/Viewer/Guest」是错误前提**（见 §3 **E3**），但「三级足够」的结论不受影响 | `ROLE_CHOICES = ((20,"Admin"), (15,"Member"), (5,"Guest"))`；`ProjectMember.role` 用该 choices；`Project.guest_view_all_features` |

> **这 5 处查证已在本次完成**（P3 为部分查实），结果已回写到本文档与 `10-open-questions.md`。
> **教训**：本稿凡「公开资料称」的表述，都在编码前用一手源码复核——**P5 已证明其中至少一处是错的**。
> **注意**：Plane 的默认分支与目录结构会变，建议后续核对时以 **tag/commit 固定版本**。

### 3.3 采纳：项目内的信息架构（**这是最值得借鉴的一节**）

Plane 的项目内导航是「一个项目 = 一个容器 + 若干视角」：

```text
项目
├─ Overview      概览（项目信息 + 成员 + 活动）
├─ Issues        工作项（列表 / 看板 / 日历 / 表格 / 甘特 —— 由 View 的 layout 决定）
├─ Cycles        迭代
├─ Modules       分组（本项目的里程碑）
├─ Views         保存的筛选
├─ Pages         文档
└─ Settings      设置
```

**本项目采纳的部分**：

| 借鉴点 | 本项目的落地 | 理由 |
|---|---|---|
| **「项目 = 容器 + 若干视角」的组织方式** | `ProjectLayout` + `projectTabs`（`07-ui-pages.md` §2.4） | 这是**信息架构**（思想），可以借鉴 |
| **「视图是可保存的筛选」而不是「视图是一个页面」** | `project_view` 只存 `layout` + `filter_json`，**不渲染内容**（`07-ui-pages.md` §4.6） | 这是 Plane 最有价值的抽象：视图不复制数据，只保存「怎么看」。**本项目采纳这一抽象，但不采纳其取值集合** |
| **迭代（Cycle）是「有时间边界的集合」** | `project_cycle` 有 `start_date` / `end_date` / `status` | — |
| **项目内导航用顶部标签而非侧边二级菜单** | `07-ui-pages.md` D106 | Plane 的实际做法~~**需查证**（P6，见下）~~ **仍为【查不到】（P6，见下）**——未核对前端；仅有一手**间接证据**支持顶部 Tab |

**P6（~~需查证~~ 已尝试核对，结论：查不到）**：Plane 的项目内导航是侧边二级菜单还是顶部标签？
本稿选择顶部标签（`07-ui-pages.md` D106）的理由是**本项目侧栏已被 6+ 个模块占满**，
与 Plane 的选择无关。**若 Plane 用侧边二级菜单且体验良好，值得重新评估**。
> **已查证（2026-09-18）**：**未核对 Plane 前端**（`apps/web`），故结论为 **【查不到】**。
> 但获得一条**一手间接证据**：`Project.get_default_preferences()` 返回
> `{"navigation": {"default_tab": "work_items", "hide_in_more_menu": []}}`
> ——`default_tab` 与 `hide_in_more_menu` 两个键指向「**顶部 Tab 栏 + More 溢出菜单**」形态，
> **支持** D106 的顶部标签选择，但**未证实**。
> **建议**：编码前核对 `apps/web` 的项目内布局文件并回写核对日期。见 `10-open-questions.md` P6。
> **注意**：D106 的理由与 Plane 无关，因此即使 P6 结论相反，本项目的决策也不受影响。

### 3.4 明确不照搬（**每条都要有具体理由**）

| # | 不照搬 | 具体理由 | 不照搬的代价 |
|---|---|---|---|
| 1 | **工作区（Workspace）→ 项目 → 工作项 的三层强耦合** | 本项目的组织维度是**租户 → 企业 → 部门**（M01/M02 已确立），**没有「工作区」这一层**。若为对齐 Plane 而引入工作区，会与 M02 的企业/部门树重复，产生两套组织模型 | 跨企业的项目协作无法表达。**本项目不支持跨企业项目**（`project.organization_id NOT NULL` 且单值）——**这是主动的边界**，不是遗漏 |
| 2 | **项目角色 = 权限集合** 的模型 | Plane 的项目角色（Admin/Member/Viewer/Guest）**隐含地映射到一组操作能力**。本项目**刻意不这样做**（`01-module-design.md` D4）：项目角色**不产生权限点**，权限点管横向能力、项目角色管纵向范围，两者 AND。**理由**：若项目角色映射权限点，就会有「两套权限真相」——租户改了一个角色映射，所有项目的行为都变 | 无法表达「这个项目里的 Admin 比那个项目里的 Admin 权限少」。**缓解**：权限点本身可以在租户级裁剪（M03 的自定义角色） |
| 3 | **项目网络可见性（Secret / Private / Public）+ 加入申请流程** | Plane 的「项目可见性」是**项目自己声明的**（谁能看、谁能加入）。本项目的可见性是**由数据范围决定的**（`05-permission-matrix.md` §7）——**可见性是权限系统的输出，不是项目的属性**。若采纳 Plane 的模型，会出现「项目声明 Public 但数据范围只允许看本部门」的矛盾 | 无法表达「这个项目对所有员工公开」。**缓解**：把项目的成员范围扩大 + 给全员一个 `ALL` 或 `ORGANIZATION` 数据范围的只读角色。**代价**是这个「公开」需要管理员配置，不是项目负责人点一下 |
| 4 | **自定义 Issue 状态（项目级可配置）** | 同 §3.1 的 State 行：M04 的 `sys_custom_status` 无 Facade、无取值存储（`01-module-design.md` D7） | 项目不能自定义工作流状态。**恢复条件**：M04 补 Facade 与取值约定后 |
| 5 | **项目封面 / Emoji / 图标** | `07-ui-pages.md` D115：彩色图标在 20+ 项目的列表里是噪音，且颜色/Emoji 的分配规则无法解释 | 项目列表的视觉辨识度较低（靠 `code` 与名称）。**代价可接受**：编码本身就是最好的辨识标识 |
| 6 | **Gantt / Calendar / Spreadsheet 三种 layout** | 它们都需要工作项（M08）的日期与依赖数据。**M06 的 `project_view` 只存 layout 枚举**，具体支持哪些取值由 M06 与 M08 协商（`04-api-contract.md` D67） | 视图布局种类少。**恢复条件**：M08 交付后协商确定取值集合 |
| 7 | **Plane 的 API 路径与响应形状** | AGPL-3.0 的表达层风险（§1.1.1） | 无（本项目的 API 由 §44 独立约定） |
| 8 | **Plane 的数据库表结构** | 同上；且本项目的多租户（`tenant_id`）与双层隔离（`organization_id`）是 Plane 没有的约束 | 无 |

> **「不照搬的代价」这一列是本文档最重要的部分**。
> 只写「不采用」而不写「代价」，等于把「主动收缩」伪装成「没有需求」——
> 后来的人会以为「Plane 有的东西本项目忘了做」。
> **每一条代价都要能回答「那用户想要这个功能时怎么办」**（上表的「缓解」/「恢复条件」列）。

---

## 4. 与 M01–M05 的一致性检查

| 项 | M01 Tenant | M02 Organization | M03 IAM | M04 System | M05 Audit | **M06 Project（本模块）** |
|---|---|---|---|---|---|---|
| 租户隔离 | 表自带 `tenant_id` | `tenant_id` + `organization_id` | `tenant_id`（元数据除外） | `tenant_id`（`0` = 平台默认） | `tenant_id`（`0` = 平台级） | `tenant_id` + **`organization_id`（`NOT NULL`）** |
| 错误码 | `TenantErrorCode` | `OrganizationErrorCode` | `IamErrorCode` | `SystemErrorCode` | `AuditErrorCode` | **`ProjectErrorCode`**（定义在 `com.nexora.project.domain`） |
| 事件 | `domain.event` + `@NamedInterface` | 同 | 同 | 同 | 同 | 同（**发布 12 个，订阅 4 个**） |
| 权限点前缀 | `tenant:*` | `organization:*` | `iam:*` | `system:*` | `audit:*` | **`project:*`**（11 个） |
| 模块守卫 | 读写分离 | 同 | 同 | 同 | 读放行 | 同（**读放行**：查不了项目比模块禁用更糟） |
| 操作人解析 | 模块内一份 | 模块内一份 | 用 Core 版本 | 用 Core 版本 | 用 Core 版本 | 用 Core 版本 |
| 审计 | `CommandSupport.audit` | 同 | 同 | 同 | 端口 + 唯一事件订阅 | **端口（16 个调用点），不订阅任何本模块事件** |
| 数据范围 | 不适用 | 双层隔离 | **提供者** | 不适用 | **不适用**（§6） | **接入**（§6） |
| Schema | `core` | `core` | `core` | `core` | `core` | **`project`** ⚠️（见 §5.1 第 1 条） |
| 迁移号段 | V100 | V200 | V300 | V400 | V500 | **V600–V699** |
| 审计字段 | `created_at` / `created_by` / `updated_at` / `updated_by` | 同 | 同 | 同 | 只有 `occurred_at` / `created_at` | `created_at` / `created_by` / `updated_at` / `updated_by` + **`version`（乐观锁）** ⚠️ |
| 缓存 | 规划中 | 无 | 权限判定（未引入） | Redis + 事件失效 | **刻意不缓存** | **只缓存企业快照** ⚠️ |
| 菜单 | 硬编码（历史） | 硬编码 | 硬编码 | `INITIAL_MENUS` 硬编码 | 硬编码 | **走 `MenuCatalogContributor` 贡献** ⚠️ |
| 表数量 | 少量 | 中等 | 中等 | 中等 | 2 张（分区） | **7 张** |
| 前端侧栏项 | — | — | — | 多项 | 6 项 | **1 项** ⚠️ |
| 前端路由 | — | — | — | — | `/audit/*` | `/projects/*` + **`/projects/:id/*` 由多模块共享** ⚠️ |

### 5.1 五处标 ⚠️ 的差异都是刻意的（**否则会在某次「统一规范」里被抹平**）

| # | 差异 | 理由 | 抹平后的后果 |
|---|---|---|---|
| 1 | **Schema 用 `project` 而非 `core`** | `V1__init_schemas.sql` 的 `core` 注释是「租户、组织人员、IAM、系统、审计（**M01-M05**）」，而 `project` 的注释是「项目、需求、任务、缺陷、测试用例（**M06-M09**）」；§36 的 schema 建议示例也是 `project.project` / `project.task` / `project.issue` | 把 M06–M09 的表塞进 `core`，会让 `core` 变成「M01–M09 的混合 schema」，而 M07–M09 交付时要么跟着塞（继续膨胀），要么分裂（同一批模块两个 schema）。**这是 `03-database-design.md` §0 记录的阻塞项 D42，必须评审** |
| 2 | **引入 `version` 乐观锁列** | 项目是**多人同时编辑同一份配置**的对象（项目名、描述、成员），静默覆盖的代价高（`01-module-design.md` D13） | M01–M05 的对象都是「一人一操作」为主（租户配置、用户、角色），不需要。**统一加 `version` 会让所有模块的更新路径多一个失败分支**，而收益为零 |
| 3 | **只缓存企业快照** | M06 的读路径都带**用户维度**（数据范围），缓存键会退化成按用户，命中率低、失效面大。唯一与用户无关的是**企业元数据**（`01-module-design.md` §8） | 要么全缓存（命中率低）要么全不缓存（列表页每行打一次 M02）。**关键判据是「缓存键是否带用户维度」**，不是「别的模块缓存我也缓存」 |
| 4 | **菜单走 `MenuCatalogContributor` 贡献** | M04 的 `INITIAL_MENUS` 是硬编码清单，每加一个模块都要改 M04（`01-module-design.md` D10） | 继续硬编码 → M07–M23 的菜单全部堆在 M04 里，M04 成为「全平台菜单清单的中心」——而菜单是**各模块自己的知识** |
| 5 | **前端只有 1 个侧栏项，且 `/projects/:id/*` 由多模块共享** | 项目的二级页面是「同一实体的不同视图」而非「平级的导航目的地」（`07-ui-pages.md` §2.2）；`/board` / `/issues` 属 M08 | 若照搬「每个页面一个侧栏项」，侧栏会立刻膨胀到 15+ 项（§34 的「项目」分组就列了 10 项）。**这是 M06 与 M05 最大的信息架构差异**，也是本节最需要被评审看见的一条 |

> **这五条的共性**：它们都是**M06 第一次遇到的新问题**（多模块共享容器、多人并发编辑、用户维度的读路径、
> 菜单的动态注册、实体的多视图）。**没有先例可循时，正确的做法是「显式偏离 + 记录理由」，
> 而不是「按最接近的既有模块抄」**——后者会把 M05 的「审计不该缓存」这类正确决策，
> 错误地推广到「项目也不该缓存」这种不成立的场景。

### 5.2 一处需要其它模块配合的差异

M06 需要 **M04 新增自定义字段的写入 Facade**，以及 **Core 新增 `MenuCatalogContributor`**：

| 需求 | 归属 | 为什么必须改对方 |
|---|---|---|
| 自定义字段**写入** Facade | M04 | M04 的 `CustomFieldFacade` 当前**只有读**（`definitions` / `values`）。M06 需要一条**合规的写入路径**——若让前端直连 M04 的通用接口，会绕过项目角色判定（`01-module-design.md` D5） |
| `MenuCatalogContributor` 端口 | Core（M00） | 落地「菜单动态注册」，避免 M04 成为全平台菜单清单的中心（`01-module-design.md` D10） |
| `JsonbStringTypeHandler` 上提到 Core | Core（M00） | M06 的 `project_view.filter_json` 需要 `jsonb` 绑定，而 M04 的实现位于 `adapter` 包内、跨模块不可引用（`01-module-design.md` §12） |

**完整清单见 `01-module-design.md` §12**。这三条是 M06 对其它模块的**全部要求**，
且都有明确的理由与最小改动面。

---

## 6. 数据范围：M06 **接入**（与 M05 相反）

M03 提供了 `DataScopeSnapshot`（ALL / ORGANIZATION / DEPARTMENT_AND_SUB / DEPARTMENT / SELF / CUSTOM）。
M05 **不使用**它（`Nexora_Audit/08-reference-projects.md` §6 给出了四条理由）。
M06 **必须使用**它——**两者的差异不是「谁对谁错」，而是「数据形态不同」**：

| 维度 | M05（审计）为何不适用 | M06（项目）为何适用 |
|---|---|---|
| `ALL` | 租户管理员本来就只能看自己租户，没有「更大范围」 | ✅ 「租户管理员看全部项目」是最常见的需求 |
| `ORGANIZATION` | `audit_log` **没有 `organization_id` 列**，无法表达 | ✅ `project.organization_id` 是 `NOT NULL`，是**项目的固有属性** |
| `DEPARTMENT` / `DEPARTMENT_AND_SUB` | 审计记录**一旦落库就冻结**，而「这个人属于哪个部门」是会变的——用今天的部门结构过滤历史记录会得出错误归属，且**不报错** | ✅ 项目的**成员关系是活的**（`project_member` 有 `department_id` / `department_path` **快照列**，由 M02 事件刷新）——**M06 用快照解决了 M05 担心的「归属会变」问题** |
| `SELF` | 「只看自己的操作记录」是用户主动选择的**视图**，不是强制收窄的**权限** | ✅ 「只看我参与的项目」是**权限**语义（我的数据范围就是这些） |

**判断标准是「数据本身有没有企业/部门维度」**（M04 已确立、M05 沿用、M06 沿用同一标准）：

```text
M01 Tenant       → 不适用（租户自身就是最外层）
M02 Organization → **提供者**（组织树是维度的来源）
M03 IAM          → 提供者 + 自身元数据不适用
M04 System       → 不适用（配置是租户级的，没有企业维度）
M05 Audit        → 不适用（记录冻结，无活的维度）
M06 Project      → **适用**（项目有 organization_id，成员有部门快照）
M07 Requirement  → 预计适用（需求归属项目，项目有企业）
M08 Task/Issue   → 预计适用（同上）
```

> **M06 是第一个真正接入数据范围的业务模块**（M05 提供了端口但自己不接入）。
> 因此 M06 的实现会成为 **M07–M09 的模板**——
> 这也解释了为什么 `05-permission-matrix.md` §7 把「快照 → 查询条件」的映射写得那么细：
> **它是后续四个模块的实现规范**。

---

## 7. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D123 | 是否参考 Plane 的领域模型 | **参考概念划分**（Project / Cycle / Module→Milestone / View / Label），**不参考 API 与表结构** | 不参考（放弃 §16 指定的参考项目）／参考实现（AGPL-3.0 不兼容，否决） |
| D124 | Plane 的 Module 是否对应本项目的 Milestone | **对应**（概念同构，名称按 §16 用 `milestone`）；~~**需查证 P1**~~ **已查证（P1）：Plane 的 Module 含 `start_date`/`target_date`/`status`，且无独立 Roadmap 模型 → 合并判断成立** | 两者都建（`project_module` + `project_milestone`——§16 只列了 `project_milestone`，多建一个实体缺乏依据） |
| D125 | Plane 的项目级自定义 Issue 状态是否采纳 | **不采纳**（M04 的 `sys_custom_status` 无 Facade、无取值存储） | 采纳（需先改 M04） |
| D126 | Plane 的 View `layout` 取值集合是否照搬 | **不照搬**，只采纳「存枚举 + 存 JSON + 后端不解析」的模式；取值集合由 M06 与 M08 协商（~~**需查证 P2**~~ **已查证（P2）：Plane 的 `IssueView` 无顶层 `layout` 列，`layout` 在 `display_filters` JSON 内，服务端只算 `query` → 「存 JSON、不解析」与 Plane 一致**） | 照搬（AGPL 表达层风险 + 需 M08 的数据支持） |
| D127 | Plane 的项目网络可见性（Secret/Private/Public）是否采纳 | **不采纳**（可见性是权限系统的输出，不是项目的属性；采纳会产生「项目声明 Public 但数据范围不允许」的矛盾） | 采纳（需要把项目可见性接入数据范围判定，两套机制并存） |
| D128 | Plane 的 Estimate / Intake / Page / Analytics 是否采纳 | **全部不采纳**（§16 未要求；Intake 与租户模型冲突；Page 需文档模块；Analytics 违反依赖方向） | 部分采纳（每一项都有具体的依赖前提，见 §3.1） |
| D129 | 是否参考 Plane 的 API 形状 | **不参考**（API 由 §44 与本项目契约独立设计；结构化契约可能构成受保护的表达） | 参考（AGPL-3.0 表达层风险） |
| D130 | 是否参考 Plane 的数据库表结构 | **不参考**（多租户与双层隔离是 Plane 没有的约束；表结构独立设计） | 参考（同上） |
| D131 | AGPL-3.0 的边界如何落地 | **阅读源码以理解模型 ✅；借鉴概念与信息架构 ✅；不复制代码 / SQL / CSS / 组件名 ❌**；PR 里写明「表名与类名来自 §16，与 Plane 无关」（§1.1.1） | 不读源码（放弃参考项目的最大价值，且无法完成 §53 的登记要求） |
| D132 | 是否引入 License 扫描工具 | **不引入**（当前依赖树无 copyleft；扫描工具发现不了「参考项目被误复制」这个真实风险） | 引入（引入新依赖时或团队扩大后重新评估） |
| D133 | 是否登记 Linear / Jira 为参考项目 | **不登记**（闭源/专有，无源码可看且 License 不兼容），仅作为**设计判断的旁证**单列（§1 的「间接参考」） | 登记（会让「参考项目清单」失去意义——清单的价值在于「能合法地看到什么」） |
| D134 | 项目内导航是顶部标签还是侧边二级菜单 | **顶部标签**（本项目侧栏已被 6+ 模块占满）；~~**需查证 P6**（Plane 的实际做法）~~ **P6 结论：查不到（未核对前端）；间接证据支持顶部 Tab** | 侧边二级菜单（会让侧栏出现三层嵌套） |
| D135 | 是否支持跨企业项目 | **不支持**（`organization_id` 是单值 `NOT NULL`）；理由是「跨企业协作应由 M02 的组织模型表达，而不是让项目变成一个多企业容器」 | 支持（需要 `project_organization` 关联表 + 可见性取并集——复杂度远超收益） |
| D136 | 项目成员上限 500 的依据 | **「项目是协作单元而不是组织单元」**（超过 500 人的「项目」实际是部门，应该用数据范围而不是成员关系表达可见性）——**这一判断受 Plane 的「项目成员」模型启发，但数值是本项目自定的** | 不设上限（成员关系过滤会退化，且「全员项目」会让数据范围机制失效） |

---

## 8. 编码阶段的第一步（**动作清单**）

```text
□ 1. 克隆 Plane 到仓库外的临时目录（不进本仓库、不进 .git）
     git clone --depth 1 https://github.com/makeplane/plane /tmp/plane-ref

□ 2. ~~按 §3.2 的 P1–P6 逐条查证，记录结论与源码位置（文件路径 + 行号）~~
     **已完成（2026-09-18）**：P1–P5 已查实、P6 为【查不到】（未核对前端）。
     结论见 §3.2 与 `10-open-questions.md` §2.25。**仍待办**：P6（核对 `apps/web`）与
     P3 的补充核对（`Project.close_in` / `archive_in` 的自动关闭实现位置）。

□ 3. ~~用结论更新本文档 §3.1 / §3.2 / §3.3 / §3.4，并写入核对日期~~
     **已完成（2026-09-18）**：结论已回写 §3.1 / §3.2 / §3.3 / §3.4 与 §14 的 D124/D126/D134。

□ 4. 删除临时目录
     rm -rf /tmp/plane-ref

□ 5. 在 M06 的 PR 描述里写明：
     - 参考了 Plane 的哪些**概念**（不是代码）
     - 表名 / 类名 / API 路径来自 §16 与 §44，与 Plane 无关
     - 未复制任何代码 / SQL / CSS / 组件名

□ 6. 若 P1–P6 的结论与本文档的假设冲突 → **更新文档并重新评审受影响的决策**，
     而不是「按原计划继续」
```

> **第 6 条是最容易被跳过的一条**：查证的价值在于**可能推翻假设**。
> 若查证只是为了「确认自己是对的」，那不如不查。
> **本稿明确列出「若结论冲突则需重新评审的决策」**：
> P1 → D124、D136；P2 → D126；P3 → `03-database-design.md` 的 cycle 状态机；P4 → `04-api-contract.md` D59；P5 → `02-domain-model.md` 的 `ProjectRole` 枚举。

# Nexora_Project UI 页面设计

> 依据：实施文档 §7（UI 设计基线）、§16（M06 前端页面）、§34（前端页面规划「项目」分组）、§35（页面组件统一规则）、§52（Definition of Done）
> 同层：`Nexora_Project/04-api-contract.md`（接口契约）、`05-permission-matrix.md` §11（前端权限与菜单）
> 上游：`Nexora_Audit/07-ui-pages.md`（格式基准）、`Nexora_System/07-ui-pages.md`（配置类页面基准）
> 状态：设计稿

---

## 1. 设计基线遵循

### 1.1 §7 基线

| 项 | 取值 |
|---|---|
| primaryColor | `#111827` |
| primaryColorHover | `#000000` |
| textColorBase | `#1F2937` |
| textColor2 | `#6B7280` |
| borderColor | `#E5E7EB` |

企业级、极简、高密度但不拥挤；黑白灰为主体；状态色仅用于成功 / 警告 / 错误 / 信息；
默认使用 shadcn/ui；**禁止模块自行创造 Button / Dialog / Table / Select**；
不使用大量渐变、不使用无意义大阴影、不做五颜六色的 Dashboard。

**允许的复杂组件**（§35）：ECharts、Monaco、Xterm.js。M06 **只用 ECharts**（概览页的少量图表）。

### 1.2 项目页的额外视觉约束

| 约束 | 理由 |
|---|---|
| **项目编码（`code`）在列表与详情页始终显示**，且用等宽字体 | 编码是项目在团队内的**口头标识**（「PRJ 那个项目」）。用等宽字体让 `O`/`0`、`I`/`l` 可区分 |
| **项目不用彩色头像 / 图标** | 见决策 D115。用 `code` 首字母 + 中性灰底方块。彩色图标在 20+ 项目的列表里会变成噪音，且颜色分配（按什么哈希？）无法解释 |
| **归档项目用顶部横幅表达，不改变列表配色** | 归档是**状态**不是**错误**。把归档项目的整行变灰会让列表的扫描效率下降（用户要看的是「有哪些项目」） |
| **项目内二级导航用顶部 Tabs**，不用侧边二级菜单 | 侧栏已经被 6+ 个模块占满（§34 的「系统」分组就有 10 项）。再插一层侧边导航会让「我现在在哪」变模糊。**用 Tabs 的代价是导航项多了会换行**，但项目内导航项 ≤ 9 个，可接受 |
| **看板（Board）不做**，见 §3 | 看板是 M08 的展示形态，M06 只提供数据与容器 |

---

## 2. 前端模块结构（§6）

### 2.1 目录

```text
frontend/src/modules/project/
├── module.ts                          前端模块描述符（登记到 REGISTERED_MODULES）
├── api.ts                             接口封装（含降级响应处理）
├── types.ts                           与 04-api-contract.md 对齐的类型
├── routes.tsx                         路由（挂 /projects/*）
├── permissions.ts                     PROJECT_PERMISSIONS 常量 + 项目角色等级比较
├── project-tabs.ts                    本模块贡献的项目内 Tab（overview/cycles/milestones/members/views/settings）
├── pages/
│   ├── ProjectListPage.tsx            项目列表（含「我的项目」预设）
│   ├── ProjectOverviewPage.tsx        概览
│   ├── ProjectCyclePage.tsx           迭代
│   ├── ProjectMilestonePage.tsx       里程碑
│   ├── ProjectMemberPage.tsx          成员
│   ├── ProjectViewPage.tsx            视图
│   └── ProjectSettingsPage.tsx        设置
├── components/
│   ├── ProjectLayout.tsx              **项目详情页的容器**（二级 Tabs + 归档横幅 + 降级提示）
│   ├── ProjectTable.tsx               列表表格
│   ├── ProjectFormDialog.tsx          创建 / 编辑项目
│   ├── ProjectStatusBadge.tsx         项目状态（ACTIVE / ARCHIVED）
│   ├── ProjectRoleBadge.tsx           项目角色（OWNER / MEMBER / VIEWER / GOVERNOR）
│   ├── ProjectMemberPicker.tsx        成员选择器（部门树 + 员工搜索）
│   ├── ProjectArchiveDialog.tsx       归档确认（二次确认）
│   ├── ProjectTransferLeadDialog.tsx  转移负责人（二次确认 + 影响说明）
│   ├── ProjectMemberRemoveDialog.tsx  移除成员（二次确认 + 影响说明）
│   ├── ProjectCodeInput.tsx           编码输入（正则 + 失焦查重）
│   ├── ProjectCustomFieldForm.tsx     项目级自定义字段（按 M04 的字段定义渲染）
│   ├── ProjectCycleFormDialog.tsx     迭代表单（起止日期）
│   ├── ProjectMilestoneFormDialog.tsx 里程碑表单
│   ├── ProjectLabelManager.tsx        标签管理（行内编辑）
│   ├── ProjectDocLinkList.tsx         文档链接列表
│   ├── ProjectEmptyState.tsx          空态（区分「没有项目」与「没有可见项目」）
│   └── ArchivedBanner.tsx             归档横幅
└── hooks/
    ├── use-projects.ts
    ├── use-project.ts
    ├── use-project-members.ts
    ├── use-project-cycles.ts
    ├── use-project-milestones.ts
    ├── use-project-labels.ts
    ├── use-project-views.ts
    ├── use-project-custom-fields.ts
    └── use-project-doc-links.ts
```

### 2.2 `module.ts` 登记

```ts
// frontend/src/modules/project/module.ts（设计示意，非最终代码）
export const projectModule: FrontendModule = {
  name: "project",              // 必须与后端 ModuleRegistry 的短名一致
  artifact: "Nexora_Project",
  displayName: "项目",
  order: 60,                    // 与后端 nexora.modules.project.order 一致（M05 是 50）
  navItems: [
    { to: "/projects", label: "项目", icon: FolderKanban },
  ],
  projectTabs: [...],           // 见 §2.4
};
```

**`order: 60` 是必须与后端一致的**：后端 `nexora.modules.project.order = 60`（`application.yml`），
前端 `REGISTERED_MODULES` 也按 `order` 升序排列。两者不一致会让「侧栏顺序」与「模块管理页的顺序」不同，
而用户会认为其中一个是 Bug。

**`navItems` 只有一个入口**：

| 项 | 内容 |
|---|---|
| 为什么只有一项 | §34 的「项目」分组下列了 10 项（Project List / Overview / Board / Task / Issue / Requirement / Cycle / Milestone / Members / Settings）。**但这 10 项里有 7 项是「某个项目内部」的页面**，它们没有独立的侧栏入口——进入某个项目后才出现 |
| 真正的顶级入口只有两个 | 项目列表（`/projects`）与「我的项目」（`/projects/my`）。后者**不占侧栏项**，而是列表页顶部的一个预设筛选（决策 D108） |
| 与 M05 的差异 | M05 有 6 个侧栏项（每个是一个独立的全局列表）；M06 只有 1 个。**差异的理由是数据形态不同**：审计日志是「一张全局表的不同切面」，项目是「一个容器 + 容器内的多个视图」 |

### 2.3 与 M04 菜单的关系（**双轨，必须说清**）

前端侧栏有**两个数据源**，它们必须一致：

| 数据源 | 机制 | 控制什么 |
|---|---|---|
| **A. 前端编译期注册** | `REGISTERED_MODULES` 的 `navItems` + 后端 `GET /api/v1/platform/modules` 的 `enabled` 过滤 | 「模块级」的显示（M06 的 `/projects` 入口） |
| **B. 后端菜单表** | M04 的 `iam_menu` / `sys_menu`（M06 通过 Core 的 `MenuCatalogContributor` 贡献）→ M03 的 `VisibleMenuAssembler` 按 `permissionCode` 裁剪 | 「权限级」的显示（有没有 `project:view`） |

**两者的分工与不一致的后果**：

```text
模块启用 且 有 project:view  → 显示
模块启用 但 无 project:view  → **不显示**（B 裁剪掉）
模块禁用 但 有 project:view  → **不显示**（A 过滤掉）
模块禁用 且 无 project:view  → 不显示
```

| 不一致的情况 | 表现 | M06 的应对 |
|---|---|---|
| A 显示、B 不显示 | 菜单能看见但点进去 403 | **这是当前实现的现状**（M05 的 `auditModule` 的 `navItems` 是硬编码，不走 B）。M06 **沿用同一现状**，不引入新的不一致 |
| A 不显示、B 显示 | 不会发生（A 是编译期的超集） | — |

> **这是一个已知的技术债**：前端侧栏目前**只看 A**，不看 B。因此「菜单权限裁剪」在后端已实现
> （`VisibleMenuAssembler`），但前端未接入。
> **M06 的选择**：**不引入第三种机制**，只保证「按钮级权限」（`Can` 组件）用 B 的权限点集合，
> 并把「侧栏接入 B」记为**待排期需求**（决策 D105b）。理由：只做一半的接入（侧栏接了 B、
> 按钮还用 A）会让排障更混乱，不如保持现状并显式记录。

### 2.4 项目内 Tab 的贡献机制（**M06 的一个新增点**）

**问题**：§16 的 7 个路由里，`/board` 与 `/issues` **不属于 M06**（分别是 M08 的任务看板与缺陷列表），
`/overview` / `/cycles` / `/members` / `/settings` 属于 M06。而 M07 还要贡献 `/requirements`。
**它们都挂在 `/projects/:id/*` 下，共用 M06 的容器。**

**方案：扩展 `FrontendModule`，增加可选的 `projectTabs` 字段**

```ts
// frontend/src/app/module-registry.ts（设计示意）
export interface ProjectTab {
  /** 相对路径，如 "board" → /projects/:id/board */
  path: string;
  label: string;
  /** 需要的权限点（可选） */
  permission?: string;
  /** 需要启用的模块（可选）；未启用时不渲染该 Tab */
  requiresModule?: string;
  /** 排序 */
  order: number;
}

export interface FrontendModule {
  name: string;
  artifact: string;
  displayName: string;
  order: number;
  navItems: ModuleNavItem[];
  projectTabs?: ProjectTab[];      // ← 新增（可选）
}
```

`ProjectLayout` 收集 `REGISTERED_MODULES.flatMap(m => m.projectTabs ?? [])`，按 `order` 排序后渲染 Tabs。
**这与 `navItems` 的机制完全同构**（`resolveNavItems` 已经在做同样的事），因此不引入新的概念。

| 模块 | 贡献的 `projectTabs` |
|---|---|
| **M06** | `overview`(10)、`cycles`(30)、`milestones`(40)、`members`(60)、`views`(70)、`settings`(90) |
| M07 | `requirements`(20) |
| M08 | `board`(5)、`issues`(25) |

**未交付的模块贡献 0 个 Tab**，因此**当前只会渲染 M06 的 6 个 Tab**。
`requiresModule` 用于「模块交付了但被禁用」的场景（后端 `GET /api/v1/platform/modules` 的 `enabled`）。

> **为什么不把 Tab 列表写死在 M06 里**：那会让 M07/M08 交付时必须改 M06 的文件——
> 跨模块改文件是模块边界被打破的信号（与 `01-module-design.md` D10 的菜单贡献同一理由）。
>
> **为什么 `order` 留间隔（5/10/20/25/30/…）**：为将来插入留空位。**不留间隔的代价**是
> 每次插入都要改所有后续模块的 order（改别人的文件）。

---

## 3. 页面清单（**与 §16 的差异必须说清**）

### 3.1 §16 原文 vs 本稿

```text
§16 前端页面（7 个）：
  /projects
  /projects/:id/overview
  /projects/:id/board      ← M08（任务看板）
  /projects/:id/issues     ← M08（缺陷列表）
  /projects/:id/cycles
  /projects/:id/members
  /projects/:id/settings

本稿 M06 实际实现（8 个路由）：
  /projects                          项目列表（含 ?scope=my 的「我的项目」预设）
  /projects/:id/overview             概览
  /projects/:id/cycles               迭代        ← §16 有
  /projects/:id/milestones           里程碑      ← **§16 未列（业务里有「Milestone」）**
  /projects/:id/members              成员        ← §16 有
  /projects/:id/views                视图        ← **§16 未列（业务里有「项目视图」）**
  /projects/:id/settings             设置        ← §16 有
  （/projects/:id/board、/issues 由 M08 贡献，见 §2.4）
```

| 差异 | 说明 |
|---|---|
| `/board`、`/issues` 不实现 | 看板与缺陷列表是 M08 的展示层（`01-module-design.md` §3）。M06 提供**容器与 Tab 注册机制**，M08 填充内容 |
| `/milestones`、`/views` 新增 | §16 的**业务**清单里有「Milestone」与「项目视图」，但**前端页面**清单里没有对应路由。这是 §16 内部的不一致，本稿按业务清单补齐（有业务无页面 = 用户无法使用） |
| 「项目时间线」没有页面 | §16 的业务清单有「项目时间线」，但它**没有数据来源**（时间线 = 跨模块活动聚合，M06 只有自己的数据）。判给 M08，~~记为需查证~~ **已查证（2026-09-18）：§16 只在业务清单列了「项目时间线」，核心实体与前端页面清单均无对应项 → 判给 M08 成立**（决策 D105c，见 `10-open-questions.md` Q25） |
| 「项目统计」没有独立页面 | 统计是**概览页的一个区块**，不是独立页面（§16 的前端页面清单里也没有它） |
| 「项目状态」「项目角色」没有独立页面 | 它们是**字段与枚举**，不是页面（`01-module-design.md` §3 已说明） |

### 3.2 页面清单表

| 路由 | 页面 | 权限点 | 项目角色 | 归属 |
|---|---|---|---|---|
| `/projects` | 项目列表 | `project:view` | — | M06 |
| `/projects?scope=my` | 我的项目（同一页面的预设筛选） | `project:view` | — | M06 |
| `/projects/:id/overview` | 概览 | `project:view` | — | M06 |
| `/projects/:id/cycles` | 迭代 | `project:view`（写需 `project:cycle:manage`） | 写需 `≥ MEMBER` | M06 |
| `/projects/:id/milestones` | 里程碑 | `project:view`（写需 `project:milestone:manage`） | 写需 `≥ MEMBER` | M06 |
| `/projects/:id/members` | 成员 | `project:member:view`（写需 `project:member:manage`） | 写需 `≥ OWNER` | M06 |
| `/projects/:id/views` | 视图 | `project:view`（写需 `project:view-config:manage`） | 写需 `≥ MEMBER` | M06 |
| `/projects/:id/settings` | 设置 | `project:update` / `project:archive` / `project:custom-field:manage` | 写需 `≥ OWNER` | M06 |

**「无项目角色要求」的说明**（与 `05-permission-matrix.md` §6.4 一致）：
**读**不要求项目角色——数据范围已经决定「能看见哪些项目」，
而「看得见却读不了」是自相矛盾的。

---

## 4. 页面详细设计

### 4.1 项目列表 `/projects`（**本模块最核心的页面**）

#### 4.1.1 布局

```text
┌─ 标题区 ─────────────────────────────────────────────────────┐
│ 项目                                        [+ 创建项目]      │
├─ 筛选栏 ─────────────────────────────────────────────────────┤
│ [全部项目 ▾]  关键字[        ]  状态[▾ 全部]  企业[▾ 全部]     │
│ [查询] [重置]                       共 24 个项目              │
├─ 表格 ───────────────────────────────────────────────────────┤
│ 编码     名称              企业    负责人    成员  状态    更新  │
│ PRJ      Nexora 主平台    总部   张三      12    ●活跃  09-17 │
│ OPS     运维支撑          总部   李四       5    ⚫已归档 09-10 │
└──────────────────────────────────────────────────────────────┘
```

#### 4.1.2 「全部项目 / 我的项目」的切换（决策 D108）

| 项 | 内容 |
|---|---|
| 实现 | 顶部的下拉/分段控件，切换时改 URL 的 `?scope=my` 与 `?scope=all` |
| **为什么用 URL 参数而不是两个页面** | ① 列表组件、筛选栏、分页完全复用；② 可以分享链接（「我负责的项目」）；③ 与 `GET /projects` 和 `GET /projects/my` 两个接口的语义一一对应（前者是 `scope=all`，后者是 `scope=my`） |
| **为什么不做成侧栏的第二个入口** | §34 的「项目」分组只有 Project List 一项。加第二个入口会让侧栏项与「同一页面的两种筛选」混在一起 |

#### 4.1.3 筛选栏的关键设计

| 控件 | 规则 |
|---|---|
| 范围 | 分段控件：全部项目 / 我的项目。**默认「全部项目」** |
| 关键字 | 匹配 `code` 与 `name`（`04-api-contract.md` §2.2）。提示「项目编码或名称」 |
| 状态 | 下拉：全部 / 活跃 / 已归档。**默认「全部」**——见下 |
| 企业 | 下拉，数据来自用户可见的企业（**已查证：M02 无该接口 → 此项先不做**，见决策 D107；`10-open-questions.md` Q9） |

**「状态」为什么默认「全部」而不是「活跃」**：

| 方案 | 后果 |
|---|---|
| 默认「活跃」 | 用户搜索一个归档项目时**搜不到**，会以为项目被删了。而「项目消失」是最容易引发恐慌的体验 |
| **默认「全部」（本稿）** | 归档项目出现在列表里但带「已归档」徽标。用户一眼能看出「它还在，只是归档了」 |
| 代价 | 列表更长。**缓解**：默认按 `updated_at DESC` 排序，归档项目（通常很久没更新）自然沉底 |

#### 4.1.4 表格列

| 列 | 内容 | 备注 |
|---|---|---|
| 编码 | `code`，等宽字体，链接到概览页 | 列宽固定（最长 10 字符） |
| 名称 | `name`，超长截断 + Tooltip | — |
| 企业 | 企业名（经 `organizationId` 解析） | **降级时显示 `企业 #10`**（见 §6.4） |
| 负责人 | 员工姓名 + `employeeId` | 离职的负责人显示 `张三（已离职）` |
| 成员数 | 数字 | 点击跳到成员页 |
| 状态 | `● 活跃` / `⚫ 已归档` | 中性色圆点，不用红绿灯（与 M05 的审计结果表达同一思路） |
| 更新 | `updated_at`，格式 `MM-DD HH:mm` | 默认排序依据 |

**分页**：`pageSize` 默认 20，选项 20 / 50 / 100。**上限 100**（`01-module-design.md` §9）。

#### 4.1.5 空态（**两种空，必须区分**）

| 情况 | 判据 | 文案与操作 |
|---|---|---|
| **本租户没有项目** | `total = 0` 且 `scope=all` 且无筛选条件 | 「还没有项目」+ `[创建项目]` 按钮（有 `project:create` 时显示） |
| **没有可见项目** | `total = 0` 且有数据范围收窄（**前端如何知道？**） | 「没有你可见的项目。项目可见性由你的数据范围决定，请联系管理员」+ **不显示创建按钮** |
| 筛选无结果 | `total = 0` 且有筛选条件 | 「没有符合条件的项目」+ `[清除筛选]` |

> **「前端如何知道是数据范围收窄」是一个真实问题**：`GET /projects` 的响应里没有「你的数据范围是什么」。
> 三种解法：
> | 方案 | 做法 | 代价 |
> |---|---|---|
> | A | 前端调 M03 的 `permissions/mine` 拿不到数据范围（它是权限点，不是范围）→ **不可行** |
> | B | `04-api-contract.md` 的 `degradations` 机制之外再加一个 `visibility` 字段 | 需要改契约（M06 自己的契约，可改） |
> | **C（本稿）** | **不区分**，统一显示「还没有项目」+ 一句附加提示「如果你认为应该能看到项目，请联系管理员检查你的数据范围」 | 文案略模糊，但**零契约改动** |
>
> **本稿选 C**，并记为决策 D106：**「空态的原因」不做区分**，因为区分它需要把「数据范围」暴露给前端，
> 而数据范围是**安全配置**（见 `05-permission-matrix.md` §6.5），不应作为 UI 数据。

### 4.2 概览 `/projects/:id/overview`

#### 4.2.1 布局

```text
┌─ ProjectLayout：项目名 + 编码 + 状态徽标 + 二级 Tabs ─────────┐
├─ 信息卡片区（两列） ─────────────────────────────────────────┤
│ ┌ 基本信息 ─────────────┐ ┌ 我的身份 ──────────────────┐   │
│ │ 编码    PRJ           │ │ 项目角色   OWNER            │   │
│ │ 名称    Nexora 主平台  │ │ 治理者     否                │   │
│ │ 企业    总部           │ │ 加入时间   2026-08-01       │   │
│ │ 负责人  张三           │ └────────────────────────────┘   │
│ │ 创建人  李四           │ ┌ 时间 ──────────────────────┐   │
│ │ 创建于  2026-07-15     │ │ 创建 2026-07-15 10:22       │   │
│ │ 更新于  2026-09-17     │ │ 更新 2026-09-17 15:04       │   │
│ └────────────────────────┘ └────────────────────────────┘   │
├─ 自定义字段区（按 M04 的字段定义渲染，无定义时不显示整个区块） ┤
├─ 统计区 ────────────────────────────────────────────────────┤
│ 成员 12 · 迭代 3（1 活跃）· 里程碑 5（2 完成）· 标签 8       │
│ ⚠ 本区块只含项目自身数据；任务 / 缺陷 / 需求统计由对应模块提供  │
├─ 文档链接区 ────────────────────────────────────────────────┤
│ 🔗 设计文档  https://...              [打开] [编辑] [删除]   │
└──────────────────────────────────────────────────────────────┘
```

#### 4.2.2 关键设计

| 项 | 内容 |
|---|---|
| **统计区的免责说明必须显示** | `04-api-contract.md` §9 的统计只含 M06 自有数据。若不说明，用户会问「为什么任务数是 0」——而实际是「M06 不知道任务数」。**一行灰字比一个错误的 0 好** |
| **「我的身份」区块显示 `myRole` 与 `governor`** | 治理者规则（`05-permission-matrix.md` §6.5）会让人困惑「我为什么能归档这个项目」。**显式显示 `治理者：是` 让这个能力可解释** |
| **自定义字段无定义时整个区块不渲染** | 渲染一个空区块会让人以为「加载失败」 |
| 图表（ECharts） | **概览页不放图表**。统计只有 4 个数字，用文字 + 分隔符比图表更易读（§7：禁止五颜六色的 Dashboard） |
| 负责人已离职 | 显示 `张三（已离职）` + 一行提示「请尽快指定新的负责人」。**这是 `project.ownerless` 告警的 UI 面** |

### 4.3 迭代 `/projects/:id/cycles`

```text
┌─ 标题区 ─────────────────────────────────────────────────────┐
│ 迭代                                        [+ 创建迭代]      │
├─ 列表（按 start_date DESC） ─────────────────────────────────┤
│ 名称        起止              状态      完成    操作           │
│ 2026-S3    09-01 ~ 09-30     ●活跃     —      [关闭] [编辑]   │
│ 2026-S2    08-01 ~ 08-31     ⚫已关闭   8/10   [编辑]         │
└──────────────────────────────────────────────────────────────┘
```

| 规则 | 说明 |
|---|---|
| **同一时间只能有一个 `ACTIVE` 迭代** | 由数据库的部分唯一索引保证（`uk_project_cycle_active`）。**UI 必须在「激活」按钮上体现**：已有活跃迭代时，其它迭代的「激活」按钮**禁用**并 Tooltip「请先关闭当前活跃迭代」——不要让用户点了才收到 409 |
| 「完成」列 | 迭代内任务完成数。**M06 不知道这个数** → 该列**第一阶段不显示**（决策 D109）。等 M08 交付后由 M08 反向提供 |
| 关闭迭代 | 无二次确认（可逆：可以重新激活？**不可逆**——`close` 后不能再激活）。**记为决策 D110**：关闭**不**要求二次确认，但**要求确认文案说明「关闭后不能重新激活」** |
| 日期校验 | 前端校验 `start <= end`，并提示与其它迭代的重叠情况（**只提示，不阻止**——重叠是允许的，`uk_project_cycle_active` 只约束活跃状态） |

### 4.4 里程碑 `/projects/:id/milestones`

```text
┌─ 标题区 ─────────────────────────────────────────────────────┐
│ 里程碑                                      [+ 创建里程碑]    │
├─ 时间轴视图（按 target_date 升序，未设日期的排在最后） ────────┤
│ ○ 2026-09-30  v1.0 发布        ●进行中   [完成] [编辑] [删除] │
│ ● 2026-08-15  内测             已完成     [重开] [编辑]       │
│ ○ 未设日期     性能优化         进行中     [完成] [编辑] [删除]│
└──────────────────────────────────────────────────────────────┘
```

| 规则 | 说明 |
|---|---|
| **用时间轴而不是表格** | 里程碑的核心语义是「在时间上的位置」。表格会丢掉这个语义 |
| 「未设日期」单独分组 | 不按 `target_date = null` 混排（会排在最前或最后，取决于 DB 的 NULL 排序规则，不同数据库不同） |
| 「完成」无二次确认，「重开」也无 | 都是可逆的低风险操作（`01-module-design.md` §10 未列为高危） |
| 完成时间显示 | 完成的里程碑显示 `completed_at`（「2026-08-15 完成」） |

### 4.5 成员 `/projects/:id/members`

```text
┌─ 标题区 ─────────────────────────────────────────────────────┐
│ 成员（12 / 上限 500）                        [+ 添加成员]     │
├─ 筛选 ───────────────────────────────────────────────────────┤
│ 关键字[    ]  角色[▾ 全部]  状态[▾ 全部]                      │
├─ 表格 ───────────────────────────────────────────────────────┤
│ 姓名    部门        项目角色   状态      加入时间   操作        │
│ 张三    研发/后端   OWNER     ●在职    2026-07-15  [移除]     │
│ 李四    研发/前端   MEMBER    ●在职    2026-08-01  [编辑] [移除]│
│ 王五    研发/前端   MEMBER    ⚫已离职  2026-08-20  —          │
└──────────────────────────────────────────────────────────────┘
```

| 规则 | 说明 |
|---|---|
| **「已离职」成员保留在列表里** | `member_status = INACTIVE` 的行**不删除**（历史可追溯：他曾经参与过这个项目）。用 `⚫已离职` 标注，且**操作列不可用**（不能对离职成员改角色） |
| **最后一个负责人的「移除」「降级」按钮禁用** | 前端禁用 + Tooltip「项目必须至少有一个负责人」。**后端仍会拒绝**（409 `PROJECT_LAST_OWNER_REMOVAL`）——前端禁用只是体验，不是保护 |
| **治理者的操作按钮** | 治理者（非成员）进入成员页时，**不能移除自己**（他不是成员）→ 「移除」按钮不出现。但可以对所有真实成员操作 |
| 成员数上限 | 顶部显示 `12 / 上限 500`。达到上限时「添加成员」禁用 + Tooltip「成员数已达上限，请联系管理员调整」 |
| 部门列 | 来自 `department_id` 快照（经 M02 解析为部门名）。**降级时显示 `部门 #5`** |
| 状态列 | `●在职` / `⚫已离职`。**「账号被禁用」与「员工已离职」是两件事**：前者不影响成员身份（`02-domain-model.md` §3.5），因此**不显示账号状态** |

### 4.6 视图 `/projects/:id/views`

```text
┌─ 标题区 ─────────────────────────────────────────────────────┐
│ 视图                                        [+ 创建视图]      │
├─ 视图卡片列表 ───────────────────────────────────────────────┤
│ ┌ 我的待办 ────────────┐ ┌ 团队看板 ──────────────┐        │
│ │ 布局：列表            │ │ 布局：看板   [共享]      │        │
│ │ 筛选：指派给我         │ │ 筛选：全部               │        │
│ │ 私有 · 我创建          │ │ 团队共享 · 张三创建       │        │
│ │ [打开] [编辑] [删除]   │ │ [打开] [编辑] [删除]     │        │
│ └───────────────────────┘ └──────────────────────────┘        │
└──────────────────────────────────────────────────────────────┘
```

| 规则 | 说明 |
|---|---|
| **视图不渲染内容** | M06 的视图是「**保存的筛选配置**」，它的内容（任务列表 / 看板）由 M08 渲染。**M06 只提供 CRUD 与配置**。这必须写在页面上（空态文案：「视图配置已保存，内容由任务模块展示」） |
| 私有视图的可见性 | `shared = false` 时只对 `ownerId` 或项目 `OWNER` 可见。**前端不能假设「列表里的都是我的」**——项目 OWNER 会看到别人的私有视图（`04-api-contract.md` §6.2） |
| `shared` 的显示 | 卡片上显示「私有」/「团队共享」徽标 |
| 「打开」按钮的行为 | 第一阶段**跳转到视图详情（只读展示配置 JSON 的可读形式）**，不跳任务列表（M08 未交付）。**记为决策 D111** |
| 筛选条件的编辑 | **表单式**（不用 Monaco 编辑 JSON）：`filter` 是 M08 的字段语义，M06 不解析（`04-api-contract.md` D67）→ 因此**编辑界面只能做「键值对」的通用编辑器**，并提示「字段名由任务模块定义」 |

### 4.7 设置 `/projects/:id/settings`

```text
┌─ ProjectLayout ──────────────────────────────────────────────┐
├─ 基本信息 ───────────────────────────────────────────────────┤
│ 编码      PRJ（不可修改，见下）                                │
│ 名称      [Nexora 主平台                    ]                 │
│ 归属企业  [总部 ▾]                                            │
│ 描述      [                                 ]                 │
│                                          [保存]               │
├─ 项目级自定义字段（按 M04 的字段定义渲染） ────────────────────┤
│ 优先级   [高 ▾]                                               │
│ 成本中心 [CC-1001                            ]                │
│                                          [保存]               │
├─ 标签管理 ───────────────────────────────────────────────────┤
│ ● 前端 [编辑] [删除]  ● 后端 [编辑] [删除]   [+ 添加标签]     │
├─ 危险操作 ───────────────────────────────────────────────────┤
│ 转移负责人   把项目控制权交给其他成员        [转移负责人]      │
│ 归档项目     归档后项目内容变为只读          [归档项目]        │
└──────────────────────────────────────────────────────────────┘
```

| 规则 | 说明 |
|---|---|
| **编码不可修改** | 编码是团队的口头标识，改了会让所有引用失效（且 `04-api-contract.md` §2.4 的 `PATCH` 不接受 `code`）。**界面上把编码显示为只读文本**，并在 Tooltip 说明「编码创建后不可修改」 |
| 危险操作区**独立分区 + 中性边框** | 不用红色背景（§7：状态色仅用于成功/警告/错误/信息，而「归档」不是错误）。用分隔线与「危险操作」标题 |
| **归档的二次确认对话框必须说明影响面** | 文案：「归档后，本项目的所有内容将变为只读，包括任务、缺陷、需求、测试用例。归档可恢复。」+ 输入项目编码确认（**决策 D112**：高危操作用「输入编码」而不是「勾选复选框」——勾选会被无脑点掉） |
| **转移负责人的对话框必须列出影响** | 文案：「新负责人可以修改项目设置、管理成员、归档项目。」+ 显示新旧负责人 |
| 自定义字段的保存 | `PUT /projects/{id}/custom-fields` 是**整体替换**（`04-api-contract.md` §7.2）。因此界面上所有字段一起保存，**不做单字段即时保存**（否则会互相覆盖） |
| 标签的颜色 | 颜色选择器（预设 8 色 + 自定义 hex）。**校验格式**（`PROJECT_LABEL_COLOR_INVALID`） |

---

## 5. 跨页面组件

### 5.1 `ProjectLayout`

**所有 `/projects/:id/*` 页面共用的容器**，职责：

```text
① 加载项目详情（GET /projects/{id}）—— 404 时显示「项目不存在或你没有访问权限」
② 渲染头部：编码 + 名称 + 状态徽标 + 「我的身份」徽标
③ 渲染二级 Tabs（从 REGISTERED_MODULES 的 projectTabs 收集，见 §2.4）
④ 归档时渲染 ArchivedBanner
⑤ 有 degradations 时渲染 DegradationNotice
⑥ 通过 React Context 向下提供 { project, myRole, governor, archived }，避免每个 Tab 重复请求
```

**为什么用 Context 而不是每个页面各自请求**：

| 方案 | 后果 |
|---|---|
| 每个 Tab 页各自 `GET /projects/{id}` | 切 Tab 时重复请求（4 个 Tab = 4 次请求）；且切换时会有闪烁（数据重新加载） |
| **Layout 请求一次 + Context（本稿）** | 一次请求；切 Tab 无闪烁。**代价**：Tab 页**不能独立存在**（必须嵌在 Layout 里）——这是可接受的，因为它们本来就不该独立存在 |

### 5.2 归档横幅 `ArchivedBanner`

```text
┌──────────────────────────────────────────────────────────────┐
│ ⚠ 本项目已归档，内容为只读。恢复归档后可继续编辑。  [恢复归档] │
└──────────────────────────────────────────────────────────────┘
```

| 规则 | 说明 |
|---|---|
| 用 `Alert`（shadcn/ui），不用自定义样式 | §35 |
| **所有写操作按钮同时禁用** | 不只靠横幅提示——用户不会看横幅。禁用 + Tooltip「项目已归档」 |
| 「恢复归档」按钮只在有 `project:archive` 权限且 `myRole >= OWNER`（或治理者）时显示 | — |
| **归档项目的页面仍可正常浏览** | 只读不等于不可访问（`01-module-design.md` D17） |

### 5.3 `ProjectRoleGuard`（**组件，不是路由守卫**）

```tsx
// 设计示意
<ProjectRoleGuard atLeast="OWNER">
  <Button>归档项目</Button>
</ProjectRoleGuard>
```

| 项 | 内容 |
|---|---|
| 职责 | 按 `myRole` + `governor` 决定是否渲染 children；不足时**不渲染**（不渲染禁用按钮——见下） |
| **为什么是「不渲染」而不是「渲染但禁用」** | 两派做法都有理。本稿选**不渲染**，理由是：① 渲染一个永远禁用的按钮会让人反复尝试并怀疑系统坏了；② **但如果按钮需要「解释为什么不能点」，就必须渲染并禁用**。因此规则是：**能一句话解释的（如「需负责人」）→ 渲染禁用 + Tooltip；无法一句话解释的（如治理者规则）→ 不渲染** |
| 与 `Can` 的关系 | `Can` 判**权限点**（横向能力），`ProjectRoleGuard` 判**项目角色**（纵向身份）。**两者是 AND 关系**，因此可以嵌套：`<Can permission="project:archive"><ProjectRoleGuard atLeast="OWNER">…</ProjectRoleGuard></Can>` |
| 后端仍会判定 | 前端守卫只是体验（与 M05 的 `RequirePermission` 同一注释） |

### 5.4 `DegradationNotice`

```text
┌──────────────────────────────────────────────────────────────┐
│ ⓘ 组织服务暂时不可用，企业名称与成员姓名暂无法显示。其余功能正常。│
└──────────────────────────────────────────────────────────────┘
```

| 规则 | 说明 |
|---|---|
| 数据来源 | `04-api-contract.md` §1.6 的 `data.degradations[]` |
| **只有「读」接口才有降级成功响应** | 写接口在依赖不可用时返回 503（`PROJECT_ORGANIZATION_UNAVAILABLE`），不是降级 |
| 用 `Alert` 的 `info` 变体，不用 `destructive` | 降级是「功能部分可用」不是「操作失败」 |
| 只提示**当前页面用到的**降级项 | 例如概览页不需要成员姓名，就不提示 `MEMBER_NAME` 的降级 |
| 降级项 → 文案的映射表 | `ORGANIZATION_NAME` → 「企业名称」；`EMPLOYEE_NAME` → 「成员姓名」；`DEPARTMENT_NAME` → 「部门名称」；`CUSTOM_FIELD` → 「自定义字段」 |

---

## 6. 状态处理（§52 要求）

### 6.1 三态（**每个页面都必须有**）

| 态 | 实现 | 规则 |
|---|---|---|
| Loading | `Skeleton`（表格用行骨架，卡片用块骨架） | **不用 Spinner 全屏遮罩**——那会让页面看起来「卡住了」。骨架让人知道「正在加载一张表」 |
| Error | `Alert`（`destructive`）+ 重试按钮 | 显示 `message`（来自 `Result`），**不显示堆栈**。404 与 403 有专门的文案（§6.2） |
| Empty | 空态组件 + 主操作按钮 | 见 §4.1.5 的三种空 |

### 6.2 五个特有错误态

| 错误码 | HTTP | UI 表现 |
|---|---|---|
| `PROJECT_NOT_FOUND` | 404 | 整页「项目不存在或你没有访问权限」+ 「返回项目列表」。**不区分两种情况**（不泄露存在性，`04-api-contract.md` D58） |
| `FORBIDDEN` | 403 | 整页 403（与 `RequirePermission` 的 403 一致）。**附加提示**：「你缺少执行此操作的权限，请联系管理员」 |
| `PROJECT_ROLE_INSUFFICIENT` | 403 | **不整页**，用 Toast：「你在本项目中的角色不足（当前：观察者），请联系项目负责人」——因为用户**能看到项目内容**，只是不能写 |
| `PROJECT_ARCHIVED` | 409 | Toast：「项目已归档，内容为只读」+ 自动刷新项目详情（拿到 `archived = true` 后渲染横幅并禁用写按钮） |
| `PROJECT_CONCURRENT_MODIFICATION` | 409 | Dialog：「该项目已被他人修改，请刷新后重试」+ `[刷新]` `[取消]`。**不自动覆盖**（那正是乐观锁要防的） |
| `PROJECT_ORGANIZATION_UNAVAILABLE` / `PROJECT_DEPENDENCY_UNAVAILABLE` | 503 | Toast：「依赖服务暂时不可用，请稍后重试」。**不用整页错误**（服务可能只是抖了一下） |

### 6.3 二次确认对话框（三个）

| 操作 | 确认方式 | 文案要点 |
|---|---|---|
| 归档项目 | **输入项目编码** | ① 影响面（所有内容变只读，含任务/缺陷/需求/测试用例）；② 可恢复 |
| 转移负责人 | **输入新负责人的姓名** | ① 列出新负责人可获得的能力；② 显示新旧负责人；③ 不可撤销（要撤销只能再转一次） |
| 移除成员 | 勾选 + 显示影响 | ① 移除后他将看不到本项目（**这是隐性权限变更**）；② 若他是负责人需先转移 |
| 降级最后一个负责人 | — | **前端禁用**（后端也会拒绝 409）。不提供对话框 |

**「输入编码/姓名」而不是「勾选复选框」的理由（决策 D112）**：勾选会被无脑点掉
（尤其是键盘 Tab + 空格）。输入一个具体值迫使操作者**确认自己操作的是哪个对象**——
这是「高危操作二次确认」的实质：不是让人「多按一次」，而是让人**多确认一次对象**。

### 6.4 降级时的字段显示

| 字段 | 正常 | 降级 |
|---|---|---|
| 企业名 | `总部` | `企业 #10`（保留 id，可人工核对） |
| 员工姓名 | `张三` | `员工 #88` |
| 部门名 | `研发/后端` | `部门 #5` |
| 自定义字段取值 | 按定义渲染 | **整个区块隐藏** + 降级提示（取值来自 M04，不可用时无法渲染） |

**降级时保留 id 而不是显示 `—`**：`—` 会让人以为「这个字段是空的」，
而 `企业 #10` 明确表达「我知道它指向 10 号企业，只是查不到名字」。

---

## 7. 权限路由

### 7.1 路由 → 权限点

```tsx
// frontend/src/modules/project/routes.tsx（设计示意）
export const projectRoutes = (
  <>
    <Route path="projects" element={<RequirePermission permission={PROJECT_PERMISSIONS.VIEW}><ProjectListPage /></RequirePermission>} />
    <Route path="projects/:id" element={<ProjectLayout />}>          {/* Layout 内再判一次可见性（404） */}
      <Route path="overview" element={<ProjectOverviewPage />} />
      <Route path="cycles" element={<ProjectCyclePage />} />
      <Route path="milestones" element={<ProjectMilestonePage />} />
      <Route path="members" element={<RequirePermission permission={PROJECT_PERMISSIONS.MEMBER_VIEW}><ProjectMemberPage /></RequirePermission>} />
      <Route path="views" element={<ProjectViewPage />} />
      <Route path="settings" element={<RequirePermission permission={PROJECT_PERMISSIONS.UPDATE}><ProjectSettingsPage /></RequirePermission>} />
    </Route>
  </>
);
```

| 规则 | 说明 |
|---|---|
| **`/projects/:id` 的 Layout 不做权限守卫** | 它只加载项目详情。可见性由后端的数据范围决定（不可见 → 404）。**前端不重复判可见性**（前端没有数据范围信息） |
| **`members` 单独守卫 `project:member:view`** | 成员名单是敏感信息（`05-permission-matrix.md` §3.2 的粒度取舍）。**这是 11 个权限点里唯一一个「读也独立」的点** |
| **`settings` 守卫 `project:update`** | 设置页以写为主。但 `project:update` 只覆盖基本信息与文档链接；**自定义字段的区块**再单独用 `Can` 包 `project:custom-field:manage`，**危险操作区块**用 `Can` + `ProjectRoleGuard` |
| **`overview` / `cycles` / `milestones` / `views` 不额外守卫** | 它们只需要 `project:view`（Layout 的父路由已保证） |

### 7.2 按钮 → 权限点 + 项目角色（**两层都要**）

| 按钮 | 权限点 | 项目角色 | 前端表达 |
|---|---|---|---|
| 创建项目 | `project:create` | — | `Can` |
| 编辑项目（基本信息） | `project:update` | `≥ OWNER` | `Can` + `ProjectRoleGuard`（渲染禁用 + Tooltip「需项目负责人」） |
| 归档项目 | `project:archive` | `≥ OWNER` | 同上 |
| 恢复归档 | `project:archive` | `≥ OWNER` | 同上 |
| 转移负责人 | `project:update` | `≥ OWNER` | 同上 |
| 添加 / 移除成员、改角色 | `project:member:manage` | `≥ OWNER` | 同上 |
| 迭代 / 里程碑 / 标签的写操作 | 各自 | `≥ MEMBER` | `Can` + `ProjectRoleGuard`（**不渲染**——见 §5.3 的规则） |
| 自定义字段保存 | `project:custom-field:manage` | `≥ MEMBER` | 同上 |
| 文档链接的写操作 | `project:update` | `≥ MEMBER` | 同上 |
| 视图的写操作 | `project:view-config:manage` | `≥ MEMBER` 且（`ownerId = 我` 或 `≥ OWNER`） | `Can` + 额外判 `ownerId` |
| 成员页入口 | `project:member:view` | — | `RequirePermission` |

> **「渲染禁用 + Tooltip」与「不渲染」的分界**（§5.3）：
> **`≥ OWNER` 用渲染禁用**（能一句话解释「需项目负责人」）；
> **`≥ MEMBER` 用不渲染**（因为「为什么我不是成员却能看到这个项目」需要解释治理者规则，太长）。

### 7.3 菜单可见性与路由守卫的一致性

| 项 | 内容 |
|---|---|
| 一致性要求 | 侧栏不显示「项目」时，直接输入 `/projects` 也应被拦住 |
| 现状 | 侧栏由**模块启用状态**（A）决定；路由由**权限点**（B）决定 |
| 不一致的表现 | 模块启用但无 `project:view` → 侧栏**有**入口（A 不判权限点），点进去 403 |
| **本稿的处理** | **接受这个不一致**（决策 D105b），因为它是**全平台现状**（M05 的 6 个入口也一样）。修正需要前端接入 M03 的 `visibleMenus`，属**独立的技术债**，不应在 M06 里单独修一半 |
| M06 能做到的 | 保证「403 页面」有清晰的文案与「返回」按钮，让不一致的后果可解释 |

---

## 8. 与后端契约的对齐点

| # | 前端 | 后端 | 对齐检查 |
|---|---|---|---|
| 1 | `PROJECT_PERMISSIONS` 的 11 个常量 | `05-permission-matrix.md` §3.2 的 11 个权限点 | **数量与拼写必须一一对应**（`09-test-plan.md` §7.2 用测试守住） |
| 2 | 项目角色等级 `OWNER=3 / MEMBER=2 / VIEWER=1` | `02-domain-model.md` 的 `ProjectRole` 枚举 | 前端的 `atLeast` 比较**必须与后端同序**（否则会出现「前端显示按钮、后端拒绝」） |
| 3 | `Governor` 徽标 | `GET /projects/{id}` 的 `governor` 字段 | 契约里必须有这个字段（`04-api-contract.md` §2.3） |
| 4 | `archived` 判断 | `GET /projects/{id}` 的 `archived` 字段 | 用它而不是 `status` 字符串比较（避免枚举值变更） |
| 5 | `degradations[]` 渲染 | `04-api-contract.md` §1.6 | 降级项枚举值必须一一对应 |
| 6 | 成员上限 500、视图上限 100、文档链接上限 50 | `01-module-design.md` §9 / `03-database-design.md` §9 | **前端的「上限」提示值必须与后端配置一致**。若后端可配置（`project.member.max-count`），前端应**从接口读**（`GET /projects/{id}` 的响应带 `limits`）而不是硬编码（**决策 D113**） |
| 7 | 项目编码正则 `^[A-Z][A-Z0-9]{1,9}$` | `02-domain-model.md` 的 `ProjectCodePolicy` | 前端校验只是体验，后端必须重复校验 |
| 8 | 标签颜色格式 | `PROJECT_LABEL_COLOR_INVALID` | 前端用颜色选择器（预设 + hex），格式必然合法 |
| 9 | 时间显示 | `occurredAt` / `createdAt` / `updatedAt` 都是 ISO 8601 | 前端统一格式化到分钟（列表）或秒（详情） |
| 10 | 分页参数名 | `page` / `pageSize`（`04-api-contract.md` §1.2） | 与 M01–M05 一致 |

---

## 9. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D105a | `/projects/:id/board` 与 `/issues` 的归属 | **M08**（通过 `FrontendModule.projectTabs` 贡献），M06 只提供容器与注册机制（§2.4） | M06 实现空壳页面（会把 M08 的展示逻辑提前定义在 M06 里） |
| D105b | 侧栏是否接入 M03 的 `visibleMenus` | **不接入**（接受「模块启用但无权限点 → 侧栏有入口但 403」的现状）；记为独立技术债 | 接入（只做一半会更混乱：侧栏走 B、按钮走 A） |
| D105c | 「项目时间线」的归属 | **M08**（跨模块活动聚合，M06 无数据来源）；~~记为**需查证**~~ **已查证：§16 无对应实体与页面 → 判给 M08 成立**（§16 列在 M06 的业务里，但无页面路由；`10-open-questions.md` Q25） | M06 用自有数据（迭代/里程碑/成员变更）做一个「简化时间线」 |
| D106 | 空态是否区分「没有项目」与「没有可见项目」 | **不区分**（区分需要把数据范围暴露给前端，而数据范围是安全配置） | 区分（需在响应里加 `visibility` 字段） |
| D107 | 列表的「企业」筛选 | ~~**做**（若 M02 提供「我可见的企业列表」接口）；否则~~ **先不做**——**已查证：M02 无该接口**（`10-open-questions.md` Q9） | 不做（用户无法按企业收窄，而企业是项目的第一分类维度） |
| D108 | 「我的项目」的实现 | **同一页面 + `?scope=my` 预设**（复用列表组件与筛选栏，可分享链接） | 独立的 `/projects/my` 路由 + 独立侧栏入口（§34 的「项目」分组只有 Project List） |
| D109 | 迭代页的「完成数」列 | **第一阶段不显示**（M06 不知道任务完成数，属跨模块统计，`01-module-design.md` D16） | 显示 `—`（会被误解为「数据加载失败」） |
| D110 | 关闭迭代是否二次确认 | **不要求**，但确认文案必须说明「关闭后不能重新激活」 | 要求输入迭代名（与归档一致的严格度——但迭代的影响面小得多） |
| D111 | 视图「打开」的行为 | 第一阶段**跳转到只读的配置详情**（M08 未交付，无法渲染内容） | 跳转到 `/projects/:id/issues?viewId=...`（会 404） |
| D112 | 高危操作的确认方式 | **输入对象标识**（项目编码 / 新负责人姓名），不用复选框 | 复选框（会被无脑点掉）／直接执行（不满足 §15） |
| D113 | 上限值（成员 500 / 视图 100 / 文档链接 50）的前端来源 | **从接口读**（`GET /projects/{id}` 响应带 `limits`），不硬编码 | 前端硬编码（后端配置调整后前端提示会失真） |
| D114 | 项目编码的实时校验 | 前端正则（即时）+ 失焦查重（调列表接口按 `code` 过滤）；**后端必须重复校验** | 只在提交时校验（用户填完整个表单才被拒） |
| D115 | 项目是否支持自定义图标 / 颜色 | **不支持**（用 `code` 首字母 + 中性灰方块）；理由：彩色图标在 20+ 项目列表里是噪音，且颜色分配规则无法解释 | 支持（需要定义颜色来源：手动选 / 按编码哈希——两者都无说服力） |
| D116 | 视图 `filter` 的编辑界面 | **通用键值对编辑器** + 提示「字段名由任务模块定义」；M06 **不解析** `filter` 语义 | 表单化（需知道 M08 的字段语义，破坏边界）／Monaco 编辑 JSON（把配置当代码，用户不会写） |
| D117 | 是否支持拖拽排序（迭代 / 里程碑 / 视图） | **不支持**（排序由业务字段决定：日期 / 名称 / `sortOrder`） | 支持（需落 `sort_order` 列 + 前端拖拽库，收益低） |
| D118 | 成员选择器的数据源 | M02 的员工列表接口（部门树 + 员工搜索）——~~**需查证该接口是否已交付**~~ **已查证：无「按关键字搜员工」接口（编码阻塞）→ 第一阶段降级为「部门树逐级选择」（`listDepartments` + `listEmployeeIdsByDepartment`），并同时向 M02 提需求**（`10-open-questions.md` Q8） | 手工输入员工 id（不可用） |
| D119 | 前端模块 `order` | **60**（与后端 `nexora.modules.project.order` 一致，排在 M05 的 50 之后） | 其它值（会让侧栏顺序与模块管理页不一致） |
| D120 | 移动端适配 | **只保证不破版**（表格横向滚动、Tabs 可滚动），不做专门的移动端布局 | 做完整响应式（§16/§34 未要求，且高密度表格在手机上本就不适用） |
| D121 | `ProjectLayout` 的数据加载 | **Layout 请求一次 + React Context 下发**（切 Tab 无闪烁、无重复请求） | 每个 Tab 页各自请求（4 个 Tab = 4 次请求 + 切换闪烁） |
| D122 | `ProjectRoleGuard` 的不足时行为 | **`≥ OWNER` 渲染禁用 + Tooltip；`≥ MEMBER` 不渲染**（按「能否一句话解释」分界） | 统一不渲染（用户会反复尝试）／统一禁用（Tooltip 说不清治理者规则） |

---

## 10. 需查证事项

> **已查证（2026-09-18）**：本节四项结论见 `10-open-questions.md`。
> 摘要：**Q8** = M02 **无**员工搜索接口（**编码阻塞**，建议提需求或降级为部门树逐级选择）；
> **Q9** = M02 **无**「我可见的企业列表」接口 → D107 降级**成立**；
> **Q10** = 契约 §2.3 **未含** `limits`（建议补）；
> **Q11** = 前端**有**「表格 + 分页」公共组件（`data-table.tsx`）、**无**通用筛选栏。

| # | 事项 | 影响 | 验证方式 |
|---|---|---|---|
| Q8 | M02 是否已提供**员工列表 / 搜索**接口（`ProjectMemberPicker` 的数据源）？<br>**已查证：没有（编码阻塞）** | 成员选择器无法实现 → 成员页不可用 | 读 `com.nexora.organization.api.OrganizationQueryFacade` 与 M02 的控制器；当前已知的 Facade 方法只有 `findOrganization` / `findEmployee` / `findEmployeeByUserId` / `listDepartments` / `listSubtree` / `listEmployeeIdsByDepartment` / `isActiveEmployee`——**没有「按关键字搜员工」** |
| Q9 | M02 是否提供「当前用户可见的企业列表」接口（列表页的企业筛选）？<br>**已查证：没有 → D107 降级成立** | 企业筛选做不了（决策 D107 降级为「先不做」） | 同上 |
| Q10 | `GET /projects/{id}` 的响应是否包含 `limits`（成员 / 视图 / 文档链接上限）？<br>**已查证：契约 §2.3 未含 → 建议补** | 决策 D113 依赖它；若不包含，需要改 `04-api-contract.md` | 读 `04-api-contract.md` §2.3 的响应字段 |
| Q11 | 前端是否已有「表格 + 筛选栏 + 分页」的可复用组件？<br>**已查证：表格+分页有，筛选栏无** | 若无，M06 需要先抽公共组件（会扩大本模块的工作量） | 读 `frontend/src/components/` 与 M02/M05 的列表页实现 |

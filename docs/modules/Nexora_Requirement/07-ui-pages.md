# Nexora_Requirement UI 页面设计

> 依据：实施文档 §7（前端架构）、§34（菜单与导航）、§52（DoD：三态与错误态）、§17（M07 业务范围）
> 上游：`Nexora_Requirement/01-module-design.md`（模块定位与决策）、`04-api-contract.md`（接口契约）、
> `05-permission-matrix.md` §11（前端权限与菜单）
> 同层：`Nexora_Project/07-ui-pages.md`（M06 的 UI 文档，本模块的格式与深度基准）
> 状态：设计稿

---

## 1. 设计基线遵循

### 1.1 §7 基线

| 项 | 取值 |
|---|---|
| 框架 | React 19 + TypeScript + Vite |
| 路由 | React Router（`createBrowserRouter`，路由由各模块的 `routes.tsx` 导出后汇总） |
| 数据层 | TanStack Query（`useQuery` / `useMutation`，queryKey 统一前缀 `["requirement", ...]`） |
| 状态 | Zustand（**仅用于全局 UI 状态**；需求页的服务端数据全部走 TanStack Query） |
| 样式 | Tailwind CSS + shadcn/ui + Radix UI |
| 表单 | React Hook Form + Zod |
| 图表 | ECharts（**本模块第一阶段不用**，见 §3.2） |

### 1.2 需求页的额外视觉约束

| 约束 | 理由 |
|---|---|
| **状态徽标必须有颜色语义** | 8 个状态在列表、详情、树视图三处都要显示。**颜色映射只有一处实现**（`RequirementStatusBadge`） |
| **编码用等宽字体** | `REQ000042` 这类编码在表格里要对齐（M06 的项目编码同样处理） |
| **树视图的缩进层级 ≤ 3** | 树深上限是 3（`01-module-design.md` §4.2.1），缩进超过 3 层说明数据有问题 |
| **正文渲染必须转义** | 需求描述是 Markdown 纯文本（`01-module-design.md` §9）。**不做 HTML 注入**——Markdown 渲染库必须开启 `sanitize`（或只用允许的白名单） |
| **`allowedActions` 驱动按钮** | 状态流转按钮的显示**完全由后端的 `allowedActions` 决定**，前端不判断状态（`05-permission-matrix.md` §11.3） |

---

## 2. 前端模块结构（§6）

### 2.1 目录

```text
frontend/src/modules/requirement/
├── module.ts                        模块描述符（name / artifact / displayName / order / navItems / projectTabs）
├── permissions.ts                   REQUIREMENT_PERMISSIONS（15 个）+ REQUIREMENT_STATUS / REQUIREMENT_TYPE 常量
├── types.ts                         与后端契约对应的类型（RequirementSummary / Detail / Comment / ...）
├── api.ts                           接口封装（fetch 包装，含 degradations 的提取）
├── api.test.ts                      契约测试（与 04-api-contract.md 的路径/字段对齐）
├── requirement-context.ts           需求详情页的 React Context（需求 + myRole + asGovernor + allowedActions）
├── routes.tsx                       路由（/requirements/* 与 /projects/:id/requirements）
├── lib/
│   ├── requirement-format.ts        格式化（状态中文名、优先级中文名、日期、负责人显示、降级文案）
│   └── requirement-status-flow.ts   **状态流转的展示映射**（动作 → 按钮文案 / 图标 / 确认要求）
├── hooks/
│   ├── use-requirements.ts          需求池列表（含 filters + pagination）
│   ├── use-requirement.ts           需求详情
│   ├── use-requirement-tree.ts      树视图
│   ├── use-requirement-mutations.ts 创建 / 更新 / 移动 / 删除（无删除，见下）
│   ├── use-requirement-workflow.ts  **9 个状态流转动作**（submit / approve / reject / ...）
│   ├── use-requirement-comments.ts  评论列表 + 添加 + 删除
│   ├── use-requirement-attachments.ts 附件列表 + 登记 + 状态更新 + 删除
│   ├── use-requirement-change-logs.ts 变更记录
│   ├── use-requirement-custom-fields.ts 自定义字段读 + 写
│   └── use-requirement-templates.ts 模板列表 + 增删改
├── components/                      （约 24 个，见 §5）
└── pages/                           （6 个页面，见 §3.2）
```

### 2.2 `module.ts` 登记

```typescript
import { FileText } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

import { REQUIREMENT_PERMISSIONS } from "./permissions";
import { REQUIREMENT_TABS } from "./requirement-tabs";

/**
 * Nexora_Requirement 前端模块描述符。
 *
 * `name` 必须与后端 `ModuleRegistry` 中注册的短名一致，否则后端禁用该模块时
 * 前端菜单不会消失。
 *
 * **`order: 70` 必须与后端 `nexora.modules.requirement.order` 一致**
 * （排在 M06 的 60 之后）：两者不一致会让「侧栏顺序」与
 * 「模块管理页的顺序」不同，而用户会认为其中一个是 Bug。
 *
 * **两个入口**（`07-ui-pages.md` §2.4）：
 * ① `navItems`：「需求池」侧栏项（`/requirements`）——「提需求时可能还不知道属于哪个项目」；
 * ② `projectTabs`：项目详情页内的「需求」Tab（`/projects/:id/requirements`）——
 *    **order: 20 是 M06 的 `project-tabs.ts` 已经预留的位置**，本模块不改 M06 的文件。
 */
export const requirementModule: FrontendModule = {
  name: "requirement",
  artifact: "Nexora_Requirement",
  displayName: "需求",
  order: 70,
  navItems: [
    { to: "/requirements", label: "需求池", icon: FileText },
  ],
  projectTabs: REQUIREMENT_TABS,
};
```

### 2.3 注册进 `REGISTERED_MODULES`

```typescript
// frontend/src/app/module-registry.ts
import { requirementModule } from "@/modules/requirement/module";

export const REGISTERED_MODULES: FrontendModule[] = [
  tenantModule,
  organizationModule,
  iamModule,
  systemModule,
  auditModule,
  projectModule,
  requirementModule,      // ← M07 新增（order: 70）
];
```

**M07 需要改的既有文件只有这一处**（一行 + 一个 import）。

### 2.4 `projectTabs` 贡献（**M06 已预留位置，M07 不改 M06 的文件**）

```typescript
// frontend/src/modules/requirement/requirement-tabs.ts
import type { ProjectTab } from "@/app/module-registry";

import { REQUIREMENT_PERMISSIONS } from "./permissions";

/**
 * M07 贡献的项目内 Tab。
 *
 * **`order: 20` 不是本模块自选的**：M06 的 `project-tabs.ts` 注释明确
 * 「给 M07 的 `requirements`(20) 与 M08 的 `board`(5) / `issues`(25) 留位——
 * 它们交付时**不需要改本文件**」。因此 M07 **只填预留值，不改 M06 的文件**。
 *
 * | Tab | 权限点 | 说明 |
 * |---|---|---|
 * | 需求 | `requirement:view` | 写操作各自再判（`requirement:create` / `update` / ...） |
 */
export const REQUIREMENT_TABS: ProjectTab[] = [
  {
    path: "requirements",
    label: "需求",
    permission: REQUIREMENT_PERMISSIONS.VIEW,
    order: 20,
  },
];
```

> **`ProjectTab` 的 `requiresModule` 字段本模块不使用**：
> 那个字段用于「Tab 依赖的模块与提供 Tab 的模块不同」的场景
> （例如 M08 的看板 Tab 依赖 `project` 模块）。
> M07 的需求 Tab 依赖 `requirement` 模块——而 `resolveProjectTabs` 已经会按
> **提供 Tab 的模块**（即 `requirementModule`）的启停过滤它。
> **额外写 `requiresModule: "requirement"` 是冗余的**（且若写错会变成静默失效）。

### 2.5 两套菜单源的现状（**M06 已查明，M07 沿用**）

| 菜单源 | 现状 | 用途 |
|---|---|---|
| 前端编译期注册表 `REGISTERED_MODULES` | ✅ 已存在 | **当前侧栏的实际数据源**，按后端模块启停过滤 |
| 后端 `core.sys_menu` + M03 `visibleMenus` | ✅ 接口已存在，**前端侧栏尚未消费** | 为动态菜单、角色-菜单配置页服务 |

**M07 两边都要做**（与 M06 一致）：

| 侧 | 动作 |
|---|---|
| 前端 | 登记 `requirementModule`（侧栏可见） |
| 后端 | 通过 Core 的 `MenuCatalogContributor` 贡献 `requirement` 菜单（角色配置页可勾选、模块禁用时前端入口消失） |

> **「统一为以后端 `sys_menu` 为唯一来源」是平台级待评审项**（M06 已登记）。
> M07 **不自行收敛**——那会让 M07 与 M06 的菜单行为不一致。

---

## 3. 页面清单（**与 §17 的差异必须说清**）

### 3.1 §17 原文 vs 本稿

§17 的「业务」列了 16 项，其中**大部分不是页面**（是字段或动作）：

| §17 业务 | 是页面吗 | 本稿的处理 |
|---|---|---|
| 新建需求 | ❌（动作） | 需求池页与项目内需求页的「新建」按钮 → `RequirementFormDialog` |
| 需求模板 | ✅ | `/requirements/templates`（模板管理页） |
| 需求提交 / 评审 / 驳回 / 确认 | ❌（动作） | 需求详情页的**状态流转按钮组**（由 `allowedActions` 驱动） |
| 需求拆解 | ❌（动作） | 需求详情页的「子需求」区块 + 树视图的「添加子需求」 |
| 需求优先级 / 负责人 / 截止时间 | ❌（字段） | 需求表单与详情页的字段 |
| 需求关联项目 | ❌（字段） | 需求表单的「项目」选择器 |
| 需求关联任务 / 测试用例 | ✅（**M08/M09 的数据**） | 详情「关联溯源」面板；任务使用 M08 全量汇总接口，测试用例仅展示关联总数和用例自身状态，不伪造 TestRun 通过率 |
| 需求变更记录 | ✅ | 需求详情页的「历史」标签 |
| 需求评论 | ✅ | 需求详情页的「评论」区块（**不是独立页面**） |
| 附件 | ✅ | 需求详情页的「附件」区块（**不是独立页面**） |

### 3.2 页面清单表

| # | 页面 | 路由 | 权限点 | 说明 |
|---|---|---|---|---|
| 1 | **需求池** | `/requirements` | `requirement:view` | 跨项目的需求列表（**本模块的入口页**） |
| 2 | **需求详情** | `/requirements/:id` | `requirement:view` | 详情 + 评论 + 附件 + 历史 + 状态流转 |
| 3 | **需求模板管理** | `/requirements/templates` | `requirement:view`（写操作按钮另判 `template:manage`） | 模板列表与增删改 |
| 4 | **项目内需求列表** | `/projects/:id/requirements` | `requirement:view`（Tab 的 `permission`） | 项目维度的需求列表（**不受 `visible-project.limit` 影响**） |
| 5 | **项目内需求树** | `/projects/:id/requirements/tree` | `requirement:view` | 树视图（史诗 → 需求 → 子需求） |
| 6 | **需求创建/编辑** | （**Dialog，不是页面**） | `requirement:create` / `requirement:update` | `RequirementFormDialog` |

**为什么「需求详情」与「项目内需求列表」是**两个**页面而不是一个**：

| 论点 | 内容 |
|---|---|
| URL 语义不同 | `/requirements/:id` 是「按 id 找需求」（不关心它在哪个项目）；`/projects/:id/requirements` 是「某个项目的需求」 |
| **可见性判定路径不同** | 前者走「需求 → 项目」的判定（一次）；后者走「项目 → 需求」的判定（一次）。**两者的 `degradations` 行为不同**（`04-api-contract.md` §5） |
| 从通知里点进来 | 「你的需求被驳回了」的通知里只有一个 `requirementId`，无法构造 `/projects/:id/requirements` |

**为什么评论与附件不是独立页面**：

| 理由 | 说明 |
|---|---|
| 它们是**需求的附属内容** | 独立页面会让「看需求时看不到讨论」——而那正是协作最重要的场景 |
| 独立 URL 无意义 | `/requirements/456/comments` 作为可分享的链接，用户打开后还是想看整个需求 |

### 3.3 明确不做的页面

| 不做 | 理由 |
|---|---|
| 需求看板（Kanban） | 那是 M08 的展示层（M06 的「项目看板」归属已确立同样的判据） |
| 需求甘特图 / 时间线 | 同上（M06 的「项目时间线」归属 M08） |
| 需求统计 / 报表 | M07 无统计接口（`04-api-contract.md` §11） |
| 需求导入导出页 | §17 未要求 |
| 需求关联任务 / 测试用例页 | 数据在 M08/M09 |

---

## 4. 页面详细设计

### 4.1 需求池 `/requirements`（**本模块的入口页**）

**布局**：

```text
┌────────────────────────────────────────────────────────────────┐
│ 需求池                                    [+ 新建需求]  [模板管理] │
├────────────────────────────────────────────────────────────────┤
│ ⚠ 可见项目过多，已按「与我相关」过滤 [按项目筛选]  ← degradations │
├────────────────────────────────────────────────────────────────┤
│ [状态▾] [类型▾] [优先级▾] [负责人▾] [项目▾] [截止日期▾] [关键字] │
│                                            [仅看我相关的] [重置] │
├────────────────────────────────────────────────────────────────┤
│ 编码      标题                    类型   状态     优先级 负责人   │
│ REQ000042 支持按企业导出需求报表   需求   已提交   高     张三     │
│ REQ000043 计费引擎改造             史诗   已批准   紧急   李四     │
│ ...                                                            │
├────────────────────────────────────────────────────────────────┤
│ 共 137 条                                    [< 1 2 3 ... >]     │
└────────────────────────────────────────────────────────────────┘
```

**三态**（§52 要求，每个页面都必须有）：

| 态 | 表现 |
|---|---|
| 加载中 | 表格骨架屏（5 行） |
| 空 | `RequirementEmptyState`：「还没有需求」+ 「创建第一个需求」按钮；**若筛选条件非空**，文案改为「没有符合条件的需求」+ 「清空筛选」 |
| 错误 | `RequirementErrorState`：403 → 「你没有查看需求的权限」；**404 不会出现在列表页**；500/503 → 「加载失败，请重试」+ 重试按钮 |

**五个特有错误态**（与 M06 的五个对应）：

| # | 场景 | 表现 |
|---|---|---|
| 1 | `degradations` 含 `VISIBLE_SCOPE_TRUNCATED` | **黄色提示条**（可关闭）+ 「按项目筛选」按钮。**这是本页最重要的错误态**——它让「降级」可见 |
| 2 | `degradations` 含 `DEPENDENCY_UNAVAILABLE`（M06 挂了） | **红色提示条**：「需求列表暂时不可用，显示的是与你相关的需求」 |
| 3 | `degradations` 含 `organization`（M02 挂了） | 负责人列显示 `#88` + 提示条 |
| 4 | `degradations` 含 `system`（M04 挂了） | 优先级列显示原始 code + 提示条 |
| 5 | 403（无 `requirement:view`） | 整页 403（由路由守卫处理，不会走到这里） |

**筛选器**（`RequirementFilters` 组件）：

| 筛选 | 类型 | 与后端参数的对应 |
|---|---|---|
| 状态 | 多选（8 个） | `status`（逗号分隔） |
| 类型 | 多选（3 个） | `requirementType` |
| 优先级 | 多选（来自 M04 字典） | `priority` |
| 负责人 | 员工选择器 | `ownerEmployeeId` |
| 项目 | 项目选择器（**只列可见项目**） | `projectId` |
| 截止日期 | 日期区间 | `dueBefore` / `dueAfter` |
| 关键字 | 文本（防抖 300ms） | `keyword` |
| 仅看我相关的 | 开关 | `mine=true` |

**筛选状态进 URL**（`useSearchParams`）：让「筛选后的列表」可分享、可刷新。
**这是 M06 的 `ProjectFilters` 已确立的做法**（若 M06 用了 `useSearchParams` 则沿用；
若 M06 用了组件内 state，M07 也应沿用——**一致性优先于「更好」**）。~~**需查证**（§10 Q1）。~~
>
> **✅ 已查证（2026-09-21，§10 Q1）**：M06 **确实把筛选状态放进 URL**，但**持有者是页面**而非筛选组件——
> `ProjectListPage.tsx:59` `const [searchParams, setSearchParams] = useSearchParams();`，
> `:135` 把状态与回调作为 props 传给 `<ProjectFilters>`；
> 而 `ProjectFilters.tsx` 中 `grep "useSearchParams\|useState"` **命中 0 处**（**纯展示组件**）。
> **✅ 实现指引**：M07 的 URL 状态应放在**页面组件**（如 `RequirementListPage`）里，
> 筛选组件保持**无状态**——否则会出现「M06 页面持有、M07 组件持有」的第二套约定。

**默认排序**：`updated_at DESC`（最近活跃的在前）。**不提供排序控件**（`04-api-contract.md` §1.5）。

**列表列的点击行为**：

| 列 | 点击 |
|---|---|
| 编码 | 跳转 `/requirements/:id` |
| 标题 | 同上 |
| 项目名 | 跳转 `/projects/:id/overview`（**M06 的页面**） |
| 负责人 | **无跳转**（M02 没有「员工详情页」） |
| 类型 / 状态 / 优先级 | **无跳转**，但点击可作为「按此值筛选」的快捷方式（可选） |

### 4.2 需求详情 `/requirements/:id`（**本模块最核心的页面**）

**布局**：

```text
┌────────────────────────────────────────────────────────────────┐
│ ← 返回      REQ000042  支持按企业导出需求报表         [已提交]     │
│              项目：Nexora 平台 · 负责人：张三 · 截止：2026-12-31   │
│              我的角色：成员（MEMBER）                            │
├────────────────────────────────────────────────────────────────┤
│ ℹ 你正以管理员身份（治理者）操作  ← asGovernor                    │
├────────────────────────────────────────────────────────────────┤
│ [开始评审] [批准] [驳回] [取消]        ← allowedActions 驱动      │
├────────────────────────────────────────────────────────────────┤
│ ┌─ 详情 ─┬─ 评论 (5) ─┬─ 附件 (2) ─┬─ 历史 (24) ─┬─ 子需求 (3) ─┐ │
│ │                                                            │ │
│ │  描述（Markdown 渲染）                                      │ │
│ │  ─────────────────────                                     │ │
│ │  自定义字段区（M04 不可用时整块不渲染）                      │ │
│ │                                                            │ │
│ └────────────────────────────────────────────────────────────┘ │
└────────────────────────────────────────────────────────────────┘
```

**五个标签页**：

| 标签 | 内容 | 权限 | 数据来源 |
|---|---|---|---|
| 详情 | 描述（Markdown）+ 自定义字段 + 元信息 | `requirement:view` | 详情接口 |
| 评论 | 评论列表（顶层 + 一级回复）+ 输入框 | 读 `view`，写 `comment` | 评论接口 |
| 附件 | 附件列表 + 上传入口 | 读 `view`，写 `attachment` | 附件接口 |
| 历史 | 变更记录（按 `changeType` 分组或时间倒序） | `requirement:view` | 变更记录接口 |
| 子需求 | 直接子需求列表 + 「添加子需求」 | 读 `view`，写 `create` | 详情接口的 `childCount` + 列表接口 |

**状态流转按钮组**（`RequirementActionBar`，**本页最重要的组件**）：

```typescript
/**
 * 需求的状态流转按钮组。
 *
 * **按钮的显示完全由后端的 `allowedActions` 决定**，前端不判断状态
 * （`05-permission-matrix.md` §11.3：前端自己维护状态机会造成两套状态机）。
 *
 * 三个来源的 AND：
 *   ① allowedActions（状态允许）
 *   ② 权限点（Can 判定）
 *   ③ 项目角色（roleAtLeast，≥ MEMBER）
 */
```

| 动作 | 按钮文案 | 二次确认 | 需要输入 |
|---|---|:---:|---|
| `submit` | 提交 | ❌ | — |
| `start-review` | 开始评审 | ❌ | — |
| `approve` | 批准 | ❌ | — |
| `reject` | 驳回 | ❌ | **驳回理由（必填）** |
| `resubmit` | 重新提交 | ❌ | — |
| `start` | 开始开发 | ❌ | — |
| `complete` | 完成 | ❌ | — |
| `reopen` | 重开 | ✅ | — |
| `cancel` | 取消 | ✅ | **取消理由（必填）** + 级联开关 |

**按钮的显示规则（**三层 AND**）**：

```text
显示条件 = allowedActions.includes(action)
        && can(权限点)
        && roleAtLeast(myRole, "MEMBER")
        || asGovernor              ← 治理者等同 OWNER
```

**「按钮隐藏 vs 禁用」的分界**（沿用 M06 的 §7.2 判据）：

| 条件 | 表现 | 理由 |
|---|---|---|
| `allowedActions` 不含该动作 | **不渲染** | 「当前状态下不能做」——解释它需要描述整个状态机，太长 |
| 有 `allowedActions` 但缺权限点 | **渲染为禁用 + Tooltip**「需要权限『批准需求』，请联系管理员」 | 能一句话解释 |
| 有 `allowedActions` 且权限点满足但角色不足 | **渲染为禁用 + Tooltip**「需要项目成员角色」 | 能一句话解释 |

**四眼原则的前端表现（**M07 独有的一个 UX 问题**）**：

```text
场景：用户既是创建者又是唯一评审人
  → 后端会返回 403 REQUIREMENT_SELF_REVIEW_FORBIDDEN
  → 前端在**点击前**就应该提示

实现：
  → 详情的 `createdByEmployeeId` 与当前用户的员工 id 比较
  → 但**前端不知道当前用户的员工 id**（M03 的 permissions/mine 只返回权限点）

方案（本稿）：
  → 在详情的响应里加一个布尔字段 `canReview`（= 后端的 RequirementReviewPolicy 判定结果）
  → 前端据此：`canReview = false` 且 `allowedActions` 含 approve/reject 时，
    按钮渲染为禁用 + Tooltip「不能评审自己创建的需求」
```

> ✅ **已落地（2026-10-25）**：`canReview` 已加入 `RequirementDetailResponse` 与契约 `04` §3.3，
> 取值由 **`RequirementReviewPolicy.isSelfReview(...)`** 推导（**唯一实现**，不另写判定）；
> 前端 `RequirementActionBar` 据此**提前禁用**「批准 / 驳回」并给出 Tooltip。
> 守卫：`Nexora_App/architecture/RequirementCanReviewGuardTest`（3 条，**红验证已做**）。
>
> **原始登记（保留为背景）**：**`canReview` 是本稿新增的一个响应字段**（`04-api-contract.md` §3.3 **尚未包含它**——
> **这是一个缺口，必须补进 04 文档**）。理由：四眼原则的判定需要「当前用户的员工 id」
> 与「创建者的员工 id」，**前者前端拿不到**。
> **若不补这个字段**，用户会看到可点击的「批准」按钮，点了之后收到 403——
> 而那是一个**看起来像 Bug 的失败**。
> 记为决策 D99。

**`asGovernor` 的提示条**：

```text
当 asGovernor = true 时，在按钮组上方显示：
  「ℹ 你正以管理员身份（治理者）操作。你的操作会被记录在审计中。」
```

理由：治理者绕过项目角色是一处**权力集中点**（M06 的 §6.5 已确立「必须有告警」）。
**前端提示条 + 后端 WARN 日志 + 指标**三者都有，才算「降级/特权可见」。

### 4.3 需求模板管理 `/requirements/templates`

**布局**：模板卡片列表（不是表格——模板的字段较多，卡片更易读）。

```text
┌────────────────────────────────────────────────────────────────┐
│ 需求模板                                       [+ 新建模板]      │
├────────────────────────────────────────────────────────────────┤
│ ┌──────────────────────────┐ ┌──────────────────────────┐      │
│ │ 标准需求模板  [租户级]     │ │ 缺陷修复模板  [项目：NEX] │      │
│ │ 适用于常规功能需求         │ │ 适用于线上问题修复        │      │
│ │ 类型：需求  优先级：中      │ │ 类型：需求  优先级：紧急   │      │
│ │ 截止：创建后 14 天         │ │ 截止：创建后 3 天         │      │
│ │ 自定义字段：1 项默认值      │ │ 自定义字段：0 项          │      │
│ │           [编辑] [删除]    │ │           [编辑] [删除]    │      │
│ └──────────────────────────┘ └──────────────────────────┘      │
└────────────────────────────────────────────────────────────────┘
```

| 项 | 说明 |
|---|---|
| **作用域徽标** | 「租户级」（`projectId = null`）或「项目：XXX」——**这是用户最容易搞混的一点**（同名模板可能一个是租户级、一个是项目级） |
| 「新建 / 编辑 / 删除」按钮 | `Can permission={TEMPLATE_MANAGE}` 包裹 |
| 删除 | **二次确认**（不可逆 + 共享配置，`04-api-contract.md` §10.3） |
| **空态** | 「还没有模板」+ 「创建模板」；**并说明**「模板可以预填需求的默认值，创建需求时可选」 |

**`projectId` 的选择器**（表单里）：

| 选项 | 值 |
|---|---|
| 租户级（所有项目可用） | `null` |
| 某个项目 | 项目 id（**只列可见项目**） |

> **表单必须能区分「选租户级」与「没选」**：`projectId` 的 `null` 是一个**有意义的取值**，
> 不是「未填」。实现上用 `RadioGroup`（「租户级」/「指定项目」）+ 条件渲染的项目选择器，
> **不用**一个可为空的 `Select`（后者无法区分）。

### 4.4 项目内需求列表 `/projects/:id/requirements`

**与需求池（§4.1）的差异**：

| 项 | 需求池 | 项目内列表 |
|---|---|---|
| 项目筛选器 | ✅ 有 | ❌ 无（项目由路径决定） |
| `degradations`（可见性） | ✅ 可能有 | ❌ **永不**（`04-api-contract.md` §5） |
| 头部 | 「需求池」+ 模板管理入口 | 面包屑「项目名 / 需求」+ 「新建需求」按钮 |
| 默认排序 | `updated_at DESC` | 同 |
| **「树视图」切换** | ❌ 无 | ✅ 有（切换到 `/tree`） |
| **归档项目的横幅** | ❌ 无 | ✅ 有（复用 M06 的 `ArchivedBanner`） |

**复用 M06 的 `ProjectLayout`**：本页是 `/projects/:id/*` 下的一个子路由，
因此**自动获得**：项目头部、Tab 导航、归档横幅、降级提示、`ProjectContext`（项目详情）。

> **M07 不需要自己加载项目详情**——`ProjectLayout` 已经加载并通过 Context 提供。
> 这避免了「每个 Tab 页重复请求项目详情」（M06 的 `ProjectLayout` 注释已说明该设计）。

**归档项目的行为**（复用 M06 的 `ProjectContext.archived`）：

| 元素 | 归档后 |
|---|---|
| 列表 | ✅ 正常显示 |
| 「新建需求」按钮 | **禁用 + Tooltip**「项目已归档，不能新建需求」 |
| 行内操作（若有） | 禁用 |
| 详情页的状态流转按钮 | 禁用（后端返回 409 `REQUIREMENT_PROJECT_ARCHIVED`） |

### 4.5 项目内需求树 `/projects/:id/requirements/tree`

**布局**：可折叠的树（每行：展开箭头 + 编码 + 标题 + 类型徽标 + 状态徽标 + 负责人 + 子需求数）。

```text
┌────────────────────────────────────────────────────────────────┐
│ 项目名 / 需求 / 树视图            [列表视图]  [展开全部] [折叠全部] │
├────────────────────────────────────────────────────────────────┤
│ ▼ REQ000042  支持多租户计费           史诗   已批准   张三   2 个子 │
│   ▼ REQ000043  计费引擎改造            需求   开发中   李四   1 个子 │
│     • REQ000044  支持按量计费          子需求 草稿     —      0 个子 │
│   • REQ000045  计费对账                需求   已提交   王五   0 个子 │
│ ▶ REQ000050  审计日志检索优化          史诗   草稿     —      0 个子 │
└────────────────────────────────────────────────────────────────┘
```

**树的三态**：

| 态 | 表现 |
|---|---|
| 加载中 | 树形骨架（3 层） |
| 空 | 「这个项目还没有需求」+ 「创建第一个需求」 |
| **降级**（节点数超过阈值） | **只显示顶层** + 黄色提示条「需求树过大，请逐层展开」（`04-api-contract.md` §5.1 的 D69） |

**树视图的两个交互细节**：

| 交互 | 行为 |
|---|---|
| 展开/折叠 | 前端本地状态（**不重新请求**——整棵树已经在一次请求里返回） |
| **拖动改变父子关系** | ❌ **第一阶段不做**（拖动会触发 `move`，而 `move` 是高危操作 + 需要二次确认 + 会批量改后代。**拖动 + 二次确认的交互很别扭**）→ 用「右键菜单 → 移动到…」或详情页的「移动」按钮 |
| 「添加子需求」 | 行内 `+` 按钮 → 打开 `RequirementFormDialog`，`parentId` 预填为当前行 |

> **「不做拖拽」是一个有意的交互取舍**：拖拽的**即时反馈**与 `move` 的**高危确认**
> 在体验上冲突。且拖拽在深层树上容易误操作（拖到一个错误的父下会**批量改后代**）。
> 记为决策 D100。

### 4.6 需求创建 / 编辑（`RequirementFormDialog`，**不是页面**）

**为什么是 Dialog 而不是页面**：

| 理由 | 说明 |
|---|---|
| 创建需求是**高频动作** | Dialog 不离开当前列表上下文，创建完立即在列表里看到 |
| 编辑需求**需要看到原上下文** | 独立页面会让「编辑时看不到评论/附件」 |

**表单字段**（React Hook Form + Zod）：

| 字段 | 控件 | 校验 | 说明 |
|---|---|---|---|
| 标题 | `Input` | 1–256，非空白 | |
| 描述 | `Textarea`（Markdown） | ≤ 20000 | 带「预览」切换 |
| 类型 | `Select`（史诗/需求/子需求） | | 选「史诗」时提示「通常在最顶层」 |
| 优先级 | `Select`（来自 M04 字典） | | M04 不可用时禁用 + 提示 |
| 项目 | `Select`（可见项目） | | **创建时可留空**（`DRAFT` 允许无项目）；**编辑时若状态非 `DRAFT` 则必填且不可改** |
| 父需求 | 需求选择器（同项目） | | 只列**同项目**的需求（跨项目会被后端拒绝） |
| 负责人 | 员工选择器 | | |
| 截止日期 | `DatePicker` | | **允许早于今天**（前端提示但不阻止，`02-domain-model.md` §2.10） |
| 自定义字段 | `RequirementCustomFieldForm` | 按定义动态渲染 | |
| **从模板创建** | `Select`（模板，仅创建时） | | 选中后**预填**其它字段（**已填的字段不覆盖**） |

**「从模板创建」的字段合并（**前端与后端的职责划分**）**：

| 方案 | 问题 |
|---|---|
| 前端拉模板 → 前端合并 → 提交完整请求 | 前端要理解「哪些字段是模板默认值」；且**自定义字段的默认值需要后端校验** |
| **本稿：前端拉模板预填 + 提交 `templateId`** | 前端用模板**预填表单**（用户可见、可改）；提交时**同时带 `templateId`**，后端用 `templateId` 补齐「用户没填且前端没预填」的字段（**请求里显式给的优先**，`01-module-design.md` §4.4.1） |

> **两边都做是刻意的**：前端预填是**体验**（用户看到默认值）；后端合并是**契约**
> （自定义字段的默认值必须经过后端校验，且**绕过前端调用时也要生效**）。

**「编辑时不能改项目」的规则**：

| 状态 | `projectId` 可改吗 |
|---|---|
| `DRAFT` | ✅ 可改（含改为空） |
| 非 `DRAFT` | ❌ **不可改**（库层 CHECK 要求非 `DRAFT` 必须有项目，但**不禁止改成另一个项目**——那需要应用层校验） |

> **「非 `DRAFT` 不能换项目」是一个应用层规则**（库层 CHECK 只保证「非空」）。
> 理由：换项目会**改变需求的可见性归属**（`01-module-design.md` §4.1）——
> 那是一个**比改标题危险得多**的操作，不应该混在 `PATCH` 里。
> **若评审要求支持换项目**，应作为独立的高危动作（与 `move` 同级）。
> 记为决策 D101。

---

## 5. 跨页面组件（约 24 个）

### 5.1 展示组件

| 组件 | 用途 |
|---|---|
| `RequirementStatusBadge` | 8 个状态的颜色徽标（**颜色映射的唯一实现**） |
| `RequirementTypeBadge` | 3 个类型的徽标（史诗 / 需求 / 子需求） |
| `RequirementPriorityBadge` | 优先级徽标（颜色来自 M04 字典的 item 配置，或本地映射） |
| `RequirementCode` | 等宽字体的编码显示 |
| `RequirementOwner` | 负责人显示（**M02 不可用时显示 `#88` + 提示**） |
| `RequirementProjectLink` | 项目名 + 跳转到 M06 的项目页 |
| `RequirementTable` | 列表表格（需求池与项目内列表共用） |
| `RequirementEmptyState` | 空态（区分「无数据」与「无筛选结果」） |
| `RequirementErrorState` | 错误态 |
| `RequirementSkeleton` | 骨架屏（列表 / 详情 / 树三种形态） |
| `RequirementPathBreadcrumb` | 树视图里的祖先路径面包屑（`/12/7/78/` → 「史诗 A / 需求 B」） |

### 5.2 交互组件

| 组件 | 用途 |
|---|---|
| `RequirementActionBar` | **状态流转按钮组**（由 `allowedActions` 驱动，§4.2） |
| `RequirementStatusConfirmDialog` | 二次确认（重开 / 取消 / 移动） |
| `RequirementRejectDialog` | 驳回（必填理由） |
| `RequirementCancelDialog` | 取消（必填理由 + 级联开关） |
| `RequirementFormDialog` | 创建 / 编辑（§4.6） |
| `RequirementMoveDialog` | 移动（选择新父，**二次确认**） |
| `RequirementParentPicker` | 父需求选择器（只列同项目、**排除自己与自己的子树**） |
| `RequirementCustomFieldForm` | 自定义字段的动态表单（与 M06 的 `ProjectCustomFieldForm` 同构） |
| `RequirementCommentList` | 评论列表（顶层 + 一级回复） |
| `RequirementCommentEditor` | 评论输入框（Markdown） |
| `RequirementAttachmentList` | 附件列表 + 上传入口 |
| `RequirementChangeLogList` | 变更记录列表（按 `changeType` 分组） |
| `RequirementChildrenPanel` | 子需求区块（详情页的「子需求」标签） |

### 5.3 复用 M06 的组件（**不重新实现**）

| M06 的组件 | M07 的用法 |
|---|---|
| `ProjectLayout` | 项目内需求页的外壳（**自动提供项目详情与归档状态**） |
| `ArchivedBanner` | 项目内需求页的归档横幅（**直接复用**） |
| `DegradationNotice` | **本模块也要一个**——但 M06 的实现可能只认它自己的 `dependency` 文案。**M07 复用它的渲染逻辑，传入自己的 `Degradation[]`**（若 M06 的组件签名允许；否则 M07 复制一份，见下） |
| `Can` / `RequirePermission` | 权限判定（平台级组件）。**⚠️ `Can` 只支持权限点**（`Can.tsx:5-11` 的 `CanProps` 无角色维度），M07 的「四来源」判定需要额外的角色守卫——见下 |
| `ProjectRoleGuard` | **M07 也要一个 `RequirementRoleGuard`**——~~因为 M06 的 `ProjectRoleGuard` 从 `ProjectContext` 读 `myRole`~~ **⚠️ 已查证：`ProjectRoleGuard` 是纯展示组件，`role` 由 prop 传入（不从 context 读）**，而 M07 的需求详情页的 `myRole` 来自**需求详情接口**（不是 `ProjectContext`）——**因此 M07 仍需自建，但形态应照抄 M06** |

**`DegradationNotice` 与 `ProjectRoleGuard` 的复用问题（**~~需查证~~ ✅ 已查证 2026-09-21**）**：

| 组件 | 能否直接复用 | 说明 |
|---|---|---|
| `DegradationNotice` | ⚠️ **组件可以复用，但 props 形状与本文档的假设不同** | **已查证（§10 Q2）**：`DegradationNotice.tsx:22` 的签名是 `({ text }: { text: string \| null })`——**不是** `degradations: Degradation[]`；文案映射在**组件外**（M06 的 `project-format.ts:145` `describeNameDegradation({organization?, employee?, department?})`，**M06 专用**）。<br>**✅ 因此 M07 必须自己写文案映射**，但**可以复用组件本身**（它只是渲染一个中性 `Alert`）。<br>**✅ M07 的输入形态比 M06 更好**：M07 的响应走 Core 的 `Result`，**有 `degradations` 字段**（`Result.java:68`），而 M06 用 `PageResult` **没有承载位**（`project-format.ts:132-136` 记录了该缺口）——因此 M07 可以**真正基于 `degradations[]` 做映射**，比 M06 的「按字段为 null 猜」更准确。**这一点值得在文档里写明**（它是 M07 相对 M06 的实质改进，理由是客观的） |
| `ProjectRoleGuard` | ❌ **不能直接复用**（但形态应照抄） | **已查证（§10 Q7）**：它**不是**从 `ProjectContext` 读 `myRole`——`ProjectRoleGuard.tsx:36-40` 的 props 是 `{ atLeast: "OWNER" \| "MEMBER"; role: string \| null; children: (allowed: boolean) => ReactNode }`，`role` 由**调用方传入**（通常来自 `useProjectContext().myRole`）。<br>**✅ M07 需要 `RequirementRoleGuard`**，且应**照同一 props 形态**写（避免两套写法分叉）。**✅ 角色等级比较逻辑应复用 M06 的 `roleAtLeast`**（或上提到 `@/app/permissions`）。<br>**⚠️ 关键差异**：M06 的 `ProjectContext` **不含 `governor`**（`project-context.ts:31-36` 明确「`ProjectDetailResponse` **没有返回 `governor` 字段**，前端无从判断」）——**M07 的 `asGovernor` 无法从 M06 的 context 取得，必须由 M07 自己的响应/上下文提供** |

> **`roleAtLeast` 的归属是一个真实的问题**：
> M06 的 `permissions.ts` 里有 `roleAtLeast` 与 `PROJECT_ROLE_LEVELS`。
> M07 需要同样的逻辑（因为 `myRole` 来自 M06 的 `projectRoleOf`，是同一套角色）。
> **两个选择**：
> ① M07 从 `@/modules/project/permissions` 导入（**跨模块导入前端代码**——前端没有后端那样严格的模块边界，但会造成耦合）；
> ② **上提到 `@/app/permissions/role-levels.ts`**（平台级）。
>
> **本稿选 ②**（上提），理由：角色等级映射是**跨模块的通用规则**
> （M07/M08/M09 都需要），放在 M06 的模块目录下会让 M08/M09 也依赖 M06 的前端目录。
> **但这是一个对 M06 的改动**（M06 的 `permissions.ts` 改为 re-export），需登记（§8）。
> 记为决策 D102。
>
> ✅ **已交付（2026-10-11，`ROADMAP` §5.5 的 TD-3）**：按本稿选的 **②** 落地 ——
> `roleAtLeast` / `PROJECT_ROLE_LEVELS` / `roleAtLeastOrGovernor` 现在住在
> `@/app/permissions/role-levels.ts`；M06 的 `permissions.ts` 改为 re-export；
> **M07 不再依赖 M06 的前端目录**（`modules/requirement/permissions.ts` 改为从 `@/app/…` 转发）。
>
> ⚠️ **与本稿 D103 同一形态**：**设计稿选的方案在交付时被「不改其它模块的文件」这条硬约束挡住**
> → 先落备选并登记 → 约束解除后补做。**两次都发生了同一件事**，
> 因此这条约束的代价值得记住：**它会推迟一个已被设计判定为「首选」的方案。**

---

## 6. 状态处理（§52 要求）

### 6.1 三态（**每个页面都必须有**）

| 页面 | 加载态 | 空态 | 错误态 |
|---|---|---|---|
| 需求池 | 表格骨架 | `RequirementEmptyState`（区分「无数据」/「无筛选结果」） | 403 / 503 / 重试 |
| 需求详情 | 详情骨架 | ❌（详情不会「空」） | 404「不存在或你没有访问权限」/ 403 / 503 |
| 模板管理 | 卡片骨架 | 「还没有模板」+ 创建按钮 | 403 / 重试 |
| 项目内列表 | 表格骨架 | 同需求池 | 403 / 重试（**无可见性降级**） |
| 项目内树 | 树骨架 | 「这个项目还没有需求」 | 403 / 重试 / **树过大降级** |

### 6.2 五个特有错误态（**本模块独有的**）

| # | 场景 | 表现 | 为什么必须处理 |
|---|---|---|---|
| 1 | **可见性降级**（`VISIBLE_SCOPE_TRUNCATED`） | 黄色提示条 + 「按项目筛选」按钮 | 否则用户会以为「系统里只有我的需求」 |
| 2 | **M06 不可用**（`DEPENDENCY_UNAVAILABLE` + `dependency: "project"`） | 红色提示条 + 列表只显示「我相关的」 | 否则用户会以为「需求列表坏了」 |
| 3 | **四眼原则拒绝**（`REQUIREMENT_SELF_REVIEW_FORBIDDEN`，403） | **点击前**禁用按钮 + Tooltip「不能评审自己创建的需求」；若仍收到 403 → Toast 说明 | **这是最容易被误认为 Bug 的一处** |
| 4 | **状态流转非法**（`REQUIREMENT_STATUS_TRANSITION_INVALID`，409） | Toast：「该操作在当前状态下不可用，请刷新页面」+ **自动刷新详情** | 通常是「别人先操作了」——刷新后按钮组会更新 |
| 5 | **并发冲突**（`REQUIREMENT_CONCURRENT_MODIFICATION`，409） | Dialog：「这条需求已被他人修改」+ 「刷新并重试」按钮 | **不能静默失败**——用户会以为自己的修改生效了 |

**★ 第 1、2 项只是降级的 4 类表现里的 2 类（2026-10-31 补全）**

后端实发 **8 个** `impact`（清单与来源见 `04-api-contract.md` §1.7.4），
界面按**表现**归为 4 类，同一类共用一套措辞：

| 类 | `impact` | 表现 | 组件分支 |
|---|---|---|---|
| **A. 可见范围被收窄** | `VISIBLE_SCOPE_TRUNCATED` | 中性 + **「按项目筛选」按钮** | `RequirementDegradationNotice` 的 `truncated` |
| **B. 可见范围不可用** | `DEPENDENCY_UNAVAILABLE`（`project`）/ `VISIBLE_SCOPE_UNAVAILABLE` | **错误级**：「列表可能不完整」——**绝不是**「没有需求」 | 前者走 `unavailable` 分支；后者当前走 `others`（中性，见下） |
| **C. 字段退化** | `PROJECT_READ_FAILED`、`PROJECT_ROLE_READ_FAILED`、`EMPLOYEE_READ_FAILED`、`PRIORITY_LABEL_READ_FAILED`、`CUSTOM_FIELD_READ_FAILED` | 中性，**逐条说清是哪一列退了** | `others` → 复用 M06 的 `DegradationNotice` |
| **D. 模块整体不在** | `DEPENDENCY_UNAVAILABLE`（`organization` / `system`） | 中性（姓名 / 优先级退回原始取值） | `others` |

**C 类此前全部落到兜底分支**（`describeDegradations` 只认 2 个 `impact`），
表现为把 `PROJECT_READ_FAILED` 这样的内部标识直接显示给用户。
2026-10-31 补到 8 个，并用 `it.each` 逐条钉住 + 两条元断言
（8 条互不相同、且**没有一条是兜底**）。

**调用点（5 个页面级读端点各一个，不重复提示）**：
`RequirementPoolPage`（池）/ `ProjectRequirementPage`（项目内）/
`ProjectRequirementTreePage`（树）/ `RequirementDetailPage`（详情）/
`RequirementTemplatePage`（模板）。
子资源（评论 / 附件 / 变更记录 / 自定义字段）与流转的降级**与详情同源**，不单独提示。

> **⚠️ 一处刻意没改的不一致（登记，不擅自定）**
>
> `VISIBLE_SCOPE_UNAVAILABLE`（模块在、这一次算可见范围时抛了）与
> `DEPENDENCY_UNAVAILABLE`（模块整体没装配）对用户是**同一件事**：列表可能不完整。
> 但当前组件只把后者放进 `unavailable` 分支（`variant="destructive"`），
> 前者走 `others`（中性）。
>
> **M09 的做法相反**：`TestCaseDegradationNotice` 明确把
> `VISIBLE_SCOPE_UNAVAILABLE` 放进**错误级**，理由写的是「它比『某一列显示成原始值』
> 更需要被看到」。两个模块对同一语义给了两种严重程度。
>
> 本轮**只补文案、不动分级**：分级是产品口径，改成哪一种都会影响已有页面的观感，
> 需要一次明确的拍板（M07 与 M09 二选一，或统一到 `Result` 的某个字段）。
> 已登记在 `docs/PROGRESS.md` 第一百五十二轮的「未做」。

**第 5 项的实现细节（**乐观锁的前端处理**）**：

```text
用户 A 打开编辑弹窗（version = 3）
用户 B 保存了修改（version → 4）
用户 A 保存 → 后端返回 409 REQUIREMENT_CONCURRENT_MODIFICATION

前端行为：
  ① 不关闭弹窗（**保留用户输入**——关闭会让用户白填）
  ② 弹出一个提示：「这条需求已被他人修改。你的修改尚未保存。」
  ③ 提供两个按钮：「刷新最新数据」（丢弃我的修改） / 「以我的修改覆盖」（重新提交，version 用最新值）
  ④ 「覆盖」是一个**危险动作**，需要二次确认
```

> **「保留用户输入」是必须的**：若直接关闭弹窗，用户会丢失所有输入，
> 而「并发冲突」不是用户的错。~~M06 的 `ProjectFormDialog` 是否这样处理**需查证**（§10 Q3）。~~
>
> **⚠️ 已查证（2026-09-21，§10 Q3）：M06 没有对 409 做特殊处理。**
> ① `ProjectFormDialog.tsx:118` 提交时带 `version: project.version`（注释「乐观锁必填，不匹配返回 409」），
> `:94` 把 `error={mutation.error}` 交给通用表单组件；
> ② `frontend/src/components/form/form-dialog.tsx:74` `const apiError = error instanceof ApiError ? error : undefined;`，
> `:90-94` 渲染为 `<p className="text-sm text-destructive">{apiError.message}（{apiError.code}）</p>`
> —— **无按错误码分支**，**409 与 400 的呈现完全相同**（都是红字）。
>
> **因此本文档的「中性提示 + 刷新后重试」是对 M06 的偏离，不是「与 M06 一致」。**
> **必须显式裁决**（三选一）：
> **(a) 跟随 M06**（409 也用 `destructive`）——一致，但用户体验差（用户没做错事却看到红字）；
> **(b) 偏离 M06**（本稿原方案）——更好，但两模块不一致；
> **(c) 推动 M06 一起改**，把「409 走中性提示」提为**平台级前端约定**。
> **✅ 建议 (c)**：理由与本文档的判断一致（「并发冲突不是用户的错」），
> 且这是**同一个问题**（乐观锁冲突的呈现）——按 `AGENTS.md`「同一规则只能有一个可信实现」的精神应统一。
> 若短期内 M06 无法改，则选 (b) 并在本文档中**明确记录这是一处有意的不一致**及其理由
> （**不要写成「与 M06 一致」**）。详见 `10-open-questions.md` §3 R12.5 与 §8 A6。

### 6.3 二次确认对话框（**四个**）

| # | 动作 | 对话框 | 需要输入 |
|---|---|---|---|
| 1 | 重开需求（`reopen`） | `RequirementStatusConfirmDialog` | — |
| 2 | 取消需求（`cancel`） | `RequirementCancelDialog` | **理由（必填）** + 级联开关 |
| 3 | 移动需求（`move`） | `RequirementMoveDialog` | 新父（选择器） |
| 4 | 删除模板 | `RequirementStatusConfirmDialog`（通用） | — |

**「级联取消」的对话框必须显示影响面**：

```text
┌──────────────────────────────────────────────┐
│ 取消需求 REQ000042                        [×] │
├──────────────────────────────────────────────┤
│ 取消理由 *                                    │
│ ┌──────────────────────────────────────────┐ │
│ │                                          │ │
│ └──────────────────────────────────────────┘ │
│                                              │
│ ☐ 同时取消 7 个未完成的子需求                 │
│   （若不勾选，子需求保持当前状态，仍可继续推进） │
├──────────────────────────────────────────────┤
│                        [取消]  [确认取消需求] │
└──────────────────────────────────────────────┘
```

> **「7 个」这个数字来自详情接口的 `childCount`（未终态的子需求数）**。
> **必须显示它**——否则用户不知道勾选这个框会发生什么。

### 6.4 降级时的字段显示

| 依赖 | 降级表现 |
|---|---|
| M02（员工） | 负责人显示 `#88`（灰字 + 虚线下划线 + Tooltip「组织模块不可用」） |
| M04（字典） | 优先级显示原始 code（如 `HIGH`），不翻译成中文；自定义字段区整块不渲染 |
| M04（自定义字段） | 同上 |
| M06（项目） | 项目名显示 `#12`；**列表范围收窄**（§6.2 第 2 项） |

---

## 7. 权限路由

### 7.1 路由 → 权限点

```tsx
// frontend/src/modules/requirement/routes.tsx
export const requirementRoutes = (
  <>
    <Route
      path="requirements"
      element={
        <RequirePermission permission={REQUIREMENT_PERMISSIONS.VIEW}>
          <RequirementPoolPage />
        </RequirePermission>
      }
    />
    <Route
      path="requirements/templates"
      element={
        <RequirePermission permission={REQUIREMENT_PERMISSIONS.VIEW}>
          <RequirementTemplatePage />
        </RequirePermission>
      }
    />
    <Route
      path="requirements/:id"
      element={
        <RequirePermission permission={REQUIREMENT_PERMISSIONS.VIEW}>
          <RequirementDetailPage />
        </RequirePermission>
      }
    />
  </>
);

/**
 * 项目内的需求路由（**必须挂在 M06 的 `projects/:id` Layout 下**）。
 *
 * **注意**：这两条路由不能放在 `requirementRoutes` 里——它们必须作为
 * `ProjectLayout` 的子路由（否则拿不到项目上下文与 Tab 导航）。
 * 因此 M07 需要向 M06 的 `routes.tsx` **贡献两条子路由**，
 * 或者由前端路由的汇总层把它们插进去。
 *
 * **这是一个需要评审的机制问题**（§10 Q4）：
 * M06 的 `projects/:id` 下的子路由目前是**硬编码在 M06 的 routes.tsx 里的**。
 * M07 要么改 M06 的文件（**跨模块改文件，是模块边界被打破的信号**），
 * 要么引入「路由贡献」机制（与 `projectTabs` 同构）。
 */
export const requirementProjectRoutes = (
  <>
    <Route
      path="requirements"
      element={
        <RequirePermission permission={REQUIREMENT_PERMISSIONS.VIEW}>
          <ProjectRequirementPage />
        </RequirePermission>
      }
    />
    <Route
      path="requirements/tree"
      element={
        <RequirePermission permission={REQUIREMENT_PERMISSIONS.VIEW}>
          <ProjectRequirementTreePage />
        </RequirePermission>
      }
    />
  </>
);
```

**「项目内路由如何贡献」是一个真实的机制缺口**（§10 Q4）：

| 方案 | 问题 |
|---|---|
| A. M07 改 M06 的 `routes.tsx`（加两行 import + 两行 `<Route>`） | **跨模块改文件**。M06 的 `module-registry.ts` 的 `ProjectTab` 注释明确说「若把 Tab 列表写死在 M06 里，M07/M08 交付时就必须改 M06 的文件——**跨模块改文件是模块边界被打破的信号**」。**Tab 已经解决了，路由没有** |
| **B. 引入「路由贡献」机制**（与 `projectTabs` 同构）：`FrontendModule` 增加 `projectRoutes?: RouteObject[]`，由 M06 的 `routes.tsx` 或汇总层插入 | **需要改 Core 的前端注册表 + M06 的 routes.tsx**（但那是**一次性**的机制改动，之后 M07/M08/M09 都不需要改 M06） |
| C. M07 的路由挂在 `/projects/:id/requirements` 但**不放在 `ProjectLayout` 下**，自己重新加载项目详情 | ❌ **丢失 Tab 导航与归档横幅**，且重复请求项目详情 |

**本稿选 B**，并把它登记为对 Core 前端 + M06 的改动（§8）。~~**这是 M07 交付的一个硬前置**（与后端 `ProjectVisibilityFacade` 同级）。~~

> ~~**若不解决它**，M07 只有两个坏选择：改 M06 的文件（打破边界），或者项目内需求页没有 Tab 导航（体验断裂）。~~
> ~~记为决策 D103（**阻塞项**）。~~
>
> **✅ 已解决（2026-09-21，提交 `599ab1c`）**：M06 已实现**路由贡献机制**
> （`FrontendModule.projectRoutes` + `resolveProjectSubRoutes()`），**并且 M06 自己的 6 个子路由
> 也改为走该机制**。**M07 只需在自己的 `module.ts` 里加 `projectRoutes`，不改 M06 的任何文件**——
> D103 的硬前置已解除（详见 §10 Q4 的标注与 `10-open-questions.md` §3 R2）。

### 7.2 按钮 → 权限点 + 项目角色（**三层都要**）

| 按钮 | 权限点 | 项目角色 | 状态（`allowedActions`） |
|---|---|---|---|
| 新建需求 | `requirement:create` | ≥ `MEMBER`（或治理者） | — |
| 编辑需求 | `requirement:update` | ≥ `MEMBER`（或治理者） | `allowedActions` 含（即非 `DONE`/`CANCELLED`） |
| 移动需求 | `requirement:move` | ≥ `MEMBER`（或治理者） | 非 `DONE`/`CANCELLED` |
| 提交 / 重新提交 | `requirement:submit` | ≥ `MEMBER`（或治理者） | `allowedActions` 含 `submit`/`resubmit` |
| 开始评审 | `requirement:review` | ≥ `MEMBER`（或治理者） | `allowedActions` 含 `start-review` |
| 批准 | `requirement:approve` | ≥ `MEMBER`（或治理者） | `allowedActions` 含 `approve` **且 `canReview = true`** |
| 驳回 | `requirement:reject` | ≥ `MEMBER`（或治理者） | `allowedActions` 含 `reject` **且 `canReview = true`** |
| 开始开发 | `requirement:update` | ≥ `MEMBER`（或治理者） | `allowedActions` 含 `start` |
| 完成 | `requirement:update` | ≥ `MEMBER`（或治理者） | `allowedActions` 含 `complete` |
| 重开 | `requirement:update` | ≥ `MEMBER`（或治理者） | `allowedActions` 含 `reopen` |
| 取消 | `requirement:cancel` | ≥ `MEMBER`（或治理者） | `allowedActions` 含 `cancel` |
| 添加评论 | `requirement:comment` | ≥ `MEMBER`（或治理者） | — |
| 删除评论 | `requirement:comment:delete` | **作者本人 或 ≥ `OWNER`**（或治理者） | — |
| 添加附件 | `requirement:attachment` | ≥ `MEMBER`（或治理者） | — |
| 删除附件 | `requirement:attachment:delete` | ≥ `MEMBER`（或治理者） | — |
| 写自定义字段 | `requirement:custom-field:manage` | ≥ `MEMBER`（或治理者） | 非 `DONE`/`CANCELLED` |
| 模板增删改 | `requirement:template:manage` | —（租户级配置） | — |

**「按钮隐藏 vs 禁用」的分界**（沿用 M06 的 §7.2 判据）：

| 条件 | 表现 | 理由 |
|---|---|---|
| 缺权限点 | **渲染为禁用 + Tooltip**「需要权限『XXX』，请联系管理员」 | 能一句话解释，且**让用户知道去找谁** |
| 缺项目角色（`≥ OWNER`） | **渲染为禁用 + Tooltip**「需要项目负责人角色」 | 能一句话解释 |
| 缺项目角色（`≥ MEMBER`） | **不渲染** | 「为什么我不是成员却能看到这个需求」需要解释治理者规则，太长 |
| 状态不允许 | **不渲染** | 解释它需要描述整个状态机 |
| 项目已归档 | **渲染为禁用 + Tooltip**「项目已归档」 | 能一句话解释 |

### 7.3 菜单可见性与路由守卫的一致性

| 项 | 权限点 |
|---|---|
| 侧栏「需求池」菜单 | `requirement:view` |
| 路由 `/requirements` | `requirement:view` |
| 路由 `/requirements/templates` | `requirement:view` |
| 路由 `/requirements/:id` | `requirement:view` |
| 项目内 Tab「需求」 | `requirement:view`（`ProjectTab.permission`） |
| 路由 `/projects/:id/requirements` | `requirement:view` |

**四处的权限点来源必须是同一个**（都来自 `REQUIREMENT_PERMISSIONS.VIEW`），
否则会出现「菜单能看见但进不去」或「Tab 能看见但进不去」。

> **`/requirements/templates` 的路由守卫用 `requirement:view` 而不是 `template:manage`**：
> 模板列表是**只读**的（查看可用模板），管理操作由按钮级权限控制。
> 若用 `template:manage` 守卫，则「只能查看模板但不能管理」的用户会被整页拦住。

---

## 8. 与后端契约的对齐点

| # | 对齐点 | 前端 | 后端 |
|---|---|---|---|
| 1 | 权限点常量（15 个） | `REQUIREMENT_PERMISSIONS` | `05-permission-matrix.md` §3.2 |
| 2 | 状态枚举（8 个） | `REQUIREMENT_STATUS` | `02-domain-model.md` §2.3 |
| 3 | 类型枚举（3 个） | `REQUIREMENT_TYPE` | `02-domain-model.md` §2.4 |
| 4 | **`allowedActions` 的动作名** | `requirement-status-flow.ts` 的映射键 | `RequirementStatusPolicy.ALLOWED` 的 `action` 字段 |
| 5 | 分页字段 | `items` / `total` / `pageNumber` / `pageSize` | Core 的 `PageSlice` |
| 6 | 降级字段 | `degradations[].dependency` / `.impact` / `.hint` | Core 的 `Degradation` |
| 7 | **`impact` 的稳定常量** | `VISIBLE_SCOPE_TRUNCATED` / `DEPENDENCY_UNAVAILABLE` | `04-api-contract.md` §1.7 |
| 8 | 错误码 | 各错误态的判断 | `04-api-contract.md` §2.2 |
| 9 | `myRole` 的角色值 | `roleAtLeast`（**上提到平台级**，§5.3） | M06 的 `projectRoleOf` 返回的 `String` |
| 10 | **`canReview`**（**需补进 04**） | 批准/驳回按钮的显示 | `RequirementReviewPolicy` 的判定结果（§4.2） |
| 11 | `asGovernor` | 治理者提示条 | `ProjectVisibilityFacade.visibleProjects().unrestricted()` |
| 12 | `ProjectTab.order = 20` | `REQUIREMENT_TABS` | M06 的 `project-tabs.ts` 预留值 |

---

## 9. 待评审确认

| 编号 | 决策 | 本稿选择 | 备选 |
|---|---|---|---|
| D99 | 详情响应是否加 `canReview` 字段 | **加**（四眼原则的判定需要「当前用户的员工 id」，而前端拿不到）。**必须补进 `04-api-contract.md` §3.3** | 不加（用户看到可点击的「批准」，点了收 403——看起来像 Bug） |
| D100 | 树视图是否支持拖拽改父子关系 | **不支持**（拖拽的即时反馈与 `move` 的高危确认冲突；且深层树容易误操作） | 支持（交互流畅，但误操作会批量改后代） |
| D101 | 编辑时能否改 `projectId` | **仅 `DRAFT` 可改**（换项目会改变可见性归属，是比改标题危险得多的操作） | 任何时候都可改（需要独立的高危动作 + 二次确认） |
| D102 | `roleAtLeast` / `PROJECT_ROLE_LEVELS` 的归属 | ✅ **已交付（2026-10-11）**：**上提到 `@/app/permissions/role-levels.ts`**（M07/M08/M09 都需要）—— M06 的 `permissions.ts` 已改为 re-export | 从 `@/modules/project/permissions` 导入（M08/M09 也会依赖 M06 的前端目录） |
| D103 | **项目内需求路由如何贡献** | **引入「路由贡献」机制**（`FrontendModule` 增加 `projectRoutes?: RouteObject[]`）——~~**需要改 Core 前端 + M06**。**阻塞项**~~ **✅ 已交付（2026-09-21，提交 `599ab1c`）**：机制为 `FrontendModule.projectRoutes` + `resolveProjectSubRoutes()`（`frontend/src/app/module-registry.ts`），M06 自己的 6 个子路由也已改为走贡献（`project-routes.tsx`）。**M07 只需在自己的 `module.ts` 里加 `projectRoutes`，不改 M06 任何文件** | 改 M06 的 `routes.tsx`（跨模块改文件，打破边界）／自己重新加载项目详情（丢失 Tab 导航） |
| D104 | 需求池是否占侧栏项 | **占**（`/requirements`） | 不占（「提需求时可能还不知道属于哪个项目」的语义会丢失） |
| D105 | 筛选状态是否进 URL | **进**（`useSearchParams`，可分享、可刷新）——~~**但必须与 M06 的 `ProjectFilters` 的做法一致**（需查证 §10 Q1）~~ **✅ 已查证（2026-09-21）：M06 确实进 URL，但状态持有在页面（`ProjectListPage.tsx:59`）而非筛选组件（`ProjectFilters.tsx` 是纯展示组件）——M07 应对齐「页面持有 URL 状态」** | 组件内 state（简单，但刷新丢筛选） |
| D106 | 并发冲突时是否保留用户输入 | **保留**（不关闭弹窗，提供「刷新最新数据」与「以我的修改覆盖」） | 关闭弹窗（用户白填，且并发冲突不是用户的错） |
| D107 | 评论与附件是否独立页面 | **不是**（详情页的标签） | 是（独立 URL 无意义，且「看需求时看不到讨论」） |
| D108 | 需求详情的 Markdown 渲染 | **必须转义**（不做 HTML 注入，Markdown 库开启 sanitize） | 允许 HTML（持续的 XSS 风险） |
| D109 | 模板管理的页面形态 | **卡片列表**（字段较多，卡片更易读） | 表格（紧凑但字段显示不全） |
| D110 | 「从模板创建」的字段合并位置 | **前端预填 + 后端合并**（两边都做） | 只前端（自定义字段默认值绕过后端校验）／只后端（用户看不到默认值） |

---

## 10. 需查证事项（**不要当成已知事实使用**）

> **✅ 已全部查证（2026-09-21）**。结论见下表「查证结论」列，完整依据见 `10-open-questions.md` §4.5。

| # | 事项 | 为什么重要 | 验证方式 | **查证结论（2026-09-21）** |
|---|---|---|---|---|
| Q1 | M06 的 `ProjectFilters` 是否用 `useSearchParams` 把筛选状态放进 URL？ | §4.1 的 D105 要求与 M06 一致（**一致性优先于「更好」**） | 读 `frontend/src/modules/project/components/ProjectFilters.tsx` 与 `ProjectListPage.tsx` | **【是，但状态在页面层】** `ProjectListPage.tsx:59` `useSearchParams()`，`:135` 传给 `<ProjectFilters>`；`ProjectFilters.tsx` 内**无** `useSearchParams` / `useState`（纯展示组件）。<br>**✅ D105 成立**；**实现指引**：URL 状态放**页面**，筛选组件保持无状态（见 §4.1 的标注） |
| Q2 | M06 的 `DegradationNotice` 的 props 形状是否允许 M07 复用？ | §5.3 的复用决策 | 读 `frontend/src/modules/project/components/DegradationNotice.tsx` | **【组件可复用；文案映射必须自己写】** props 是 **`{ text: string \| null }`**（`DegradationNotice.tsx:22`），**不是** `degradations: Degradation[]`；映射函数 `describeNameDegradation` 在 `project-format.ts:145`，**M06 专用**。<br>**✅ M07 的输入形态更好**（响应有 `degradations[]`，M06 没有）——见 §5.3 的标注。<br>**⚠️ 附带发现**：`DegradationNotice.tsx:13` 的注释引用了 `describeDegradations`，该函数**在仓库中不存在**（grep 命中 0 处实现）——**注释已过期**，属 M06 待办 |
| Q3 | M06 的 `ProjectFormDialog` 如何处理 409 并发冲突？ | §6.2 的 D106 要求与 M06 一致 | 读 `ProjectFormDialog.tsx` 与 `use-projects.ts` 的错误处理 | **【未特殊处理——按普通 `destructive` 错误渲染】** `form-dialog.tsx:74` / `:90-94`：任何 `ApiError` 都渲染为 `text-destructive` 的 `{message}（{code}）`，**409 与 400 呈现相同**。<br>**⚠️ 因此 D106 是对 M06 的偏离，不是「一致」**——必须显式裁决（见 §6.2 的标注与 `10-open-questions.md` §8 A6） |
| Q4 | **M06 的 `routes.tsx` 里的 `projects/:id` 子路由是硬编码的吗？** | §7.1 的 D103 是一个**阻塞项**——它决定 M07 能否在不改 M06 文件的前提下挂载项目内需求页 | 读 `frontend/src/modules/project/routes.tsx`（~~**已确认：是硬编码的**~~ **⚠️ 已过期，见下**） | **【已修复！不再是硬编码】** 提交 **`599ab1c`** 引入**路由贡献机制**：`routes.tsx` 现在只挂 `<Route index/>` + `{projectDetailRoutes()}`，后者调 `resolveProjectSubRoutes(REGISTERED_MODULES)`（`frontend/src/app/module-registry.ts`）；**M06 自己的 6 个子路由也改为走贡献**（`project-routes.tsx` 的 `PROJECT_SUB_ROUTES`）。<br>**✅ D103 的阻塞已解除**——M07 只需在自己的 `module.ts` 里加 `projectRoutes`，**不改 M06 任何文件** |
| Q5 | `Can` 组件是否支持「非权限点」的条件（如 `canReview` / `asGovernor`）？ | §4.2 的按钮显示需要「权限点 AND `allowedActions` AND 角色 AND `canReview`」四个来源 | 读 `frontend/src/app/permissions/Can.tsx` 与 M06 的用法 | **【不支持】** `Can.tsx:5-11` 的 `CanProps` **只有 `permission: string`**。<br>**✅ 建议**：`Can` + `RequirementRoleGuard` **嵌套**（见 §5.3）；**`asGovernor` 必须由 M07 自己提供**（M06 的 `ProjectContext` **不含 `governor`**，`project-context.ts:31-36`） |
| Q6 | 前端是否已有 Markdown 渲染库？ | §1.2 的「正文必须转义」依赖一个安全的渲染方案 | 查 `frontend/package.json` 是否有 `react-markdown` / `marked` 等 | **【没有】** `package.json` 的 `dependencies` 与 `devDependencies` **均无**任何 Markdown 或 HTML 净化库（`react-markdown` / `marked` / `remark` / `rehype` / `dompurify` / `sanitize-html` 全无）。<br>**✅ 建议**：先选**纯文本 + `textContent` 转义**（零依赖、零 XSS 面，天然满足「必须转义」）；确有富文本需求时再引入渲染库**并同时引入净化** |
| Q7 | M06 的 `ProjectRoleGuard` 是否真的从 `ProjectContext` 取 `myRole`？ | §5.3 的复用决策 | 读 `frontend/src/modules/project/components/ProjectRoleGuard.tsx`（~~**已确认：M06 的 `permissions.ts` 注释说明了 `roleAtLeast` 按真实角色判定，`ProjectRoleGuard` 应基于它**~~） | **【不是——它从 prop 取 `role`】** `ProjectRoleGuard.tsx:36-40` 的 props 为 `{ atLeast: "OWNER" \| "MEMBER"; role: string \| null; children: (allowed: boolean) => ReactNode }`，`:42` 用 `roleAtLeast(role, atLeast)`（**M07 对 `roleAtLeast` 的推测正确**）。<br>**✅ M07 需自建 `RequirementRoleGuard`**，但**照同一 props 形态**写；**`asGovernor` 必须自供**（M06 context 无 `governor`） |

> ~~**Q4 已确认是阻塞项**~~ **✅ Q4 已于 2026-09-21 查证为「已修复」，不再是阻塞项**：
> 提交 **`599ab1c`**（【feat(Nexora_Project)】项目详情页子路由改为可贡献（解 M07 阻塞项 D103））
> 把子路由改为**贡献机制**——`frontend/src/modules/project/routes.tsx` 的
> `<Route path="projects/:id" element={<ProjectLayout />}>` 下现在只剩
> `<Route index element={<Navigate to="overview" replace />} />` 与 `{projectDetailRoutes()}`；
> `projectDetailRoutes()` 调 `resolveProjectSubRoutes(modules)`（`@/app/module-registry`），
> 而 `frontend/src/modules/project/project-routes.tsx` 用 `PROJECT_SUB_ROUTES: ProjectSubRoute[]`
> 贡献 M06 自己的 6 个页面（**M06 自己也走贡献机制**，注释写明理由是
> 「只有一条装配路径，就不会出现『M06 用自己的写法、M07 用贡献机制』的第二套约定」）。
> **该提交含 `module-registry.test.ts` 与 `routes.test.tsx`，贡献机制有测试保护。**
>
> **✅ 因此 D103 的裁决结果是「引入路由贡献机制」，且 M06 已实现**：
> **M07 只需在自己的 `module.ts` 里加 `projectRoutes`，不需要改 M06 的任何文件。**
> `routes.tsx` 的文件头注释已明确写「**新增一个项目内页面时不需要改本文件**」。
>
> **✅ 实现指引（供 M07 照抄）**：权限守卫写在**各自的 `element` 里**
> （`project-routes.tsx` 的注释：「守卫写在 `element` 里，因此贡献方永远自己掌控这一条路由的门槛」）。
>
> **本文档识别出的「Tab 能贡献、路由不能」这个不对称缺口，已由 M06 关闭。**
> 完整核对记录见 `10-open-questions.md` §3 R2。

# Nexora_Task UI 页面设计

> 依据：实施文档 §7（前端规范）、§18（M08 Task / Issue）
> 同层：`04-api-contract.md`（接口形态）、`05-permission-matrix.md`（§11 前端权限）、
> `01-module-design.md`（§4.4.5 `allowedActions`）
> 上游：`Nexora_Requirement/07-ui-pages.md`（**格式基准**）、`Nexora_Project/07-ui-pages.md`
> 状态：设计稿

---

## 1. 基线

### 1.1 技术栈（与 M06/M07 一致，不引入新东西）

React 19 + TypeScript + Vite + React Router + TanStack Query + Zustand +
Tailwind CSS + shadcn/ui + Radix UI + React Hook Form + Zod + ECharts

### 1.2 §18 的 UI 要求

§18 未单独列 UI 要求。从业务范围（任务 / 缺陷 / 状态机 / 子任务 / 标签 / 评论 / 附件 / 工时 / 关联需求）推出：

| §18 能力 | UI 落点 |
|---|---|
| 任务列表 | **项目内任务列表**（Tab `board`）+ **任务池**（侧栏 `/tasks`） |
| 缺陷列表 | **项目内缺陷列表**（Tab `issues`） |
| 子任务 | **项目内任务树** |
| 任务详情 | 详情页（含全部区块） |
| 状态流转 | 详情页的动作按钮（由 `allowedActions` 驱动） |
| 工时 | 详情页的「工时」区块 |

### 1.3 与 M07 的一处重要差异

| 模块 | 主入口 |
|---|---|
| M07 | 侧栏「需求池」+ 项目内 Tab「需求」 |
| **M08** | 侧栏「任务」+ 项目内 **两个** Tab（「看板」/「缺陷」） |

**为什么 M08 有两个项目内 Tab**：M06 已在 `project-tabs.ts` 里为 M08 预留了
`board`(5) 与 `issues`(25) 两个位置（文件注释原文）。**这不是 M08 自作主张**——
M06 交付时就规划了「任务看板」与「缺陷列表」是两个入口。

---

## 2. 前端模块结构

### 2.1 文件清单（**与 M07 同构**）

```text
frontend/src/modules/task/
├── module.ts                 FrontendModule 描述符（name/artifact/displayName/order/navItems/projectTabs/projectRoutes）
├── permissions.ts            15 个权限点常量 + 角色等级比较（re-export）+ 文案
├── types.ts                  TypeScript 类型（与 04-api-contract.md 的响应体一一对应）
├── api.ts                    接口封装（每个端点一个函数）
├── routes.tsx                模块自身路由（/tasks、/tasks/:taskId）
├── task-tabs.ts              贡献给项目详情页的 2 个 Tab
├── task-routes.tsx           贡献给项目详情页的 3 条子路由（board / issues / tasks/tree）
├── hooks/                    TanStack Query 封装（12 组）
├── components/               跨页面组件（约 18 个）
└── pages/                    5 个页面
```

### 2.2 `module.ts`

```ts
import { ListTodo } from "lucide-react";
import { TASK_TABS } from "./task-tabs";
import { TASK_PROJECT_ROUTES } from "./task-routes";

export const taskModule: FrontendModule = {
  name: "task",                    // ★ 必须与后端 nexora.modules.task 一致
  artifact: "Nexora_Task",
  displayName: "任务",
  order: 80,                       // ★ 必须与后端 application.yml 的 order 一致
  navItems: [
    { to: "/tasks", label: "任务", icon: ListTodo },
  ],
  projectTabs: TASK_TABS,
  projectRoutes: TASK_PROJECT_ROUTES,
};
```

**三处必须与后端一致**（`name` / `artifact` / `order`）：
`resolveNavItems` 用 `name` 做启用过滤、用 `order` 排序。
**不一致的后果**：模块被禁用时菜单**不消失**（`name` 对不上），
或菜单顺序错乱（`order` 对不上）。**都不报错。**

### 2.3 `task-tabs.ts`（**order 用 M06 预留的值**）

```ts
import type { ProjectTab } from "@/app/module-registry";
import { TASK_PERMISSIONS } from "./permissions";

/**
 * M08 贡献的项目内 Tab。
 *
 * `order` 用 M06 在 `project-tabs.ts` 里预留的值：
 *   board = 5、issues = 25
 * 原文（M06 的注释）：「`order` 留了间隔（10/30/40/60/70/90），给 M07 的
 * `requirements`(20) 与 **M08 的 `board`(5) / `issues`(25)** 留位——
 * 它们交付时**不需要改本文件**」。
 *
 * 因此本模块**不改 M06 的文件**（与 M07 的 D80 同构）。
 */
export const TASK_TABS: ProjectTab[] = [
  { path: "board",  label: "看板", permission: TASK_PERMISSIONS.VIEW, order: 5 },
  { path: "issues", label: "缺陷", permission: TASK_PERMISSIONS.VIEW, order: 25 },
];
```

### 2.4 `task-routes.tsx`（`ProjectSubRoute` **没有 `order`**）

```tsx
import type { ProjectSubRoute } from "@/app/module-registry";
import { RequirePermission } from "@/app/permissions/RequirePermission";
import { TASK_PERMISSIONS } from "./permissions";
import { ProjectTaskBoardPage } from "./pages/ProjectTaskBoardPage";
import { ProjectIssueListPage } from "./pages/ProjectIssueListPage";
import { ProjectTaskTreePage } from "./pages/ProjectTaskTreePage";

/**
 * 权限守卫放在 element 里（贡献方自己决定）。
 * 容器（ProjectLayout）不替我们判定 —— module-registry.ts 的设计说明原文：
 * 「权限守卫放在 `element` 里：贡献方自己决定这一条子路由要不要 `RequirePermission`」。
 */
export const TASK_PROJECT_ROUTES: ProjectSubRoute[] = [
  {
    path: "board",
    element: (
      <RequirePermission permission={TASK_PERMISSIONS.VIEW}>
        <ProjectTaskBoardPage />
      </RequirePermission>
    ),
  },
  {
    path: "issues",
    element: (
      <RequirePermission permission={TASK_PERMISSIONS.VIEW}>
        <ProjectIssueListPage />
      </RequirePermission>
    ),
  },
  {
    path: "tasks/tree",
    element: (
      <RequirePermission permission={TASK_PERMISSIONS.VIEW}>
        <ProjectTaskTreePage />
      </RequirePermission>
    ),
  },
];
```

> **⚠️ 本节原写「2 条子路由」，且代码块只列了 `board` / `issues`，是错的。**
> 实际是 **3 条**（`board` / `issues` / `tasks/tree`），第 3 条由 §3 的
> 「项目内任务树」页（§4.5、`/projects/:id/tasks/tree`）要求。
> 已核对 `frontend/src/app/module-registry.test.ts:30-42` 的权威期望数组：
> `overview / cycles / milestones / members / views / settings`（M06 的 6 条）
> `+ requirements / requirements/tree`（M07 的 2 条）
> `+ board / issues / tasks/tree`（M08 的 3 条）= **11 条**。
>
> **注意路径是 `tasks/tree` 而不是 `tree`**：`/projects/:id/tasks/tree`
> 与任务池的子任务树入口同形（`lib/task-paths.ts` 的 `projectTaskTreePath()`）。
> 这一点在 `01-module-design.md` §2 事实基线与 §11.1 交付物里**也曾写成「2 条」**，
> 已一并更正。

### 2.5 登记进 `REGISTERED_MODULES`（**唯一的跨模块改动**）

```ts
// frontend/src/app/module-registry.ts
import { taskModule } from "@/modules/task/module";

export const REGISTERED_MODULES: FrontendModule[] = [
  tenantModule, organizationModule, iamModule, systemModule, auditModule,
  projectModule, requirementModule,
  taskModule,                       // ← M08 新增
];
```

**这是 M08 唯一改动的「别人的文件」**——而 `module-registry.ts` **就是模块注册中心**，
「登记」是它的用途（与 M07 交付时同样）。
**M08 不改** `project/project-tabs.ts`（§2.3）、
**不改** `requirement/permissions.ts`（§7.3）。

### 2.6 **不登记** `issue` 模块

`REGISTERED_MODULES` **不包含** `issueModule`（不存在这个文件）。
理由：Issue 是 `task_type`（`01-module-design.md` §4.1），不是独立模块。

**连带的好处**：后端 `application.yml` 里 `issue` 模块虽然 `enabled = true`，
但前端菜单由 `REGISTERED_MODULES` 驱动（后端只做启用过滤）→
**不会出现一个空的「缺陷」入口**（`01-module-design.md` §4.8.3 的第 1 条）。

---

## 3. 页面清单

| # | 页面 | 路由 | 权限点 | 说明 |
|---|---|---|---|---|
| 1 | **任务池** | `/tasks` | `task:view` | 跨项目的任务列表（按可见项目集合） |
| 2 | **任务详情** | `/tasks/:taskId` | `task:view` | 含 8 个区块 |
| 3 | **项目内看板** | `/projects/:id/board` | `task:view` | 按状态分列 |
| 4 | **项目内缺陷列表** | `/projects/:id/issues` | `task:view` | 表格视图 |
| 5 | **项目内任务树** | `/projects/:id/tasks/tree` | `task:view` | 子任务层级 |

**5 个页面。**

### 3.1 **明确不做**的页面

| 不做 | 理由 |
|---|---|
| 独立的「缺陷详情页」 | 缺陷就是任务 → 用同一个 `/tasks/:taskId`（`01-module-design.md` §11.3） |
| 独立的「新建缺陷页」 | 用同一个「新建任务」Dialog，`taskType` 默认值不同 |
| 「我的任务」独立页 | 用任务池的 `assigneeEmployeeId` 过滤参数（D18）。**不新增页面** |
| 「工时报表」页 | **M13 Report**（00-scope「不纳入」） |
| 「看板配置」页 | 视图配置归 M06（`01-module-design.md` §15.3） |
| 「任务模板」页 | §18 未列（`01-module-design.md` §15.1） |
| 「任务依赖」图 | §18 未列（`01-module-design.md` §15.2） |

> **一个必须写下的判断**：**M08 只有 5 个页面，但 M07 有 6 个。**
> 差别在于 M07 有「模板管理」页（§17 列了需求模板）。
> **M08 不因为 M07 有就补一个**——页面数量应当由业务范围决定，不由对称性决定。

---

## 4. 页面详细设计

### 4.1 任务池 `/tasks`

```text
┌──────────────────────────────────────────────────────────────────┐
│ 任务池                                        [+ 新建任务]        │
├──────────────────────────────────────────────────────────────────┤
│ [项目 ▾] [状态 ▾] [类型 ▾] [负责人 ▾] [我负责的] [我提的] [清空]  │
├──────────────────────────────────────────────────────────────────┤
│ ☐ 编码      标题                      类型  状态      负责人 截止 │
│ ──────────────────────────────────────────────────────────────── │
│ ☐ TASK000123 登录页在 Safari 上白屏    BUG  进行中   张三  09-30 │
│ ☐ TASK000124 补充单元测试              TASK 待办     李四  10-05 │
│ …                                                                │
├──────────────────────────────────────────────────────────────────┤
│                                            共 137 条  ‹ 1 2 3 ›  │
└──────────────────────────────────────────────────────────────────┘
```

| 项 | 设计 |
|---|---|
| 数据源 | `GET /api/v1/tasks`（`04-api-contract.md` §3.2） |
| 筛选 | 项目 / 状态 / 类型 / 负责人 / 到期日；「我负责的」「我提的」是两个**快捷筛选按钮**（设置 `assigneeEmployeeId` / `reporterEmployeeId`） |
| 排序 | **固定**（后端不接受客户端排序，`04-api-contract.md` §1.5）→ **表头不可点击排序** |
| 分页 | 服务端分页（`items` / `total`） |
| 行点击 | 跳 `/tasks/:taskId` |
| 空态 | 「没有符合条件的任务」+ 「清空筛选」按钮 |
| **降级态** | M06 不可用时后端返回**空列表 + `degradations`** → 显示**黄色提示条**：「可见项目范围暂时不可用，列表可能不完整」，**不是**「没有任务」 |

> **★ 降级态与空态必须区分**（`04-api-contract.md` §1.7 第 1 条）。
> 把降级显示成「没有任务」会让用户以为数据丢了——
> **这正是 M06 的 `VisibleProjects` 提供 `degradations` 的原因**。
> 前端读 `degradations` 的能力由 M07 的 O-24 修复（`api.getEnvelope`）提供。

### 4.2 任务详情 `/tasks/:taskId`

```text
┌──────────────────────────────────────────────────────────────────┐
│ TASK000123  [BUG]  登录页在 Safari 上白屏          [取消] [确认修复]│
│ 状态: ● 已完成      项目: 移动端      负责人: 张三（你）           │
│ 报告人: 李四        截止: 2026-09-30   预估: 8.5h  实际: 12.0h     │
│ ⚠ 你正以管理员身份（治理者）操作。你的操作会被记录在审计中。        │
├──────────────────────────────────────────────────────────────────┤
│ [详情] [子任务 2] [评论 5] [附件 1] [关联需求 1] [工时 4] [变更 12] │
├──────────────────────────────────────────────────────────────────┤
│  描述                                                             │
│  复现步骤：…                                                      │
│  ────────────────────────────────────────────────────────────────  │
│  标签: [回归] [Safari]                                            │
│  所属迭代: Sprint 12（进行中）                                     │
└──────────────────────────────────────────────────────────────────┘
```

#### 4.2.1 **动作按钮的渲染规则**（**本页最重要的设计**）

```tsx
// 唯一的渲染依据是后端的 allowedActions —— 前端不判断状态
const ACTIONS: Array<{ key: string; label: string; variant: string }> = [
  { key: "start",           label: "开始",     variant: "default" },
  { key: "submit-review",   label: "提交复核", variant: "default" },
  { key: "complete",        label: "完成",     variant: "default" },
  { key: "request-changes", label: "打回",     variant: "outline" },
  { key: "cancel",          label: "取消",     variant: "destructive" },
  { key: "reopen",          label: "重新打开", variant: "outline" },
  { key: "verify",          label: "确认修复", variant: "default" },
];

{ACTIONS.filter(a => task.allowedActions.includes(a.key)).map(a => (
  <Button key={a.key} variant={a.variant} onClick={() => runAction(a.key)}>
    {a.label}
  </Button>
))}
```

**三条硬规则**：

| # | 规则 | 理由 |
|---|---|---|
| 1 | **只渲染 `allowedActions` 里的动作** | 前端**不维护状态机副本**（`01-module-design.md` §4.4.5）。**这是 O-25 的正面解决** |
| 2 | **不渲染「禁用」的动作**（`allowedActions` 里没有就不渲染） | 「禁用按钮 + Tooltip 解释」会让用户问「为什么不能」；而 `allowedActions` 是**权威**——没有就是不能，不需要解释 |
| 3 | **不额外判断 `governor` / `myRole`** | 后端已经把治理者规则算进 `allowedActions` 了。**前端再判一次就是第二套真相** |

> **★ 但有一个例外必须写清**：`allowedActions` 是**权限与状态的交集**，
> 而「项目已归档」也已经在里面（`projectWritable = false` → `allowedActions` 为空）。
> **因此 `projectWritable` 字段前端只用来说明显灰的原因，不用于判定**：
>
> ```tsx
> {task.allowedActions.length === 0 && !task.projectWritable && (
>   <Notice>项目已归档，任务只读</Notice>
> )}
> ```
>
> **这与 O-25 的教训一致**：判定在后端，前端只解释。

#### 4.2.2 二次确认

| 动作 | 确认文案 |
|---|---|
| `cancel` | 「取消后不可恢复。任务将变为『已取消』。」+ **理由必填** |
| `request-changes` | 「打回后任务回到『进行中』。」+ **理由必填** |
| `reopen` | 「重新打开会把任务从『已完成』退回『重新打开』。」+ **理由必填** |
| `verify` | 无（不要求二次确认，但**四眼原则**由后端拦） |

**统一组件**：`TaskActionDialog`（§5.2）。

#### 4.2.3 八个区块

| 区块 | 数据源 | 说明 |
|---|---|---|
| **详情** | 详情响应的标量字段 | 标题 / 描述 / 优先级 / 类型 / 迭代 / 标签 |
| **子任务** | `GET /projects/{projectId}/tasks/tree?rootTaskId=` | 树（只显示该任务为根的子树）；「+ 新建子任务」按钮 |
| **评论** | `GET /tasks/{taskId}/comments` | 顶层 + 一级回复（`04-api-contract.md` §6.1）；被删除的显示「该评论已删除」 |
| **附件** | `GET /tasks/{taskId}/attachments` | 元数据列表（M19 Storage 未交付 → **不提供下载**，只显示文件名与大小） |
| **关联需求** | `GET /tasks/{taskId}/requirements` | 需求卡片（`code` + 标题 + 状态）；编辑用**多选**整体替换 |
| **工时** | `GET /tasks/{taskId}/work-logs` | 列表 + `totalHours`；「+ 登记工时」 |
| **变更记录** | `GET /tasks/{taskId}/change-logs` | 时间倒序；`asRole` 为 `GOVERNOR` 时显示治理者标记 |
| **自定义字段** | `GET /tasks/{taskId}/custom-fields` | 由 M04 的定义驱动渲染 |

> **附件区块「不提供下载」是刻意的**：`storageKey` 是对象存储的内部标识
> （库层 CHECK 禁止它是 URL），M19 Storage 未交付 → **没有可用的下载链路**。
> **不做一个假的下载按钮**（那会让人以为功能坏了）。
> 文案：「文件存储模块未交付，当前仅登记附件信息」。

### 4.3 项目内看板 `/projects/:id/board`

```text
┌──────────────────────────────────────────────────────────────────┐
│ [Sprint 12 ▾] [负责人 ▾]                        [+ 新建任务]      │
├──────────────────────────────────────────────────────────────────┤
│ 待办 (12)        │ 进行中 (5)      │ 复核中 (2)   │ 已完成 (8)    │
│ ─────────────────┼─────────────────┼──────────────┼────────────── │
│ ┌──────────────┐ │ ┌─────────────┐ │ ┌──────────┐ │ ┌───────────┐ │
│ │TASK000124    │ │ │TASK000123   │ │ │TASK000125│ │ │TASK000120 │ │
│ │补充单元测试  │ │ │Safari 白屏  │ │ │…         │ │ │…          │ │
│ │[TASK] 张三   │ │ │[BUG] 张三   │ │ │          │ │ │           │ │
│ └──────────────┘ │ └─────────────┘ │ └──────────┘ │ └───────────┘ │
└──────────────────────────────────────────────────────────────────┘
```

| 项 | 设计 |
|---|---|
| 数据源 | `GET /projects/{projectId}/tasks/board`（`04-api-contract.md` §5.4） |
| **列的来源** | **前端常量**：`[TODO, IN_PROGRESS, REVIEW, DONE]`（**4 列**） |
| 列的 order | 前端常量给出（`TODO → IN_PROGRESS → REVIEW → DONE`） |
| 分组 | 前端按 `status` 分组 |
| 迭代信息 | 响应里的 `cycle` 对象（来自 M06 的 `cyclesOf`） |
| **筛选维度** | **只有「迭代」与「负责人」两项**——接口只接受 `cycleId` / `assigneeEmployeeId`（见下） |
| **不做拖拽** | **第一阶段不做**（见下） |
| 分页 | `pageSize = 100`（看板一次看全；超过 100 时显示「仅显示前 100 条」提示） |

> **★ 为什么本页没有「我负责的 / 我提的」快捷筛选**（O-36 回写）：
>
> 看板接口（`04-api-contract.md` §5.4）的查询参数**只有** `cycleId` 与
> `assigneeEmployeeId`。**它不接受 `reporterEmployeeId`**，
> 因此「我提的」**在这条链路上无法实现**——
> 渲染一个点了不生效（或点了报 400）的按钮，比不渲染更糟。
>
> | 快捷筛选 | 需要的参数 | 看板接口是否接受 | 结果 |
> |---|---|---|---|
> | 我负责的 | `assigneeEmployeeId` | ✅ 接受 | **可用**（「负责人」筛选器的语义子集） |
> | 我提的 | `reporterEmployeeId` | ❌ **不接受** | **不渲染** |
>
> **这不是缺陷，是接口形状决定的**。对照：**任务池**（`/tasks`）的列表接口
> **接受** `reporterEmployeeId`，所以那里两个快捷筛选**都渲染**
> （`TaskFilterBar` 的 `showMine` / `mineAvailable`）。
>
> **两处判据不同的原因**：`TaskFilterBar` 是共用组件，它按
> 「本次查询的接口接不接受该参数」决定渲染哪些控件——
> 看板传入的 `showMine=false`，任务池传入 `true`。
> **不要为了「统一」而在看板里补一个 `reporterEmployeeId` 前端过滤**：
> 那只会过滤当前页（`pageSize=100` 之外的任务不会出现），
> `total` 也会与实际条数不符——**「筛了但没筛干净」比「明确不支持」更难排查**
> （与 `changeType` 的取舍同源）。

> **★ 为什么列是前端常量而不是后端返回**（`01-module-design.md` §15.3 D19）：
> 「后端算列」意味着引入「看板配置」这个新概念（列有哪些、顺序、WIP 上限），
> 而 §18 没有它。**前端常量是 4 行代码；看板配置是一张表 + 一套权限点 + 一个页面。**
>
> **★ 为什么不做拖拽**：拖拽需要「拖到某列 = 调用对应的流转端点」，
> 而 `TODO → DONE` 是**非法跳步**（`02-domain-model.md` §3.3 用例 1）。
> 拖拽会让用户**物理上能做出非法操作**，然后收到 409 —— **体验很差**。
> 正确做法是「点卡片 → 打开详情 → 用 `allowedActions` 驱动的按钮」。
> **登记为 D83 待评审**（若要做拖拽，需先定义「哪些列之间可以拖」，
> 而那本质上是把状态机搬到前端 —— 与 `allowedActions` 的设计冲突）。
>
> **`CANCELLED` / `REOPENED` / `VERIFIED` 不显示为列**：看板只看「活的任务」
> （4 列）。已取消 / 已验证的任务在**列表视图**里看。

### 4.4 项目内缺陷列表 `/projects/:id/issues`

```text
┌──────────────────────────────────────────────────────────────────┐
│ 缺陷                                  [类型 ▾] [状态 ▾] [+ 新建缺陷]│
├──────────────────────────────────────────────────────────────────┤
│ 编码      标题                    类型     状态    负责人 截止     │
│ ────────────────────────────────────────────────────────────────  │
│ TASK000123 Safari 白屏            BUG      已完成  张三   09-30   │
│ TASK000126 接口偶发超时           INCIDENT 进行中  李四   10-02   │
│ …                                                                │
└──────────────────────────────────────────────────────────────────┘
```

| 项 | 设计 |
|---|---|
| 数据源 | `GET /projects/{projectId}/issues`（`04-api-contract.md` §5.2） |
| 与看板的区别 | 看板是**全部类型**按状态分列；缺陷列表是**四类 Issue** 按表格展示 |
| 「+ 新建缺陷」 | 打开**同一个**「新建任务」Dialog，`taskType` 默认 `BUG` |
| 类型筛选 | 在四类里再筛一类（`BUG` / `INCIDENT` / `IMPROVEMENT` / `TECHNICAL_DEBT`） |

> **★ 「缺陷列表」不是「另一个资源」**（`04-api-contract.md` §5.2）。
> 前端**复用** `TaskTable` 组件（§5.1），只是数据源不同、默认 `taskType` 不同。
> **不写两套表格**。

### 4.5 项目内任务树 `/projects/:id/tasks/tree`

```text
┌──────────────────────────────────────────────────────────────────┐
│ 任务树                                    [类型 ▾] [+ 新建任务]    │
├──────────────────────────────────────────────────────────────────┤
│ ▾ TASK001230 登录问题                     TASK  进行中  张三     │
│   ├ TASK000123 Safari 白屏                BUG   已完成  张三     │
│   └ TASK000127 Firefox 白屏               BUG   待办    李四     │
│ ▸ TASK000128 补充单元测试                 TASK  待办    李四     │
└──────────────────────────────────────────────────────────────────┘
```

| 项 | 设计 |
|---|---|
| 数据源 | `GET /projects/{projectId}/tasks/tree`（`04-api-contract.md` §5.3） |
| 结构 | **嵌套 `items`**（不是 `PageSlice`） |
| **`depth` 的显示** | **不用 `depth` 字段算缩进**——用递归渲染的层级。`depth` 只用于「显示层数」这类辅助信息 |
| 排序 | 按 `path ASC`（**前序**，后端保证） |
| 行点击 | 跳 `/tasks/:taskId` |
| 树深 | 受 `maxDepth` 限制（默认 2 → 最多三层） |

> **★ 关于 `depth` 的 0-based 语义**（00-scope §5 坑 #2）：
> 后端返回的 `depth` **根 = 0**。前端**不把它当缩进层级用**
> （用递归的 `level` 变量更直观，且不会因为 `depth` 算错而显示错乱）。
> **但 `09-test-plan.md` §3.3 仍会断言后端返回的根节点 `depth === 0`**——
> 因为「差 1」的 bug 会出现在**后端**，而它会影响 `03-database-design.md` 的
> `ck_task_depth_parent` 约束与 `maxDepth` 判定。

---

## 5. 跨页面组件（18 个）

### 5.1 列表与表格

| # | 组件 | 用在哪 | 说明 |
|---|---|---|---|
| 1 | `TaskTable` | 任务池 / 缺陷列表 | 表格（列：编码/标题/类型/状态/负责人/截止） |
| 2 | `TaskTypeBadge` | 全部 | 5 种类型的徽章（`BUG` 用红色系） |
| 3 | `TaskStatusBadge` | 全部 | 7 种状态的徽标 |
| 4 | `TaskPriorityBadge` | 全部 | 优先级（取 M04 的 `PRIORITY` 字典） |
| 5 | `TaskFilterBar` | 任务池 / 看板 / 缺陷列表 | 筛选控件（项目/状态/类型/负责人/迭代） |
| 6 | `TaskDueDateCell` | 表格 | 截止日期（**未完成且已过期 → 红色**） |

### 5.2 动作与对话框

| # | 组件 | 说明 |
|---|---|---|
| 7 | **`TaskActionButtons`** | **由 `allowedActions` 驱动的动作按钮组**（§4.2.1） |
| 8 | **`TaskActionDialog`** | 统一的动作确认对话框（含 `reason` 必填时的表单、`confirmed` 复选框） |
| 9 | `TaskFormDialog` | 新建 / 编辑任务（`taskType` 可选；**编辑时不显示 `taskType`**——它走独立端点） |
| 10 | `TaskTypeChangeDialog` | 变更类型（**高危**，带二次确认）。**入口仅在 `task.status === "TODO"` 时可用**——见下方说明 |
| 11 | `TaskAssigneeSelect` | 负责人选择器（数据源 = `GET /projects/{id}/members`） |
| 12 | `TaskParentSelect` | 父任务选择器（**只列同项目的任务**；排除自身与后代） |
| 13 | `TaskCycleSelect` | 迭代选择器（数据源 = `GET /projects/{id}/cycles`） |
| 14 | `TaskLabelSelect` | 标签多选（数据源 = `GET /projects/{id}/labels`） |
| 15 | `TaskRequirementSelect` | 关联需求多选（数据源 = `GET /projects/{id}/requirements`，**排除草稿**） |

### 5.3 详情页区块

| # | 组件 | 说明 |
|---|---|---|
| 16 | `TaskCommentList` | 评论列表（顶层 + 一级回复） |
| 17 | `TaskWorkLogPanel` | 工时列表 + 登记表单 + `totalHours` |
| 18 | `TaskChangeLogList` | 变更记录（含 `GOVERNOR` 标记） |

> **`TaskAssigneeSelect` / `TaskCycleSelect` / `TaskLabelSelect` / `TaskRequirementSelect`
> 的数据源都是 M06 / M07 的接口**，**不是 M08 的**：
>
> | 选择器 | 数据源 |
> |---|---|
> | 负责人 | `GET /api/v1/projects/{projectId}/members`（**M06**） |
> | 迭代 | `GET /api/v1/projects/{projectId}/cycles`（**M06**） |
> | 标签 | `GET /api/v1/projects/{projectId}/labels`（**M06**） |
> | 关联需求 | `GET /api/v1/projects/{projectId}/requirements`（**M07**） |
>
> **这是「复用而非重实现」在前端的落地**：M08 不提供「项目的成员列表」这类接口
> （那是 M06 的）。**`04-api-contract.md` §11 未列这些——因为压根不该由 M08 提供。**

### 5.2.1 「变更类型」的入口为何**只在 `TODO` 时可用**（O-35 回写）

> **本节是 2026-09-26 补写的。** 原文只在 §5.2 列了组件名，
> **没有写这条前置条件**，导致「界面为什么把它禁用」在文档里没有依据。
> 后端的约束**本来就有**（`04-api-contract.md` §3.5、
> `02-domain-model.md` §2.3 第 16 条、错误码 `TASK_TYPE_CHANGE_NOT_ALLOWED`），
> 缺的是**界面侧的说明**。

| 项 | 值 |
|---|---|
| 后端约束 | `仅当 task.status = 'TODO' 时可改 → 否则 409 TASK_TYPE_CHANGE_NOT_ALLOWED` |
| 前端禁用条件 | `task.status !== "TODO"`（`TaskDetailPage.tsx` 的 `typeChangeable`） |

**为什么必须提前禁用，而不是让用户填完再被拒**：

`TODO` 是任务的**入口状态**，而且**一旦离开就回不去**——
`start` 是单向的（`TODO → IN_PROGRESS`），`reopen` 只回到 `REOPENED`
而**不回 `TODO`**。因此对一个非 `TODO` 的任务而言，「改类型」是一条**死路**：
用户没有任何操作能让它重新变得可行。

此时如果渲染一个可点的按钮、让他走完「打开对话框 → 勾二次确认 → 提交」
再收到 409，是**纯粹的浪费**——这不是「服务端才是权威」的取舍问题，
而是**已知不可行就不该提供入口**。

> **与 `allowedActions` 的关系**：`allowedActions`（后端算）**只表达 9 个状态流转动作**，
> 而「变更类型」是**另外一个端点**（`POST /tasks/{taskId}/type`），
> 它的前置条件**不在** `allowedActions` 里。因此本页对这一类「非流转写操作」
> 用**显式条件**判定，见 `TaskDetailPage.tsx` 顶部的四层可用性表。
> **两套判据并存不是不一致**——`allowedActions` 覆盖不到这些端点。

---

## 6. 状态处理

### 6.1 三态（加载 / 空 / 错误）

| 态 | 表现 |
|---|---|
| 加载中 | Skeleton（不用全屏 Spinner） |
| 空 | 「没有符合条件的任务」+ 主动作按钮 |
| 错误 | 错误码 + `message` + 重试按钮 |

### 6.2 M08 特有的错误态（**5 个**）

| # | 错误码 | 前端表现 |
|---|---|---|
| 1 | `TASK_STATUS_TRANSITION_INVALID` | Toast 显示后端的 `message`（**含当前状态与允许的动作**），并**自动刷新详情**（状态可能已变） |
| 2 | `TASK_VERSION_CONFLICT` | 「任务已被他人修改」+ **强制刷新详情**。✅ 2026-09-26：O-16 落地后响应**带回最新版本号与状态**（`conflictSnapshot()`），前端**可以**就地更新版本号重试；但状态流转是相对当前状态计算的，盲目重放不安全，因此**仍以刷新为准** |
| 3 | `TASK_PROJECT_ARCHIVED` | 「项目已归档，任务只读」+ 所有动作按钮消失 |
| 4 | `TASK_VERIFY_SAME_AS_ASSIGNEE` | 「确认修复需由修复者之外的人执行」+ 隐藏「确认修复」按钮 |
| 5 | `TASK_NOT_FOUND` | 「任务不存在或你没有访问权限」（**不区分**，`04-api-contract.md` §2.3） |

> **✅ 2026-09-26 更新（原「对价说明」已不成立）**：
> 原稿写「前端**无法**从错误响应里拿到最新版本号，只能整页重载……这是当前平台的限制」。
> O-16 落地后 **`TASK_VERSION_CONFLICT` 的响应已带回 `{ version, status }`**，
> 该限制**对版本冲突不再存在**（`04-api-contract.md` §1.1）。
> 这里仍保留「强制刷新详情」，理由是**状态流转不能盲目重放**——
> 不是「拿不到数据」，而是「拿到数据也不该自动重试」。
>
> **M08 仍不新增「查版本号」的接口**（M07 曾新增一个读接口绕开它，
> 本稿不重复那个做法——多一个接口就是多一条读路径，`04-api-contract.md` §14 D46）。

### 6.3 降级态（**11 个 `impact`，按表现归为 4 类**）

后端实发 11 个 `impact` 常量（清单与来源见 `04-api-contract.md` §1.7.6）。
界面按**表现**归为 4 类——同一类共用一套措辞，不逐条造文案：

| 类 | 触发 | 前端表现 | 组件 |
|---|---|---|---|
| **A. 可见范围不可用** | `VISIBLE_SCOPE_UNAVAILABLE` / `DEPENDENCY_UNAVAILABLE` + `project` | **错误级**提示条：「项目服务暂时不可用」+「列表可能不完整」——**绝不是**「没有任务」 | `TaskDegradationNotice`（`variant="destructive"`） |
| **B. 可见范围被收窄** | `VISIBLE_SCOPE_TRUNCATED` | 中性提示 + **「按项目筛选」按钮** | `TaskDegradationNotice` |
| **C. 字段退化**（姓名 / 项目名 / 标签 / 需求标题 / 优先级 / 自定义字段 / 成员 / 角色） | `EMPLOYEE_READ_FAILED`、`PROJECT_READ_FAILED`、`PROJECT_MEMBER_READ_FAILED`、`LINK_METADATA_UNRESOLVED`、`REQUIREMENT_READ_FAILED`、`PRIORITY_LABEL_READ_FAILED`、`CUSTOM_FIELD_READ_FAILED` | 中性提示条，**逐条说清是哪一列退了**（姓名退回「员工 #88」、优先级显示原始编码…） | `TaskDegradationNotice` → 中性渲染交给 M06 的 `DegradationNotice` |
| **D. 角色读失败** | `PROJECT_ROLE_READ_FAILED` | **刻意不提示**（见下） | — |

**★ 第 D 类「不提示」是设计，不是遗漏。**
角色只影响「能不能写」，而 `allowedActions` 已由后端按状态机 + 角色算出；
再弹一条「角色暂时读不到」只会让用户以为权限出了问题，去做一次无意义的排查。
**必须有用例钉住这个 `null`**（`task-format.test.ts`），否则下一个人会「顺手补上」。

**★ 降级态与空态必须区分**（`04-api-contract.md` §1.7 第 1 条）。
把降级显示成「没有任务」会让用户以为数据丢了——
**这正是 M06 的 `VisibleProjects` 提供 `degradations` 的原因**。

**组件边界**：`TaskDegradationNotice`（本模块）只负责 A / B 两类的**表现差异**
（错误级 vs 中性 + 动作按钮），中性渲染**复用 M06 的 `DegradationNotice`**——
「中性降级提示长什么样」只能有一份实现。

**调用点**：5 个带 `degradations` 的端点里，只有 4 个页面级端点渲染提示条
（任务池 / 项目内树 / 看板 / 详情）；变更记录是详情页的区块，降级与详情同源，
**不重复提示**。

### 6.4 二次确认（**5 个**，与 `05-permission-matrix.md` §9.1 一致）

`cancel` / `move` / `type-change` / `attachment-delete` / `worklog-delete`

### 6.5 一个必须写下的边界：**前端不把 `allowedActions` 缓存超过一个请求**

`allowedActions` 是**快照**（`05-permission-matrix.md` §6.6）。
**前端不得**把它缓存到 `staleTime > 0` 的 Query 里长期使用。

| 场景 | 处理 |
|---|---|
| 详情页 | `staleTime: 0`（每次进页面都重新拉） |
| 动作成功后 | **用响应里的新 `allowedActions` 覆盖**（`04-api-contract.md` §4.2 的响应带它）→ 不需要重新请求 |
| 动作失败（409） | **强制重新拉详情**（状态可能已被他人改） |

---

## 7. 权限路由

### 7.1 三层守卫

```text
① 权限点（RequirePermission / Can）    → 「你能不能用这个功能」
② 项目角色（≥ MEMBER）+ governor       → 「在这个项目里你是谁」
③ 状态（allowedActions）                → 「现在这个状态允许做什么」
```

**三层都是 AND 关系。**

### 7.2 逐页的守卫配置

| 页面 | ① 权限点 | ② 项目角色 | ③ 状态 |
|---|---|---|---|
| 任务池 `/tasks` | `RequirePermission(task:view)` | —（后端按可见项目集合过滤） | — |
| 任务详情 `/tasks/:taskId` | `RequirePermission(task:view)` | —（`allowedActions` 已含） | **`TaskActionButtons`** |
| 项目内看板 `/projects/:id/board` | `RequirePermission(task:view)` | **父路由 `ProjectRoleGuard` 已保证** | — |
| 项目内缺陷列表 | 同上 | 同上 | — |
| 项目内任务树 | 同上 | 同上 | — |

> **★ ② 层「父路由已保证」**：`/projects/:id/*` 的父路由由 M06 的
> `ProjectLayout` + `ProjectRoleGuard` 包裹（`07-ui-pages.md` 的 M06 版本）。
> **M08 不重复包裹**（重复包裹会让「M06 改了规则、M08 没改」这类分叉出现）。
>
> **③ 层只在详情页需要**：列表 / 看板 / 树**不做状态相关的按钮**
> （卡片上的动作按钮**不做**——见 §4.3 的「不做拖拽」同一理由）。

### 7.3 ✅ 角色等级比较的归属 —— **已结清（2026-10-11）**

**结论**：`roleAtLeast` / `PROJECT_ROLE_LEVELS` 现在住在
**`@/app/permissions/role-levels.ts`**（平台级）；M06 / M07 / M08 的
`permissions.ts` 都改为**转发**（re-export），M09 复用 M06 的 `ProjectRoleGuard`，**没有**第二份。

```ts
// frontend/src/modules/task/permissions.ts（现状）
export {
  PROJECT_ROLE_LEVELS as TASK_ROLE_LEVELS,
  roleAtLeast,
  roleAtLeastOrGovernor,
} from "@/app/permissions/role-levels";
```

⚠️ **改名成 `TASK_ROLE_LEVELS` 只是本模块的别名**（调用方按模块语境读更清楚），
值仍是同一套 —— **不是**第二份实现。

#### ⚠️ 本节的来龙去脉（**保留，因为它是一类反复发生的模式**）

| 次 | 谁 | 做了什么 |
|---|---|---|
| 1 | M07 交付 | 设计稿 D102 选「上提」，但硬约束「不改其它模块的文件」→ 落**备选①**（从 M06 导入）并登记 |
| 2 | **M08 交付** | **同一件事再发生一次**：本模块也只能从 M06 导入 → **再挂一轮待办**（本节原文） |
| 3 | M09 交付 | 复用 M06 的 `ProjectRoleGuard` → **没有**再加一份（这一步是对的） |
| 4 | `ROADMAP` §5.5 | 登记为 **TD-3**，建议「**P1 收尾时**上提」 |

> **★ 四次登记是症状，不是解决方案**（`ROADMAP` 原话）。
> 触发条件（「下一次『允许改其它模块文件』的交付」）在 **2026-10-11** 满足：
> P1（M01–M11）与 P2 第一批（M19/M20）均已交付。**本次即那次交付。**

> **★ 本模块的贡献原本是「把待办再挂一轮」，而不是复制一份实现**
> —— 复制会立刻产生「两处各写一份、后端加角色时必然分叉」的问题。
> 现在的贡献变成了**结清**：本模块的 `permissions.ts` 从「依赖 M06 的目录」变成「依赖平台级 `app/`」，
> 因此 **M06 的 `permissions.ts` 重命名导出不再会连带本模块编译失败**（那正是 TD-3 登记的代价）。

### 7.4 菜单与 Tab 的权限

| 入口 | 权限点 | 来源 |
|---|---|---|
| 侧栏「任务」 | `task:view` | `navItems`（`resolveNavItems` 只做模块启用过滤，**权限由 `Can` 判定**） |
| 项目内「看板」Tab | `task:view` | `ProjectTab.permission`（`ProjectLayout` 用 `Can` 逐项判） |
| 项目内「缺陷」Tab | `task:view` | 同上 |

**`Can` 的签名**（M07 已查证）：`CanProps` **只有** `permission: string`
→ **不能表达「或」**。因此 M08 的 Tab 只用**一个**权限点（`task:view`），
**不写 `task:view || task:create`** 这类表达式。

---

## 8. 与后端契约的对齐点

| # | 契约 | 前端必须对齐 |
|---|---|---|
| 1 | **分页字段是 `items`**（不是 `records`） | 所有列表的 `data.items` |
| 2 | 详情响应含 **`allowedActions`** | `TaskActionButtons` 的唯一依据（§4.2.1） |
| 3 | 详情响应含 **`governor`** | **只用于显示治理者提示**（不用于判定） |
| 4 | 状态流转响应含 **`allowedActions` + `version`** | 动作成功后**原地更新**，不重新请求 |
| 5 | 关联 / 标签替换响应含 **`added` / `removed`** | Toast 提示「已关联 1 条、已解除 1 条」 |
| 6 | 树响应是**嵌套 `items`**（不是 `PageSlice`） | 递归渲染 |
| 7 | 工时列表含 **`totalHours`** | 不自己求和 |
| 8 | 详情含 **`actualHours`**（派生值） | 不自己求和 |
| 9 | 标签解析失败返回 **`{ id, deleted: true }`** | 显示「标签已删除」，**不丢弃** |
| 10 | 错误消息含**当前状态与允许的动作** | **原样显示后端的 `message`**（不自己拼） |
| 11 | `degradations` 在 `Result` 顶层 | 用 `api.getEnvelope` 读（O-24 的修复） |
| 12 | 路径参数名（`taskId` / `commentId` / …） | `api.ts` 的 URL 拼接必须用同样的名字（**契约测试**：`09-test-plan.md` §5.3） |

---

## 9. 待评审确认

| # | 事项 | 本稿的倾向 |
|---|---|---|
| **D83** | 看板**不做拖拽**（拖拽会让用户能做出非法跳步） | 接受（§4.3） |
| **D84** | 看板只显示 4 列（`TODO`/`IN_PROGRESS`/`REVIEW`/`DONE`），不含 `CANCELLED`/`REOPENED`/`VERIFIED` | 接受 |
| **D85** | 附件区块**不提供下载**（M19 Storage 未交付） | 接受（§4.2.3） |
| **D86** | 动作按钮**不渲染禁用态**（`allowedActions` 里没有就不渲染） | 接受（§4.2.1 规则 2） |
| **D87** | 5 个页面（比 M07 少一个「模板管理」） | 接受（§3.1） |
| **D88** | 「我负责的」「我提的」用**快捷筛选按钮**（不新增页面） | 接受（§3.1） |
| **D89** | 详情页 `staleTime: 0`（`allowedActions` 是快照，不缓存） | 接受（§6.5） |
| **D90** | 不新增「缺陷详情页」（复用任务详情页） | 接受（§3.1） |
| **D91** | 树视图**不用 `depth` 算缩进**（用递归层级） | 接受（§4.5） |
| **D92** | 角色等级比较**继续不上提**（第三次登记待办） | 接受（§7.3） |
| **D93** | 任务池超过 100 条时的分页 vs 看板的「仅显示前 100 条」 | 接受（看板不分页，§4.3） |

---

## 10. 需查证事项

| # | 需查证 | 核对结论（**核对日期 2026-09-24**） |
|---|---|---|
| **Q1** | `module-registry.ts` 的 `REGISTERED_MODULES` 现在有哪几个？ | ✅ **已核对**。`module-registry.ts:106-114`：`tenant / organization / iam / system / audit / project / requirement`（**7 个**，无 M08） |
| **Q2** | `ProjectTab` 有哪些字段？ | ✅ **已核对**。`{ path, label, permission?, requiresModule?, order }`；注释要求「**各模块的取值留间隔**」 |
| **Q3** | `ProjectSubRoute` 有哪些字段？ | ✅ **已核对**。`{ path, element }`——**没有 `order`、没有 `requiresModule`**。设计说明原文：「**为什么没有 `order`**：路由由 React Router 按 `path` 匹配，与声明顺序无关」 |
| **Q4** | M06 是否真的为 M08 预留了 Tab order？ | ✅ **已核对**。`project/project-tabs.ts:11-12` 注释原文：「给 M07 的 `requirements`(20) 与 **M08 的 `board`(5) / `issues`(25)** 留位——它们交付时**不需要改本文件**」 |
| **Q5** | `resolveProjectTabs` 是否做权限过滤？ | ✅ **已核对**。**不做**。注释原文：「权限过滤不在这里做：权限是运行时的（`Can` 判定），而本函数只回答『哪些 Tab 在当前启用的模块里存在』。`ProjectLayout` 再用 `Can` 逐项判权限」 |
| **Q6** | `resolveProjectSubRoutes` 是否做启用过滤与排序？ | ✅ **已核对**。**都不做**。注释原文：「**不做启用过滤**：路由在编译期注册……**不排序**：React Router 按 `path` 匹配」 |
| **Q7** | `Can` 的 props 是否只有 `permission`？ | ✅ **已核对**（M07 的 `07-ui-pages.md` §14 Q5 已查证）：`CanProps` 只有 `permission: string` → **不能表达「或」** |
| **Q8** | M07 是否登记了「角色等级比较上提」的待办？ | ✅ **已核对**。`modules/requirement/permissions.ts:65-79` 的注释原文：「**登记为跨模块待办**：M08/M09 也需要同一套等级比较，届时一并上提」 |
| **Q9** | M07 的前端模块结构是怎样的（M08 照抄的对象）？ | ✅ **已核对**（M07 的 `07-ui-pages.md` §2）。`modules/requirement/{module.ts, permissions.ts, requirement-tabs.ts, requirement-routes.tsx, routes.tsx, types, api, hooks/, components/, pages/}` |
| **Q10** | `api.getEnvelope` 存在吗（用于读 `degradations`）？ | ✅ **已核对**（`docs/CHECKLIST.md` O-24）：已把 `degradations` 下沉到共享客户端，**新增 `api.getEnvelope`**，`api.get` 签名不变 |
| **Q11** | `ProjectLayout` 是否用 `Can` 逐项判 Tab 权限？ | ✅ **已核对**（`module-registry.ts` 的 `resolveProjectTabs` 注释原文：「`ProjectLayout` 再用 `Can` 逐项判权限」） |
| **Q12** | M06 的项目内成员 / 迭代 / 标签接口路径？ | ⚠️ **需在编码前核对**。本稿按 `ProjectCycleController`（`@RequestMapping("/api/v1/projects/{id}/cycles")`）与 `ProjectLabelController`（`/api/v1/projects/{id}/labels`）推断成员接口是 `/api/v1/projects/{id}/members`。**编码前打开 M06 的 Controller 确认**（登记为编码前检查项） |

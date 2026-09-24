import { ListTodo } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

import { TASK_PROJECT_ROUTES } from "./task-routes";
import { TASK_TABS } from "./task-tabs";

/**
 * Nexora_Task 前端模块描述符。
 *
 * ## 三处必须与后端一致（**不一致都不报错，只是行为悄悄不对**）
 *
 * | 字段 | 值 | 不一致的后果 |
 * |---|---|---|
 * | `name` | `"task"` | `resolveNavItems` 用 `name` 做启用过滤 → 后端禁用本模块时**菜单不消失** |
 * | `artifact` | `"Nexora_Task"` | 模块管理页（M04）的展示名对不上 |
 * | `order` | `80` | 侧栏顺序与「模块管理页的顺序」不同，而用户会认为其中一个是 Bug |
 *
 * `order: 80` 排在 M07 的 `70` 之后，与后端 `nexora.modules.task.order` 同值。
 *
 * ## 两个入口（`07-ui-pages.md` §1.3）
 *
 * | 入口 | 路由 | 为什么需要它 |
 * |---|---|---|
 * | `navItems`：「任务」 | `/tasks` | **跨项目的任务池**——「我今天要做什么」通常不先选项目 |
 * | `projectTabs` + `projectRoutes`：项目详情页的「看板」/「缺陷」 | `/projects/:id/board`、`/projects/:id/issues` | 看「某个项目里在做什么 / 出了什么问题」——可见性由路径决定，不受「可见项目过多」影响 |
 *
 * **项目内的三条路由走 M06 的路由贡献机制**（决策 D103）：Tab 由
 * {@link TASK_TABS} 贡献、落点由 {@link TASK_PROJECT_ROUTES} 贡献，
 * **不需要改 M06 的任何文件**。只贡献 Tab 不贡献路由，用户点 Tab 会 404。
 *
 * ## 为什么**没有** `issueModule`
 *
 * Issue 是 `task_type`（`01-module-design.md` §4.1），不是独立模块。
 * 因此 `REGISTERED_MODULES` 里**不存在** `issueModule`，`navItems` 里也
 * **没有**「缺陷」入口——缺陷列表是项目内的一个 Tab。
 *
 * 连带的好处：后端 `application.yml` 里 `issue` 模块虽然 `enabled = true`，
 * 但前端菜单由 `REGISTERED_MODULES` 驱动（后端只做启用过滤）→
 * **不会出现一个空的「缺陷」入口**（`01-module-design.md` §4.8.3 第 1 条）。
 *
 * ## 「任务树」不在 `navItems` 里
 *
 * `/projects/:id/tasks/tree` 是项目内页面（见 `task-routes.tsx`），
 * 而 `/tasks` 下**没有**跨项目的树视图：树的语义是「某个项目的层级」，
 * 跨项目的树要么巨大、要么需要先按项目收窄——那本质上是同一个操作绕一圈。
 */
export const taskModule: FrontendModule = {
  name: "task",
  artifact: "Nexora_Task",
  displayName: "任务",
  order: 80,
  navItems: [{ to: "/tasks", label: "任务", icon: ListTodo }],
  projectTabs: TASK_TABS,
  projectRoutes: TASK_PROJECT_ROUTES,
};

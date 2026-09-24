import type { ProjectSubRoute } from "@/app/module-registry";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { ProjectIssueListPage } from "./pages/ProjectIssueListPage";
import { ProjectTaskBoardPage } from "./pages/ProjectTaskBoardPage";
import { ProjectTaskTreePage } from "./pages/ProjectTaskTreePage";
import { TASK_PERMISSIONS } from "./permissions";

/**
 * M08 贡献的项目详情页子路由（**与 {@link TASK_TABS} 同源**）。
 *
 * 由 M06 的 `routes.tsx` 通过 `resolveProjectSubRoutes()` 收集后挂到
 * `/projects/:id` 下（决策 D103 的路由贡献机制）——**M08 不改 M06 的任何文件**。
 *
 * | 子路由 | 权限点 | 页面 |
 * |---|---|---|
 * | `board` | `task:view` | 项目内看板（`07-ui-pages.md` §4.3） |
 * | `issues` | `task:view` | 项目内缺陷列表（§4.4） |
 * | `tasks/tree` | `task:view` | 项目内任务树（§4.5） |
 *
 * ## 为什么是 3 条而不是 2 条（与设计稿 §2.4 的一处差异，**如实记录**）
 *
 * `07-ui-pages.md` §2.1 / §2.4 只列了 2 条子路由（`board` / `issues`），
 * 但 §3 的页面清单把「项目内任务树」列为**第 5 个页面**，路由是
 * `/projects/:id/tasks/tree`（`lib/task-paths.ts` 的 `projectTaskTreePath()` 同值）。
 * 两者**不可能同时成立**：只贡献 2 条子路由，任务树页面就没有落点，
 * 用户点「树视图」会 404——正是 `ProjectSubRoute` 这个机制当初要修掉的缺口。
 *
 * 本稿按**能跑通**的一侧落地：贡献 3 条子路由。任务树**不额外贡献 Tab**
 * （Tab 位是有限的，树是「看板 / 缺陷」页头部的一个视图切换入口，
 * 与 M07 的「树视图」同一做法）。
 *
 * ## 静态段与动态段
 *
 * `tasks/tree` 是两段相对路径。它不与 `board` / `issues` 冲突，
 * 也不与 M06 的任何子路由冲突（M06 的子路由是 `overview` / `members` /
 * `milestones` / `cycles` / `labels` / `views` / `settings` 这类单段路径）。
 *
 * ## 三条都套 `RequirePermission`
 *
 * Tab 的 `permission` 只控制 Tab 是否渲染，而路由可以被**直接输入 URL** 访问
 * ——只靠 Tab 显隐等于没有守卫。守卫写在 `element` 里，因此贡献方自己掌控
 * 这一条路由的门槛（`ProjectSubRoute` 的接口注释明确了这个约定）。
 *
 * **② 层（项目角色）不在这里**：`/projects/:id/*` 的父路由由 M06 的
 * `ProjectLayout` + `ProjectRoleGuard` 包裹，M08 **不重复包裹**
 * （重复包裹会让「M06 改了规则、M08 没改」这类分叉出现，§7.2 的 ★ 条）。
 *
 * **③ 层（状态）不在这三个页面**：列表 / 看板 / 树**不做状态相关的按钮**
 * （§7.2：卡片上的动作按钮**不做**，与「不做拖拽」同一理由）。
 * 动作按钮只在任务详情页，由 `allowedActions` 驱动。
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

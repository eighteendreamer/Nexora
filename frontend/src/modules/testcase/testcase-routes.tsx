/**
 * Nexora_TestCase 贡献给 M06 项目详情页的子路由。
 *
 * 与 M07 / M08 的 `*-routes.tsx` **同构**：各模块贡献自己的描述符，
 * M06 的容器统一收集渲染——**不需要改 M06 的任何文件**（决策 D103）。
 *
 * ## 为什么 Tab 与路由必须**同源贡献**
 *
 * M06 先有 `projectTabs`（Tab 能贡献），后有 `projectRoutes`（路由也能贡献）。
 * 在那之前「Tab 能贡献、路由不能」——M07 往项目详情页挂一个新 Tab，
 * **点击会 404**。本文件与 {@link TESTCASE_TABS} 是同一件事的两半：
 * **只贡献 Tab 不贡献路由，用户点 Tab 会 404。**
 *
 * ## 三条都套 `RequirePermission`
 *
 * Tab 的 `permission` 只控制 Tab 是否渲染，而路由可以被**直接输入 URL** 访问
 * ——只靠 Tab 显隐等于没有守卫。守卫写在 `element` 里。
 *
 * **② 层（项目角色）不在这里**：`/projects/:id/*` 的父路由由 M06 的
 * `ProjectLayout` + `ProjectRoleGuard` 包裹，M09 **不重复包裹**。
 *
 * **③ 层（状态）不在列表页**：列表**不做**状态相关的按钮——
 * 动作按钮只在用例详情页，由 `allowedActions` 驱动
 * （与 M08 的「卡片上的动作按钮不做」同一理由）。
 */
import { RequirePermission } from "@/app/permissions/RequirePermission";

import { ProjectTestCaseListPage } from "./pages/ProjectTestCaseListPage";
import { TESTCASE_PERMISSIONS } from "./permissions";
import type { ProjectSubRoute } from "@/app/module-registry";

/** 贡献给 M06 项目详情页的子路由。 */
export const TESTCASE_PROJECT_ROUTES: ProjectSubRoute[] = [
  {
    path: "testcases",
    element: (
      <RequirePermission permission={TESTCASE_PERMISSIONS.VIEW}>
        <ProjectTestCaseListPage />
      </RequirePermission>
    ),
  },
];

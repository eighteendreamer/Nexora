import type { ProjectSubRoute } from "@/app/module-registry";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { ProjectCyclePage } from "./pages/ProjectCyclePage";
import { ProjectMemberPage } from "./pages/ProjectMemberPage";
import { ProjectMilestonePage } from "./pages/ProjectMilestonePage";
import { ProjectOverviewPage } from "./pages/ProjectOverviewPage";
import { ProjectSettingsPage } from "./pages/ProjectSettingsPage";
import { ProjectViewPage } from "./pages/ProjectViewPage";
import { PROJECT_PERMISSIONS } from "./permissions";

/**
 * M06 贡献的项目详情页子路由。
 *
 * 由 `routes.tsx` 通过 `resolveProjectSubRoutes()` 收集后挂到 `/projects/:id` 下
 * ——**与 `PROJECT_TABS` 同源贡献**（`07-ui-pages.md` §2.4）：
 * Tab 决定「显示哪些入口」，本文件决定「入口点了去哪」。
 *
 * **为什么 M06 自己的 6 个页面也走贡献机制**（而不是继续硬编码在 `routes.tsx` 里）：
 * 只有一条装配路径，就不会出现「M06 用自己的写法、M07 用贡献机制」的第二套约定——
 * 那正是「Tab 能贡献、路由不能」这一缺口的成因。M07/M08 交付时只需在自己的
 * `module.ts` 里加 `projectRoutes`，**不需要改 M06 的任何文件**。
 *
 * **权限守卫与 Tab 一一对应**（表见 `project-tabs.ts`）：`members` 与 `settings`
 * 各自再套一层 `RequirePermission`（成员名单是敏感信息、设置页以写为主），
 * 其余页面只需要父级 Layout 已保证的 `project:view`。
 * 守卫写在 `element` 里，因此贡献方永远自己掌控这一条路由的门槛。
 */
export const PROJECT_SUB_ROUTES: ProjectSubRoute[] = [
  { path: "overview", element: <ProjectOverviewPage /> },
  { path: "cycles", element: <ProjectCyclePage /> },
  { path: "milestones", element: <ProjectMilestonePage /> },
  {
    path: "members",
    element: (
      <RequirePermission permission={PROJECT_PERMISSIONS.MEMBER_VIEW}>
        <ProjectMemberPage />
      </RequirePermission>
    ),
  },
  { path: "views", element: <ProjectViewPage /> },
  {
    path: "settings",
    element: (
      <RequirePermission permission={PROJECT_PERMISSIONS.UPDATE}>
        <ProjectSettingsPage />
      </RequirePermission>
    ),
  },
];

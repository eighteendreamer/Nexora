import type { ProjectSubRoute } from "@/app/module-registry";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { ProjectRequirementPage } from "./pages/ProjectRequirementPage";
import { ProjectRequirementTreePage } from "./pages/ProjectRequirementTreePage";
import { REQUIREMENT_PERMISSIONS } from "./permissions";

/**
 * M07 贡献的项目详情页子路由（**与 {@link REQUIREMENT_TABS} 同源**）。
 *
 * 由 M06 的 `routes.tsx` 通过 `resolveProjectSubRoutes()` 收集后挂到
 * `/projects/:id` 下（决策 D103 的路由贡献机制）——**M07 不改 M06 的任何文件**。
 * 两条路由与 Tab 一一对应：Tab 决定「显示哪个入口」，本文件决定「入口点了去哪」。
 * 少了本文件就会出现「Tab 能贡献、点了 404」——正是该机制要修掉的那个缺口。
 *
 * | 子路由 | 权限点 | 页面 |
 * |---|---|---|
 * | `requirements` | `requirement:view` | 项目内需求列表（`07-ui-pages.md` §4.4） |
 * | `requirements/tree` | `requirement:view` | 项目内需求树（§4.5） |
 *
 * **两条都套 `RequirePermission`**：Tab 的 `permission` 只控制 Tab 是否渲染，
 * 而路由可以被直接输入 URL 访问——只靠 Tab 显隐等于没有守卫。
 * 守卫写在 `element` 里，因此贡献方自己掌控这一条路由的门槛（`ProjectSubRoute`
 * 的接口注释明确了这个约定）。
 *
 * **两条路由共用 `ProjectLayout` 的上下文**（项目详情、我的角色、归档状态），
 * 因此页面自身**不再请求项目详情**，也自动获得归档横幅与 Tab 导航。
 */
export const REQUIREMENT_PROJECT_ROUTES: ProjectSubRoute[] = [
  {
    path: "requirements",
    element: (
      <RequirePermission permission={REQUIREMENT_PERMISSIONS.VIEW}>
        <ProjectRequirementPage />
      </RequirePermission>
    ),
  },
  {
    path: "requirements/tree",
    element: (
      <RequirePermission permission={REQUIREMENT_PERMISSIONS.VIEW}>
        <ProjectRequirementTreePage />
      </RequirePermission>
    ),
  },
];

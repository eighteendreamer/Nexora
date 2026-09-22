/**
 * Nexora_Requirement 自有路由（模块命名空间 `/requirements/*`）。
 *
 * 对应 `07-ui-pages.md` §7.1 的三条路由：
 *
 * | 路由 | 权限点 | 页面 |
 * |---|---|---|
 * | `/requirements` | `requirement:view` | 需求池（本模块的入口页） |
 * | `/requirements/templates` | `requirement:view` | 模板管理（租户级配置，不属于任何项目） |
 * | `/requirements/:id` | `requirement:view` | 需求详情 |
 *
 * **项目内的两条路由不在这里**：`/projects/:id/requirements` 与
 * `/projects/:id/requirements/tree` 必须挂在 M06 的 `ProjectLayout` 之下
 * （否则拿不到项目上下文、Tab 导航与归档横幅），因此它们通过
 * `module.ts` 的 `projectRoutes` 贡献给 M06 的路由容器，见
 * `requirement-routes.tsx`。
 *
 * ## 模板路由用 `requirement:view` 而不是 `template:manage` 守卫
 *
 * 模板列表是**只读**的（查看有哪些可用模板）；增删改由按钮级的
 * `Can permission={template:manage}` 控制。若用 `template:manage` 守卫整页，
 * 「只能看模板但不能管理」的用户会被整页拦住——而模板列表恰恰是他们需要的。
 *
 * ## 静态段优先于动态段
 *
 * `/requirements/templates` 与 `/requirements/:id` 并存，React Router 按
 * **段的特异性**排序，静态段（`templates`）优先于动态段（`:id`），
 * 因此声明顺序不影响匹配。**但仍把静态段写在前面**：顺序与特异性一致时，
 * 读代码的人不需要在脑子里跑一遍匹配算法。
 *
 * 注意：前端守卫只是体验优化——**真正的拦截在后端**，绕过前端直接调接口同样会被拒。
 */
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { RequirementDetailPage } from "./pages/RequirementDetailPage";
import { RequirementPoolPage } from "./pages/RequirementPoolPage";
import { RequirementTemplatePage } from "./pages/RequirementTemplatePage";
import { REQUIREMENT_PERMISSIONS } from "./permissions";

/** 挂在 AppLayout 内的管理路由。 */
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

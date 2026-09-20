/**
 * Nexora_Project 路由。
 *
 * 全部挂在 `/projects/*` 下（模块自己的命名空间，`07-ui-pages.md` §7.1）。
 *
 * 三条与权限相关的规则（都不是「随手加的守卫」）：
 *
 * 1. **列表页要 `project:view`**：没有权限时由 `RequirePermission` 渲染 403，
 *    并且那个 403 页面本身是可读的（有标题与说明），不是白屏；
 * 2. **`/projects/:id` 的 Layout 不做权限守卫**：它只加载项目详情，而可见性由后端的
 *    数据范围决定（不可见 → 404）。前端没有数据范围信息，重复判定只会引入不一致；
 * 3. **各 Tab 页各自守卫**：成员名单是敏感信息（11 个权限点里唯一「读也独立」的点），
 *    设置页以写为主——它们的 `RequirePermission` 由贡献方写在
 *    `project-routes.tsx` 里，与 `project-tabs.ts` 的权限点一一对应。
 *
 * 注意：前端守卫只是体验优化——**真正的拦截在后端**，绕过前端直接调接口同样会被拒。
 *
 * **`/projects/:id` 的子路由是可贡献的**（决策 D103）：它们不再硬编码在本文件，
 * 而是由各模块通过 `FrontendModule.projectRoutes` 贡献、经 `resolveProjectSubRoutes()`
 * 收集后挂载——**与 `projectTabs` 同源**。否则会出现「Tab 能贡献，但点了 404」。
 * 新增一个项目内页面时**不需要改本文件**。
 */
import type { ReactElement } from "react";

import { Navigate, Route } from "react-router-dom";

import type { FrontendModule } from "@/app/module-registry";
import { REGISTERED_MODULES, resolveProjectSubRoutes } from "@/app/module-registry";
import { RequirePermission } from "@/app/permissions/RequirePermission";

import { ProjectLayout } from "./components/ProjectLayout";
import { ProjectListPage } from "./pages/ProjectListPage";
import { PROJECT_PERMISSIONS } from "./permissions";

/**
 * 组装 `/projects/:id` 下的子路由元素。
 *
 * 导出是为了让单测能传入「注入了一个新模块」的清单，验证贡献机制
 * （默认参数即真实注册表，`projectRoutes` 用的就是它）。
 *
 * @param modules 模块清单，默认 {@link REGISTERED_MODULES}
 * @returns 各模块贡献的子路由元素
 */
export function projectDetailRoutes(
  modules: FrontendModule[] = REGISTERED_MODULES,
): ReactElement[] {
  return resolveProjectSubRoutes(modules).map((route) => (
    <Route key={route.path} path={route.path} element={route.element} />
  ));
}

/** 挂在 AppLayout 内的管理路由。 */
export const projectRoutes = (
  <>
    <Route
      path="projects"
      element={
        <RequirePermission permission={PROJECT_PERMISSIONS.VIEW}>
          <ProjectListPage />
        </RequirePermission>
      }
    />

    {/* Layout 内再判一次可见性（不可见时后端返回 404，页面给出统一文案） */}
    <Route path="projects/:id" element={<ProjectLayout />}>
      {/* 只给到 `/projects/:id` 时补一个默认 Tab，避免出现「外壳在、内容是空白」 */}
      <Route index element={<Navigate to="overview" replace />} />
      {projectDetailRoutes()}
    </Route>
  </>
);

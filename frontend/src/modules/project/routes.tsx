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
 * 3. **`members` 与 `settings` 各自再加一层**：成员名单是敏感信息（11 个权限点里唯一
 *    「读也独立」的点），设置页以写为主。其余 Tab 只需要 `project:view`。
 *
 * 注意：前端守卫只是体验优化——**真正的拦截在后端**，绕过前端直接调接口同样会被拒。
 */
import { Navigate, Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { ProjectLayout } from "./components/ProjectLayout";
import { ProjectCyclePage } from "./pages/ProjectCyclePage";
import { ProjectListPage } from "./pages/ProjectListPage";
import { ProjectMemberPage } from "./pages/ProjectMemberPage";
import { ProjectMilestonePage } from "./pages/ProjectMilestonePage";
import { ProjectOverviewPage } from "./pages/ProjectOverviewPage";
import { ProjectSettingsPage } from "./pages/ProjectSettingsPage";
import { ProjectViewPage } from "./pages/ProjectViewPage";
import { PROJECT_PERMISSIONS } from "./permissions";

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
      <Route path="overview" element={<ProjectOverviewPage />} />
      <Route path="cycles" element={<ProjectCyclePage />} />
      <Route path="milestones" element={<ProjectMilestonePage />} />
      <Route
        path="members"
        element={
          <RequirePermission permission={PROJECT_PERMISSIONS.MEMBER_VIEW}>
            <ProjectMemberPage />
          </RequirePermission>
        }
      />
      <Route path="views" element={<ProjectViewPage />} />
      <Route
        path="settings"
        element={
          <RequirePermission permission={PROJECT_PERMISSIONS.UPDATE}>
            <ProjectSettingsPage />
          </RequirePermission>
        }
      />
    </Route>
  </>
);

/**
 * Nexora_Resource 自有路由（模块命名空间 `/resources/*`）。
 *
 * | 路由 | 权限点 | 页面 |
 * |---|---|---|
 * | `/resources` | `resource:view` | 资源（跨服务器容器清单，本模块入口） |
 * | `/resources/docker` | `resource:view` | Docker（容器/镜像/卷/网络/Compose） |
 * | `/resources/nginx` | `resource:view` | Nginx 站点 |
 * | `/resources/processes` | `resource:view` | 进程（**实时拉取**） |
 * | `/resources/applications` | `resource:view` | 应用（+ 项目关联） |
 *
 * ## ⚠️ 五条路由**共用同一个权限点**（`resource:view`）
 *
 * 与 M10 不同 —— M10 的终端 / 文件页各有独立权限点，
 * 因为它们是**独立的危险能力**（开 shell、读任意文件）。
 * 而本模块的这 5 页都是「看发现结果」，读权限**就是一个**。
 *
 * ⚠️ 但**页面内的按钮**各有自己的权限点：
 * 容器操作是 `resource:container:*`、日志/详情各有一个（它们**从被管的机器上取原始数据**）、
 * 关联是 `resource:link`、清理是 `resource:clean`。
 * 那些由 `Can` 逐按钮判定（`07-ui-pages` §3.1）。
 *
 * ## ⚠️ 项目详情页的「应用」Tab **不在本文件**
 *
 * 它走 M06 的**路由贡献机制**（`module.ts` 的 `projectRoutes`）——
 * 挂在这里的 `/resources/*` 命名空间下会**丢掉项目上下文**。
 *
 * ## 注意：前端守卫只是体验优化
 *
 * **真正的拦截在后端** —— 绕过前端直接调接口同样会被拒（`@RequiresPermission`）。
 */
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { ApplicationsPage } from "./pages/ApplicationsPage";
import { DockerPage } from "./pages/DockerPage";
import { NginxPage } from "./pages/NginxPage";
import { ProcessesPage } from "./pages/ProcessesPage";
import { ResourcesPage } from "./pages/ResourcesPage";
import { RESOURCE_PERMISSIONS } from "./permissions";

/** 挂在 AppLayout 内的模块路由。 */
export const resourceRoutes = (
  <>
    <Route
      path="/resources"
      element={
        <RequirePermission permission={RESOURCE_PERMISSIONS.VIEW}>
          <ResourcesPage />
        </RequirePermission>
      }
    />
    <Route
      path="/resources/docker"
      element={
        <RequirePermission permission={RESOURCE_PERMISSIONS.VIEW}>
          <DockerPage />
        </RequirePermission>
      }
    />
    <Route
      path="/resources/nginx"
      element={
        <RequirePermission permission={RESOURCE_PERMISSIONS.VIEW}>
          <NginxPage />
        </RequirePermission>
      }
    />
    <Route
      path="/resources/processes"
      element={
        <RequirePermission permission={RESOURCE_PERMISSIONS.VIEW}>
          <ProcessesPage />
        </RequirePermission>
      }
    />
    <Route
      path="/resources/applications"
      element={
        <RequirePermission permission={RESOURCE_PERMISSIONS.VIEW}>
          <ApplicationsPage />
        </RequirePermission>
      }
    />
  </>
);

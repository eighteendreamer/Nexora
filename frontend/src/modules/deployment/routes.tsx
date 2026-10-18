/**
 * Nexora_Deployment 自有路由（模块命名空间 `/deploy/*`）—— **4 个页面**。
 *
 * | 路由 | 权限点 | 页面 |
 * |---|---|---|
 * | `/deploy` | `deployment:view` | 发布（列表 + 发起） |
 * | `/deploy/releases/:id` | `deployment:view` | 发布详情（审批 / 执行 / 取消 / 回滚 + 阶段时间线）—— ⭐ 主页面 |
 * | `/deploy/targets` | `deployment:view` | 部署目标（五段命令 + 健康检查） |
 * | `/deploy/environments` | `deployment:view` | 环境（含 `PROTECTED` 审批策略） |
 *
 * ## ⚠️ 4 条路由**共用同一个权限点**（`deployment:view`）
 *
 * 与 M13/M14/M17 同形 —— 读权限**就是一个**。
 * ⚠️ **没有一页挂 `config:manage`**：路由级挂写权限会制造
 * 「能读不能写的人连页面都打不开」的死角（`05` 的矩阵里 view 是写权限的**必然前件**）。
 * 页面内的按钮各有自己的权限点，由 `Can` **逐按钮**判定。
 *
 * ## ⚠️ 菜单**不按权限过滤**（平台的现状 —— O-52）
 *
 * `resolveNavItems` 只按**模块启用**过滤，与用户权限无关。
 * 因此「无 deployment 权限的人」会**看到菜单、点进来吃 403** —— 这是平台的既有行为，
 * 本模块**按现状设计**。
 *
 * ## 注意：前端守卫只是体验优化
 *
 * **真正的拦截在后端** —— 绕过前端直接调接口同样会被拒。
 */
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { EnvironmentsPage } from "./pages/EnvironmentsPage";
import { ReleaseDetailPage } from "./pages/ReleaseDetailPage";
import { ReleasesPage } from "./pages/ReleasesPage";
import { TargetsPage } from "./pages/TargetsPage";
import { DEPLOY_PERMISSIONS } from "./permissions";

/** 挂在 AppLayout 内的模块路由。 */
export const deploymentRoutes = (
  <>
    <Route
      path="/deploy"
      element={
        <RequirePermission permission={DEPLOY_PERMISSIONS.VIEW}>
          <ReleasesPage />
        </RequirePermission>
      }
    />
    <Route
      path="/deploy/releases/:id"
      element={
        <RequirePermission permission={DEPLOY_PERMISSIONS.VIEW}>
          <ReleaseDetailPage />
        </RequirePermission>
      }
    />
    <Route
      path="/deploy/targets"
      element={
        <RequirePermission permission={DEPLOY_PERMISSIONS.VIEW}>
          <TargetsPage />
        </RequirePermission>
      }
    />
    <Route
      path="/deploy/environments"
      element={
        <RequirePermission permission={DEPLOY_PERMISSIONS.VIEW}>
          <EnvironmentsPage />
        </RequirePermission>
      }
    />
  </>
);

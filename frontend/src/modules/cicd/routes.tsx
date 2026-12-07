/**
 * Nexora_CICD 自有路由（模块命名空间 `/ci/*`）—— **8 个页面**。
 *
 * | 路由 | 权限点 | 页面 |
 * |---|---|---|
 * | `/ci` | `ci:pipeline:view` | 流水线（列表 + 新建 + 启停 + 删除 + 触发） |
 * | `/ci/pipelines/:id` | `ci:pipeline:view` | 流水线详情（YAML 编辑 + 运行历史）—— ⭐ 主页面 |
 * | `/ci/runs` | `ci:pipeline:view` | 运行（跨 pipeline，筛选） |
 * | `/ci/runs/:id` | `ci:pipeline:view` | 运行详情（分段日志 + 取消 / 重试） |
 * | `/ci/repositories` | `ci:pipeline:view` | 仓库（⚠️ 本模块的**第 8 页**，含 token 一次性回显） |
 * | `/ci/runners` | `ci:pipeline:view` | 执行器（M10 投影，全只读） |
 * | `/ci/variables` | `ci:pipeline:view` | 变量（明文） |
 * | `/ci/secrets` | `ci:pipeline:view` | 秘密（write-only，无值列） |
 *
 * ## ⚠️ 8 条路由**共用同一个权限点**（`ci:pipeline:view`）
 *
 * 与 M13/M17 同形 —— 本模块所有页面都是「看」，读权限**就是一个**。
 * ⚠️ **没有一页挂 manage 点**：路由级挂 manage 会制造「能读不能写的人连页面都打不开」
 * 的死角（`05` 的矩阵里 view 是 manage 的**必然前件**）。
 * ⚠️ 页面内的按钮各有自己的权限点，由 `Can` **逐按钮**判定（`07-ui-pages.md` §十一）。
 *
 * ## ⚠️ 菜单**不按权限过滤**（平台的现状 —— O-52）
 *
 * 实测（2026-10-13）：`resolveNavItems` 只按**模块启用**过滤，与用户权限无关。
 * 因此「无 ci 权限的人」会**看到菜单、点进来吃 403** —— 这是平台的既有行为，
 * 本模块**按现状设计**且**不复制** M13/M17 文档里那句误述。
 *
 * ## 注意：前端守卫只是体验优化
 *
 * **真正的拦截在后端** —— 绕过前端直接调接口同样会被拒。
 */
import { Navigate, Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { PipelineDetailPage } from "./pages/PipelineDetailPage";
import { PipelinesPage } from "./pages/PipelinesPage";
import { RepositoriesPage } from "./pages/RepositoriesPage";
import { RunDetailPage } from "./pages/RunDetailPage";
import { RunnersPage } from "./pages/RunnersPage";
import { RunsPage } from "./pages/RunsPage";
import { SecretsPage } from "./pages/SecretsPage";
import { VariablesPage } from "./pages/VariablesPage";
import { CI_PERMISSIONS } from "./permissions";

/** 挂在 AppLayout 内的模块路由。 */
export const cicdRoutes = (
  <>
    <Route
      path="/ci"
      element={
        <RequirePermission permission={CI_PERMISSIONS.VIEW}>
          <PipelinesPage />
        </RequirePermission>
      }
    />
    <Route path="/ci/pipelines" element={<Navigate to="/ci" replace />} />
    <Route
      path="/ci/pipelines/:id"
      element={
        <RequirePermission permission={CI_PERMISSIONS.VIEW}>
          <PipelineDetailPage />
        </RequirePermission>
      }
    />
    <Route
      path="/ci/runs"
      element={
        <RequirePermission permission={CI_PERMISSIONS.VIEW}>
          <RunsPage />
        </RequirePermission>
      }
    />
    <Route
      path="/ci/runs/:id"
      element={
        <RequirePermission permission={CI_PERMISSIONS.VIEW}>
          <RunDetailPage />
        </RequirePermission>
      }
    />
    <Route
      path="/ci/repositories"
      element={
        <RequirePermission permission={CI_PERMISSIONS.VIEW}>
          <RepositoriesPage />
        </RequirePermission>
      }
    />
    <Route
      path="/ci/runners"
      element={
        <RequirePermission permission={CI_PERMISSIONS.VIEW}>
          <RunnersPage />
        </RequirePermission>
      }
    />
    <Route
      path="/ci/variables"
      element={
        <RequirePermission permission={CI_PERMISSIONS.VIEW}>
          <VariablesPage />
        </RequirePermission>
      }
    />
    <Route
      path="/ci/secrets"
      element={
        <RequirePermission permission={CI_PERMISSIONS.VIEW}>
          <SecretsPage />
        </RequirePermission>
      }
    />
  </>
);

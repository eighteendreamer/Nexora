/**
 * Nexora_Artifact 自有路由（模块命名空间 `/artifacts/*`）—— **3 个页面**。
 *
 * | 路由 | 权限点 | 页面 |
 * |---|---|---|
 * | `/artifacts` | `artifact:view` | 制品（列表 + 筛选 + 登记） |
 * | `/artifacts/:id` | `artifact:view` | 制品详情（下载 / 复制引用 / 核对 / 删除）—— ⭐ 主页面 |
 * | `/artifacts/repositories` | `artifact:view` | 制品仓库（建 / 改 / 停用 / 清理过期） |
 *
 * ## ⚠️ 3 条路由**共用同一个权限点**（`artifact:view`）
 *
 * 与 M13/M14/M15/M17 同形 —— 读权限**就是一个**。
 * ⚠️ **没有一页挂 `manage` / `download` / `purge`**：路由级挂写权限会制造
 * 「能读不能写的人连页面都打不开」的死角（`05` 的矩阵里 view 是写权限的**必然前件**）。
 * 页面内的按钮各有自己的权限点，由 `Can` **逐按钮**判定。
 *
 * ## ⚠️ `/artifacts/repositories` 必须在 `/artifacts/:id` <b>之前</b>
 *
 * React Router 按**声明顺序**匹配（v6 的静态段优先于动态段，但显式排序更稳）：
 * 把 `:id` 放前面，`/artifacts/repositories` 会被当成 `id = "repositories"` 的详情页，
 * 而 `Number("repositories")` 是 `NaN` → 页面显示「制品不存在」。
 * `routes.test.tsx` 有一条断言钉住这个顺序。
 *
 * ## ⚠️ 菜单**不按权限过滤**（平台的现状 —— O-52）
 *
 * `resolveNavItems` 只按**模块启用**过滤，与用户权限无关。
 * 因此「无 artifact 权限的人」会**看到菜单、点进来吃 403** —— 这是平台的既有行为，
 * 本模块**按现状设计**。
 *
 * ## 注意：前端守卫只是体验优化
 *
 * **真正的拦截在后端** —— 绕过前端直接调接口同样会被拒。
 */
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { ArtifactDetailPage } from "./pages/ArtifactDetailPage";
import { ArtifactsPage } from "./pages/ArtifactsPage";
import { RepositoriesPage } from "./pages/RepositoriesPage";
import { ARTIFACT_PERMISSIONS } from "./permissions";

/** 挂在 AppLayout 内的模块路由。 */
export const artifactRoutes = (
  <>
    <Route
      path="/artifacts"
      element={
        <RequirePermission permission={ARTIFACT_PERMISSIONS.VIEW}>
          <ArtifactsPage />
        </RequirePermission>
      }
    />
    {/* ⚠️ 静态段在动态段之前（见文件头注释） */}
    <Route
      path="/artifacts/repositories"
      element={
        <RequirePermission permission={ARTIFACT_PERMISSIONS.VIEW}>
          <RepositoriesPage />
        </RequirePermission>
      }
    />
    <Route
      path="/artifacts/:id"
      element={
        <RequirePermission permission={ARTIFACT_PERMISSIONS.VIEW}>
          <ArtifactDetailPage />
        </RequirePermission>
      }
    />
  </>
);

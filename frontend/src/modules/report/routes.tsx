/**
 * Nexora_Report 自有路由（**3 页** —— §34 的 `## 数据` 段）。
 *
 * ⚠️ 3 条都挂 `report:view`（读权限只有一个）；写 / 执行 / 导出在**按钮级**用 `Can` 判。
 */
import { Suspense, lazy } from "react";
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { DatasetsPage } from "./pages/DatasetsPage";
import { REPORT_PERMISSIONS } from "./permissions";

/**
 * ⚠️⚠️ 这两页**懒加载** —— 它们都经 `ChartRenderer` 拖着 `echarts`（~1 MB）。
 *
 * <p>与 `modules/server/routes.tsx` 同一手法与理由（静态引入 ⇒ echarts 进主 chunk）。
 * ⚠️ 具名导出 ⇒ `.then(m => ({ default: m.X }))`。
 * ⚠️ `<Suspense>` 包在**元素这一层**，不放 `App.tsx` 的 `<Routes>` 外。
 * ⚠️ **`/reports/datasets` 不懒加载**：数据集页不画图、很轻。
 */
const ReportsPage = lazy(() =>
  import("./pages/ReportsPage").then((module) => ({ default: module.ReportsPage })),
);

const DashboardsPage = lazy(() =>
  import("./pages/DashboardsPage").then((module) => ({ default: module.DashboardsPage })),
);

/** 懒加载期间的占位（**只在内容区**，侧栏不动）。 */
const LAZY_FALLBACK = <div className="p-6 text-sm text-muted-foreground">加载中…</div>;

/** 挂在 AppLayout 内的模块路由。 */
export const reportRoutes = (
  <>
    <Route
      path="/reports"
      element={
        <RequirePermission permission={REPORT_PERMISSIONS.VIEW}>
          <Suspense fallback={LAZY_FALLBACK}>
            <ReportsPage />
          </Suspense>
        </RequirePermission>
      }
    />
    <Route
      path="/reports/datasets"
      element={
        <RequirePermission permission={REPORT_PERMISSIONS.VIEW}>
          <DatasetsPage />
        </RequirePermission>
      }
    />
    <Route
      path="/reports/dashboards"
      element={
        <RequirePermission permission={REPORT_PERMISSIONS.VIEW}>
          <Suspense fallback={LAZY_FALLBACK}>
            <DashboardsPage />
          </Suspense>
        </RequirePermission>
      }
    />
  </>
);

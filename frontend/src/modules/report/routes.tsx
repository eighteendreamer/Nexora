/**
 * Nexora_Report 自有路由（**3 页** —— §34 的 `## 数据` 段）。
 *
 * ⚠️ 3 条都挂 `report:view`（读权限只有一个）；写 / 执行 / 导出在**按钮级**用 `Can` 判。
 */
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { DashboardsPage } from "./pages/DashboardsPage";
import { DatasetsPage } from "./pages/DatasetsPage";
import { ReportsPage } from "./pages/ReportsPage";
import { REPORT_PERMISSIONS } from "./permissions";

/** 挂在 AppLayout 内的模块路由。 */
export const reportRoutes = (
  <>
    <Route
      path="/reports"
      element={
        <RequirePermission permission={REPORT_PERMISSIONS.VIEW}>
          <ReportsPage />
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
          <DashboardsPage />
        </RequirePermission>
      }
    />
  </>
);

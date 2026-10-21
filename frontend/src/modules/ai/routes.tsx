/**
 * Nexora_AI 自有路由（**3 页** —— `07` §一）。
 *
 * ⚠️ 3 条都挂 `ai:view`（读权限只有一个）；`manage` / `invoke` / `sql:execute` 在**按钮级**用 `Can` 判。
 */
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { AiOpsPage } from "./pages/AiOpsPage";
import { AiOverviewPage } from "./pages/AiOverviewPage";
import { AiSqlPage } from "./pages/AiSqlPage";
import { AI_PERMISSIONS } from "./permissions";

/** 挂在 AppLayout 内的模块路由。 */
export const aiRoutes = (
  <>
    <Route
      path="/ai"
      element={
        <RequirePermission permission={AI_PERMISSIONS.VIEW}>
          <AiOverviewPage />
        </RequirePermission>
      }
    />
    <Route
      path="/ai/ops"
      element={
        <RequirePermission permission={AI_PERMISSIONS.VIEW}>
          <AiOpsPage />
        </RequirePermission>
      }
    />
    <Route
      path="/ai/sql"
      element={
        <RequirePermission permission={AI_PERMISSIONS.VIEW}>
          <AiSqlPage />
        </RequirePermission>
      }
    />
  </>
);

/**
 * Nexora_Log 自有路由（模块命名空间 `/logs/*`）。
 *
 * | 路由 | 权限点 | 页面 |
 * |---|---|---|
 * | `/logs` | `log:view` | 日志检索（主页面：筛选 + 翻页 + 实时跟随 + 上下文） |
 * | `/logs/sources` | `log:view` | 日志源（游标摘要 + 增改 + 立即采集） |
 * | `/logs/rules` | `log:view` | 日志规则（告警状态 + 增改） |
 *
 * ## ⚠️ 三条路由**共用同一个权限点**（`log:view`）
 *
 * 与 M11/M12 同形 —— 本模块的三页都是「看」，读权限**就是一个**。
 * ⚠️ 但**页面内的按钮**各有自己的权限点（源 `log:source:manage`、规则 `log:rule:manage`），
 * 由 `Can` **逐按钮**判定（`07-ui-pages` §六）。
 *
 * ## ⚠️ 每个页面都要在 `module.ts` 的 `navItems` 里**有入口**
 *
 * M12 的教训：「页面存在 ≠ 用户找得到」。⚠️ e2e 必须**点侧栏进入**而不是直接跳 URL。
 *
 * ## 注意：前端守卫只是体验优化
 *
 * **真正的拦截在后端** —— 绕过前端直接调接口同样会被拒。
 */
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { LOG_PERMISSIONS } from "./permissions";
import { RulesPage } from "./pages/RulesPage";
import { SearchPage } from "./pages/SearchPage";
import { SourcesPage } from "./pages/SourcesPage";

/** 挂在 AppLayout 内的模块路由。 */
export const logRoutes = (
  <>
    <Route
      path="/logs"
      element={
        <RequirePermission permission={LOG_PERMISSIONS.VIEW}>
          <SearchPage />
        </RequirePermission>
      }
    />
    <Route
      path="/logs/sources"
      element={
        <RequirePermission permission={LOG_PERMISSIONS.VIEW}>
          <SourcesPage />
        </RequirePermission>
      }
    />
    <Route
      path="/logs/rules"
      element={
        <RequirePermission permission={LOG_PERMISSIONS.VIEW}>
          <RulesPage />
        </RequirePermission>
      }
    />
  </>
);

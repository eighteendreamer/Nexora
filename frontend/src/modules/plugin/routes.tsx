/**
 * Nexora_Plugin_API 自有路由（**2 页** —— `07` §一）。
 *
 * ⚠️ 2 条都挂 `plugin:view`；写操作在**按钮级**用 `Can` 判。
 */
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { ExtensionPointsPage } from "./pages/ExtensionPointsPage";
import { PluginsPage } from "./pages/PluginsPage";
import { PLUGIN_PERMISSIONS } from "./permissions";

/** 挂在 AppLayout 内的模块路由。 */
export const pluginRoutes = (
  <>
    <Route
      path="/plugins"
      element={
        <RequirePermission permission={PLUGIN_PERMISSIONS.VIEW}>
          <PluginsPage />
        </RequirePermission>
      }
    />
    <Route
      path="/plugins/extension-points"
      element={
        <RequirePermission permission={PLUGIN_PERMISSIONS.VIEW}>
          <ExtensionPointsPage />
        </RequirePermission>
      }
    />
  </>
);

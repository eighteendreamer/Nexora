/**
 * Nexora_System 路由。
 *
 * 全部挂在 `/system/*` 下，与 IAM 的 `/system/iam/*` 并列；每条路由要求对应的
 * `system:*:view` 权限点（permissive 默认模式下守卫恒放行，行为与不设守卫一致）。
 *
 * 注意：前端守卫只是体验优化——**真正的拦截在后端**，
 * 绕过前端直接调接口同样会被拒。
 */
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { ConfigPage } from "./pages/ConfigPage";
import { CustomFieldPage } from "./pages/CustomFieldPage";
import { DictionaryPage } from "./pages/DictionaryPage";
import { FeatureFlagPage } from "./pages/FeatureFlagPage";
import { MenuPage } from "./pages/MenuPage";
import { ModulePage } from "./pages/ModulePage";
import { ThemePage } from "./pages/ThemePage";
import { SYSTEM_PERMISSIONS } from "./permissions";

/** 挂在 AppLayout 内的管理路由。 */
export const systemRoutes = (
  <>
    <Route
      path="system/menus"
      element={
        <RequirePermission permission={SYSTEM_PERMISSIONS.MENU_VIEW}>
          <MenuPage />
        </RequirePermission>
      }
    />
    <Route
      path="system/modules"
      element={
        <RequirePermission permission={SYSTEM_PERMISSIONS.MODULE_VIEW}>
          <ModulePage />
        </RequirePermission>
      }
    />
    <Route
      path="system/configs"
      element={
        <RequirePermission permission={SYSTEM_PERMISSIONS.CONFIG_VIEW}>
          <ConfigPage />
        </RequirePermission>
      }
    />
    <Route
      path="system/feature-flags"
      element={
        <RequirePermission permission={SYSTEM_PERMISSIONS.CONFIG_VIEW}>
          <FeatureFlagPage />
        </RequirePermission>
      }
    />
    <Route
      path="system/dictionaries"
      element={
        <RequirePermission permission={SYSTEM_PERMISSIONS.DICTIONARY_VIEW}>
          <DictionaryPage />
        </RequirePermission>
      }
    />
    <Route
      path="system/custom-fields"
      element={
        <RequirePermission permission={SYSTEM_PERMISSIONS.CUSTOM_FIELD_VIEW}>
          <CustomFieldPage />
        </RequirePermission>
      }
    />
    <Route
      path="system/themes"
      element={
        <RequirePermission permission={SYSTEM_PERMISSIONS.CONFIG_VIEW}>
          <ThemePage />
        </RequirePermission>
      }
    />
  </>
);

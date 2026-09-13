/**
 * Nexora_Tenant 路由。
 *
 * 路由结构对齐 docs/modules/Nexora_Tenant/07-ui-pages.md：
 * 租户管理归入「系统」分区，因为它是平台级配置。
 *
 * 列表页与详情页都用 {@link RequirePermission} 包裹，统一要求 tenant:view。
 * permissive（默认）模式下该守卫恒放行，当前无登录态下行为不变。
 */
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { TenantDetailPage } from "./pages/TenantDetailPage";
import { TenantListPage } from "./pages/TenantListPage";
import { TENANT_PERMISSIONS } from "./permissions";

export const tenantRoutes = (
  <>
    <Route
      path="system/tenants"
      element={
        <RequirePermission permission={TENANT_PERMISSIONS.VIEW}>
          <TenantListPage />
        </RequirePermission>
      }
    />
    <Route
      path="system/tenants/:tenantId"
      element={
        <RequirePermission permission={TENANT_PERMISSIONS.VIEW}>
          <TenantDetailPage />
        </RequirePermission>
      }
    />
  </>
);

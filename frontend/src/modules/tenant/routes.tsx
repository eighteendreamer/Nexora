/**
 * Nexora_Tenant 路由。
 *
 * 路由结构对齐 docs/modules/Nexora_Tenant/07-ui-pages.md：
 * 租户管理归入「系统」分区，因为它是平台级配置。
 */
import { Route } from "react-router-dom";

import { TenantDetailPage } from "./pages/TenantDetailPage";
import { TenantListPage } from "./pages/TenantListPage";

export const tenantRoutes = (
  <>
    <Route path="system/tenants" element={<TenantListPage />} />
    <Route path="system/tenants/:tenantId" element={<TenantDetailPage />} />
  </>
);

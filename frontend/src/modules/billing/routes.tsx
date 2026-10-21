/**
 * Nexora_Billing 自有路由（**3 页** —— `07` §一）。
 *
 * ⚠️ 3 条都挂 `billing:view`（读权限只有一个）；写 / 出账 / 收付在**按钮级**用 `Can` 判。
 */
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { BillingCatalogPage } from "./pages/BillingCatalogPage";
import { BillingInvoicesPage } from "./pages/BillingInvoicesPage";
import { BillingOverviewPage } from "./pages/BillingOverviewPage";
import { BILLING_PERMISSIONS } from "./permissions";

/** 挂在 AppLayout 内的模块路由。 */
export const billingRoutes = (
  <>
    <Route
      path="/billing"
      element={
        <RequirePermission permission={BILLING_PERMISSIONS.VIEW}>
          <BillingOverviewPage />
        </RequirePermission>
      }
    />
    <Route
      path="/billing/catalog"
      element={
        <RequirePermission permission={BILLING_PERMISSIONS.VIEW}>
          <BillingCatalogPage />
        </RequirePermission>
      }
    />
    <Route
      path="/billing/invoices"
      element={
        <RequirePermission permission={BILLING_PERMISSIONS.VIEW}>
          <BillingInvoicesPage />
        </RequirePermission>
      }
    />
  </>
);

/**
 * Nexora_Organization 路由。
 *
 * 路由结构对齐 docs/modules/Nexora_Organization/07-ui-pages.md §3。
 * 除接受邀请外，所有页面都要求 `organization:view`；permissive（默认）模式下
 * 守卫恒放行，当前无登录态下行为与不设守卫一致。
 */
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { AcceptInvitationPage } from "./pages/AcceptInvitationPage";
import { DepartmentPage } from "./pages/DepartmentPage";
import { EmployeeDetailPage } from "./pages/EmployeeDetailPage";
import { EmployeePage } from "./pages/EmployeePage";
import { OrganizationDetailPage } from "./pages/OrganizationDetailPage";
import { OrganizationListPage } from "./pages/OrganizationListPage";
import { ORGANIZATION_PERMISSIONS } from "./permissions";

/** 挂在 AppLayout 内的路由。 */
export const organizationRoutes = (
  <>
    <Route
      path="organizations"
      element={
        <RequirePermission permission={ORGANIZATION_PERMISSIONS.VIEW}>
          <OrganizationListPage />
        </RequirePermission>
      }
    />
    <Route
      path="organizations/:orgId"
      element={
        <RequirePermission permission={ORGANIZATION_PERMISSIONS.VIEW}>
          <OrganizationDetailPage />
        </RequirePermission>
      }
    />
    <Route
      path="organizations/:orgId/departments"
      element={
        <RequirePermission permission={ORGANIZATION_PERMISSIONS.VIEW}>
          <DepartmentPage />
        </RequirePermission>
      }
    />
    <Route
      path="organizations/:orgId/employees"
      element={
        <RequirePermission permission={ORGANIZATION_PERMISSIONS.VIEW}>
          <EmployeePage />
        </RequirePermission>
      }
    />
    <Route
      path="organizations/:orgId/employees/:employeeId"
      element={
        <RequirePermission permission={ORGANIZATION_PERMISSIONS.VIEW}>
          <EmployeeDetailPage />
        </RequirePermission>
      }
    />
  </>
);

/**
 * 独立路由（**不套 AppLayout**）。
 *
 * 接受邀请时用户可能还没有账号，给他带侧栏的后台外壳是错位的（设计决策 D38）。
 */
export const invitationRoute = (
  <Route path="invitations/:token" element={<AcceptInvitationPage />} />
);

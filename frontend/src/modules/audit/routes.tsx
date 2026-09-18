/**
 * Nexora_Audit 路由。
 *
 * 全部挂在 `/audit/*` 下（模块自己的命名空间，`07-ui-pages.md` §3）；
 * 每条路由要求对应的权限点（permissive 默认模式下守卫恒放行，
 * 行为与不设守卫一致）。
 *
 * 注意：前端守卫只是体验优化——**真正的拦截在后端**，
 * 绕过前端直接调接口同样会被拒。
 */
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { ArchiveBatchPage } from "./pages/ArchiveBatchPage";
import { AuditLogPage } from "./pages/AuditLogPage";
import { DeniedLogPage } from "./pages/DeniedLogPage";
import { HighRiskLogPage } from "./pages/HighRiskLogPage";
import { LoginLogPage } from "./pages/LoginLogPage";
import { PlatformAuditPage } from "./pages/PlatformAuditPage";
import { AUDIT_PERMISSIONS } from "./permissions";

/** 挂在 AppLayout 内的管理路由。 */
export const auditRoutes = (
  <>
    <Route
      path="audit/logs"
      element={
        <RequirePermission permission={AUDIT_PERMISSIONS.LOG_VIEW}>
          <AuditLogPage />
        </RequirePermission>
      }
    />
    <Route
      path="audit/login-logs"
      element={
        <RequirePermission permission={AUDIT_PERMISSIONS.LOG_VIEW}>
          <LoginLogPage />
        </RequirePermission>
      }
    />
    <Route
      path="audit/high-risk-logs"
      element={
        <RequirePermission permission={AUDIT_PERMISSIONS.LOG_VIEW}>
          <HighRiskLogPage />
        </RequirePermission>
      }
    />
    <Route
      path="audit/denied-logs"
      element={
        <RequirePermission permission={AUDIT_PERMISSIONS.LOG_VIEW}>
          <DeniedLogPage />
        </RequirePermission>
      }
    />
    <Route
      path="audit/platform"
      element={
        <RequirePermission permission={AUDIT_PERMISSIONS.PLATFORM_VIEW}>
          <PlatformAuditPage />
        </RequirePermission>
      }
    />
    <Route
      path="audit/archives"
      element={
        <RequirePermission permission={AUDIT_PERMISSIONS.ARCHIVE_MANAGE}>
          <ArchiveBatchPage />
        </RequirePermission>
      }
    />
  </>
);

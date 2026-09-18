/**
 * 应用根组件：Provider、会话引导与路由装配。
 */
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { useEffect } from "react";
import { BrowserRouter, Navigate, Route, Routes } from "react-router-dom";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";
import { AppLayout } from "@/layouts/AppLayout";
import { auditRoutes } from "@/modules/audit/routes";
import { useAuthStore } from "@/modules/iam/auth/auth-store";
import { iamRoutes, loginRoute } from "@/modules/iam/routes";
import { invitationRoute, organizationRoutes } from "@/modules/organization/routes";
import { systemRoutes } from "@/modules/system/routes";
import { tenantRoutes } from "@/modules/tenant/routes";

/**
 * 全局 QueryClient。
 *
 * 刻意关闭窗口聚焦自动重取：企业后台常开多个标签页，
 * 每次切回都重取会产生大量无谓请求。
 */
const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      refetchOnWindowFocus: false,
      retry: 1,
      staleTime: 30 * 1000,
    },
  },
});

/**
 * 会话引导 + 路由装配。
 *
 * <p>启动时若本地有令牌就调一次 `GET /auth/me`，把身份、权限与可见菜单灌进会话状态；
 * 令牌失效时静默回到未登录，不打扰用户。
 *
 * <p>权限注入到 {@link PermissionProvider}：默认仍是 `permissive` 模式（`can()` 恒真），
 * 因此接入登录态**不会改变任何现有页面的行为**；把 `VITE_PERMISSION_MODE` 设为
 * `strict` 才启用真实拦截。
 */
function AuthenticatedApp() {
  const permissions = useAuthStore((state) => state.permissions);
  const bootstrap = useAuthStore((state) => state.bootstrap);

  useEffect(() => {
    void bootstrap();
  }, [bootstrap]);

  return (
    <PermissionProvider permissions={permissions}>
      <BrowserRouter>
        <Routes>
          {/* 不套后台外壳：登录与接受邀请时用户可能还没有身份 */}
          {loginRoute}
          {invitationRoute}
          <Route element={<AppLayout />}>
            <Route index element={<Navigate to="/system/tenants" replace />} />
            {tenantRoutes}
            {organizationRoutes}
            {iamRoutes}
            {systemRoutes}
            {auditRoutes}
            <Route
              path="*"
              element={<div className="text-sm text-muted-foreground">页面不存在（404）</div>}
            />
          </Route>
        </Routes>
      </BrowserRouter>
    </PermissionProvider>
  );
}

export default function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <AuthenticatedApp />
    </QueryClientProvider>
  );
}

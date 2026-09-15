/**
 * 应用根组件：Provider 与路由装配。
 */
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { BrowserRouter, Navigate, Route, Routes } from "react-router-dom";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";
import { AppLayout } from "@/layouts/AppLayout";
import { invitationRoute, organizationRoutes } from "@/modules/organization/routes";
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

export default function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <PermissionProvider>
        <BrowserRouter>
          <Routes>
            {/* 接受邀请不套后台外壳：被邀请人此时可能还没有账号 */}
            {invitationRoute}
            <Route element={<AppLayout />}>
              <Route index element={<Navigate to="/system/tenants" replace />} />
              {tenantRoutes}
              {organizationRoutes}
              <Route
                path="*"
                element={<div className="text-sm text-muted-foreground">页面不存在（404）</div>}
              />
            </Route>
          </Routes>
        </BrowserRouter>
      </PermissionProvider>
    </QueryClientProvider>
  );
}

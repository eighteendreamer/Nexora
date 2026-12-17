/**
 * 应用根组件：Provider、会话引导与路由装配。
 */
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { useEffect } from "react";
import { BrowserRouter, Route, Routes } from "react-router-dom";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";
import { RequireAuth } from "@/app/RequireAuth";
import { Toaster } from "@/components/ui/sonner";
import { AppLayout } from "@/layouts/AppLayout";
import { auditRoutes } from "@/modules/audit/routes";
import { cicdRoutes } from "@/modules/cicd/routes";
import { artifactRoutes } from "@/modules/artifact/routes";
import { reportRoutes } from "@/modules/report/routes";
import { deploymentRoutes } from "@/modules/deployment/routes";
import { databaseRoutes } from "@/modules/database/routes";
import { billingRoutes } from "@/modules/billing/routes";
import { aiRoutes } from "@/modules/ai/routes";
import { pluginRoutes } from "@/modules/plugin/routes";
import { useAuthStore } from "@/modules/iam/auth/auth-store";
import { iamRoutes, loginRoute } from "@/modules/iam/routes";
import { notificationRoutes } from "@/modules/notification/routes";
import { invitationRoute, organizationRoutes } from "@/modules/organization/routes";
import { projectRoutes } from "@/modules/project/routes";
import { requirementRoutes } from "@/modules/requirement/routes";
import { logRoutes } from "@/modules/log/routes";
import { monitorRoutes } from "@/modules/monitor/routes";
import { resourceRoutes } from "@/modules/resource/routes";
import { serverRoutes } from "@/modules/server/routes";
import { storageRoutes } from "@/modules/storage/routes";
import { systemApi } from "@/modules/system/api";
import { applyThemeVariables, resetThemeVariables } from "@/modules/system/lib/apply-theme";
import { SYSTEM_PERMISSIONS } from "@/modules/system/permissions";
import { systemRoutes } from "@/modules/system/routes";
import { taskRoutes } from "@/modules/task/routes";
import { testcaseRoutes } from "@/modules/testcase/routes";
import { tenantRoutes } from "@/modules/tenant/routes";
import { WorkbenchPage } from "@/pages/WorkbenchPage";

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
 * <p>权限注入到 {@link PermissionProvider}：默认 `strict` 模式，`can()` 按真实权限判定，
 * 与后端已启用的权限拦截（`docs/OPEN-DECISIONS.md` O-3）对齐；需要临时放开时
 * 设 `VITE_PERMISSION_MODE=permissive`。后台外壳由 {@link RequireAuth} 包裹：
 * 引导中显示加载态、未登录重定向到登录页，避免严格模式下闪 403 或整页不可用。
 */
function AuthenticatedApp() {
  const status = useAuthStore((state) => state.status);
  const tenantId = useAuthStore((state) => state.tenantId);
  const permissions = useAuthStore((state) => state.permissions);
  const bootstrap = useAuthStore((state) => state.bootstrap);

  useEffect(() => {
    // 业务查询键不含身份，退出原会话时必须丢弃它的查询与写操作缓存。
    const unsubscribe = useAuthStore.subscribe((state, previous) => {
      if (
        previous.status === "authenticated" &&
        (state.status !== "authenticated" ||
          state.tenantId !== previous.tenantId ||
          state.user?.id !== previous.user?.id)
      ) {
        queryClient.clear();
        resetThemeVariables();
      }
    });
    void bootstrap();
    return unsubscribe;
  }, [bootstrap]);

  // 登录后同步当前租户的默认主题变量到全局 CSS 自定义属性，使主题配置真实生效。
  const canViewTheme = permissions.includes(SYSTEM_PERMISSIONS.CONFIG_VIEW);
  useEffect(() => {
    if (status !== "authenticated" || !canViewTheme) {
      resetThemeVariables();
      return;
    }
    let cancelled = false;
    void systemApi
      .themes()
      .then((themes) => {
        if (cancelled) {
          return;
        }
        const active = themes.find((item) => item.isDefault) ?? themes[0];
        applyThemeVariables(active?.variables);
      })
      .catch(() => {
        // 主题读取失败时保持默认样式基线，不阻断页面使用
      });
    return () => {
      cancelled = true;
    };
  }, [status, tenantId, canViewTheme]);

  return (
    <PermissionProvider permissions={permissions}>
      <BrowserRouter>
        <Routes>
          {/* 不套后台外壳：登录与接受邀请时用户可能还没有身份 */}
          {loginRoute}
          {invitationRoute}
          <Route
            element={
              <RequireAuth>
                <AppLayout />
              </RequireAuth>
            }
          >
            {/* ⚠️ 改造前这里 `<Navigate to="/system/tenants" />` —— 登录后落在
                平台级管理页，普通租户用户既无权限、也看不到「我要做什么」。
                现在落地到工作台。 */}
            <Route index element={<WorkbenchPage />} />
            <Route path="/dashboard" element={<WorkbenchPage />} />
            {tenantRoutes}
            {organizationRoutes}
            {iamRoutes}
            {systemRoutes}
            {auditRoutes}
            {projectRoutes}
            {requirementRoutes}
            {taskRoutes}
            {testcaseRoutes}
            {serverRoutes}
            {resourceRoutes}
            {logRoutes}
            {cicdRoutes}
            {deploymentRoutes}
            {artifactRoutes}
            {reportRoutes}
            {storageRoutes}
            {monitorRoutes}
            {notificationRoutes}
            {databaseRoutes}
            {billingRoutes}
            {aiRoutes}
            {pluginRoutes}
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
      {/* 全局 Toast 容器：挂在路由之外，页面切换时提示不会被卸载 */}
      <Toaster />
    </QueryClientProvider>
  );
}

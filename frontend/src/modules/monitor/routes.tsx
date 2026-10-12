/**
 * Nexora_Monitor 自有路由（模块命名空间 `/monitor/*`）。
 *
 * | 路由 | 权限点 | 页面 |
 * |---|---|---|
 * | `/monitor` | `monitor:view` | 总览（服务器卡片 + 告警计数） |
 * | `/monitor/servers/:id` | `monitor:view` | 服务器指标（⚠️ 三标签：Metrics / Network / Traffic） |
 * | `/monitor/applications` | `monitor:view` | 探测项列表 |
 * | `/monitor/applications/:id` | `monitor:view` | 探测详情（记录 + 可用率） |
 * | `/monitor/alerts` | `monitor:view` | 告警（确认 / 静默） |
 * | `/monitor/rules` | `monitor:view` | 规则 |
 *
 * ## ⚠️ 六条路由**共用同一个权限点**（`monitor:view`）
 *
 * 与 M11 同形 —— 本模块的这 6 页都是「看」，读权限**就是一个**。
 * ⚠️ 但**页面内的按钮**各有自己的权限点（探测项是 `monitor:probe:manage`、
 * 规则是 `monitor:rule:manage`、告警动作是 `monitor:alert:handle`），
 * 由 `Can` **逐按钮**判定（`07-ui-pages` §四）。
 *
 * ## ⚠️⚠️ 没有 `/monitor/containers`
 *
 * 容器监控的**数据来源**（`D5`）用户已拍板为 **cAdvisor**，但**尚未接入** ——
 * 因此本文件**不注册**那条路由（注册了会得到一个永远空白的页面，
 * 而用户会以为「容器监控坏了」）。
 *
 * ## ⚠️ Network / Traffic 是**标签**，不是页面
 *
 * 它们是「服务器指标」页内的两个标签（`07-ui-pages` §三）——
 * 各自注册一条路由会让「同一台服务器的指标」散在三个 URL 下。
 *
 * ## 注意：前端守卫只是体验优化
 *
 * **真正的拦截在后端** —— 绕过前端直接调接口同样会被拒。
 */
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { AlertsPage } from "./pages/AlertsPage";
import { OverviewPage } from "./pages/OverviewPage";
import { ProbeDetailPage } from "./pages/ProbeDetailPage";
import { ProbesPage } from "./pages/ProbesPage";
import { RulesPage } from "./pages/RulesPage";
import { ServerMetricsPage } from "./pages/ServerMetricsPage";
import { MONITOR_PERMISSIONS } from "./permissions";

/** 挂在 AppLayout 内的模块路由。 */
export const monitorRoutes = (
  <>
    <Route
      path="/monitor"
      element={
        <RequirePermission permission={MONITOR_PERMISSIONS.VIEW}>
          <OverviewPage />
        </RequirePermission>
      }
    />
    <Route
      path="/monitor/servers/:id"
      element={
        <RequirePermission permission={MONITOR_PERMISSIONS.VIEW}>
          <ServerMetricsPage />
        </RequirePermission>
      }
    />
    <Route
      path="/monitor/applications"
      element={
        <RequirePermission permission={MONITOR_PERMISSIONS.VIEW}>
          <ProbesPage />
        </RequirePermission>
      }
    />
    <Route
      path="/monitor/applications/:id"
      element={
        <RequirePermission permission={MONITOR_PERMISSIONS.VIEW}>
          <ProbeDetailPage />
        </RequirePermission>
      }
    />
    <Route
      path="/monitor/alerts"
      element={
        <RequirePermission permission={MONITOR_PERMISSIONS.VIEW}>
          <AlertsPage />
        </RequirePermission>
      }
    />
    <Route
      path="/monitor/rules"
      element={
        <RequirePermission permission={MONITOR_PERMISSIONS.VIEW}>
          <RulesPage />
        </RequirePermission>
      }
    />
  </>
);

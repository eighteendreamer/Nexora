/**
 * Nexora_Monitor 自有路由（模块命名空间 `/monitor/*`）。
 *
 * | 路由 | 权限点 | 页面 |
 * |---|---|---|
 * | `/monitor` | `monitor:view` | 总览（服务器卡片 + 告警计数） |
 * | `/monitor/servers/:id` | `monitor:view` | 服务器指标（⚠️ 三标签：Metrics / Network / Traffic） |
 * | `/monitor/containers` | `monitor:view` | 容器监控（实时 cAdvisor；`00-scope` D5） |
 * | `/monitor/applications` | `monitor:view` | 探测项列表 |
 * | `/monitor/applications/:id` | `monitor:view` | 探测详情（记录 + 可用率） |
 * | `/monitor/alerts` | `monitor:view` | 告警（确认 / 静默） |
 * | `/monitor/rules` | `monitor:view` | 规则 |
 *
 * ## ⚠️ 七条路由**共用同一个权限点**（`monitor:view`）
 *
 * 与 M11 同形 —— 本模块的这 7 页都是「看」，读权限**就是一个**。
 * ⚠️ 但**页面内的按钮**各有自己的权限点（探测项是 `monitor:probe:manage`、
 * 规则是 `monitor:rule:manage`、告警动作是 `monitor:alert:handle`），
 * 由 `Can` **逐按钮**判定（`07-ui-pages` §四）。
 *
 * ## ⚠️ 每个页面都要在 `module.ts` 的 `navItems` 里**有入口**
 *
 * 2026-10-12 修掉的真实缺口：此前 4 个子页面**没有任何界面入口**（只能手敲 URL）——
 * 「交付了但不可用」的一族（`MEMORY.md` 2.19），而 e2e 用直接跳转 URL **掩盖**了它。
 * → 加页面时**同时**加一条 `navItems`。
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
import { Suspense, lazy } from "react";
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { AlertsPage } from "./pages/AlertsPage";
import { ContainersPage } from "./pages/ContainersPage";
import { OverviewPage } from "./pages/OverviewPage";
import { ProbeDetailPage } from "./pages/ProbeDetailPage";
import { ProbesPage } from "./pages/ProbesPage";
import { RulesPage } from "./pages/RulesPage";
import { MONITOR_PERMISSIONS } from "./permissions";

/**
 * ⚠️⚠️ `ServerMetricsPage` **懒加载** —— 它拖着 `echarts`（指标曲线，~1 MB）。
 *
 * <p>与 `modules/server/routes.tsx` 的 `ServerDetailPage` 同一手法与同一理由：
 * 静态引入时 echarts 会进**主 chunk**，让**所有**用户为「打开某台服务器的指标页」付首屏代价。
 *
 * <p>⚠️ 页面是**具名导出** ⇒ 必须 `.then(m => ({ default: m.X }))`（`React.lazy` 只认 `default`）。
 * <p>⚠️ `<Suspense>` 包在**元素这一层**，不放 `App.tsx` 的 `<Routes>` 外 ——
 * 放外层会让整个后台外壳（含侧栏）在加载时消失一下。
 * <p>⚠️ **另外 6 页不懒加载**：它们很轻，懒加载只会多一次往返与一个 loading 闪烁。
 */
const ServerMetricsPage = lazy(() =>
  import("./pages/ServerMetricsPage").then((module) => ({ default: module.ServerMetricsPage })),
);

/** 懒加载期间的占位（**只在内容区**，侧栏不动）。 */
const LAZY_FALLBACK = <div className="p-6 text-sm text-muted-foreground">加载中…</div>;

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
          <Suspense fallback={LAZY_FALLBACK}>
            <ServerMetricsPage />
          </Suspense>
        </RequirePermission>
      }
    />
    <Route
      path="/monitor/containers"
      element={
        <RequirePermission permission={MONITOR_PERMISSIONS.VIEW}>
          <ContainersPage />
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

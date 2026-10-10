/**
 * Nexora_Notification 自有路由（模块命名空间 `/system/notifications`）。
 *
 * | 路由 | 权限点 | 页面 |
 * |---|---|---|
 * | `/system/notifications` | `notification:view` | 通知（模板 / 工作流 / Provider 三个 Tab） |
 *
 * ## ⚠️ 只有**一条**路由 —— 因为 §34 只给了**一个**页面
 *
 * 三个 Tab 不是三条路由：Tab 是页面内的分区，改成路由会让
 * 「§34 的页面清单」多出两个它没承诺的条目。
 *
 * ## ⚠️ 收件箱**不在这里**
 *
 * 它是顶栏组件，挂在 `AppLayout` 上 —— 它的路由不存在（也不该存在）。
 *
 * ## ⚠️ 前端守卫只是体验优化
 *
 * **真正的拦截在后端** —— 绕过前端直接调接口同样会被拒（`@RequiresPermission`）。
 */
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { NotificationsPage } from "./pages/NotificationsPage";
import { NOTIFICATION_PERMISSIONS } from "./permissions";

/** 挂在 AppLayout 内的模块路由。 */
export const notificationRoutes = (
  <Route
    path="/system/notifications"
    element={
      <RequirePermission permission={NOTIFICATION_PERMISSIONS.VIEW}>
        <NotificationsPage />
      </RequirePermission>
    }
  />
);

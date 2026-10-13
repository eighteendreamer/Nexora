/**
 * Nexora_Database 自有路由（模块命名空间 `/database/*`）。
 *
 * | 路由 | 权限点 | 页面 |
 * |---|---|---|
 * | `/database` | `database:connection:view` | 连接（列表 + 增改删 + 测试连接） |
 * | `/database/schema` | `database:connection:view` | Schema 浏览（四层懒加载树） |
 * | `/database/query` | `database:query:execute` | SQL 查询（⚠️ 高危能力的主页面） |
 * | `/database/history` | `database:connection:view` | 查询历史 |
 *
 * ## ⚠️ 查询页为什么挂 `execute` 而不是 `view`
 *
 * 该页的**全部功能**都是「选连接 + 执行」——只有 `view` 的人在这里无事可做；
 * 而「看历史」（`view`）与「跑查询」（`execute`）在 `05` §1.4 是同一个读族里的
 * **两个能力**（「能看连接的人本来就能对同一连接执行任意查询」是租户侧的默认授权口径，
 * 但自定义角色可以把两者拆开）。路由挂更严的那个 = 少一个「能打开但按钮全灰」的死页面。
 *
 * ## ⚠️ 每个页面都要在 `module.ts` 的 `navItems` 里**有入口**
 *
 * M12 的教训：「页面存在 ≠ 用户找得到」。⚠️ e2e 必须**点侧栏进入**而不是直接跳 URL。
 *
 * ## 注意：前端守卫只是体验优化
 *
 * **真正的拦截在后端** —— 绕过前端直接调接口同样会被拒。
 */
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { DATABASE_PERMISSIONS } from "./permissions";
import { ConnectionsPage } from "./pages/ConnectionsPage";
import { HistoryPage } from "./pages/HistoryPage";
import { QueryPage } from "./pages/QueryPage";
import { SchemaPage } from "./pages/SchemaPage";

/** 挂在 AppLayout 内的模块路由。 */
export const databaseRoutes = (
  <>
    <Route
      path="/database"
      element={
        <RequirePermission permission={DATABASE_PERMISSIONS.VIEW}>
          <ConnectionsPage />
        </RequirePermission>
      }
    />
    <Route
      path="/database/schema"
      element={
        <RequirePermission permission={DATABASE_PERMISSIONS.VIEW}>
          <SchemaPage />
        </RequirePermission>
      }
    />
    <Route
      path="/database/query"
      element={
        <RequirePermission permission={DATABASE_PERMISSIONS.QUERY_EXECUTE}>
          <QueryPage />
        </RequirePermission>
      }
    />
    <Route
      path="/database/history"
      element={
        <RequirePermission permission={DATABASE_PERMISSIONS.VIEW}>
          <HistoryPage />
        </RequirePermission>
      }
    />
  </>
);

/**
 * Nexora_Server 自有路由（模块命名空间 `/servers/*`）。
 *
 * | 路由 | 权限点 | 页面 |
 * |---|---|---|
 * | `/servers` | `server:view` | 服务器列表（本模块的入口页） |
 * | `/servers/:serverId` | `server:view` | 服务器详情 |
 * | `/servers/:serverId/terminal` | **`server:terminal`** | 在线终端 |
 * | `/servers/:serverId/files` | **`server:file:read`** | 文件管理 |
 *
 * ## ⚠️ 终端与文件页的权限点**不是** `server:view`
 *
 * 它们各自是一个独立的能力：
 * `server:terminal`（§13 明列的三个之一）与 `server:file:read`。
 * 用 `server:view` 守它们会让「只能看服务器列表的人」也能开终端 ——
 * 而那是**权限放大**。
 *
 * ## ⚠️ 没有 `projectTabs` / `projectRoutes`
 *
 * 服务器**不属于任何项目**（§20 无此关联，`00-scope.md` §1.2 明确「不纳入」）。
 * 给项目详情页挂一个「服务器」Tab 会暗示「这个项目有服务器」，而那是**错的**。
 *
 * ## 注意：前端守卫只是体验优化
 *
 * **真正的拦截在后端** —— 绕过前端直接调接口同样会被拒
 * （权限点拦截 + 票据校验）。
 */
import { Suspense, lazy } from "react";
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { ServerFilesPage } from "./pages/ServerFilesPage";
import { ServerListPage } from "./pages/ServerListPage";
import { SERVER_PERMISSIONS } from "./permissions";

/**
 * ⚠️⚠️ 这两页**懒加载** —— 它们各自拖着一个重型库：
 *
 * | 页面 | 拖着的库 | 量级 |
 * |---|---|---|
 * | `ServerDetailPage` | `echarts`（指标曲线） | ~1 MB |
 * | `ServerTerminalPage` | `@xterm/xterm` + `addon-fit` | ~300 KB |
 *
 * 两者**静态引入**时会被打进**主 chunk**（实测产物 **2.24 MB**，
 * `docs/PROGRESS.md` 已登记「未做代码分割」）。而它们只在
 * 「打开某台服务器」与「开终端」时才需要 —— 让**所有**用户为它们付首屏代价是不划算的。
 *
 * ⚠️ 页面是**具名导出**，因此要 `.then(m => ({ default: m.X }))` ——
 * `React.lazy` 只认 `default`。
 *
 * ⚠️ **`<Suspense>` 包在元素这一层，而不是放在 `App.tsx` 的 `<Routes>` 外**：
 * 放外层会让**整个后台外壳（含侧栏）**在加载时消失一下 ——
 * 那是「页面内容在加载」被表现成了「整个应用在加载」。
 *
 * ⚠️ **另外两页不懒加载**：它们很轻，懒加载只会多一次往返与一个 loading 闪烁。
 */
const ServerDetailPage = lazy(() =>
  import("./pages/ServerDetailPage").then((module) => ({ default: module.ServerDetailPage })),
);

const ServerTerminalPage = lazy(() =>
  import("./pages/ServerTerminalPage").then((module) => ({ default: module.ServerTerminalPage })),
);

/** 懒加载期间的占位（**只在内容区**，侧栏不动）。 */
const LAZY_FALLBACK = <div className="p-6 text-sm text-muted-foreground">加载中…</div>;


/** 挂在 AppLayout 内的模块路由。 */
export const serverRoutes = (
  <>
    <Route
      path="/servers"
      element={
        <RequirePermission permission={SERVER_PERMISSIONS.VIEW}>
          <ServerListPage />
        </RequirePermission>
      }
    />
    <Route
      path="/servers/:serverId"
      element={
        <RequirePermission permission={SERVER_PERMISSIONS.VIEW}>
          <Suspense fallback={LAZY_FALLBACK}>
            <ServerDetailPage />
          </Suspense>
        </RequirePermission>
      }
    />
    {/* ⚠️ 终端用 server:terminal，不是 server:view；且它拖着 xterm → 懒加载 */}
    <Route
      path="/servers/:serverId/terminal"
      element={
        <RequirePermission permission={SERVER_PERMISSIONS.TERMINAL}>
          <Suspense fallback={LAZY_FALLBACK}>
            <ServerTerminalPage />
          </Suspense>
        </RequirePermission>
      }
    />
    {/* ⚠️ 文件用 server:file:read，不是 server:view */}
    <Route
      path="/servers/:serverId/files"
      element={
        <RequirePermission permission={SERVER_PERMISSIONS.FILE_READ}>
          <ServerFilesPage />
        </RequirePermission>
      }
    />
  </>
);

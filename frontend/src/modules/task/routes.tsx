/**
 * Nexora_Task 自有路由（模块命名空间 `/tasks/*`）。
 *
 * 对应 `07-ui-pages.md` §3 的五条路由里**属于本模块命名空间的两条**：
 *
 * | 路由 | 权限点 | 页面 |
 * |---|---|---|
 * | `/tasks` | `task:view` | 任务池（本模块的入口页） |
 * | `/tasks/:taskId` | `task:view` | 任务详情（**缺陷详情也用这一条**） |
 *
 * ## 为什么缺陷没有独立的路由前缀
 *
 * `01-module-design.md` §11.3：Issue 是 `task_type` 的派生概念，不是独立资源。
 * 因此**没有** `/issues/:id`，也**没有**独立的「缺陷详情页」——
 * 缺陷就是任务，详情页同一份（决策 D90）。「新建缺陷」也不是独立页面，
 * 而是同一个 `TaskFormDialog` 换一个 `taskType` 默认值（`BUG`）。
 *
 * ## 另外三条路由**不在这里**
 *
 * `/projects/:id/board`、`/projects/:id/issues`、`/projects/:id/tasks/tree`
 * 必须挂在 M06 的 `ProjectLayout` 之下（否则拿不到项目上下文、Tab 导航与归档
 * 横幅），因此它们通过 `module.ts` 的 `projectRoutes` 贡献给 M06 的路由容器，
 * 见 `task-routes.tsx`。
 *
 * ## 静态段与动态段
 *
 * `/tasks` 与 `/tasks/:taskId` 不冲突（前者精确匹配，后者多一段）。
 * 本模块**没有** `/tasks/xxx` 这类静态子路径，因此不存在
 * 「静态段被动态段抢走」的风险。
 *
 * ## 为什么详情路由是 `:taskId` 而不是 `:id`
 *
 * 与 M07 的 `/requirements/:id` 不同，这里刻意用 `:taskId`：本模块的 URL 里
 * 会出现**多个**标识（`api.ts` 的路径参数名就是 `taskId` / `commentId` /
 * `attachmentId` / `workLogId`），用同名参数能让「URL 段 ↔ 契约路径参数」
 * 一一对应，读代码时不用做一次心算翻译。
 *
 * 注意：前端守卫只是体验优化——**真正的拦截在后端**，绕过前端直接调接口同样会被拒。
 */
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { TaskDetailPage } from "./pages/TaskDetailPage";
import { TaskPoolPage } from "./pages/TaskPoolPage";
import { TASK_PERMISSIONS } from "./permissions";

/** 挂在 AppLayout 内的管理路由。 */
export const taskRoutes = (
  <>
    <Route
      path="tasks"
      element={
        <RequirePermission permission={TASK_PERMISSIONS.VIEW}>
          <TaskPoolPage />
        </RequirePermission>
      }
    />
    <Route
      path="tasks/:taskId"
      element={
        <RequirePermission permission={TASK_PERMISSIONS.VIEW}>
          <TaskDetailPage />
        </RequirePermission>
      }
    />
  </>
);

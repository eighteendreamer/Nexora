/**
 * Nexora_TestCase 自有路由（模块命名空间 `/testcases/*` 与 `/test-cases/*`）。
 *
 * | 路由 | 权限点 | 页面 |
 * |---|---|---|
 * | `/testcases` | `testcase:view` | 用例池（本模块的入口页） |
 * | `/test-cases/:testCaseId` | `testcase:view` | 用例详情 |
 * | `/test-projects/:testProjectId` | `testcase:view` | 测试项目详情（套件树 + 用例列表） |
 *
 * ## ⚠️ 两个前缀的命名风格**不一致**，这是契约的既成事实
 *
 * - `/testcases`（列表）——**没有连字符**
 * - `/test-cases/:testCaseId`（详情）——**有连字符**
 *
 * 后端的 `RouteRegistrationTest` 把两种写法都断言了。
 * 前端**不能「统一」它们**——统一会让其中一条 404。
 * 路径常量收在 `lib/testcase-paths.ts`，至少让「不一致」只出现一次。
 *
 * ## 另外两条路由**不在这里**
 *
 * `/projects/:id/testcases` 与 `/test-projects/:id/test-cases`
 * 必须挂在 M06 的 `ProjectLayout` 之下（否则拿不到项目上下文、
 * Tab 导航与归档横幅），因此它们通过 `module.ts` 的 `projectRoutes`
 * 贡献给 M06 的路由容器，见 `testcase-routes.tsx`。
 *
 * ## 为什么详情路由是 `:testCaseId` 而不是 `:id`
 *
 * 本模块的 URL 里会出现**多个**标识（`api.ts` 的路径参数名是
 * `testCaseId` / `testSuiteId` / `attachmentId`），用同名参数能让
 * 「URL 段 ↔ 契约路径参数」一一对应，读代码时不用做一次心算翻译。
 *
 * 注意：前端守卫只是体验优化——**真正的拦截在后端**，
 * 绕过前端直接调接口同样会被拒。
 */
import { Route } from "react-router-dom";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { TestCaseDetailPage } from "./pages/TestCaseDetailPage";
import { TestCasePoolPage } from "./pages/TestCasePoolPage";
import { TestProjectDetailPage } from "./pages/TestProjectDetailPage";
import { TestProjectReportPage } from "./pages/TestProjectReportPage";
import { TestRunDetailPage } from "./pages/TestRunDetailPage";
import { TESTCASE_PERMISSIONS } from "./permissions";

/** 挂在 AppLayout 内的管理路由。 */
export const testcaseRoutes = (
  <>
    <Route
      path="/testcases"
      element={
        <RequirePermission permission={TESTCASE_PERMISSIONS.VIEW}>
          <TestCasePoolPage />
        </RequirePermission>
      }
    />
    <Route
      path="/test-cases/:testCaseId"
      element={
        <RequirePermission permission={TESTCASE_PERMISSIONS.VIEW}>
          <TestCaseDetailPage />
        </RequirePermission>
      }
    />
    {/* 测试项目详情：套件树 + 按套件筛选的用例列表。
        它**不挂在 M06 的项目容器下**——测试项目有自己的上下文
        （套件树、归档状态），与「项目详情页的一个 Tab」是两件事。 */}
    <Route
      path="/test-projects/:testProjectId"
      element={
        <RequirePermission permission={TESTCASE_PERMISSIONS.VIEW}>
          <TestProjectDetailPage />
        </RequirePermission>
      }
    />
    <Route
      path="/test-projects/:testProjectId/report"
      element={
        <RequirePermission permission={TESTCASE_PERMISSIONS.VIEW}>
          <TestProjectReportPage />
        </RequirePermission>
      }
    />
    <Route
      path="/test-runs/:runId"
      element={
        <RequirePermission permission={TESTCASE_PERMISSIONS.VIEW}>
          <TestRunDetailPage />
        </RequirePermission>
      }
    />
  </>
);

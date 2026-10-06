import type { ProjectSubRoute } from "@/app/module-registry";
import { RequirePermission } from "@/app/permissions/RequirePermission";

import { ProjectApplicationListPage } from "./pages/ProjectApplicationListPage";
import { RESOURCE_PERMISSIONS } from "./permissions";

/**
 * M11 贡献的项目详情页子路由（`07-ui-pages` §五）。
 *
 * ## ⚠️⚠️ 为什么 Tab 与路由**必须成对贡献**
 *
 * M06 的 `ProjectTab` 让别的模块能往项目详情页**挂 Tab**，
 * 但 Tab 的落点（子路由）若不一起贡献，用户点 Tab 会 **404** ——
 * 而那是 M06 在决策 D103 里补上 `ProjectSubRoute` 的原因。
 *
 * ## ⚠️ 权限守卫放在 `element` 里（由贡献方自己决定）
 *
 * 容器（`ProjectLayout`）不替本模块做判定 ——
 * 否则会把「权限点与路由一一对应」这一可读性弄丢。
 *
 * ## ⚠️ 放在独立文件（而不是 `module.ts`）是因为它是 **JSX**
 *
 * `module.ts` 是 `.ts`，写 JSX 会直接**编译失败**
 * （`tsc` 报 `'>' expected`，而那看起来像语法错，其实是扩展名不对）。
 * 与 M07 的 `requirement-routes.tsx` 同一处理。
 */
export const RESOURCE_PROJECT_ROUTES: ProjectSubRoute[] = [
  {
    path: "applications",
    element: (
      <RequirePermission permission={RESOURCE_PERMISSIONS.VIEW}>
        <ProjectApplicationListPage />
      </RequirePermission>
    ),
  },
];

import type { ProjectTab } from "@/app/module-registry";

import { REQUIREMENT_PERMISSIONS } from "./permissions";

/**
 * M07 贡献的项目内 Tab。
 *
 * 由 `ProjectLayout` 通过 `REGISTERED_MODULES.flatMap(m => m.projectTabs ?? [])`
 * 收集后渲染——**与 M06 的 `PROJECT_TABS` 同源**（`07-ui-pages.md` §2.4）。
 *
 * **`order: 20` 不是本模块自选的**：M06 的 `project-tabs.ts` 的注释明确
 * 「给 M07 的 `requirements`(20) 与 M08 的 `board`(5) / `issues`(25) 留位——
 * 它们交付时**不需要改本文件**」。因此 M07 只填预留值，不改 M06 的任何文件。
 *
 * **不写 `requiresModule`**：那个字段用于「Tab 依赖的模块 ≠ 提供 Tab 的模块」
 * （例如 M08 的看板 Tab 依赖 `project`）。需求 Tab 依赖的正是提供它的
 * `requirement` 模块，而 `resolveProjectTabs` 已按**提供方模块**的启停过滤它，
 * 再写一次是冗余的（写错还会静默失效）。
 *
 * | Tab | 权限点 | 说明 |
 * |---|---|---|
 * | 需求 | `requirement:view` | 写操作各自再判（`requirement:create` / `update` / ...） |
 */
export const REQUIREMENT_TABS: ProjectTab[] = [
  {
    path: "requirements",
    label: "需求",
    permission: REQUIREMENT_PERMISSIONS.VIEW,
    order: 20,
  },
];

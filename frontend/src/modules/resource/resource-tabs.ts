import type { ProjectTab } from "@/app/module-registry";

import { RESOURCE_PERMISSIONS } from "./permissions";

/**
 * M11 贡献的项目内 Tab（`07-ui-pages` §五）。
 *
 * 由 `ProjectLayout` 通过 `REGISTERED_MODULES.flatMap(m => m.projectTabs ?? [])`
 * 收集后渲染 —— **与 M06 的 `PROJECT_TABS` 同源**。
 *
 * ## ⚠️ 为什么 M11 **有**这个 Tab 而 M10 没有
 *
 * **资源（应用）可以归属于项目**（`ResourceApplication.projectId`），
 * 而**服务器不属于任何项目**（M10 的 `00-scope` §1.2 明确「不纳入」）。
 * 在项目详情页挂一个「应用」Tab 是**对的**（那个项目确实有应用）；
 * 挂一个「服务器」Tab 是**错的**。
 *
 * ## ⚠️ `order: 35` 是**避开已占用取值**的结果
 *
 * M06–M09 已占用：`5`（board）/ `10`（overview）/ `20`（requirements）/
 * `25`（issues）/ `30`（cycles）/ `40`（milestones）/ `60`（members）/
 * `70`（views）/ `90`（settings）。
 *
 * ⚠️ 取 `35` 是**插在 30 与 40 之间**的整数 —— 而**不是**按「30 之后就是 31」推的：
 * 撞序**不报错**，只表现为「两个 Tab 的顺序不确定」，
 * 而那种缺陷只在特定模块组合下才看得出来（与 M09 的 `order` 推错同源）。
 *
 * ## ⚠️ 不写 `requiresModule`
 *
 * 那个字段用于「Tab 依赖的模块 ≠ 提供 Tab 的模块」。
 * 本 Tab 依赖的正是提供它的 `resource` 模块，
 * 而 `resolveProjectTabs` 已按**提供方模块**的启停过滤它 —— 再写一次是冗余的。
 *
 * | Tab | 权限点 | 说明 |
 * |---|---|---|
 * | 应用 | `resource:view` | 关联操作各自再判（`resource:link`） |
 */
export const RESOURCE_TABS: ProjectTab[] = [
  {
    path: "applications",
    label: "应用",
    permission: RESOURCE_PERMISSIONS.VIEW,
    order: 35,
  },
];

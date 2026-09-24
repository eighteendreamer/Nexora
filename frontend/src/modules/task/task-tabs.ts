import type { ProjectTab } from "@/app/module-registry";

import { TASK_PERMISSIONS } from "./permissions";

/**
 * M08 贡献的项目内 Tab（**2 个**）。
 *
 * 由 M06 的 `ProjectLayout` 通过
 * `REGISTERED_MODULES.flatMap(m => m.projectTabs ?? [])` 收集后渲染
 * ——与 M07 的 `REQUIREMENT_TABS` 同源（`07-ui-pages.md` §2.3）。
 *
 * ## `order` 用的是 M06 预留的值，**不是本模块自选的**
 *
 * M06 的 `project/project-tabs.ts` 注释原文：「给 M07 的 `requirements`(20) 与
 * **M08 的 `board`(5) / `issues`(25)** 留位——它们交付时**不需要改本文件**」。
 * 因此 M08 **不改 M06 的任何文件**（与 M07 交付时同一处理）。
 *
 * ## 为什么 M08 有**两个**项目内 Tab（M07 只有一个）
 *
 * 这不是 M08 自作主张：M06 交付时就规划了「任务看板」与「缺陷列表」是两个入口。
 * 二者回答的是两个不同的问题：
 *
 * | Tab | 路由 | 回答的问题 |
 * |---|---|---|
 * | 看板 | `/projects/:id/board` | 「这个项目现在**在做什么**」——全部类型按状态分列 |
 * | 缺陷 | `/projects/:id/issues` | 「这个项目**出了什么问题**」——四类 Issue 按表格展示 |
 *
 * ## 不写 `requiresModule`
 *
 * 那个字段用于「Tab 依赖的模块 ≠ 提供 Tab 的模块」。本模块的两个 Tab 依赖的正是
 * 提供它们的 `task` 模块，而 `resolveProjectTabs` 已按**提供方模块**的启停过滤，
 * 再写一次是冗余的（写错还会静默失效）。
 *
 * ## 只用**一个**权限点
 *
 * `Can` 的 props 只有 `permission: string`（`07-ui-pages.md` §7.4 已查证），
 * **不能表达「或」**。因此两个 Tab 都只用 `task:view`——写操作各自在页面里再判。
 *
 * ## 任务树**不是** Tab
 *
 * `/projects/:id/tasks/tree` 是「看板 / 缺陷」页头部的一个视图切换入口
 * （与 M07 的「树视图」同一做法）：Tab 位是有限的，而树只是同一个列表的
 * 另一种呈现方式，给它一个 Tab 会让「看板 / 缺陷 / 树」看起来是三个平行的东西。
 */
export const TASK_TABS: ProjectTab[] = [
  {
    path: "board",
    label: "看板",
    permission: TASK_PERMISSIONS.VIEW,
    order: 5,
  },
  {
    path: "issues",
    label: "缺陷",
    permission: TASK_PERMISSIONS.VIEW,
    order: 25,
  },
];

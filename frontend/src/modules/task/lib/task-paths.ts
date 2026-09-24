/**
 * 本模块的路由路径构造器。
 *
 * ## 为什么单独一个文件
 *
 * 路径字符串被**很多**地方用到：列表行跳详情、看板卡片跳详情、树行跳详情、
 * 面包屑跳祖先、子任务区块跳子项、「按项目筛选」跳项目内看板……
 * 若各写各的字面量，改一次路由（例如把 `/tasks/:taskId` 换成 `/tasks/:id`）
 * 就会漏掉几处，而漏掉的那几处**不会编译报错**，只会在用户点击时 404。
 *
 * 集中在这里之后，`routes.tsx` / `task-routes.tsx` 里的路由声明与这里的构造器
 * 是同一份约定的两个视图。两者仍然可能漂移（路由表是字符串，没有类型能强制
 * 它们一致），因此**新增路由时两处都要改**——这一点写在这里，而不是靠记忆。
 *
 * ⚠️ **路径参数名必须是 `taskId`**：后端 `@PathVariable long taskId`。
 * 前端路由的 `:taskId` 与 `api.ts` 的 URL 拼接都用同一个名字（契约 §8 对齐点 12）。
 */

/** 任务池（跨项目，本模块的入口页）。 */
export const TASK_POOL_PATH = "/tasks";

/** 任务详情。 */
export function taskDetailPath(taskId: number): string {
  return `/tasks/${taskId}`;
}

/** 项目内看板（M06 的 `project-tabs.ts` 已为它预留 order = 5）。 */
export function projectTaskBoardPath(projectId: number): string {
  return `/projects/${projectId}/board`;
}

/** 项目内缺陷列表（M06 预留 order = 25）。 */
export function projectIssueListPath(projectId: number): string {
  return `/projects/${projectId}/issues`;
}

/** 项目内任务树。 */
export function projectTaskTreePath(projectId: number): string {
  return `/projects/${projectId}/tasks/tree`;
}

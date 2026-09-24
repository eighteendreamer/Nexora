/**
 * 任务树 TanStack Query 封装。
 *
 * **树不能分页**（决策 D53）：分页会切断父子关系。因此本 hook 没有分页参数，
 * 只有 `rootTaskId`（取子树）与 `maxDepth`（限制展开深度）。
 *
 * 展开 / 折叠是**纯前端状态**：整棵树已经在一次请求里返回，折叠时**不重新请求**
 * ——那会让「折叠」这个纯视觉动作变成一次网络往返，且展开后会看到与折叠前
 * 不同的数据（可能有人刚改了状态）。
 *
 * ## 为什么用 `getEnvelope`
 *
 * `GET /projects/{id}/tasks/tree` 在**节点数超过阈值**时会降级为「只返回顶层」
 * 并追加一条 `degradations`，在 M06 不可用时也会带降级记录。
 * 因此必须把降级记录交回页面——否则用户会以为「这个项目只有几个任务」。
 */
import { useQuery } from "@tanstack/react-query";

import { taskApi } from "../api";
import type { TaskTreeParams } from "../types";

import { taskKeys } from "./use-tasks";

/**
 * 项目任务树。
 *
 * @param projectId 项目标识
 * @param params    子树根、类型筛选与最大深度
 * @param enabled   是否发请求（默认 `true`；项目 id 非法时不发）
 */
export function useTaskTree(projectId: number, params: TaskTreeParams = {}, enabled = true) {
  return useQuery({
    queryKey: taskKeys.tree(projectId, params.rootTaskId, params.taskType, params.maxDepth),
    queryFn: () => taskApi.projectTree(projectId, params),
    enabled: enabled && Number.isFinite(projectId) && projectId > 0,
  });
}

/**
 * 看板 TanStack Query 封装。
 *
 * ## 后端返回的是**扁平列表**，不是「列」
 *
 * 决策 D52：后端不做「列」——那会引入「看板配置」这个新概念（列有哪些、顺序、
 * WIP 上限），而 `00-scope` §18 没有它。列由前端常量
 * （`TASK_BOARD_COLUMNS`）给出，分组由 `groupBoardTasks` 做。
 *
 * ## `pageSize` 固定 100（决策 D93）
 *
 * 看板的语义是「一次看全」，因此**不分页**——分页会让用户误以为
 * 「看板上就这么多」。超过 100 时界面显示「仅显示前 100 条」提示，
 * 而不是静默截断。
 *
 * ## 为什么用 `getEnvelope`
 *
 * `GET /projects/{id}/tasks/board` 在 M06 不可用时（迭代信息拿不到）
 * **降级为 `cycle: null` + `degradations`**，因此必须把降级记录交回页面。
 */
import { useQuery } from "@tanstack/react-query";

import { taskApi } from "../api";
import { TASK_BOARD_PAGE_SIZE, type TaskBoardParams } from "../types";

import { taskKeys } from "./use-tasks";

/**
 * 看板数据。
 *
 * @param projectId 项目标识（非法值时不发请求）
 * @param params    迭代 / 负责人筛选（分页固定第一页 + `pageSize = 100`）
 * @param enabled   是否发请求（默认 `true`）
 */
export function useTaskBoard(projectId: number, params: TaskBoardParams = {}, enabled = true) {
  const normalized: TaskBoardParams = {
    cycleId: params.cycleId,
    assigneeEmployeeId: params.assigneeEmployeeId,
    page: 1,
    pageSize: TASK_BOARD_PAGE_SIZE,
  };

  return useQuery({
    queryKey: taskKeys.board(projectId, normalized),
    queryFn: () => taskApi.board(projectId, normalized),
    enabled: enabled && Number.isFinite(projectId) && projectId > 0,
  });
}

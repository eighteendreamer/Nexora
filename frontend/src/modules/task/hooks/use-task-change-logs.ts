/**
 * 任务变更记录的 TanStack Query 封装。
 *
 * **没有按 `changeType` 筛选的能力**：后端参数存在但**非空即 400**
 * （仓储接口没有该维度，而在内存里过滤一页会让 `total` 与条目数不一致）。
 * 因此分类分组在**前端**做，且界面必须写清「分组只针对本页」——
 * 否则用户会以为「这条任务只有字段变更」。
 *
 * 变更记录**只读**，因此本文件没有 mutation。这与 M05 的审计日志同一性质：
 * 「谁在什么时候把什么改成了什么」是事实记录，不允许通过界面修改或删除。
 */
import { useQuery } from "@tanstack/react-query";

import { taskApi } from "../api";
import type { TaskChangeLogParams } from "../types";

import { taskKeys } from "./use-tasks";

/**
 * 变更记录分页。
 *
 * `enabled` 由调用方控制（只在「变更记录」标签激活时请求）。
 *
 * @param taskId  任务标识
 * @param params  分页参数（**没有 `changeType`**）
 * @param enabled 是否发请求
 */
export function useTaskChangeLogs(taskId: number, params: TaskChangeLogParams, enabled = true) {
  return useQuery({
    queryKey: taskKeys.changeLogs(taskId, params.page, params.pageSize),
    queryFn: () => taskApi.changeLogs(taskId, params),
    enabled: enabled && Number.isFinite(taskId) && taskId > 0,
  });
}

/**
 * 任务工时的 TanStack Query 封装（列表 / 登记 / 修改 / 删除）。
 *
 * ## 为什么一个权限点管增删改
 *
 * `05-permission-matrix.md` §3.2（决策 D66）：「工时明细是一个整体概念，
 * 『能记不能改』的配置没有实际场景」。因此后端三个写端点共用
 * `task:worklog`，前端也照这个边界组织。
 *
 * ## `totalHours` 由后端算
 *
 * `TaskWorkLogListResponse` 带 `totalHours`（**全量合计，不是本页合计**），
 * 界面**不自己求和**（`07-ui-pages.md` §8 对齐点 7）——自己求和会在分页时
 * 算出一个「本页合计」而用户以为是「总计」。
 *
 * ## 删除是**高危**动作
 *
 * 工时是 M13 报表的输入，删掉**不可追溯**，因此 `confirmed: true` 由本 hook
 * 带上（界面必须已经弹过确认框）。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { taskApi } from "../api";
import type { AddTaskWorkLogPayload, TaskPageParams, UpdateTaskWorkLogPayload } from "../types";

import { invalidateTaskViewsAndDetail, taskKeys } from "./use-tasks";

/**
 * 工时列表。
 *
 * `enabled` 由调用方控制（只在「工时」标签激活时请求）。
 */
export function useTaskWorkLogs(taskId: number, params: TaskPageParams, enabled = true) {
  return useQuery({
    queryKey: taskKeys.workLogs(taskId, params.page, params.pageSize),
    queryFn: () => taskApi.workLogs(taskId, params),
    enabled: enabled && Number.isFinite(taskId) && taskId > 0,
  });
}

/**
 * 登记工时（201）。
 *
 * 日期不能是未来，否则 400 `TASK_WORK_LOG_DATE_IN_FUTURE`；
 * 界面用 `max` 属性提前拦住（体验），后端仍是权威（契约）。
 */
export function useAddTaskWorkLog(taskId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: AddTaskWorkLogPayload) => taskApi.addWorkLog(taskId, payload),
    onSuccess: () => {
      // 失效该任务下的**全部**工时页（不同 page/pageSize 组合），
      // 因为 `total` 与 `totalHours` 都变了。
      void queryClient.invalidateQueries({ queryKey: taskKeys.workLogRoot(taskId) });
      // 详情里的 `actualHours` 是派生值，也变了。
      invalidateTaskViewsAndDetail(queryClient, taskId);
    },
  });
}

/** 修改工时（`version` 必填，乐观锁）。 */
export function useUpdateTaskWorkLog(taskId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (vars: { workLogId: number; payload: UpdateTaskWorkLogPayload }) =>
      taskApi.updateWorkLog(taskId, vars.workLogId, vars.payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: taskKeys.workLogRoot(taskId) });
      invalidateTaskViewsAndDetail(queryClient, taskId);
    },
  });
}

/** 删除工时（**高危**：`confirmed: true` 由本 hook 带上）。 */
export function useDeleteTaskWorkLog(taskId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (workLogId: number) =>
      taskApi.deleteWorkLog(taskId, workLogId, { confirmed: true }),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: taskKeys.workLogRoot(taskId) });
      invalidateTaskViewsAndDetail(queryClient, taskId);
    },
  });
}

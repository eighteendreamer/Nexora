/**
 * 任务的四类「非流转」写操作：更新基本信息 / 变更类型 / 分配负责人 / 移动层级。
 *
 * ## 四个操作放在一个文件、但**四个独立的 mutation**
 *
 * 与流转不同，这四个操作的入参形态差异很大（更新是 `PATCH` 的字段集合、
 * 改类型与移动需要 `confirmed`、分配需要可空的负责人），合并成一个判别联合
 * 只会让每个调用点都要读一遍 `switch`。而它们**不会同时进行**
 * （界面上的入口是四个不同的按钮 / 对话框），因此不需要「一个 `isPending`」。
 *
 * ## 缓存更新策略（按响应能力分两类）
 *
 * | 操作 | 响应 | 策略 |
 * |---|---|---|
 * | 更新基本信息 / 变更类型 / 分配负责人 | **完整详情**（`TaskDetailResponse`） | **原地写入缓存**（`setQueryData`），界面立刻更新，不再往返 |
 * | 移动层级 | `TaskMoveResult`（`taskId` / `parentId` / `path` / `depth` / `affectedCount`） | 失效「列表 + 看板 + 树 + 详情」——移动会**批量改后代的路径**，前端拿不到那些后代，必须重新拉 |
 *
 * ## 三个高危动作的 `confirmed`
 *
 * `changeType` / `move` 需要 `confirmed: true`；`assign` 与 `update` 不需要。
 * 漏传会让后端返回 428 `CONFIRMATION_REQUIRED`（Core 的
 * `CommandSupport.requireConfirmed` 统一实现，各模块不得自建）。
 * 因此这里**由 hook 硬编码 `confirmed: true`**，而不是让调用方传——
 * 「界面已经弹过确认框」是调用方的事实，而「请求必须带 confirmed」是本 hook
 * 的责任。让调用方传会让「某个调用点忘记传」变成一个 428 而不是编译错误。
 */
import { useMutation, useQueryClient } from "@tanstack/react-query";

import type { ApiEnvelope } from "@/lib/api-client";

import { taskApi } from "../api";
import type { AssignTaskPayload, TaskDetail, UpdateTaskPayload } from "../types";

import { invalidateTaskViewsAndDetail, taskKeys } from "./use-tasks";

/** 把「完整详情」的响应原地写入信封缓存（保留已有 degradations 与 traceId）。 */
function useWriteDetailToCache(taskId: number) {
  const queryClient = useQueryClient();
  return (detail: TaskDetail) => {
    queryClient.setQueryData<ApiEnvelope<TaskDetail>>(taskKeys.detail(taskId), (previous) => ({
      data: detail,
      degradations: previous?.degradations ?? [],
      traceId: previous?.traceId ?? "",
    }));
    // 列表里的标题 / 状态 / 更新时间可能变了，必须失效。
    void queryClient.invalidateQueries({ queryKey: taskKeys.lists() });
    void queryClient.invalidateQueries({ queryKey: taskKeys.boards() });
    void queryClient.invalidateQueries({ queryKey: taskKeys.trees() });
  };
}

/**
 * 更新任务基本信息（`PATCH` 语义）。
 *
 * ⚠️ 后端把「非 `null` 即视为要改」，**没有 `clearXxx` 标志**——
 * 请求体由 `buildUpdatePayload` 组装，它只发非空值。
 * 因此界面**无法清空**优先级 / 截止日期 / 预估工时 / 迭代
 * （见 `lib/task-format.ts` 的 `buildUpdatePayload` 说明）。
 */
export function useUpdateTask(taskId: number) {
  const write = useWriteDetailToCache(taskId);
  return useMutation({
    mutationFn: (payload: UpdateTaskPayload) => taskApi.update(taskId, payload),
    onSuccess: write,
  });
}

/**
 * 变更任务类型（**高危**）。
 *
 * 类型变更会改变**可达状态集合**（`VERIFIED` 对非 Bug 不可达），
 * 因此它需要二次确认；`confirmed` 由本 hook 带上。
 *
 * `version` 由调用方从详情里取（**必须**）——它不是本 hook 的参数默认值，
 * 因为「用一个过期的版本号」只会得到一个 409，而那是纯粹的往返浪费。
 * 做成必传参数能让调用点在编译期就想清楚「版本从哪来」。
 */
export function useChangeTaskType(taskId: number, version: number) {
  const write = useWriteDetailToCache(taskId);
  return useMutation({
    mutationFn: (taskType: string) =>
      taskApi.changeType(taskId, { version, taskType, confirmed: true }),
    onSuccess: write,
  });
}

/**
 * 分配 / 变更 / 取消负责人。
 *
 * `assigneeEmployeeId = null` 表示**取消负责人**（后端接受可空值）。
 * 负责人必须是项目成员，否则 409 `TASK_ASSIGNEE_NOT_PROJECT_MEMBER`。
 */
export function useAssignTask(taskId: number, version: number) {
  const write = useWriteDetailToCache(taskId);
  return useMutation({
    mutationFn: (assigneeEmployeeId: number | null) =>
      taskApi.assign(taskId, { version, assigneeEmployeeId } satisfies AssignTaskPayload),
    onSuccess: write,
  });
}

/**
 * 移动任务（改父，**高危**）。
 *
 * 它是唯一会「一次改动影响多行」的操作：会**批量改后代的物化路径**。
 * 因此：
 *
 * 1. `confirmed` 由本 hook 带上（界面必须已经弹过确认框）；
 * 2. 成功后**失效详情**（而不是原地合并）——`TaskMoveResult` 里没有
 *    `allowedActions` / `version`，无法重建详情；且后代的变化前端看不到。
 *
 * 响应里的 `affectedCount` 由调用方拿去显示「连带改动了 N 个后代」，
 * 因此这里把它透传出去（`onSuccess` 的第二个参数）。
 */
export function useMoveTask(taskId: number, version: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (parentId: number | null) =>
      taskApi.move(taskId, { version, parentId, confirmed: true }),
    onSuccess: () => {
      invalidateTaskViewsAndDetail(queryClient, taskId);
    },
  });
}

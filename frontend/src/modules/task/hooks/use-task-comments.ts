/**
 * 任务评论的 TanStack Query 封装（列表 / 添加 / 删除）。
 *
 * ## 分页语义（与契约的差异已如实记录）
 *
 * 响应是 `TaskCommentListResponse`（**`{items, total}`，不是 `PageResult`**），
 * `total` 是**未删除评论总数**，且回复是**内联**在顶层评论里的。
 * 后端在分页**之后**才内联回复，因此同一条顶层评论的回复**可能落在下一页**。
 *
 * 前端**不掩盖**这一点：评论面板底部常驻说明
 * （`TASK_COMMENT_PAGINATION_NOTE`），并且**不做「乐观地往当前页插一条」**
 * ——插入会让「当前页条数」与「后端分页」错位，翻页后出现重复或遗漏。
 * 添加成功后失效评论缓存，重新拉当前页。
 *
 * ## 为什么删除后也重新拉，而不是从列表里抹掉
 *
 * 评论是**软删除**（`deletedAt` 非空，行还在），列表里会以「该评论已删除」占位。
 * 本地抹掉会与后端结果不一致（刷新后又出现了），而「刷新后评论复活」
 * 是一个看起来像 Bug 的现象。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { taskApi } from "../api";
import type { AddTaskCommentPayload, TaskPageParams } from "../types";

import { taskKeys } from "./use-tasks";

/**
 * 评论列表。
 *
 * `enabled` 由调用方控制：评论只在「评论」标签激活时才需要，
 * 详情页一进来就发请求会让打开详情变慢（而多数用户先看的是描述）。
 */
export function useTaskComments(taskId: number, params: TaskPageParams, enabled = true) {
  return useQuery({
    queryKey: taskKeys.comments(taskId, params.page, params.pageSize),
    queryFn: () => taskApi.comments(taskId, params),
    enabled: enabled && Number.isFinite(taskId) && taskId > 0,
  });
}

/** 添加评论（顶层或一级回复）。 */
export function useAddTaskComment(taskId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: AddTaskCommentPayload) => taskApi.addComment(taskId, payload),
    onSuccess: () => {
      // 失效该任务下的**全部**评论页（不同 page/pageSize 组合），
      // 因为 `total` 变了，任何已缓存页的分页条都不再准确。
      void queryClient.invalidateQueries({ queryKey: taskKeys.commentRoot(taskId) });
      // 详情里的 `commentCount` 也变了。
      void queryClient.invalidateQueries({ queryKey: taskKeys.detail(taskId) });
      void queryClient.invalidateQueries({ queryKey: taskKeys.lists() });
    },
  });
}

/**
 * 删除评论（软删除）。
 *
 * **不需要二次确认**（`05-permission-matrix.md` §9.1 的第 4 条）：软删除可追溯
 * （`deletedAt` 保留），因此它不在六个高危动作里。界面在行内给一次
 * 「确认删除」即可（避免误点），但不需要输入理由或勾选确认框。
 */
export function useDeleteTaskComment(taskId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (commentId: number) => taskApi.deleteComment(taskId, commentId),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: taskKeys.commentRoot(taskId) });
      void queryClient.invalidateQueries({ queryKey: taskKeys.detail(taskId) });
      void queryClient.invalidateQueries({ queryKey: taskKeys.lists() });
    },
  });
}

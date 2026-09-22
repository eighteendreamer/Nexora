/**
 * 需求评论的 TanStack Query 封装（列表 / 添加 / 删除）。
 *
 * ## 分页语义与契约不一致（已如实记录）
 *
 * 契约 §6.1 要求「分页单位是顶层评论，`total` 是顶层评论数」，但后端实现是
 * **按全部未删除评论分页**，`total` 也是未删除评论总数。后果：
 *
 * - 同一条顶层评论的回复**可能落在下一页**（后端把回复内联进它所属的顶层评论，
 *   而分页发生在内联**之前**）；
 * - `total` 不是用户看到的条数。
 *
 * 前端**不掩盖**这一点：评论面板底部常驻说明
 * （`REQUIREMENT_COMMENT_PAGINATION_NOTE`），并且**不做「乐观地往当前页插一条」**
 * ——插入会让「当前页条数」与「后端分页」错位，翻页后出现重复或遗漏。
 * 添加成功后失效评论缓存，重新拉当前页。
 *
 * ## 为什么删除后也重新拉，而不是从列表里抹掉
 *
 * 评论是**软删除**（`deleted = true`，行还在），列表里会以「该评论已删除」占位。
 * 本地抹掉会与后端结果不一致（刷新后又出现了），而「刷新后评论复活」
 * 是一个看起来像 Bug 的现象。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { requirementApi } from "../api";
import type { AddCommentPayload, RequirementCommentParams } from "../types";

import { requirementKeys } from "./use-requirements";

/**
 * 评论列表。
 *
 * `enabled` 由调用方控制：评论只在「评论」标签激活时才需要，
 * 详情页一进来就发请求会让打开详情变慢（而多数用户先看的是描述）。
 */
export function useRequirementComments(
  requirementId: number,
  params: RequirementCommentParams,
  enabled = true,
) {
  return useQuery({
    queryKey: requirementKeys.comments(requirementId, params.page, params.pageSize),
    queryFn: () => requirementApi.comments(requirementId, params),
    enabled: enabled && Number.isFinite(requirementId) && requirementId > 0,
  });
}

/** 添加评论（顶层或一级回复）。 */
export function useAddRequirementComment(requirementId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: AddCommentPayload) => requirementApi.addComment(requirementId, payload),
    onSuccess: () => {
      // 失效该需求下的**全部**评论页（不同 page/pageSize 组合），
      // 因为 `total` 变了，任何已缓存页的分页条都不再准确。
      void queryClient.invalidateQueries({
        queryKey: requirementKeys.commentRoot(requirementId),
      });
      // 列表里的 `commentCount` 也变了。
      void queryClient.invalidateQueries({ queryKey: requirementKeys.lists() });
      void queryClient.invalidateQueries({
        queryKey: requirementKeys.detail(requirementId),
      });
    },
  });
}

/** 删除评论（软删除，**破坏性操作**，调用方必须做二次确认）。 */
export function useDeleteRequirementComment(requirementId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (commentId: number) => requirementApi.deleteComment(requirementId, commentId),
    onSuccess: () => {
      void queryClient.invalidateQueries({
        queryKey: requirementKeys.commentRoot(requirementId),
      });
      void queryClient.invalidateQueries({ queryKey: requirementKeys.lists() });
      void queryClient.invalidateQueries({
        queryKey: requirementKeys.detail(requirementId),
      });
    },
  });
}

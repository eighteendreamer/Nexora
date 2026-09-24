/**
 * 任务的关联管理（**关联需求 + 标签**，共用 `task:link:manage` 一个权限点）。
 *
 * ## 为什么两组关联在同一个文件、同一个权限点
 *
 * `05-permission-matrix.md` §3.2（决策 D65）：「它们都是『挂/摘』语义，
 * 且**权限人群相同**（都是『整理任务的人』）。分成两个点会让角色配置多一倍
 * 的勾选项，而实际没人会只给一个」。
 *
 * 因此后端是**一个** `@RequiresPermission("task:link:manage")` 覆盖四个端点
 * （GET/PUT requirements、GET/PUT labels），前端也照这个边界组织。
 *
 * ## 两组的读写策略不同
 *
 * | 组 | 读 | 写 |
 * |---|---|---|
 * | 关联需求 | **详情响应已内联**（`TaskDetail.requirements`），独立接口只在**编辑**时用来拿「当前选中的集合」 | 整体替换，响应含 `added` / `removed` |
 * | 标签 | 同上（`TaskDetail.labels`，含 `deleted: true` 的已删除标签） | 同上 |
 *
 * ## 整体替换而不是增量
 *
 * `PUT .../requirements` 与 `PUT .../labels` 都会**清空未出现的 id**
 * （`ReplaceTaskRequirementsRequest` / `ReplaceTaskLabelsRequest`）。
 * 因此提交前必须把**当前选中的全部 id** 都带上——只带改动的那一个
 * 会让其它关联被悄悄解除，而用户以为自己只加了一个。
 *
 * ## 为什么写操作失效详情
 *
 * 响应的 `TaskLinkReplaceResult` 只有 `taskId` / `version` / `ids` / `added` /
 * `removed`——它**不含**标签或需求的详情（名称 / 颜色 / 状态），
 * 因此无法原地重建详情，必须重新拉一次。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { taskApi } from "../api";

import { invalidateTaskViewsAndDetail, taskKeys } from "./use-tasks";

/**
 * 关联需求列表（独立接口）。
 *
 * **详情页默认不调它**——`TaskDetail.requirements` 已经内联了同样的数据。
 * 本 hook 只在**编辑关联**时用来拿「当前选中的集合」。
 */
export function useTaskRequirements(taskId: number, enabled = false) {
  return useQuery({
    queryKey: taskKeys.requirements(taskId),
    queryFn: () => taskApi.requirements(taskId),
    enabled: enabled && Number.isFinite(taskId) && taskId > 0,
  });
}

/** 整体替换关联需求（**不是增量**）。 */
export function useReplaceTaskRequirements(taskId: number, version: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (requirementIds: number[]) =>
      taskApi.replaceRequirements(taskId, { version, requirementIds }),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: taskKeys.requirements(taskId) });
      invalidateTaskViewsAndDetail(queryClient, taskId);
    },
  });
}

/**
 * 标签列表（独立接口）。
 *
 * **含 `deleted: true` 的已删除标签定义**（M06 删标签时不检查 M08 的引用，
 * 依赖方向禁止 M06 读 M08 的数据）——界面必须显示「标签已删除」而不是丢弃
 * （`07-ui-pages.md` §8 对齐点 9）。
 */
export function useTaskLabels(taskId: number, enabled = false) {
  return useQuery({
    queryKey: taskKeys.labels(taskId),
    queryFn: () => taskApi.labels(taskId),
    enabled: enabled && Number.isFinite(taskId) && taskId > 0,
  });
}

/** 整体替换标签（**不是增量**）。 */
export function useReplaceTaskLabels(taskId: number, version: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (labelIds: number[]) => taskApi.replaceLabels(taskId, { version, labelIds }),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: taskKeys.labels(taskId) });
      invalidateTaskViewsAndDetail(queryClient, taskId);
    },
  });
}

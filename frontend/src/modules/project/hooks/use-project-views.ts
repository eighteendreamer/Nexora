/**
 * 视图（保存的筛选配置）相关 TanStack Query 封装。
 *
 * **M06 不渲染视图的内容**：视图是「保存的筛选配置」，它的内容（任务列表 / 看板）
 * 由 M08 渲染。M06 只提供 CRUD 与配置——这一点必须写在页面上，
 * 否则用户会以为「视图打不开是坏了」。
 *
 * 写权限**不遵循「≥ MEMBER」这条通则**（契约 §6.2）：
 * `ownerId` 本人**或**项目 `OWNER`。因此按钮的显隐除了权限点还要判归属，
 * 这个判断在页面里做（需要 `ownerId` 与当前用户标识，属于运行时数据）。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { projectApi } from "../api";
import type { SaveViewPayload } from "../types";

export const viewKeys = {
  all: ["project", "view"] as const,
  lists: (projectId: number) => [...viewKeys.all, "list", projectId] as const,
  list: (projectId: number) => [...viewKeys.lists(projectId)] as const,
};

/**
 * 视图列表。
 *
 * **列表里可能包含别人的私有视图**：项目 `OWNER` 会看到成员创建的所有视图
 * （契约 §6.2）。因此界面不能假设「列表里的都是我的」，归属要显式展示。
 */
export function useViewList(projectId: number) {
  return useQuery({
    queryKey: viewKeys.list(projectId),
    queryFn: () => projectApi.views(projectId),
    enabled: Number.isFinite(projectId) && projectId > 0,
  });
}

function useInvalidateViews(projectId: number) {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: viewKeys.lists(projectId) });
  };
}

/** 新建视图（归属为当前用户，`ownerId` 不可转移）。 */
export function useCreateView(projectId: number) {
  const invalidate = useInvalidateViews(projectId);
  return useMutation({
    mutationFn: (payload: SaveViewPayload) => projectApi.createView(projectId, payload),
    onSuccess: invalidate,
  });
}

/** 修改视图（`ownerId` 本人或项目 `OWNER`）。 */
export function useUpdateView(projectId: number) {
  const invalidate = useInvalidateViews(projectId);
  return useMutation({
    mutationFn: (vars: { viewId: number; payload: SaveViewPayload }) =>
      projectApi.updateView(projectId, vars.viewId, vars.payload),
    onSuccess: invalidate,
  });
}

/** 删除视图（需二次确认）。 */
export function useDeleteView(projectId: number) {
  const invalidate = useInvalidateViews(projectId);
  return useMutation({
    mutationFn: (viewId: number) => projectApi.deleteView(projectId, viewId),
    onSuccess: invalidate,
  });
}

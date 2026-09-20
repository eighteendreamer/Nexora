/**
 * 里程碑相关 TanStack Query 封装。
 *
 * 里程碑列表返回数组而不是分页（与迭代同理：数量天然有限）。
 *
 * `complete` / `reopen` **允许来回切换**（`02-domain-model.md` §5 不变式 2）：
 * 里程碑不是终态机——「误标完成」是常见操作，禁止回退会把它变成「必须找 DBA」。
 * 因此这两个操作都**不需要二次确认**。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { projectApi } from "../api";
import type { SaveMilestonePayload } from "../types";

import { projectKeys } from "./use-projects";

export const milestoneKeys = {
  all: ["project", "milestone"] as const,
  lists: (projectId: number) => [...milestoneKeys.all, "list", projectId] as const,
  list: (projectId: number, status: string | undefined) =>
    [...milestoneKeys.lists(projectId), status ?? "ALL"] as const,
};

/** 里程碑列表（按序号 + 目标日期）。 */
export function useMilestoneList(projectId: number, status?: string) {
  return useQuery({
    queryKey: milestoneKeys.list(projectId, status),
    queryFn: () => projectApi.milestones(projectId, status),
    enabled: Number.isFinite(projectId) && projectId > 0,
  });
}

function useInvalidateMilestones(projectId: number) {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: milestoneKeys.lists(projectId) });
    void queryClient.invalidateQueries({ queryKey: projectKeys.all });
  };
}

/** 新建里程碑（**没有 `progress` 字段**：进度在 M08 由任务推导）。 */
export function useCreateMilestone(projectId: number) {
  const invalidate = useInvalidateMilestones(projectId);
  return useMutation({
    mutationFn: (payload: SaveMilestonePayload) => projectApi.createMilestone(projectId, payload),
    onSuccess: invalidate,
  });
}

/** 修改里程碑。 */
export function useUpdateMilestone(projectId: number) {
  const invalidate = useInvalidateMilestones(projectId);
  return useMutation({
    mutationFn: (vars: { milestoneId: number; payload: SaveMilestonePayload }) =>
      projectApi.updateMilestone(projectId, vars.milestoneId, vars.payload),
    onSuccess: invalidate,
  });
}

/** 完成里程碑（可逆，不需要二次确认）。 */
export function useCompleteMilestone(projectId: number) {
  const invalidate = useInvalidateMilestones(projectId);
  return useMutation({
    mutationFn: (milestoneId: number) => projectApi.completeMilestone(projectId, milestoneId),
    onSuccess: invalidate,
  });
}

/** 重开里程碑（可逆，不需要二次确认）。 */
export function useReopenMilestone(projectId: number) {
  const invalidate = useInvalidateMilestones(projectId);
  return useMutation({
    mutationFn: (milestoneId: number) => projectApi.reopenMilestone(projectId, milestoneId),
    onSuccess: invalidate,
  });
}

/** 删除里程碑（需二次确认：删除是破坏性操作）。 */
export function useDeleteMilestone(projectId: number) {
  const invalidate = useInvalidateMilestones(projectId);
  return useMutation({
    mutationFn: (milestoneId: number) => projectApi.deleteMilestone(projectId, milestoneId),
    onSuccess: invalidate,
  });
}

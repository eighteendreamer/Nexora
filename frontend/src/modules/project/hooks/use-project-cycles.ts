/**
 * 迭代相关 TanStack Query 封装。
 *
 * 迭代列表**返回数组而不是分页**（契约 §4）：一个项目的迭代数量天然有限
 * （时间盒是人工创建的），分页会带来「还有下一页没看到」的错觉。
 *
 * **激活与关闭让项目详情与统计失效**：详情里带 `cycleCount`，
 * 统计里带 `activeCycle` 与 `cycleCount`——只失效迭代列表会让概览页
 * 显示「迭代 3（0 个活跃）」这种自相矛盾的组合。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { projectApi } from "../api";
import type { SaveCyclePayload } from "../types";

import { projectKeys } from "./use-projects";

export const cycleKeys = {
  all: ["project", "cycle"] as const,
  lists: (projectId: number) => [...cycleKeys.all, "list", projectId] as const,
  list: (projectId: number, status: string | undefined) =>
    [...cycleKeys.lists(projectId), status ?? "ALL"] as const,
};

/** 迭代列表（按开始日期倒序）。 */
export function useCycleList(projectId: number, status?: string) {
  return useQuery({
    queryKey: cycleKeys.list(projectId, status),
    queryFn: () => projectApi.cycles(projectId, status),
    enabled: Number.isFinite(projectId) && projectId > 0,
  });
}

function useInvalidateCycles(projectId: number) {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: cycleKeys.lists(projectId) });
    void queryClient.invalidateQueries({ queryKey: projectKeys.all });
  };
}

/** 新建迭代（初始状态为 `PLANNED`）。 */
export function useCreateCycle(projectId: number) {
  const invalidate = useInvalidateCycles(projectId);
  return useMutation({
    mutationFn: (payload: SaveCyclePayload) => projectApi.createCycle(projectId, payload),
    onSuccess: invalidate,
  });
}

/** 修改迭代。`COMPLETED` 迭代不可修改（已关闭的时间盒是历史事实）。 */
export function useUpdateCycle(projectId: number) {
  const invalidate = useInvalidateCycles(projectId);
  return useMutation({
    mutationFn: (vars: { cycleId: number; payload: SaveCyclePayload }) =>
      projectApi.updateCycle(projectId, vars.cycleId, vars.payload),
    onSuccess: invalidate,
  });
}

/**
 * 激活迭代（`PLANNED → ACTIVE`）。
 *
 * 已有进行中迭代时后端返回 409。界面**同时**在按钮上禁用
 * （`07-ui-pages.md` §4.3：「不要让用户点了才收到 409」）——两者都要有：
 * 禁用是体验，409 是契约（并发下只有服务端判定可靠）。
 */
export function useActivateCycle(projectId: number) {
  const invalidate = useInvalidateCycles(projectId);
  return useMutation({
    mutationFn: (cycleId: number) => projectApi.activateCycle(projectId, cycleId),
    onSuccess: invalidate,
  });
}

/**
 * 关闭迭代（`ACTIVE → COMPLETED`，**不可重新激活**）。
 *
 * 响应里的 `unfinishedHint` 要展示给用户：M06 不搬运未完成项，
 * 不说清会让用户以为「关了就自动搬好了」。
 */
export function useCloseCycle(projectId: number) {
  const invalidate = useInvalidateCycles(projectId);
  return useMutation({
    mutationFn: (cycleId: number) => projectApi.closeCycle(projectId, cycleId),
    onSuccess: invalidate,
  });
}

/** 删除迭代（只允许 `PLANNED`；`ACTIVE` / `COMPLETED` 会被后端拒绝）。 */
export function useDeleteCycle(projectId: number) {
  const invalidate = useInvalidateCycles(projectId);
  return useMutation({
    mutationFn: (cycleId: number) => projectApi.deleteCycle(projectId, cycleId),
    onSuccess: invalidate,
  });
}

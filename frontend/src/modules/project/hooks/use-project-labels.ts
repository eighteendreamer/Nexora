/**
 * 标签相关 TanStack Query 封装。
 *
 * 标签是**项目内私有**的：项目 A 的 `high` 与项目 B 的 `high` 是两个不同的标签，
 * 因此所有操作都挂在 `/projects/{id}/labels` 下，不存在「按编码操作标签」的路径。
 *
 * 删除标签时 M06 **不检查 M08 的引用**（依赖方向禁止 M06 读 M08 的数据）：
 * M08 应订阅 `ProjectLabelChangedEvent` 并自行告警。界面上的确认框因此
 * **只说明「标签定义会被删除」**，不承诺「没有任务在用」——那是一个我们不知道的事实。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { projectApi } from "../api";
import type { CreateLabelPayload, UpdateLabelPayload } from "../types";

export const labelKeys = {
  all: ["project", "label"] as const,
  lists: (projectId: number) => [...labelKeys.all, "list", projectId] as const,
  list: (projectId: number) => [...labelKeys.lists(projectId)] as const,
};

/** 标签列表（按序号 + 编码）。 */
export function useLabelList(projectId: number) {
  return useQuery({
    queryKey: labelKeys.list(projectId),
    queryFn: () => projectApi.labels(projectId),
    enabled: Number.isFinite(projectId) && projectId > 0,
  });
}

function useInvalidateLabels(projectId: number) {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: labelKeys.lists(projectId) });
  };
}

/** 新建标签（编码项目内唯一且创建后不可改）。 */
export function useCreateLabel(projectId: number) {
  const invalidate = useInvalidateLabels(projectId);
  return useMutation({
    mutationFn: (payload: CreateLabelPayload) => projectApi.createLabel(projectId, payload),
    onSuccess: invalidate,
  });
}

/** 修改标签（名称 / 颜色 / 排序，**编码不可改**）。 */
export function useUpdateLabel(projectId: number) {
  const invalidate = useInvalidateLabels(projectId);
  return useMutation({
    mutationFn: (vars: { labelId: number; payload: UpdateLabelPayload }) =>
      projectApi.updateLabel(projectId, vars.labelId, vars.payload),
    onSuccess: invalidate,
  });
}

/** 删除标签（需二次确认）。 */
export function useDeleteLabel(projectId: number) {
  const invalidate = useInvalidateLabels(projectId);
  return useMutation({
    mutationFn: (labelId: number) => projectApi.deleteLabel(projectId, labelId),
    onSuccess: invalidate,
  });
}

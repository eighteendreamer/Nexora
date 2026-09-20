/**
 * 项目级自定义字段 TanStack Query 封装。
 *
 * **读取**返回定义 + 取值（只含启用中的定义），**写入是整体替换**：
 * 未出现在 `values` 里的字段被清空，传 `null` 表示清空该字段。
 * 因此界面**必须一次性提交全部字段**，不能做单字段即时保存——否则
 * 两个字段的保存会互相覆盖（后提交的那个会把另一个清空）。
 *
 * **已知实现缺口（必须在界面上说清）**：M04 尚未交付 `CustomFieldWriteFacade`，
 * 后端在「取值非空」时返回 503（`PROJECT_DEPENDENCY_UNAVAILABLE`）而不是落库。
 * 校验先做（让可修正的问题先得到正确的 400），因此「全部清空」是能成功的，
 * 而「填了值」必然失败。这不是前端可以绕过的——如实呈现，并给出可读提示。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { projectApi } from "../api";
import type { ReplaceCustomFieldValuesPayload } from "../types";

import { projectKeys } from "./use-projects";

export const customFieldKeys = {
  all: ["project", "custom-field"] as const,
  lists: (projectId: number) => [...customFieldKeys.all, "list", projectId] as const,
  list: (projectId: number) => [...customFieldKeys.lists(projectId)] as const,
};

/** 项目自定义字段（定义 + 取值）。 */
export function useProjectCustomFields(projectId: number) {
  return useQuery({
    queryKey: customFieldKeys.list(projectId),
    queryFn: () => projectApi.customFields(projectId),
    enabled: Number.isFinite(projectId) && projectId > 0,
  });
}

/**
 * 整体替换自定义字段取值。
 *
 * 成功时同时失效**项目详情**：详情里也带一份 `customFields`，
 * 不失效会让概览页显示旧值（用户会以为保存没生效）。
 */
export function useReplaceCustomFieldValues(projectId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: ReplaceCustomFieldValuesPayload) =>
      projectApi.replaceCustomFieldValues(projectId, payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: customFieldKeys.lists(projectId) });
      void queryClient.invalidateQueries({ queryKey: projectKeys.all });
    },
  });
}

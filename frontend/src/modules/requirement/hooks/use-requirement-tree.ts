/**
 * 需求树 TanStack Query 封装。
 *
 * **树不能分页**（契约 §5.1）：分页会切断父子关系。因此本 hook 没有分页参数，
 * 只有 `rootId`（取子树）与 `maxDepth`（限制展开深度）。
 *
 * 展开 / 折叠是**纯前端状态**（`07-ui-pages.md` §4.5）：整棵树已经在一次请求里
 * 返回，折叠时**不重新请求**——那会让「折叠」这个纯视觉动作变成一次网络往返，
 * 且展开后会看到与折叠前不同的数据（可能有人刚改了状态）。
 */
import { useQuery } from "@tanstack/react-query";

import { requirementApi } from "../api";
import type { RequirementTreeParams } from "../types";

import { requirementKeys } from "./use-requirements";

/**
 * 项目需求树。
 *
 * @param projectId 项目标识
 * @param params    子树根与最大深度
 * @param enabled   是否发请求（默认 `true`；项目 id 非法时不发）
 */
export function useRequirementTree(
  projectId: number,
  params: RequirementTreeParams = {},
  enabled = true,
) {
  return useQuery({
    queryKey: requirementKeys.tree(projectId, params.rootId, params.maxDepth),
    queryFn: () => requirementApi.projectTree(projectId, params),
    enabled: enabled && Number.isFinite(projectId) && projectId > 0,
  });
}

/**
 * 未终态的直接子需求（`complete` 失败时列出「哪几个子需求没完成」）。
 *
 * **`enabled` 必须由调用方控制**：这个请求只在「完成失败」或「用户主动展开」时
 * 才需要。默认发请求会让每次打开详情都多一次无用的往返。
 *
 * @param requirementId 需求标识
 * @param enabled       是否发请求
 */
export function useUnfinishedChildren(requirementId: number, enabled: boolean) {
  return useQuery({
    queryKey: requirementKeys.unfinishedChildren(requirementId),
    queryFn: () => requirementApi.unfinishedChildren(requirementId),
    enabled: enabled && Number.isFinite(requirementId) && requirementId > 0,
  });
}

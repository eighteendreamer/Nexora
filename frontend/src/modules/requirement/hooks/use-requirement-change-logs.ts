/**
 * 需求变更记录的 TanStack Query 封装。
 *
 * **没有按 `changeType` 筛选的能力**：后端传该参数直接 400
 * （仓储接口没有该维度，而在内存里过滤一页会让 `total` 与条目数不一致）。
 * 因此分类分组在**前端**做，且界面必须写清「分组只针对本页」——
 * 否则用户会以为「这条需求只有字段变更」。
 *
 * 变更记录**只读**，因此本文件没有 mutation。这与 M05 的审计日志同一性质：
 * 「谁在什么时候把什么改成了什么」是事实记录，不允许通过界面修改或删除。
 */
import { useQuery } from "@tanstack/react-query";

import { requirementApi } from "../api";
import type { RequirementChangeLogParams } from "../types";

import { requirementKeys } from "./use-requirements";

/**
 * 变更记录分页。
 *
 * `enabled` 由调用方控制（只在「历史」标签激活时请求）。
 *
 * @param requirementId 需求标识
 * @param params        分页参数（**没有 `changeType`**）
 * @param enabled       是否发请求
 */
export function useRequirementChangeLogs(
  requirementId: number,
  params: RequirementChangeLogParams,
  enabled = true,
) {
  return useQuery({
    queryKey: requirementKeys.changeLogs(requirementId, params.page, params.pageSize),
    queryFn: () => requirementApi.changeLogs(requirementId, params),
    enabled: enabled && Number.isFinite(requirementId) && requirementId > 0,
  });
}

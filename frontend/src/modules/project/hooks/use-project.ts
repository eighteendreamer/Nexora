/**
 * 项目详情 TanStack Query 封装。
 *
 * **只被 `ProjectLayout` 使用一次**：Tab 页从 `ProjectContext` 取值，
 * 不再各自请求（否则 4 个 Tab 会发 4 次请求，且切换时数据重新加载会闪烁）。
 *
 * `includeInactive` 是「历史成员」视角的开关：详情里的 `members` 默认只含
 * `ACTIVE` 成员。项目设置页需要看到全部成员时传 `true`。
 */
import { useQuery } from "@tanstack/react-query";

import { projectApi } from "../api";

import { projectKeys } from "./use-projects";

/**
 * 项目详情。
 *
 * 不可见时后端返回 404（**不区分「不存在」与「不可见」**，决策 D58），
 * 由 `ProjectLayout` 转成整页的「项目不存在或你没有访问权限」。
 */
export function useProjectDetail(projectId: number, includeInactive = false) {
  return useQuery({
    queryKey: projectKeys.detail(projectId, includeInactive),
    queryFn: () => projectApi.detail(projectId, includeInactive),
    enabled: Number.isFinite(projectId) && projectId > 0,
  });
}

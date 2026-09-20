/**
 * 项目统计 TanStack Query 封装。
 *
 * **不缓存**（`01-module-design.md` §8）：统计随成员与要素变化，
 * 缓存会让「刚加完成员但统计没变」变成一个需要解释的现象。
 * 因此 `staleTime: 0`，并且写操作会连带失效它（见各 hooks 的 `projectKeys.all`）。
 *
 * 统计**只含 M06 自有数据**（决策 D68）：没有 `taskCount` / `doneRate`。
 * 界面必须同时显示这条免责说明——一行灰字比一个错误的 0 好。
 */
import { useQuery } from "@tanstack/react-query";

import { projectApi } from "../api";

import { projectKeys } from "./use-projects";

/** 项目统计。 */
export function useProjectStatistics(projectId: number) {
  return useQuery({
    queryKey: projectKeys.statistics(projectId),
    queryFn: () => projectApi.statistics(projectId),
    enabled: Number.isFinite(projectId) && projectId > 0,
    staleTime: 0,
  });
}

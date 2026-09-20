/**
 * 项目内 Tab 的收集。
 *
 * 与 `useModules`（侧栏）**同构**：同一个后端接口、同一个 queryKey，
 * 因此 React Query 会直接命中缓存，**不会多打一次请求**。
 *
 * 权限过滤**不在这里**：本 hook 只回答「当前启用的模块贡献了哪些 Tab」，
 * `ProjectLayout` 再用 `Can` 逐项判权限（权限是运行时的）。
 */
import { useQuery } from "@tanstack/react-query";

import { MODULES_QUERY_KEY } from "@/app/use-modules";
import { resolveProjectTabs, type BackendModule, type ProjectTab } from "@/app/module-registry";
import { api } from "@/lib/api-client";

/**
 * 读取项目内 Tab 列表。
 *
 * 后端接口失败或未返回时降级为「全部模块启用」（`resolveProjectTabs` 的语义），
 * 与侧栏的降级方向一致：宁可多显示一个 Tab，也不要让项目页变成空壳。
 */
export function useProjectTabs(): { tabs: ProjectTab[]; isLoading: boolean } {
  const query = useQuery({
    queryKey: MODULES_QUERY_KEY,
    queryFn: () => api.get<BackendModule[]>("/platform/modules"),
    staleTime: 5 * 60 * 1000,
  });

  return { tabs: resolveProjectTabs(query.data), isLoading: query.isLoading };
}

import { useQuery } from "@tanstack/react-query";

import { api } from "@/lib/api-client";

import { resolveNavItems, type BackendModule, type ModuleNavItem } from "./module-registry";

/** 模块列表 queryKey。 */
export const MODULES_QUERY_KEY = ["platform", "modules"] as const;

/**
 * 读取后端模块启停状态，并据此计算侧栏导航项。
 *
 * 后端接口失败或未返回时不阻塞渲染：{@link resolveNavItems} 会降级为「全部启用」。
 */
export function useModules(): { navItems: ModuleNavItem[]; isLoading: boolean } {
  const query = useQuery({
    queryKey: MODULES_QUERY_KEY,
    queryFn: () => api.get<BackendModule[]>("/platform/modules"),
    staleTime: 5 * 60 * 1000,
  });

  return { navItems: resolveNavItems(query.data), isLoading: query.isLoading };
}

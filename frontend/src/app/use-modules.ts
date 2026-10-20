import { useQuery } from "@tanstack/react-query";

import { api } from "@/lib/api-client";

import {
  filterNavItemsByPermission,
  resolveNavItems,
  type BackendModule,
  type ModuleNavItem,
} from "./module-registry";
import { usePermission } from "./permissions/permission-context";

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

  // ⚠️ 两层过滤（O-52）：先按**模块启用**（resolveNavItems），再按**用户权限**。
  //    第二层是 2026-10-20 才有的 —— 在此之前「无权限 → 菜单不显示」只是文档里的说法。
  const permissions = usePermission().permissions;
  return {
    navItems: filterNavItemsByPermission(resolveNavItems(query.data), permissions),
    isLoading: query.isLoading,
  };
}

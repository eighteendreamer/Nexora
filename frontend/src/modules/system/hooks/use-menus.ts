/**
 * 菜单相关 TanStack Query 封装。
 *
 * queryKey 集中定义，变更后按前缀精确失效（列表与树同属 `["system","menu"]`）。
 *
 * 说明：M03 的角色页也消费 `/system/menus/tree`，但它把结果缓存在 `iam` 命名空间下。
 * 这里刻意不跨模块去失效那个键——那会让 System 反向依赖 IAM 的缓存实现，
 * 得不偿失；菜单变更后角色页在 `staleTime` 到期或重新进入时自然重取。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { systemApi } from "../api";
import type { CreateMenuPayload, UpdateMenuPayload } from "../types";

export const menuKeys = {
  all: ["system", "menu"] as const,
  lists: () => [...menuKeys.all, "list"] as const,
  trees: () => [...menuKeys.all, "tree"] as const,
};

/** 菜单扁平列表。 */
export function useMenuList() {
  return useQuery({ queryKey: menuKeys.lists(), queryFn: () => systemApi.menus() });
}

/** 菜单树（后端已组装嵌套结构）。 */
export function useMenuTree() {
  return useQuery({ queryKey: menuKeys.trees(), queryFn: () => systemApi.menuTree() });
}

function useInvalidateMenus() {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: menuKeys.all });
  };
}

/** 创建菜单。 */
export function useCreateMenu() {
  const invalidate = useInvalidateMenus();
  return useMutation({
    mutationFn: (payload: CreateMenuPayload) => systemApi.createMenu(payload),
    onSuccess: invalidate,
  });
}

/** 修改菜单（部分更新）。 */
export function useUpdateMenu() {
  const invalidate = useInvalidateMenus();
  return useMutation({
    mutationFn: (vars: { menuId: number; payload: UpdateMenuPayload }) =>
      systemApi.updateMenu(vars.menuId, vars.payload),
    onSuccess: invalidate,
  });
}

/** 删除菜单（高危）。 */
export function useDeleteMenu() {
  const invalidate = useInvalidateMenus();
  return useMutation({
    mutationFn: (menuId: number) => systemApi.deleteMenu(menuId, true),
    onSuccess: invalidate,
  });
}

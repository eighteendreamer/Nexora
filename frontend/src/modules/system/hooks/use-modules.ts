/**
 * 模块启停相关 TanStack Query 封装。
 *
 * 模块启停会改变侧栏可见的导航项，因此成功后**同时失效平台模块列表**
 * （`@/app/use-modules` 的 `["platform","modules"]`）——否则管理员停用了模块，
 * 侧栏却还挂着它的入口，要刷新页面才消失。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { MODULES_QUERY_KEY } from "@/app/use-modules";

import { systemApi } from "../api";
import type { DisableModulePayload } from "../types";

export const systemModuleKeys = {
  all: ["system", "module"] as const,
  lists: () => [...systemModuleKeys.all, "list"] as const,
};

/** 模块注册列表。 */
export function useSystemModuleList() {
  return useQuery({ queryKey: systemModuleKeys.lists(), queryFn: () => systemApi.modules() });
}

function useInvalidateModules() {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: systemModuleKeys.all });
    void queryClient.invalidateQueries({ queryKey: MODULES_QUERY_KEY });
  };
}

/** 启用模块（恢复性操作，无需二次确认）。 */
export function useEnableModule() {
  const invalidate = useInvalidateModules();
  return useMutation({
    mutationFn: (moduleName: string) => systemApi.enableModule(moduleName),
    onSuccess: invalidate,
  });
}

/** 停用模块（高危，payload 必须含 confirmed 与原因）。 */
export function useDisableModule() {
  const invalidate = useInvalidateModules();
  return useMutation({
    mutationFn: (vars: { moduleName: string; payload: DisableModulePayload }) =>
      systemApi.disableModule(vars.moduleName, vars.payload),
    onSuccess: invalidate,
  });
}

/**
 * 系统参数与主题相关 TanStack Query 封装。
 *
 * 主题放在本文件而不是单独的 `use-themes.ts`：`GET/PUT /system/themes` 的权限是
 * `system:config:view` / `system:config:manage`（契约 §11），与系统参数同组，
 * 缓存失效的时机也一致（改主题即改全局外观配置）。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { systemApi } from "../api";
import type { SetSystemConfigPayload, UpdateThemePayload } from "../types";

export const configKeys = {
  all: ["system", "config"] as const,
  lists: () => [...configKeys.all, "list"] as const,
  list: (prefix?: string) => [...configKeys.lists(), prefix ?? ""] as const,
};

export const themeKeys = {
  all: ["system", "theme"] as const,
  lists: () => [...themeKeys.all, "list"] as const,
};

/**
 * 配置列表。
 *
 * @param prefix 键前缀过滤（后端是 `startsWith` 语义，如 `storage.`）
 */
export function useConfigList(prefix?: string) {
  return useQuery({
    queryKey: configKeys.list(prefix),
    queryFn: () => systemApi.configs(prefix),
  });
}

function useInvalidateConfigs() {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: configKeys.lists() });
  };
}

/** 设置系统参数（含租户覆盖）。 */
export function useSetConfig() {
  const invalidate = useInvalidateConfigs();
  return useMutation({
    mutationFn: (vars: { key: string; payload: SetSystemConfigPayload }) =>
      systemApi.setConfig(vars.key, vars.payload),
    onSuccess: invalidate,
  });
}

/**
 * 恢复默认：删除租户覆盖，回落到平台默认。
 *
 * 刻意不复用「写入平台值」的方式——那会把「继承」变成「覆盖」，
 * 之后就再也回不到继承态。
 */
export function useResetConfig() {
  const invalidate = useInvalidateConfigs();
  return useMutation({
    mutationFn: (key: string) => systemApi.deleteConfig(key),
    onSuccess: invalidate,
  });
}

/** 主题列表。 */
export function useThemeList() {
  return useQuery({ queryKey: themeKeys.lists(), queryFn: () => systemApi.themes() });
}

/** 保存主题变量（仅白名单键）。 */
export function useUpdateTheme() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (vars: { themeCode: string; payload: UpdateThemePayload }) =>
      systemApi.updateTheme(vars.themeCode, vars.payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: themeKeys.lists() });
    },
  });
}

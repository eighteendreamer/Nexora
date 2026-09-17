/**
 * 功能开关相关 TanStack Query 封装。
 *
 * 开关与系统参数同属 `system:config:*` 权限，但缓存分开：开关的读模型带
 * `effective` 判定结果，与配置读模型不是同一种数据，混在一个 key 下会让
 * 失效范围变得难以推理。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { systemApi } from "../api";
import type { SetFeatureFlagPayload } from "../types";

export const featureFlagKeys = {
  all: ["system", "feature-flag"] as const,
  lists: () => [...featureFlagKeys.all, "list"] as const,
};

/** 当前租户的全部开关判定结果（含 effective）。 */
export function useFeatureFlagList() {
  return useQuery({ queryKey: featureFlagKeys.lists(), queryFn: () => systemApi.featureFlags() });
}

/** 设置功能开关。 */
export function useSetFeatureFlag() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (vars: { code: string; payload: SetFeatureFlagPayload }) =>
      systemApi.setFeatureFlag(vars.code, vars.payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: featureFlagKeys.lists() });
    },
  });
}

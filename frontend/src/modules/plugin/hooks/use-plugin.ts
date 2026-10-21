/** M23 的查询与写操作 hook（⚠️ 精确失效）。 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { pluginApi } from "../api";
import { pluginKeys } from "../lib/plugin-keys";

/** 列表页统一页大小。 */
export const PLUGIN_PAGE_SIZE = 20;

export function useExtensionPoints() {
  return useQuery({
    queryKey: pluginKeys.extensionPoints(),
    queryFn: () => pluginApi.extensionPoints(),
    staleTime: 60_000,
  });
}

export function usePlugins(extensionPoint: string | null, enabled: boolean | null, page: number) {
  return useQuery({
    queryKey: pluginKeys.plugins(extensionPoint, enabled, page),
    queryFn: () => pluginApi.plugins(extensionPoint, enabled, page, PLUGIN_PAGE_SIZE),
    staleTime: 10_000,
  });
}

function useInvalidatePlugin() {
  const queryClient = useQueryClient();
  return () => queryClient.invalidateQueries({ queryKey: pluginKeys.all });
}

export function useCreatePlugin() {
  const invalidate = useInvalidatePlugin();
  return useMutation({ mutationFn: pluginApi.create, onSuccess: invalidate });
}

export function useUpdatePlugin() {
  const invalidate = useInvalidatePlugin();
  return useMutation({
    mutationFn: ({ id, body }: { id: number; body: Parameters<typeof pluginApi.update>[1] }) =>
      pluginApi.update(id, body),
    onSuccess: invalidate,
  });
}

export function useValidatePlugin() {
  const invalidate = useInvalidatePlugin();
  return useMutation({ mutationFn: (id: number) => pluginApi.validate(id), onSuccess: invalidate });
}

export function useEnablePlugin() {
  const invalidate = useInvalidatePlugin();
  return useMutation({
    mutationFn: ({ id, lockVersion }: { id: number; lockVersion: number }) =>
      pluginApi.enable(id, lockVersion),
    onSuccess: invalidate,
  });
}

export function useDisablePlugin() {
  const invalidate = useInvalidatePlugin();
  return useMutation({
    mutationFn: ({ id, lockVersion }: { id: number; lockVersion: number }) =>
      pluginApi.disable(id, lockVersion),
    onSuccess: invalidate,
  });
}

export function useDeletePlugin() {
  const invalidate = useInvalidatePlugin();
  return useMutation({
    mutationFn: ({ id, lockVersion }: { id: number; lockVersion: number }) =>
      pluginApi.remove(id, lockVersion),
    onSuccess: invalidate,
  });
}

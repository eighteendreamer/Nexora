/**
 * 服务器分组与标签的读写 hook。
 *
 * ⚠️ **分组不是权限维度**（`01-module-design.md` §2.8：可见性只有租户 + 权限点两层），
 * 因此这里的 hook 不做任何「按组过滤」—— 分组只是组织方式。
 *
 * ⚠️ **标签没有 `version`**（库层没有该列），因此
 * {@link useUpdateTag} / {@link useRemoveTag} **不传版本号** ——
 * 与分组、凭据刻意不同。照抄它们的形状会让前端传一个被后端忽略的参数，
 * 而那是**不报错**的契约漂移。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { serverApi } from "../api";

import { serverKeys } from "./use-server-keys";

/**
 * 分组列表。
 *
 * @returns TanStack Query 结果
 */
export function useServerGroups() {
  return useQuery({
    queryKey: serverKeys.groups(),
    queryFn: () => serverApi.listGroups(),
  });
}

/**
 * 新建分组。
 *
 * @returns mutation
 */
export function useCreateGroup() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: { name: string; description?: string; sortOrder?: number }) =>
      serverApi.createGroup(payload),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: serverKeys.all }),
  });
}

/**
 * 更新分组。
 *
 * @returns mutation
 */
export function useUpdateGroup() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({
      groupId,
      ...payload
    }: {
      groupId: number;
      version: number;
      name?: string;
      description?: string;
      clearDescription?: boolean;
      sortOrder?: number;
    }) => serverApi.updateGroup(groupId, payload),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: serverKeys.all }),
  });
}

/**
 * 删除分组（**组内有服务器时后端返回 409 并列出服务器名**）。
 *
 * @returns mutation
 */
export function useRemoveGroup() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ groupId, version }: { groupId: number; version: number }) =>
      serverApi.removeGroup(groupId, version),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: serverKeys.all }),
  });
}

/**
 * 标签列表。
 *
 * @returns TanStack Query 结果
 */
export function useServerTagList() {
  return useQuery({
    queryKey: serverKeys.tags(),
    queryFn: () => serverApi.listTags(),
  });
}

/**
 * 新建标签。
 *
 * @returns mutation
 */
export function useCreateTag() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: { name: string; color?: string | null; sortOrder?: number }) =>
      serverApi.createTag(payload),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: serverKeys.all }),
  });
}

/**
 * 更新标签（⚠️ **无 `version`**）。
 *
 * `color` 的三种取值语义（`04-api-contract.md` §1.3）：
 * 字段缺失 = 不改；非空串 = 改成该颜色；**空串 = 清空**。
 *
 * @returns mutation
 */
export function useUpdateTag() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({
      tagId,
      ...payload
    }: {
      tagId: number;
      name?: string;
      color?: string;
      sortOrder?: number;
    }) => serverApi.updateTag(tagId, payload),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: serverKeys.all }),
  });
}

/**
 * 删除标签（**需要二次确认**）。
 *
 * @returns mutation
 */
export function useRemoveTag() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (tagId: number) => serverApi.removeTag(tagId),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: serverKeys.all }),
  });
}

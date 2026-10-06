/**
 * Nexora_Resource 的写 hook。
 *
 * ## ⚠️ 所有写操作都失效**整个模块**的缓存
 *
 * 与 M06–M10 同一取舍：一次容器操作会改变
 * 「容器列表 + 服务器资源视图 + 发现轮次」，
 * 而**逐个列出要失效的 key** 是漏一个就出现「某个视图不刷新」的写法。
 *
 * ## ⚠️⚠️ 本文件**不做**错误提示与二次确认
 *
 * 那是调用方（页面 / 组件）的事，因为它们的处理**各不相同**：
 * - 「需要二次确认」（428）→ 弹确认框；
 * - 「命令在被管的机器上失败」（502）→ 展示 `stderrExcerpt`（**不是**「服务器错误」）；
 * - 「非 Compose 容器不能重建」（400）→ 不该走到这里（按钮就该禁用）；
 * - 「版本冲突」（409）→ 提示刷新。
 *
 * 把它们塞进 hook 会让调用方**拿不到自己那一类**（只能看到一个笼统的 toast）。
 */
import { useMutation, useQueryClient } from "@tanstack/react-query";

import { resourceApi } from "../api";
import { resourceKeys } from "../lib/resource-keys";

/**
 * 资源模块的全部写操作。
 *
 * @returns 各写操作的 mutation 对象
 */
export function useResourceMutations() {
  const queryClient = useQueryClient();

  /** 失效本模块的全部缓存。 */
  const invalidate = () => {
    void queryClient.invalidateQueries({ queryKey: resourceKeys.all });
  };

  const triggerDiscovery = useMutation({
    mutationFn: (serverId: number) => resourceApi.triggerDiscovery(serverId),
    onSuccess: invalidate,
  });

  const startContainer = useMutation({
    mutationFn: (containerRowId: number) => resourceApi.startContainer(containerRowId),
    onSuccess: invalidate,
  });

  const stopContainer = useMutation({
    mutationFn: (containerRowId: number) => resourceApi.stopContainer(containerRowId),
    onSuccess: invalidate,
  });

  const restartContainer = useMutation({
    mutationFn: (containerRowId: number) => resourceApi.restartContainer(containerRowId),
    onSuccess: invalidate,
  });

  const removeContainer = useMutation({
    mutationFn: (containerRowId: number) => resourceApi.removeContainer(containerRowId, true),
    onSuccess: invalidate,
  });

  const rebuildContainer = useMutation({
    mutationFn: (containerRowId: number) => resourceApi.rebuildContainer(containerRowId, true),
    onSuccess: invalidate,
  });

  const clean = useMutation({
    mutationFn: (serverId: number) => resourceApi.clean(serverId, true),
    onSuccess: invalidate,
  });

  const confirmLink = useMutation({
    mutationFn: (params: { applicationId: number; projectId: number; version: number }) =>
      resourceApi.confirmLink(params.applicationId, params.projectId, params.version),
    onSuccess: invalidate,
  });

  const unlink = useMutation({
    mutationFn: (params: { applicationId: number; version: number }) =>
      resourceApi.unlink(params.applicationId, params.version),
    onSuccess: invalidate,
  });

  return {
    triggerDiscovery,
    startContainer,
    stopContainer,
    restartContainer,
    removeContainer,
    rebuildContainer,
    clean,
    confirmLink,
    unlink,
  };
}

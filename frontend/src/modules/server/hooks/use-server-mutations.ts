/**
 * 服务器模块的写 hook。
 *
 * ## ⚠️ 失败**一律不吞**
 *
 * 每个 mutation 都**不做** `onError` 里的静默处理：
 * 命令被拦截（403）、需要确认（428）、版本冲突（409）都带**可读的现场**，
 * 由调用它的组件决定怎么展示。
 * 在 hook 里统一 `toast.error()` 会让「428 需要用户确认」变成一个
 * 无法继续的提示 —— 而它本来是可以继续的（加 `confirmed: true` 重发）。
 *
 * ## ⚠️ 失效策略：写操作一律失效 `serverKeys.all`
 *
 * 宁可多失效，也不要留下不一致的列表。
 * 唯一例外是**命令执行**与**连接测试** —— 它们不动服务器实体，
 * 因此只失效「详情 + 列表」（连接测试会改在线状态，故也要失效列表）。
 */
import { useMutation, useQueryClient } from "@tanstack/react-query";

import { serverApi } from "../api";
import type {
  CreateServerPayload,
  ServerListQuery,
  UpdateServerPayload,
} from "../types";

import { serverKeys } from "./use-server-keys";

/**
 * 登记服务器。
 *
 * @returns mutation
 */
export function useCreateServer() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: CreateServerPayload) => serverApi.create(payload),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: serverKeys.all }),
  });
}

/**
 * 更新服务器（`PATCH` 语义）。
 *
 * @returns mutation
 */
export function useUpdateServer(serverId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: UpdateServerPayload) => serverApi.update(serverId, payload),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: serverKeys.all }),
  });
}

/**
 * 删除服务器（软删除）。
 *
 * @returns mutation
 */
export function useDeleteServer() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({
      serverId,
      version,
      confirmed,
    }: {
      serverId: number;
      version: number;
      confirmed: boolean;
    }) => serverApi.remove(serverId, version, confirmed),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: serverKeys.all }),
  });
}

/**
 * 绑定 / 解绑凭据。
 *
 * @returns mutation
 */
export function useAssignCredential() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({
      serverId,
      credentialId,
      version,
    }: {
      serverId: number;
      credentialId: number | null;
      version: number;
    }) => serverApi.assignCredential(serverId, credentialId, version),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: serverKeys.all }),
  });
}

/**
 * 改分组。
 *
 * @returns mutation
 */
export function useAssignGroup() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({
      serverId,
      groupId,
      version,
    }: {
      serverId: number;
      groupId: number | null;
      version: number;
    }) => serverApi.assignGroup(serverId, groupId, version),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: serverKeys.all }),
  });
}

/**
 * 整体替换某服务器的标签。
 *
 * @returns mutation
 */
export function useReplaceServerTags(serverId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (tagIds: number[]) => serverApi.replaceTags(serverId, tagIds),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: serverKeys.all }),
  });
}

/**
 * 连接测试（**只读探测**）。
 *
 * ⚠️ 它**会改在线状态**（成功→`ONLINE`，失败→`OFFLINE`），
 * 因此列表与详情都要失效。
 * ⚠️ 指纹变更时后端返回 `success: false` + `hostKeyChanged: true`，
 * 那是**成功响应**（HTTP 200），不是错误 —— 由组件判断怎么提示。
 *
 * @param serverId 服务器标识
 * @returns mutation
 */
export function useTestConnection(serverId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: () => serverApi.testConnection(serverId),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: serverKeys.all }),
  });
}

/**
 * 重启服务器（**一等端点**，后端返回 202）。
 *
 * @param serverId 服务器标识
 * @returns mutation
 */
export function useRestartServer(serverId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (graceful: boolean) => serverApi.restart(serverId, graceful),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: serverKeys.all }),
  });
}

/**
 * 确认主机密钥变更（**安全决策**）。
 *
 * @param serverId 服务器标识
 * @returns mutation
 */
export function useConfirmHostKey(serverId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ fingerprint, reason }: { fingerprint: string; reason: string }) =>
      serverApi.confirmHostKey(serverId, fingerprint, reason),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: serverKeys.all }),
  });
}

/**
 * 执行命令。
 *
 * ⚠️ **命中危险规则时它抛错**（403 被拒 / 428 需确认），
 * 而错误里带 `ruleId` / `mode` / `digest` —— 调用方用
 * `commandDeniedData()` 取出来展示，并在 428 时让用户确认后重发。
 *
 * @param serverId 服务器标识
 * @returns mutation
 */
export function useExecuteCommand(serverId: number) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({
      command,
      confirmed,
      timeoutSeconds,
    }: {
      command: string;
      confirmed?: boolean;
      timeoutSeconds?: number;
    }) => serverApi.executeCommand(serverId, command, { confirmed, timeoutSeconds }),
    onSuccess: () =>
      // ⚠️ 命令执行会写一条命令日志，因此历史要刷新；
      //    但它**不改服务器实体**，所以只失效详情与历史
      queryClient.invalidateQueries({ queryKey: serverKeys.detail(serverId) }),
    onError: () => {
      // 被拦截时后端**也写了一条「被拒绝」的命令日志**（审计要求），
      // 因此失败同样要刷新历史 —— 否则用户看不到「刚才那条被拦了」
      void queryClient.invalidateQueries({ queryKey: serverKeys.all });
    },
  });
}

/**
 * 便捷：失效列表缓存（供「刷新」按钮用）。
 *
 * @returns 失效函数
 */
export function useInvalidateServers() {
  const queryClient = useQueryClient();
  return (query: ServerListQuery = {}) =>
    queryClient.invalidateQueries({ queryKey: serverKeys.list(query) });
}

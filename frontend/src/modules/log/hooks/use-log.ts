/**
 * Nexora_Log 的查询与写操作 hook。
 *
 * ## ⚠️⚠️ 「Loki 不可达」不是错误
 *
 * 后端对存储不可达返回 **200 + `degradations`**（`04-api-contract` §4.1）。
 * 因此检索用 `getEnvelope` 取完整信封 —— 页面据 `degradations` 区分
 * 「没有匹配」与「存储挂了」。
 *
 * ## ⚠️ `staleTime` 与后端的节奏对齐
 *
 * 采集周期 60 秒 → 源列表的 `staleTime` 取 30 秒（够新鲜、不浪费）；
 * **上限（limits）几乎不变** → 缓存 30 分钟。
 *
 * ## ⚠️ 写操作**不失效全模块**
 *
 * 每个 mutation 精确失效它影响的那组 key —— 一次「立即采集」不该把规则列表也重拉。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { logApi, type PageQuery } from "../api";
import { logKeys } from "../lib/log-keys";
import type { SaveLogRulePayload, SaveLogSourcePayload, SearchParams } from "../types";

/** 列表页的统一页大小。 */
export const LOG_PAGE_SIZE = 20;

/** 上限（端点 9 —— 几乎不变）。 */
export function useLogLimits() {
  return useQuery({
    queryKey: logKeys.limits(),
    queryFn: () => logApi.limits(),
    staleTime: 30 * 60_000,
  });
}

/**
 * 源列表。
 *
 * @param serverId 服务器过滤（`null` = 全部）
 * @param page     页码（从 1 开始）
 */
export function useLogSources(serverId: number | null, page: number) {
  return useQuery({
    queryKey: logKeys.sources(serverId, page, LOG_PAGE_SIZE),
    queryFn: () => logApi.sources(serverId, { page, pageSize: LOG_PAGE_SIZE }),
    staleTime: 30_000,
  });
}

/** 规则列表。 */
export function useLogRules(page: number) {
  return useQuery({
    queryKey: logKeys.rules(page, LOG_PAGE_SIZE),
    queryFn: () => logApi.rules({ page, pageSize: LOG_PAGE_SIZE }),
    staleTime: 30_000,
  });
}

/**
 * 检索一页（浏览模式 —— 翻页由调用方用 `nextFrom` 驱动）。
 *
 * @param params 检索参数
 * @param enabled 是否发请求（`from`/`to` 未就绪时不发）
 * @param forFollow 跟随模式用短轮询间隔（调用方传入）
 */
export function useLogSearch(params: SearchParams | null, enabled: boolean) {
  return useQuery({
    queryKey: logKeys.search({
      serverId: params?.serverId ?? null,
      sourceId: params?.sourceId ?? null,
      keyword: params?.keyword ?? "",
      regex: params?.regex ?? false,
      caseSensitive: params?.caseSensitive ?? false,
      from: params?.from ?? "",
      to: params?.to ?? "",
      direction: params?.direction ?? "BACKWARD",
      limit: params?.limit ?? 100,
    }),
    queryFn: () => logApi.search(params as SearchParams),
    enabled: enabled && params !== null,
    // ⚠️ 检索结果默认不自动重取：翻页与跟随都由页面显式驱动（否则会打断用户阅读）。
    staleTime: Number.POSITIVE_INFINITY,
    refetchOnWindowFocus: false,
    retry: false,
  });
}

/** 新建源。 */
export function useCreateLogSource() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: SaveLogSourcePayload) => logApi.createSource(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...logKeys.all, "sources"] });
    },
  });
}

/** 修改源（含停用）。 */
export function useUpdateLogSource() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, payload }: { id: number; payload: SaveLogSourcePayload }) =>
      logApi.updateSource(id, payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...logKeys.all, "sources"] });
    },
  });
}

/**
 * 立即采集一次。
 *
 * ⚠️ 成功后**必须刷新源列表**（游标摘要会变）—— 否则刚采成功的源仍显示「连续失败 3 次」。
 */
export function useCollectLogSource() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => logApi.collect(id),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...logKeys.all, "sources"] });
    },
  });
}

/** 新建规则。 */
export function useCreateLogRule() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: SaveLogRulePayload) => logApi.createRule(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...logKeys.all, "rules"] });
    },
  });
}

/** 修改规则（含启用 / 停用）。 */
export function useUpdateLogRule() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, payload }: { id: number; payload: SaveLogRulePayload }) =>
      logApi.updateRule(id, payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...logKeys.all, "rules"] });
    },
  });
}

/** 供页面直接复用的分页参数合成。 */
export function pageQuery(page: number): PageQuery {
  return { page, pageSize: LOG_PAGE_SIZE };
}

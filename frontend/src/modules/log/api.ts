/**
 * Nexora_Log 接口调用。
 *
 * 与后端 3 个 Controller 及 `04-api-contract.md` §二 的 **9 条路由**对应。
 * 本文件只做「路径 + 入参 + 返回类型」映射，**不含业务判断**。
 *
 * ## ⚠️ 必须走共享客户端
 *
 * 与 M08/M11/M12 同一条纪律：**本模块不得出现任何原生 `fetch`** ——
 * 同一个规则两个实现，必然有一条忘了带头（M08 的 O-24）。
 *
 * ## ⚠️ 租户一律取自服务端上下文
 *
 * 所有调用都**不传 `tenantId`**（由后端从会话推导）——
 * 做成可传的参数会让任何持有 `log:view` 的用户读到别的租户的日志。
 *
 * ## ⚠️⚠️ 写端点全部要二次确认
 *
 * 源的增改与规则的增改都**改变平台对目标机的行为**（读什么 / 什么时候告警）——
 * 后端用 `CommandSupport.requireConfirmed` 拦（缺 `confirmed` → **428**，不是 400）。
 * ⚠️ 因此本文件的写函数**必须**接受并透传 `confirmed`。
 * ⚠️ **`collect` 例外**：对已确认过的源配置做一次读取 —— **不要** `confirmed`（`04` §2.4）。
 */

import { api, type ApiEnvelope, type PageResult } from "@/lib/api-client";

import type {
  CollectResult,
  Limits,
  LogRule,
  LogSource,
  SaveLogRulePayload,
  SaveLogSourcePayload,
  SearchPage,
  SearchParams,
} from "./types";

/**
 * 把值为 `undefined` / `null` / `""` 的项去掉。
 *
 * ⚠️ `api-client` 的 `buildUrl` 已会忽略它们 —— 本函数只为**调用处**读起来明确。
 * ⚠️ **不要发空串**：会变成「按空关键词筛」。
 *
 * @param params 原始参数
 * @returns 去掉空值后的 query
 */
function toQuery(
  params: Record<string, string | number | boolean | undefined | null>,
): Record<string, string | number | boolean | undefined | null> {
  const query: Record<string, string | number | boolean | undefined | null> = {};
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== "") {
      query[key] = value;
    }
  }
  return query;
}

/** 分页查询参数。 */
export interface PageQuery {
  page: number;
  pageSize: number;
}

export const logApi = {
  // ── 检索（端点 1 + 9）────────────────────────────────────

  /**
   * 日志检索（⚠️ 用 `getEnvelope` —— 页面必须能区分「没有匹配」与「存储挂了」）。
   *
   * @param params 参数（`from`/`to` 必填；`nextFrom` 原样回传）
   * @param signal 中止信号（轮询跟随用）
   * @returns 完整信封（data = 行 + 分页；degradations = 降级）
   */
  search: (params: SearchParams, signal?: AbortSignal) =>
    api.getEnvelope<SearchPage>("/log/search", {
      query: toQuery({
        serverId: params.serverId,
        sourceId: params.sourceId,
        keyword: params.keyword,
        regex: params.regex,
        caseSensitive: params.caseSensitive,
        from: params.from,
        to: params.to,
        limit: params.limit,
        direction: params.direction,
      }),
      signal,
    }),

  /** 上限（端点 9 —— 前端不硬编码保留期 / 跨度）。 */
  limits: () => api.get<Limits>("/log/limits"),

  // ── 源（端点 2–5）───────────────────────────────────────

  /** 源列表（⚠️ 每行带游标摘要与服务器名）。 */
  sources: (serverId: number | null, query: PageQuery) =>
    api.get<PageResult<LogSource>>("/log/sources", {
      query: toQuery({ serverId, page: query.page, pageSize: query.pageSize }),
    }),

  /** 新建源（⚠️ 高危：决定平台去目标机读什么）。 */
  createSource: (payload: SaveLogSourcePayload) =>
    api.post<LogSource>("/log/sources", { body: payload }),

  /** 修改源（含停用；⚠️ 类型不可改 —— 后端显式 400）。 */
  updateSource: (id: number, payload: SaveLogSourcePayload) =>
    api.patch<LogSource>(`/log/sources/${id}`, { body: payload }),

  /**
   * 立即采集一次（⚠️ **不要 `confirmed`**）。
   *
   * ⚠️ 结果恒 200 —— 失败是 `success:false + failureKind`，**不是错误**。
   */
  collect: (id: number) => api.post<CollectResult>(`/log/sources/${id}/collect`),

  // ── 规则（端点 6–8）─────────────────────────────────────

  /** 规则列表（⚠️ 每行联告警状态）。 */
  rules: (query: PageQuery) =>
    api.get<PageResult<LogRule>>("/log/rules", {
      query: toQuery({ page: query.page, pageSize: query.pageSize }),
    }),

  /** 新建规则（⚠️ 高危：会静默改变告警行为）。 */
  createRule: (payload: SaveLogRulePayload) => api.post<LogRule>("/log/rules", { body: payload }),

  /** 修改规则（含启用 / 停用）。 */
  updateRule: (id: number, payload: SaveLogRulePayload) =>
    api.patch<LogRule>(`/log/rules/${id}`, { body: payload }),
};

/** 供 hooks 复用的信封类型。 */
export type SearchEnvelope = ApiEnvelope<SearchPage>;

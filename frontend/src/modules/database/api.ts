/**
 * Nexora_Database 接口调用。
 *
 * 与后端 4 个 Controller 及 `04-api-contract.md` §二 的 **12 条路由**对应。
 * 本文件只做「路径 + 入参 + 返回类型」映射，**不含业务判断**。
 *
 * ## ⚠️ 必须走共享客户端
 *
 * 与 M08–M13 同一条纪律：**本模块不得出现任何原生 `fetch`** ——
 * 同一个规则两个实现，必然有一条忘了带头（M08 的 O-24）。
 *
 * ## ⚠️ 租户一律取自服务端上下文
 *
 * 所有调用都**不传 `tenantId`**（由后端从会话推导）。
 *
 * ## ⚠️⚠️ 写端点的二次确认范围（`04` §2.4 的三层判据）
 *
 * | 端点 | `confirmed` |
 * |---|---|
 * | 连接 新建 / 修改 / 删除 | **要**（428 机制 —— 决定平台连什么、用谁的凭据） |
 * | **执行查询** | **不要**（对已确认配置的高频只读动作；治理在权限点 + 审计 + 限额） |
 * | 测试连接 | 不要（只读诊断） |
 */

import { api, type PageResult } from "@/lib/api-client";

import type {
  ColumnNode,
  DatabaseConnectionView,
  DatabaseLimits,
  DatabaseNode,
  ExecuteQueryPayload,
  HistoryParams,
  HistoryRecord,
  QueryResultEnvelope,
  SaveConnectionPayload,
  SchemaNode,
  TableListing,
  TestConnectionResult,
  UpdateConnectionPayload,
} from "./types";

/**
 * 把值为 `undefined` / `null` / `""` 的项去掉。
 *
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

export const databaseApi = {
  // ── 连接（端点 1–5）──────────────────────────────────────

  /** 连接列表（分页 —— 含 `credential.username` 与 `serverName`）。 */
  connections: (query: PageQuery) =>
    api.get<PageResult<DatabaseConnectionView>>("/database/connections", {
      query: { page: query.page, pageSize: query.pageSize },
    }),

  /** 新建连接（⚠️ 高危 —— body 必带凭据与 `confirmed`）。 */
  createConnection: (payload: SaveConnectionPayload) =>
    api.post<DatabaseConnectionView>("/database/connections", { body: payload }),

  /** 修改连接（⚠️ 高危 —— `null` 缺省 = 不改；启停走 `status`；凭据成对给 = 轮换）。 */
  updateConnection: (id: number, payload: UpdateConnectionPayload) =>
    api.patch<DatabaseConnectionView>(`/database/connections/${id}`, { body: payload }),

  /** 软删连接（⚠️ 高危 —— 连带软删凭据；需版本与确认）。 */
  deleteConnection: (id: number, version: number, confirmed: boolean) =>
    api.delete<void>(`/database/connections/${id}`, {
      query: { version, confirmed },
    }),

  /** 测试连接（⚠️ **恒 200 的结论信封** —— 失败不是错误码，因此不需要 4xx 处理）。 */
  testConnection: (id: number) =>
    api.post<TestConnectionResult>(`/database/connections/${id}/test`),

  // ── 元数据（端点 6–9 —— 树形懒加载，每层一次调用）────────

  /** 第 1 层：库 / 目录。 */
  databases: (connectionId: number) =>
    api.get<{ databases: DatabaseNode[] }>(`/database/connections/${connectionId}/databases`),

  /** 第 2 层：schema（MySQL 单层返回空）。 */
  schemas: (connectionId: number, database: string | null) =>
    api.get<{ schemas: SchemaNode[] }>(`/database/connections/${connectionId}/schemas`, {
      query: toQuery({ database }),
    }),

  /** 第 3 层：表 / 视图（keyword + limit + `truncated` 位）。 */
  tables: (
    connectionId: number,
    database: string | null,
    schema: string | null,
    keyword: string,
    limit?: number,
  ) =>
    api.get<TableListing>(`/database/connections/${connectionId}/tables`, {
      query: toQuery({ database, schema, keyword, limit }),
    }),

  /** 第 4 层：列。 */
  columns: (connectionId: number, database: string | null, schema: string | null, table: string) =>
    api.get<{ columns: ColumnNode[] }>(`/database/connections/${connectionId}/columns`, {
      query: toQuery({ database, schema, table }),
    }),

  // ── 查询（端点 10–11）────────────────────────────────────

  /** 执行只读 SQL（⚠️ **不要 confirmed** —— 免确认端点）。 */
  execute: (payload: ExecuteQueryPayload) =>
    api.post<QueryResultEnvelope>("/database/query", { body: payload }),

  /** 有效限额（前端**不硬编码** —— 页面文案里的上限值都从这里来）。 */
  limits: () => api.get<DatabaseLimits>("/database/limits"),

  // ── 历史（端点 12）───────────────────────────────────────

  /** 历史分页（五态过滤 + 时间范围；`sqlText` 完整返回）。 */
  history: (params: HistoryParams) =>
    api.get<PageResult<HistoryRecord>>("/database/history", {
      query: toQuery({
        connectionId: params.connectionId,
        status: params.status,
        from: params.from,
        to: params.to,
        page: params.page,
        pageSize: params.pageSize,
      }),
    }),
};

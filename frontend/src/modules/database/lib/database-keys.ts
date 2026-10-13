/**
 * Nexora_Database 的查询 key。
 *
 * ⚠️ **集中在一处**（与 M09–M13 同一约定）：key 散落在各页会让「失效重取」变成**猜**，
 * 而猜错的表现是「改了数据但列表没更新」—— **不报错**。
 */

import type { HistoryParams } from "../types";

export const databaseKeys = {
  /** 全部 key 的前缀（失效整模块用）。 */
  all: ["database"] as const,

  /** 连接列表（⚠️ 参数进 key —— 否则翻页会拿到上一份）。 */
  connections: (page: number, pageSize: number) =>
    [...databaseKeys.all, "connections", page, pageSize] as const,

  /** 上限（端点 11 —— 长时间不变，可久缓存）。 */
  limits: () => [...databaseKeys.all, "limits"] as const,

  /** 元数据四层（⚠️ 每层的父参数进 key —— 否则切连接会拿到旧树）。 */
  databases: (connectionId: number) =>
    [...databaseKeys.all, "metadata", connectionId, "databases"] as const,

  schemas: (connectionId: number, database: string | null) =>
    [...databaseKeys.all, "metadata", connectionId, "schemas", database ?? ""] as const,

  tables: (connectionId: number, database: string | null, schema: string | null, keyword: string) =>
    [
      ...databaseKeys.all,
      "metadata",
      connectionId,
      "tables",
      database ?? "",
      schema ?? "",
      keyword,
    ] as const,

  columns: (connectionId: number, database: string | null, schema: string | null, table: string) =>
    [
      ...databaseKeys.all,
      "metadata",
      connectionId,
      "columns",
      database ?? "",
      schema ?? "",
      table,
    ] as const,

  /** 历史列表（⚠️ 全部筛选参数进 key）。 */
  history: (params: HistoryParams) => [...databaseKeys.all, "history", params] as const,
};

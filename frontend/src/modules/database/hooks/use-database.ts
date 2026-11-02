/**
 * Nexora_Database 的查询与写操作 hook。
 *
 * ## ⚠️ `staleTime` 与数据的节奏对齐
 *
 * 连接列表随用户操作变（增改删后由 mutation 精确失效）——30 秒兜底；
 * **上限（limits）几乎不变** → 缓存 30 分钟；元数据四层（树）按「点开才拉」的
 * 交互，`staleTime` 60 秒 —— 用户重新展开时看到的应该是最近的库结构。
 *
 * ## ⚠️ 测试连接是 mutation（不是 query）
 *
 * 它是**动作**（点一次测一次），且结果不该被缓存 —— TanStack 的 mutation 正合适；
 * mutation 里不失效任何列表（诊断动作不改变数据）。
 *
 * ## ⚠️ 写操作**不失效全模块**
 *
 * 「改一条连接」不该把历史列表也重拉；执行查询只追加历史行 → 只失效 history 前缀。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { databaseApi, type PageQuery } from "../api";
import { databaseKeys } from "../lib/database-keys";
import type {
  ExecuteQueryPayload,
  HistoryParams,
  SaveConnectionPayload,
  UpdateConnectionPayload,
} from "../types";

/** 列表页的统一页大小。 */
export const DATABASE_PAGE_SIZE = 20;

/**
 * 「选择器」用的取数上限 —— **不是列表页的大小**。
 *
 * ## ⚠️⚠️ 为什么必须比列表页大（2026-11-02 实测）
 *
 * Schema 浏览页的连接下拉原先复用 `useDatabaseConnections(1)`（**只取 20 条**）。
 * 而各模块列表按 **id 升序** ⇒ **新建的连接在最后一页**：
 * e2e 库里有 40+ 条连接时，刚建的连接**根本不出现在下拉里**，
 * 用户会以为「建失败了」（实测 e2e 报「下拉里没有 e2e-db-885960，共 20 个」）。
 *
 * ⚠️ 与 M13 规则页的「源下拉取 `pageSize: 100`」**同一手法** ——
 * 下拉是「从已有项里挑一个」，不是「浏览列表」，不该受列表分页约束。
 *
 * ⚠️ **局限（如实）**：100 仍是上限。连接数超过 100 时应改成**搜索式选择器**
 * （或后端提供不分页的轻量端点）。这里先对齐既有手法，不新造机制。
 */
export const CONNECTION_OPTION_PAGE_SIZE = 100;

/** 连接列表。 */
export function useDatabaseConnections(page: number) {
  return useQuery({
    queryKey: databaseKeys.connections(page, DATABASE_PAGE_SIZE),
    queryFn: () => databaseApi.connections({ page, pageSize: DATABASE_PAGE_SIZE }),
    staleTime: 30_000,
  });
}

/**
 * 连接**下拉选项**（比列表页大一页）。
 *
 * ⚠️ 与 {@link useDatabaseConnections} 的 key **必须不同**（页大小不同）——
 * 否则两者共用缓存，下拉会拿到列表页那 20 条（正是本函数要修的问题）。
 *
 * @returns 连接列表查询（{@link CONNECTION_OPTION_PAGE_SIZE} 条）
 */
export function useConnectionOptions() {
  return useQuery({
    queryKey: databaseKeys.connections(1, CONNECTION_OPTION_PAGE_SIZE),
    queryFn: () => databaseApi.connections({ page: 1, pageSize: CONNECTION_OPTION_PAGE_SIZE }),
    staleTime: 30_000,
  });
}

/**
 * 有效限额（端点 11 —— 几乎不变）。
 *
 * @param enabled 是否启用（无权限的页面不必请求）
 */
export function useDatabaseLimits(enabled = true) {
  return useQuery({
    queryKey: databaseKeys.limits(),
    queryFn: () => databaseApi.limits(),
    staleTime: 30 * 60_000,
    enabled,
  });
}

/** 新建连接（⚠️ 高危 —— 调用方负责带 `confirmed`）。 */
export function useCreateConnection() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: SaveConnectionPayload) => databaseApi.createConnection(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...databaseKeys.all, "connections"] });
    },
  });
}

/** 修改连接（⚠️ 高危 —— 含启停与凭据轮换）。 */
export function useUpdateConnection() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, payload }: { id: number; payload: UpdateConnectionPayload }) =>
      databaseApi.updateConnection(id, payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...databaseKeys.all, "connections"] });
    },
  });
}

/** 软删连接（⚠️ 高危 —— 连带软删凭据）。 */
export function useDeleteConnection() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, confirmed }: { id: number; version: number; confirmed: boolean }) =>
      databaseApi.deleteConnection(id, version, confirmed),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...databaseKeys.all, "connections"] });
    },
  });
}

/** 测试连接（结论信封恒 200 —— 成功/失败都在 `data` 里）。 */
export function useTestConnection() {
  return useMutation({ mutationFn: (id: number) => databaseApi.testConnection(id) });
}

// ── 元数据四层（点开才拉 —— `enabled` 由树节点控制）─────────

/**
 * 第 1 层：库列表。
 *
 * @param connectionId 连接（null = 未选，不请求）
 */
export function useDatabases(connectionId: number | null) {
  return useQuery({
    queryKey: databaseKeys.databases(connectionId ?? 0),
    queryFn: () => databaseApi.databases(connectionId as number),
    enabled: connectionId !== null,
    staleTime: 60_000,
  });
}

/** 第 2 层：schema 列表。 */
export function useSchemas(connectionId: number | null, database: string | null, enabled: boolean) {
  return useQuery({
    queryKey: databaseKeys.schemas(connectionId ?? 0, database),
    queryFn: () => databaseApi.schemas(connectionId as number, database),
    enabled: connectionId !== null && enabled,
    staleTime: 60_000,
  });
}

/** 第 3 层：表列表（keyword 过滤 + truncated 位）。 */
export function useTables(
  connectionId: number | null,
  database: string | null,
  schema: string | null,
  keyword: string,
  enabled: boolean,
) {
  return useQuery({
    queryKey: databaseKeys.tables(connectionId ?? 0, database, schema, keyword),
    queryFn: () => databaseApi.tables(connectionId as number, database, schema, keyword),
    enabled: connectionId !== null && enabled,
    staleTime: 60_000,
  });
}

/** 第 4 层：列列表。 */
export function useColumns(
  connectionId: number | null,
  database: string | null,
  schema: string | null,
  table: string | null,
) {
  return useQuery({
    queryKey: databaseKeys.columns(connectionId ?? 0, database, schema, table ?? ""),
    queryFn: () => databaseApi.columns(connectionId as number, database, schema, table as string),
    enabled: connectionId !== null && table !== null,
    staleTime: 60_000,
  });
}

// ── 查询与历史 ─────────────────────────────────────────────

/** 执行只读 SQL（⚠️ **不带 confirmed** —— 免确认端点；成功后只失效历史前缀）。 */
export function useExecuteQuery() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: ExecuteQueryPayload) => databaseApi.execute(payload),
    onSuccess: () => {
      // 执行会追加一条历史 —— 只失效历史（不动连接与元数据）
      void queryClient.invalidateQueries({ queryKey: [...databaseKeys.all, "history"] });
    },
  });
}

/**
 * 历史分页。
 *
 * @param params 筛选 + 分页（时间范围由页面用共享 `TimeRangePicker` 维护）
 * @param enabled 是否启用（无权限的页面不必请求）
 */
export function useQueryHistory(params: HistoryParams, enabled = true) {
  return useQuery({
    queryKey: databaseKeys.history(params),
    queryFn: () => databaseApi.history(params),
    staleTime: 15_000,
    enabled,
  });
}

/** 连接分页参数类型再导出（页面用）。 */
export type { PageQuery };

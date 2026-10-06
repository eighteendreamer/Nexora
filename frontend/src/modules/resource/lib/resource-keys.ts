/**
 * Nexora_Resource 的 queryKey 工厂。
 *
 * **所有 key 都以 `["resource", ...]` 开头**，因此「失效整个模块的缓存」
 * 只需要 `resourceKeys.all`。
 *
 * ## 为什么把 queryKey 集中在这个文件
 *
 * 与 M06–M10 同一理由：一次写操作往往要失效「列表 + 详情 + 轮次」三类缓存。
 * 若 key 分散在多个文件里，每个写操作都要 import 多个模块才能拼出正确的 key，
 * **漏一个就是「某个视图不刷新」**这类只在特定路径下复现的缺陷。
 *
 * ## ⚠️ 容器与应用的 key **必须带完整筛选条件**
 *
 * 它们的列表是**跨服务器**的（`serverId` 是筛选条件之一）——
 * 若 key 只带 `pageNumber`，切换服务器筛选时会**命中上一条服务器的缓存**，
 * 表现为「切了服务器但列表没变」。
 */
import type { ApplicationListQuery, ContainerListQuery } from "../types";

export const resourceKeys = {
  /** 本模块所有缓存的根。写操作一律失效它。 */
  all: ["resource"] as const,

  // ── 资源清单 ────────────────────────────────────────────────────
  serverResources: (serverId: number) => [...resourceKeys.all, "server", serverId] as const,

  containers: (query: ContainerListQuery) =>
    [...resourceKeys.all, "containers", query] as const,

  applications: (query: ApplicationListQuery) =>
    [...resourceKeys.all, "applications", query] as const,

  // ── 发现 ────────────────────────────────────────────────────────
  runs: (serverId: number, pageNumber: number, pageSize: number) =>
    [...resourceKeys.all, "runs", serverId, pageNumber, pageSize] as const,
  runDetail: (runId: number) => [...resourceKeys.all, "run", runId] as const,

  // ── 按需拉取（**不落库，因此不进缓存失效的考虑范围**）──────────
  processes: (serverId: number, limit: number) =>
    [...resourceKeys.all, "processes", serverId, limit] as const,
} as const;

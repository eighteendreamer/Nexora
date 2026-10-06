/**
 * 服务器模块的 queryKey 工厂。
 *
 * **所有 key 都以 `["server", ...]` 开头**，因此「失效整个模块的缓存」
 * 只需要 `serverKeys.all`。
 *
 * ## 为什么把 queryKey 集中在这个文件
 *
 * 与 M06–M09 同一理由：一次写操作往往要失效
 * 「列表 + 详情 + 端口 + 指标 + 命令历史」五类缓存。
 * 若 key 分散在六个文件里，每个写操作都要 import 六个模块才能拼出正确的 key，
 * **漏一个就是「某个视图不刷新」**这类只在特定路径下复现的缺陷。
 *
 * ## ⚠️ 凭据 / 分组 / 标签是**跨服务器**的配置
 *
 * 它们不隶属于某一台服务器（一个凭据可以被 3 台服务器引用），
 * 因此它们的 key **不带 serverId**。
 * 把它们挂到 `detail(serverId)` 之下会让「改一个分组」只失效一台服务器的缓存。
 */
import type { ServerListQuery } from "../types";

export const serverKeys = {
  /** 本模块所有缓存的根。写操作一律失效它。 */
  all: ["server"] as const,

  // ── 服务器列表与详情 ────────────────────────────────────────────
  lists: () => [...serverKeys.all, "list"] as const,
  list: (query: ServerListQuery) => [...serverKeys.lists(), query] as const,
  details: () => [...serverKeys.all, "detail"] as const,
  detail: (serverId: number) => [...serverKeys.details(), serverId] as const,

  // ── 观测 ────────────────────────────────────────────────────────
  ports: (serverId: number) => [...serverKeys.all, "ports", serverId] as const,
  metrics: (serverId: number, from?: string, to?: string) =>
    [...serverKeys.all, "metrics", serverId, from ?? null, to ?? null] as const,
  commandHistory: (serverId: number, pageNumber: number, pageSize: number) =>
    [...serverKeys.all, "commands", serverId, pageNumber, pageSize] as const,

  // ── 服务器自己的标签 ────────────────────────────────────────────
  serverTags: (serverId: number) => [...serverKeys.all, "server-tags", serverId] as const,

  // ── 跨服务器的配置（**不带 serverId**）──────────────────────────
  credentials: () => [...serverKeys.all, "credentials"] as const,
  groups: () => [...serverKeys.all, "groups"] as const,
  tags: () => [...serverKeys.all, "tags"] as const,
} as const;

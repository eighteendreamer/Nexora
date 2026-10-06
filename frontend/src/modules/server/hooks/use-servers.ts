/**
 * 服务器模块的读 hook。
 *
 * ## ⚠️ 指标曲线的窗口固定为最近 24 小时
 *
 * `07-ui-pages.md` §2.2 的区块 2 写的是「最近 24h」。
 * 后端的 `metrics` 接口会把**超过 7 天**的窗口**夹紧**到 7 天（不报错），
 * 因此 24 小时不会触发夹紧 —— 但前端**不应该**依赖这个细节：
 * 窗口由本文件显式传 `from` / `to`，而不是「让后端给默认值」。
 * 后端的默认窗口是 **1 小时**（`DEFAULT_WINDOW`），与界面上的「24 小时」不符。
 */
import { useQuery } from "@tanstack/react-query";

import { serverApi } from "../api";
import type { ServerListQuery } from "../types";

import { serverKeys } from "./use-server-keys";

/** 指标曲线的窗口：24 小时。 */
const METRIC_WINDOW_HOURS = 24;

/**
 * 服务器列表。
 *
 * @param query   查询参数
 * @param enabled 是否启用
 * @returns TanStack Query 结果
 */
export function useServers(query: ServerListQuery = {}, enabled = true) {
  return useQuery({
    queryKey: serverKeys.list(query),
    queryFn: () => serverApi.list(query),
    enabled,
  });
}

/**
 * 服务器详情（含端口与最近指标）。
 *
 * @param serverId 服务器标识
 * @returns TanStack Query 结果
 */
export function useServerDetail(serverId: number) {
  return useQuery({
    queryKey: serverKeys.detail(serverId),
    queryFn: () => serverApi.detail(serverId),
    enabled: Number.isFinite(serverId) && serverId > 0,
  });
}

/**
 * 监听端口列表。
 *
 * @param serverId 服务器标识
 * @param enabled  是否启用
 * @returns TanStack Query 结果
 */
export function useServerPorts(serverId: number, enabled = true) {
  return useQuery({
    queryKey: serverKeys.ports(serverId),
    queryFn: () => serverApi.ports(serverId),
    enabled: enabled && Number.isFinite(serverId) && serverId > 0,
  });
}

/**
 * 指标样本（最近 24 小时，按时间升序）。
 *
 * @param serverId 服务器标识
 * @param enabled  是否启用
 * @returns TanStack Query 结果
 */
export function useServerMetrics(serverId: number, enabled = true) {
  const to = new Date();
  const from = new Date(to.getTime() - METRIC_WINDOW_HOURS * 3600 * 1000);
  // ⚠️ 把窗口**取整到分钟**再进 queryKey —— 否则每次渲染都是一个新 key，
  //    TanStack Query 会把它们当成不同的查询，缓存永远不命中（表现为「一直 loading」）
  const fromIso = toMinute(from);
  const toIso = toMinute(to);
  return useQuery({
    queryKey: serverKeys.metrics(serverId, fromIso, toIso),
    queryFn: () => serverApi.metrics(serverId, fromIso, toIso),
    enabled: enabled && Number.isFinite(serverId) && serverId > 0,
  });
}

/**
 * 命令历史（**不含命令全文**）。
 *
 * @param serverId   服务器标识
 * @param pageNumber 页码
 * @param pageSize   每页条数
 * @returns TanStack Query 结果
 */
export function useServerCommandHistory(serverId: number, pageNumber = 1, pageSize = 20) {
  return useQuery({
    queryKey: serverKeys.commandHistory(serverId, pageNumber, pageSize),
    queryFn: () => serverApi.commandHistory(serverId, pageNumber, pageSize),
    enabled: Number.isFinite(serverId) && serverId > 0,
  });
}

/**
 * 某服务器的标签（**完整的标签对象**）。
 *
 * @param serverId 服务器标识
 * @returns TanStack Query 结果
 */
export function useServerTags(serverId: number) {
  return useQuery({
    queryKey: serverKeys.serverTags(serverId),
    queryFn: () => serverApi.listServerTags(serverId),
    enabled: Number.isFinite(serverId) && serverId > 0,
  });
}

/**
 * 把时间取整到分钟（让 queryKey 稳定）。
 *
 * @param date 时间
 * @returns ISO 串（秒与毫秒归零）
 */
function toMinute(date: Date): string {
  const rounded = new Date(date);
  rounded.setSeconds(0, 0);
  return rounded.toISOString();
}

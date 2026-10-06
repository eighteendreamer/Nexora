/**
 * Nexora_Resource 的读 hook。
 *
 * ## ⚠️⚠️ 发现是**异步**的，因此这里有一个**轮询** hook
 *
 * `04-api-contract` §1.3：一次发现最多 120 秒，而反向代理的默认读超时是 60 秒 ——
 * 同步等待会看到 504，而发现**其实还在跑**。
 * 因此 `triggerDiscovery` 返回 202 + `runId`，前端**轮询**
 * `GET /discovery-runs/{runId}` 直到 `status !== "RUNNING"`。
 *
 * ## ⚠️⚠️ 轮询必须能停
 *
 * `07-ui-pages` §3.2 要求「终态时显示结果」——
 * 因此轮询间隔由**响应里的 `status`** 决定（见 {@link useDiscoveryRunDetail}），
 * 而不是一个固定的无限轮询。
 * ⚠️ 无限轮询在发现失败时会**一直打接口**，而用户看不到任何变化。
 *
 * ## ⚠️ 进程是**按需拉取**的，不进缓存失效的考虑范围
 *
 * 它不落库（`00-scope` D6），每拉一次都是一份新的即时快照 ——
 * 因此它的 `staleTime` 为 0，且**只在页面真的要看时才启用**。
 */
import { useQuery } from "@tanstack/react-query";
import { useRef } from "react";

import { resourceApi } from "../api";
import { resourceKeys } from "../lib/resource-keys";
import type { ApplicationListQuery, ContainerListQuery } from "../types";

/** 发现轮询的间隔（`07-ui-pages` §3.2：每 1.5 秒）。 */
const DISCOVERY_POLL_INTERVAL_MS = 1500;

/**
 * 轮询的**总时长上限**（`09-test-plan` §七 用例 229–233 要求「轮询上限」）。
 *
 * ⚠️⚠️ 为什么是 **150 秒**而不是计划里写的 120 秒：
 * 后端发现脚本的超时是 **120 秒**（`DiscoveryService.DISCOVERY_TIMEOUT`）——
 * 也就是说，**终态恰好可能在 120 秒才到达**。
 * 若把上限设成 120 秒，前端会在答案到达的那一刻**停止轮询**，
 * 表现为「转了一分多钟然后什么都没显示」。
 *
 * ⚠️ 而没有上限则更坏：若某个轮次因为异常**卡在 `RUNNING`**（僵尸行），
 * 页面会**永远每 1.5 秒打一次接口**，而用户看不到任何变化。
 *
 * **判据：轮询的上限必须<u>大于</u>被轮询操作自身的超时，且必须存在。**
 */
const DISCOVERY_POLL_MAX_MS = 150_000;

/**
 * 一台服务器的完整资源（6 类一次给）。
 *
 * @param serverId 服务器标识
 * @param enabled  是否启用
 * @returns TanStack Query 结果
 */
export function useServerResources(serverId: number, enabled = true) {
  return useQuery({
    queryKey: resourceKeys.serverResources(serverId),
    queryFn: () => resourceApi.serverResources(serverId),
    enabled: enabled && Number.isFinite(serverId) && serverId > 0,
  });
}

/**
 * 跨服务器容器列表。
 *
 * @param query 查询参数
 * @param enabled 是否启用
 * @returns TanStack Query 结果
 */
export function useContainerList(query: ContainerListQuery = {}, enabled = true) {
  return useQuery({
    queryKey: resourceKeys.containers(query),
    queryFn: () => resourceApi.listContainers(query),
    enabled,
  });
}

/**
 * 跨服务器应用列表（含**读时现算**的建议）。
 *
 * @param query 查询参数
 * @param enabled 是否启用
 * @returns TanStack Query 结果
 */
export function useApplicationList(query: ApplicationListQuery = {}, enabled = true) {
  return useQuery({
    queryKey: resourceKeys.applications(query),
    queryFn: () => resourceApi.listApplications(query),
    enabled,
  });
}

/**
 * 发现轮次历史。
 *
 * @param serverId   服务器标识
 * @param pageNumber 页码
 * @param pageSize   每页条数
 * @param enabled    是否启用
 * @returns TanStack Query 结果
 */
export function useDiscoveryRuns(
  serverId: number,
  pageNumber = 1,
  pageSize = 20,
  enabled = true,
) {
  return useQuery({
    queryKey: resourceKeys.runs(serverId, pageNumber, pageSize),
    queryFn: () => resourceApi.listRuns(serverId, pageNumber, pageSize),
    enabled: enabled && Number.isFinite(serverId) && serverId > 0,
  });
}

/**
 * 轮次详情（**可选轮询**）。
 *
 * ⚠️ 轮询由**响应里的 `status`** 决定何时停 ——
 * 终态（`SUCCEEDED` / `PARTIAL` / `FAILED`）一到就停，
 * 否则发现失败时会一直打接口而用户看不到任何变化。
 *
 * @param runId 轮次标识（`null` 表示还没有轮次）
 * @param poll  是否轮询（**只有「刚触发」的那一次才需要**）
 * @returns TanStack Query 结果
 */
export function useDiscoveryRunDetail(runId: number | null, poll = false) {
  // ⚠️ 轮询的起点（**不能**用 `dataUpdatedAt` —— 它每次响应都会变，
  //    那样「上限」永远不会到达）
  const pollStartedAt = useRef<number | null>(null);

  return useQuery({
    queryKey: resourceKeys.runDetail(runId ?? 0),
    queryFn: () => resourceApi.runDetail(runId as number),
    enabled: runId !== null && Number.isFinite(runId) && runId > 0,
    refetchInterval: (query) => {
      if (!poll) {
        pollStartedAt.current = null;
        return false;
      }
      const status = query.state.data?.status;
      if (status !== undefined && status !== "RUNNING") {
        // 终态 → 停
        pollStartedAt.current = null;
        return false;
      }
      // ⚠️ 上限：防「僵尸 RUNNING 行」让页面永远打接口（见 DISCOVERY_POLL_MAX_MS）
      if (pollStartedAt.current === null) {
        pollStartedAt.current = Date.now();
      }
      if (Date.now() - pollStartedAt.current > DISCOVERY_POLL_MAX_MS) {
        return false;
      }
      // ⚠️ 还没拿到第一次响应时**继续轮询**（否则首帧就停了）
      return DISCOVERY_POLL_INTERVAL_MS;
    },
  });
}

/**
 * 进程列表（**实时拉取，不保存历史**）。
 *
 * @param serverId 服务器标识
 * @param limit    最多多少条
 * @param enabled  是否启用（**必须先选服务器**）
 * @returns TanStack Query 结果
 */
export function useProcesses(serverId: number | null, limit: number, enabled = true) {
  return useQuery({
    queryKey: resourceKeys.processes(serverId ?? 0, limit),
    queryFn: () => resourceApi.processes(serverId as number, limit),
    enabled: enabled && serverId !== null && Number.isFinite(serverId) && serverId > 0,
    // ⚠️ 它是即时快照 —— 缓存住会让用户以为「进程一直是这样」
    staleTime: 0,
    gcTime: 0,
  });
}

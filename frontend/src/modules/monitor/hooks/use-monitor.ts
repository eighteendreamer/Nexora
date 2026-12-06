/**
 * Nexora_Monitor 的查询与写操作 hook。
 *
 * ## ⚠️⚠️ 「窗口内没有数据」不是错误
 *
 * 后端对「窗口内没有样本」返回 **200 + 空数组 / `null`**
 * （`04-api-contract` §4.1：报 404 会让前端把它当异常）。
 * 因此本文件**不把空结果转成错误** —— 页面自己决定怎么画（断点 / 「—」）。
 *
 * ## ⚠️ `staleTime` 与刷新节奏对齐后端的聚合周期
 *
 * 聚合是**每分钟**跑一轮（`01` D102），因此指标序列的 `staleTime` 取 60 秒 ——
 * 更短只会让同一个数据被反复拉取，**不会**让曲线更新得更快。
 *
 * ## ⚠️ 写操作**不在这里做「有效化猜谜」**
 *
 * 每个 mutation 的 `onSuccess` 精确失效它会影响的那组 key
 * （probes / probe-results / alerts / rules）—— **不失效全模块**，
 * 否则一次「确认告警」会把正在看的指标曲线也重新拉一遍。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { monitorApi, type MetricSeriesQuery, type PageQuery } from "../api";
import { monitorKeys } from "../lib/monitor-keys";
import { monitorPollIntervalMs } from "../lib/monitor-poll";
import type { AlertSeverity, AlertState } from "../types";

/** 后端的聚合周期（秒）—— 与 `nexora.monitor.aggregation.interval-seconds` 一致。 */
const AGGREGATION_INTERVAL_MS = 60_000;

/** 列表页的统一页大小。 */
export const MONITOR_PAGE_SIZE = 20;

/**
 * 总览。
 *
 * ⚠️ `alertCounts` **四个键都在**（服务端补零）—— 页面不必处理「键有时不在」。
 */
export function useMonitorOverview() {
  return useQuery({
    queryKey: monitorKeys.overview(),
    queryFn: () => monitorApi.overview(),
    staleTime: AGGREGATION_INTERVAL_MS,
  });
}

/**
 * 指标清单（端点 4）。
 *
 * ⚠️ 它是**前端图表配置的唯一来源** —— 单位、聚合方式都从它来，
 * **不硬编码**（硬编码会让「加一个指标要改两处」）。
 */
export function useMetricKinds() {
  return useQuery({
    queryKey: monitorKeys.metricKinds(),
    queryFn: () => monitorApi.metricKinds(),
    // ⚠️ 指标清单是**领域知识的镜像**，几乎不变 —— 缓存久一点没有风险。
    staleTime: 30 * 60_000,
  });
}

/**
 * 指标序列（端点 2）。
 *
 * ⚠️ `enabled` 用来在「还没选服务器 / 指标」时**不发请求** ——
 * 否则会发一次必然 400 的调用（`kind` 为空）。
 *
 * @param serverId 服务器标识（可为 `null` = 还没选）
 * @param query    查询参数（`kind` 必须有值才发请求）
 */
export function useMetricSeries(serverId: number | null, query: MetricSeriesQuery | null) {
  return useQuery({
    queryKey: monitorKeys.series(serverId ?? 0, query?.kind ?? "", query?.dimension),
    queryFn: () => monitorApi.series(serverId as number, query as MetricSeriesQuery),
    enabled: serverId !== null && query !== null && query.kind !== "",
    staleTime: AGGREGATION_INTERVAL_MS,
  });
}

/**
 * 最新一份样本（端点 3）。
 *
 * ⚠️ 返回值可能是 `null`（从未采过）—— **不是错误**。
 *
 * @param serverId 服务器标识（可为 `null`）
 */
export function useLatestSample(serverId: number | null) {
  return useQuery({
    queryKey: monitorKeys.latest(serverId ?? 0),
    // ⚠️⚠️ 2026-11-02 修（真实缺陷）：`monitorApi.latest` 声明返回 `LatestSample | null`，
    //    但后端**没有任何采样时**返回的信封里**没有 `data` 字段**，
    //    而 `api.get` 直接取 `payload.data` ⇒ 得到 **`undefined`**。
    //    React Query 对 `undefined` 会抛
    //    「Query data cannot be undefined」（浏览器 console.error，e2e 会抓到）。
    //    ⇒ 这里兜底成 `null`（与类型声明一致：「没有采样」是一个**有效答案**）。
    //    ⚠️ 没有把它当错误 —— 「服务器刚接入、还没采到」是正常状态。
    queryFn: async () => (await monitorApi.latest(serverId as number)) ?? null,
    enabled: serverId !== null,
    staleTime: AGGREGATION_INTERVAL_MS,
  });
}

/**
 * 探测项列表（端点 5）。
 *
 * @param page     页码
 * @param pageSize 页大小
 */
export function useProbes(page: number, pageSize: number = MONITOR_PAGE_SIZE) {
  return useQuery({
    queryKey: monitorKeys.probes(page, pageSize),
    queryFn: () => monitorApi.listProbes({ page, pageSize }),
  });
}

/**
 * 某个探测项的记录（端点 9）。
 *
 * @param probeId  探测项标识（`null` = 不发请求）
 * @param page     页码
 * @param pageSize 页大小
 */
export function useProbeResults(
  probeId: number | null,
  page: number,
  pageSize: number = MONITOR_PAGE_SIZE,
) {
  return useQuery({
    queryKey: monitorKeys.probeResults(probeId ?? 0, page, pageSize),
    queryFn: () => monitorApi.listProbeResults(probeId as number, { page, pageSize }),
    enabled: probeId !== null,
  });
}

/** 告警列表的筛选条件。 */
export interface AlertFilters {
  state?: AlertState;
  severity?: AlertSeverity;
}

/**
 * 告警列表（端点 10）。
 *
 * ⚠️ 筛选条件进 **key** —— 否则改了筛选会拿到上一组条件的结果（`monitor-keys` 的同一纪律）。
 *
 * ⚠️ **自动轮询**（`09-test-plan` 用例 514）：告警是「需要及时看到」的数据，
 * 靠用户手动刷新不现实。间隔由 {@link monitorPollIntervalMs} 决定（可配，默认 30s）。
 * 只给**告警**加轮询，不给全部列表加 —— 轮询每一张表等于把「看页面」变成压测。
 *
 * @param filters  筛选条件
 * @param page     页码
 * @param pageSize 页大小
 */
export function useAlerts(
  filters: AlertFilters,
  page: number,
  pageSize: number = MONITOR_PAGE_SIZE,
) {
  return useQuery({
    queryKey: monitorKeys.alerts(filters.state, filters.severity, page),
    queryFn: () =>
      monitorApi.listAlerts({
        state: filters.state,
        severity: filters.severity,
        page,
        pageSize,
      }),
    refetchInterval: monitorPollIntervalMs(),
  });
}

/** 单条告警历史事件轨迹。 */
export function useAlertEvents(alertId: number | null) {
  return useQuery({
    queryKey: monitorKeys.alertEvents(alertId ?? 0),
    queryFn: () => monitorApi.alertEvents(alertId!),
    enabled: alertId !== null,
  });
}

/**
 * 规则列表（端点 13）。
 *
 * @param page     页码
 * @param pageSize 页大小
 */
export function useRules(page: number, pageSize: number = MONITOR_PAGE_SIZE) {
  return useQuery({
    queryKey: monitorKeys.rules(page, pageSize),
    queryFn: () => monitorApi.listRules({ page, pageSize }),
  });
}

/**
 * 新建 / 修改探测项（端点 6 / 7）。
 *
 * ⚠️ `body` 的 `confirmed` 由调用方在**二次确认之后**置为 `true` ——
 * 后端缺它返回 **428**（不是 400），因此不能在提交时就地补默认值。
 */
export function useSaveProbe() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body }: { id: number | null; body: Record<string, unknown> }) =>
      id === null ? monitorApi.createProbe(body) : monitorApi.updateProbe(id, body),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...monitorKeys.all, "probes"] });
    },
  });
}

/**
 * 立即探测一次（端点 8）。
 *
 * ⚠️⚠️ **探测失败仍返回 200** —— 界面必须看返回值里的 `success` 字段，
 * **不能**用 mutation 的错误状态判断成败（错误状态只表示「这次调用本身失败了」）。
 */
export function useRunProbe() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, confirmed }: { id: number; confirmed: boolean }) =>
      monitorApi.runProbe(id, confirmed),
    onSuccess: (_result, variables) => {
      void queryClient.invalidateQueries({
        queryKey: [...monitorKeys.all, "probe-results", variables.id],
      });
    },
  });
}

/**
 * 确认告警（端点 12）。
 *
 * ⚠️ 它**不改变通知行为**（后端刻意与「静默」分开）—— 界面上也要分开表述。
 */
export function useAcknowledgeAlert() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => monitorApi.acknowledgeAlert(id),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...monitorKeys.all, "alerts"] });
    },
  });
}

/**
 * 静默告警（端点 11）。
 *
 * ⚠️ 它**会改变通知行为**（沉默期内不再通知）—— 因此必须二次确认后调用。
 */
export function useSilenceAlert() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, minutes }: { id: number; minutes: number }) =>
      monitorApi.silenceAlert(id, minutes),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...monitorKeys.all, "alerts"] });
    },
  });
}

/**
 * 新建 / 修改规则（端点 14 / `PATCH`）。
 *
 * ⚠️ 改一条规则会**静默改变告警行为**（`05-permission-matrix` §一）——
 * `confirmed` 只在二次确认后置 `true`。
 */
export function useSaveRule() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body }: { id: number | null; body: Record<string, unknown> }) =>
      id === null ? monitorApi.createRule(body) : monitorApi.updateRule(id, body),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...monitorKeys.all, "rules"] });
    },
  });
}

/** 分页查询参数的转发类型（供页面使用，避免直接依赖 `api.ts` 的内部类型）。 */
export type { MetricSeriesQuery, PageQuery };

/** 容器指标的 `staleTime`：**短** —— 它是实时读数，但一次拉取要 2 秒。 */
const CONTAINER_LIVE_STALE_MS = 15_000;

/**
 * 容器实时指标（端点 15）。
 *
 * ## ⚠️ 返回的是**完整信封**而不是 `data`
 *
 * 后端在 cAdvisor 不可达时返回 **200 + 空列表 + `degradations`** ——
 * 页面**必须**拿到 `degradations` 才能区分「未部署 cAdvisor」与「这台机器没有容器」。
 *
 * ## ⚠️ `staleTime` 取 15 秒（不是聚合周期的 60 秒）
 *
 * 它与指标序列**不同**：容器指标是**实时抓取**（不落库、没有聚合周期），
 * 但一次拉取要 2 秒（后端抓两次算速率）——
 * `staleTime` 太短会让「切走再切回」都触发一次 2 秒的请求。
 * 页面提供**手动刷新**按钮，用户要「现在的最新」时点它。
 *
 * @param serverId 服务器标识（`null` = 还没选，不发请求）
 */
export function useContainerMetrics(serverId: number | null) {
  return useQuery({
    queryKey: monitorKeys.containers(serverId ?? 0),
    queryFn: () => monitorApi.containers(serverId as number),
    enabled: serverId !== null,
    staleTime: CONTAINER_LIVE_STALE_MS,
  });
}

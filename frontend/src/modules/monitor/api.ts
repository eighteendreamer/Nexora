/**
 * Nexora_Monitor 接口调用。
 *
 * 与后端 4 个 Controller 及 `04-api-contract.md` §二 的 **15 条路由**对应。
 * 本文件只做「路径 + 入参 + 返回类型」映射，**不含业务判断**。
 *
 * ## ⚠️ 租户一律取自服务端上下文
 *
 * 本文件所有调用都**不传 `tenantId`**（除了 `RequestOptions.tenantId` 那个
 * 「登录类请求专用」的字段，本模块用不到）。做成可传入的参数会让任何持有
 * `monitor:view` 的用户读到别的租户的指标，而这类越权**不会报错**，只会静默串数据。
 *
 * ## ⚠️ 必须走共享客户端
 *
 * 与 M08/M11 同一条纪律：**本模块不得出现任何原生 `fetch`** ——
 * M08 曾为读一个字段自建 `fetch` 路径，结果那条路径**没带 `X-Tenant-Id`**，
 * 整个模块的读接口在前端 400。根因不是「少写一个头」，
 * 而是**同一个规则有了两个实现**。
 *
 * ## ⚠️⚠️ 写端点**全部要二次确认**
 *
 * 探测项与规则的增改、以及「立即探测一次」都让平台**出站请求用户给的地址**或
 * **静默改变告警行为** —— 后端用 `CommandSupport.requireConfirmed` 拦
 * （缺 `confirmed` → **428**，不是 400）。
 * ⚠️ 因此本文件的写函数**必须**接受并透传 `confirmed`。
 */

import { api, type PageResult } from "@/lib/api-client";

import type {
  Alert,
  AlertEvent,
  AlertRule,
  AlertSeverity,
  AlertState,
  ContainerMetrics,
  Granularity,
  LatestSample,
  MetricKindInfo,
  MetricSeries,
  MonitorOverview,
  Probe,
  ProbeResult,
  ProbeRunResult,
} from "./types";

/**
 * 把值为 `undefined` / `null` / `""` 的项去掉。
 *
 * ⚠️ `api-client` 的 `buildUrl` 已经会忽略 `undefined` / `null` / `""` ——
 * 因此本函数只是为了让**调用处**读起来明确（哪些参数是可选的）。
 * ⚠️ **不要发空串**：那会变成「按空关键词筛」，而后端会当成一个**合法但意外**的条件。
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

/** 指标序列的查询参数。 */
export interface MetricSeriesQuery {
  kind: string;
  /** ⚠️ 仅「按挂载点 / 网卡 / 设备」的指标需要 —— 后端两个方向都会校验。 */
  dimension?: string;
  from?: string;
  to?: string;
  /** ⚠️ 与 `granularity` **互斥**（同时给 → 400）。 */
  maxPoints?: number;
  /** ⚠️ 与 `maxPoints` **互斥**。 */
  granularity?: Granularity;
}

/** 分页查询参数。 */
export interface PageQuery {
  page?: number;
  pageSize?: number;
}

export const monitorApi = {
  // ── 指标（读，4 个）────────────────────────────────────────────

  /** 端点 1：总览。 */
  overview: () => api.get<MonitorOverview>("/monitor/overview"),

  /** 端点 2：指标序列（⚠️ 服务端按 `maxPoints` 选档，响应里回显 `granularity`）。 */
  series: (serverId: number, query: MetricSeriesQuery) =>
    api.get<MetricSeries>(`/monitor/servers/${serverId}/metrics`, {
      query: toQuery({
        kind: query.kind,
        dimension: query.dimension,
        from: query.from,
        to: query.to,
        maxPoints: query.maxPoints,
        granularity: query.granularity,
      }),
    }),

  /**
   * 端点 3：最新一份样本（**原样，不聚合**）。
   *
   * ⚠️ 返回类型是 `LatestSample | null` —— 从未采过时后端返回 `data: null`
   * （**不是 404**：「没有数据」是正常结果）。
   */
  latest: (serverId: number) => api.get<LatestSample | null>(`/monitor/servers/${serverId}/latest`),

  /** 端点 4：指标清单（⚠️ 前端**不硬编码**指标知识）。 */
  metricKinds: () => api.get<MetricKindInfo[]>("/monitor/metric-kinds"),

  // ── 探测项（5 个）──────────────────────────────────────────────

  /** 端点 5：探测项列表。 */
  listProbes: (query: PageQuery = {}) =>
    api.get<PageResult<Probe>>("/monitor/probes", {
      query: toQuery({ page: query.page, pageSize: query.pageSize }),
    }),

  /** 端点 6：新建探测项（⚠️ 高危，需 `confirmed`）。 */
  createProbe: (body: Record<string, unknown>) => api.post<Probe>("/monitor/probes", { body }),

  /** 端点 7：修改探测项（⚠️ 高危，需 `confirmed`）。 */
  updateProbe: (id: number, body: Record<string, unknown>) =>
    api.patch<Probe>(`/monitor/probes/${id}`, { body }),

  /**
   * 端点 8：立即探测一次（⚠️ 高危，需 `confirmed`）。
   *
   * ⚠️⚠️ **探测失败仍返回 200** —— 「连不上」正是这个端点要测的东西。
   * 因此调用方**不能**用 `catch` 判断成败，必须看 `success` 字段。
   */
  runProbe: (id: number, confirmed: boolean) =>
    api.post<ProbeRunResult>(`/monitor/probes/${id}/run`, { body: { confirmed } }),

  /** 端点 9：探测记录（倒序）。 */
  listProbeResults: (id: number, query: PageQuery = {}) =>
    api.get<PageResult<ProbeResult>>(`/monitor/probes/${id}/results`, {
      query: toQuery({ page: query.page, pageSize: query.pageSize }),
    }),

  // ── 告警（3 个）────────────────────────────────────────────────

  /** 端点 10：告警列表。 */
  listAlerts: (query: PageQuery & { state?: AlertState; severity?: AlertSeverity } = {}) =>
    api.get<PageResult<Alert>>("/monitor/alerts", {
      query: toQuery({
        state: query.state,
        severity: query.severity,
        page: query.page,
        pageSize: query.pageSize,
      }),
    }),

  /** 端点 11：静默（⚠️ 它**改变**通知行为）。 */
  silenceAlert: (id: number, minutes: number) =>
    api.post<Alert>(`/monitor/alerts/${id}/silence`, { body: { minutes } }),

  /** 端点 12：确认（⚠️ 它**不**改变通知行为 —— 沉默期外仍会通知）。 */
  acknowledgeAlert: (id: number) => api.post<Alert>(`/monitor/alerts/${id}/ack`),

  /** 告警历史轨迹（按时间倒序）。 */
  alertEvents: (id: number, limit = 50) =>
    api.get<AlertEvent[]>(`/monitor/alerts/${id}/events`, { query: { limit } }),

  // ── 规则（3 个）────────────────────────────────────────────────

  /** 端点 13：规则列表。 */
  listRules: (query: PageQuery = {}) =>
    api.get<PageResult<AlertRule>>("/monitor/rules", {
      query: toQuery({ page: query.page, pageSize: query.pageSize }),
    }),

  /** 端点 14：新建规则（⚠️ 高危，需 `confirmed`）。 */
  createRule: (body: Record<string, unknown>) => api.post<AlertRule>("/monitor/rules", { body }),

  /** `PATCH`：修改规则（⚠️ 高危，需 `confirmed`）。 */
  updateRule: (id: number, body: Record<string, unknown>) =>
    api.patch<AlertRule>(`/monitor/rules/${id}`, { body }),

  // ── 容器（1 个）────────────────────────────────────────────────

  /**
   * 端点 15：容器实时指标（cAdvisor）。
   *
   * ## ⚠️ 用 `getEnvelope` 而不是 `get`
   *
   * 后端在 **cAdvisor 不可达时返回 200 + 空列表 + `degradations`** ——
   * 调用方**必须**拿到 `degradations` 才能区分「未部署 cAdvisor」与「这台机器没有容器」。
   * 用 `get` 会把前者的空列表**伪装成**后者（而那是**静默**的）。
   *
   * ⚠️ 它也是本模块**唯一**「实时抓取」的读端点 —— 一次调用约 2 秒（后端抓两次算速率）。
   *
   * @param serverId 服务器标识
   * @returns 完整信封（`data.containers` + `degradations`）
   */
  containers: (serverId: number) =>
    api.getEnvelope<ContainerMetrics>(`/monitor/servers/${serverId}/containers`),
};

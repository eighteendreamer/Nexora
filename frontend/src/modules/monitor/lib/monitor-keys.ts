/**
 * Nexora_Monitor 的查询 key。
 *
 * ⚠️ **集中在一处**（与 M09–M11 同一约定）：
 * key 散落在各页会让「失效重取」变成**猜**，而猜错的表现是
 * 「改了数据但列表没更新」—— **不报错**。
 */

export const monitorKeys = {
  /** 全部 key 的前缀（失效整模块用）。 */
  all: ["monitor"] as const,

  /** 总览。 */
  overview: () => [...monitorKeys.all, "overview"] as const,

  /** 指标清单。 */
  metricKinds: () => [...monitorKeys.all, "metric-kinds"] as const,

  /** 指标序列（⚠️ 参数进 key —— 否则切服务器会拿到上一条的曲线）。 */
  series: (serverId: number, kind: string, dimension: string | undefined) =>
    [...monitorKeys.all, "series", serverId, kind, dimension ?? ""] as const,

  /** 最新样本。 */
  latest: (serverId: number) => [...monitorKeys.all, "latest", serverId] as const,

  /** 探测项列表。 */
  probes: (page: number, pageSize: number) =>
    [...monitorKeys.all, "probes", page, pageSize] as const,

  /** 某个探测项的记录。 */
  probeResults: (probeId: number, page: number, pageSize: number) =>
    [...monitorKeys.all, "probe-results", probeId, page, pageSize] as const,

  /** 告警列表。 */
  alerts: (state: string | undefined, severity: string | undefined, page: number) =>
    [...monitorKeys.all, "alerts", state ?? "", severity ?? "", page] as const,

  /** 单条告警历史轨迹。 */
  alertEvents: (alertId: number) => [...monitorKeys.all, "alert-events", alertId] as const,

  /** 规则列表。 */
  rules: (page: number, pageSize: number) => [...monitorKeys.all, "rules", page, pageSize] as const,

  /** 容器指标（⚠️ `serverId` 进 key —— 否则切服务器会拿到上一台的结果）。 */
  containers: (serverId: number) => [...monitorKeys.all, "containers", serverId] as const,
};

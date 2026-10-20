/** M18 的查询 key（参数进 key —— 否则「切了筛选拿到上一份缓存」）。 */
export const reportKeys = {
  all: ["report"] as const,
  datasets: (keyword: string | null, page: number) =>
    [...reportKeys.all, "datasets", keyword, page] as const,
  dataset: (id: number) => [...reportKeys.all, "datasets", "detail", id] as const,
  charts: (datasetId: number | null, page: number) =>
    [...reportKeys.all, "charts", datasetId, page] as const,
  chart: (id: number) => [...reportKeys.all, "charts", "detail", id] as const,
  dashboards: (page: number) => [...reportKeys.all, "dashboards", page] as const,
  dashboard: (id: number) => [...reportKeys.all, "dashboards", "detail", id] as const,
  limits: () => [...reportKeys.all, "limits"] as const,
};

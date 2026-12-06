/** M18 的查询与写操作 hook（⚠️ 精确失效，不失效全模块）。 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { reportApi, type RunParams } from "../api";
import { reportKeys } from "../lib/report-keys";

/** 列表页统一页大小。 */
export const REPORT_PAGE_SIZE = 20;

export function useReportLimits() {
  return useQuery({
    queryKey: reportKeys.limits(),
    queryFn: () => reportApi.limits(),
    staleTime: 60_000,
  });
}

export function useDatasets(keyword: string | null, page: number) {
  return useQuery({
    queryKey: reportKeys.datasets(keyword, page),
    queryFn: () => reportApi.datasets(keyword, page, REPORT_PAGE_SIZE),
    staleTime: 5_000,
  });
}

export function useCharts(datasetId: number | null, page: number) {
  return useQuery({
    queryKey: reportKeys.charts(datasetId, page),
    queryFn: () => reportApi.charts(datasetId, page, REPORT_PAGE_SIZE),
    staleTime: 5_000,
  });
}

export function useDashboards(page: number) {
  return useQuery({
    queryKey: reportKeys.dashboards(page),
    queryFn: () => reportApi.dashboards(page, REPORT_PAGE_SIZE),
    staleTime: 5_000,
  });
}

export function useCreateDataset() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: reportApi.createDataset,
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...reportKeys.all, "datasets"] });
    },
  });
}

export function useUpdateDataset() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body }: { id: number; body: Record<string, unknown> }) =>
      reportApi.updateDataset(id, body),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...reportKeys.all, "datasets"] });
    },
  });
}

export function useDeleteDataset() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, confirmed }: { id: number; confirmed: boolean }) =>
      reportApi.deleteDataset(id, confirmed),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...reportKeys.all, "datasets"] });
    },
  });
}

export function useValidateDataset() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, params }: { id: number; params: RunParams }) =>
      reportApi.validateDataset(id, params),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...reportKeys.all, "datasets"] });
    },
  });
}

export function useCreateChart() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: reportApi.createChart,
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...reportKeys.all, "charts"] });
      void queryClient.invalidateQueries({ queryKey: [...reportKeys.all, "datasets"] });
    },
  });
}

export function useUpdateChart() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body }: { id: number; body: Record<string, unknown> }) =>
      reportApi.updateChart(id, body),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...reportKeys.all, "charts"] });
    },
  });
}

export function useDeleteChart() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, confirmed }: { id: number; confirmed: boolean }) =>
      reportApi.deleteChart(id, confirmed),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...reportKeys.all, "charts"] });
    },
  });
}

/** 渲染（不改状态 —— 不失效任何查询）。 */
export function useChartData() {
  return useMutation({
    mutationFn: ({ id, params }: { id: number; params: RunParams }) =>
      reportApi.chartData(id, params),
  });
}

export function useCreateDashboard() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: reportApi.createDashboard,
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...reportKeys.all, "dashboards"] });
    },
  });
}

export function useUpdateDashboard() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body }: { id: number; body: Record<string, unknown> }) =>
      reportApi.updateDashboard(id, body),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...reportKeys.all, "dashboards"] });
    },
  });
}

export function useDeleteDashboard() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, confirmed }: { id: number; confirmed: boolean }) =>
      reportApi.deleteDashboard(id, confirmed),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...reportKeys.all, "dashboards"] });
    },
  });
}

export function useDashboardData() {
  return useMutation({
    mutationFn: ({ id, params }: { id: number; params: RunParams }) =>
      reportApi.dashboardData(id, params),
  });
}

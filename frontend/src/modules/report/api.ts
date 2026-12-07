/**
 * Nexora_Report 接口调用（20 端点）。
 *
 * ⚠️ 走共享客户端（本模块**没有**原生 fetch）。
 * ⚠️ 渲染 / 导出用 **POST + body**（参数是对象，放 query 会丢类型）。
 */
import { api, ApiError, buildContextHeaders, type PageResult } from "@/lib/api-client";

import type {
  Chart,
  ChartData,
  Dashboard,
  DashboardData,
  Dataset,
  DatasetValidation,
  ReportLimits,
} from "./types";

/** 运行时参数（渲染 / 校验 / 导出共用）。 */
export interface RunParams {
  params?: Record<string, string>;
}

export const reportApi = {
  limits: () => api.get<ReportLimits>("/report/limits"),

  datasets: (q: string | null, page: number, pageSize: number) =>
    api.get<PageResult<Dataset>>("/report/datasets", {
      query: q === null || q === "" ? { page, pageSize } : { q, page, pageSize },
    }),
  createDataset: (body: {
    name: string;
    description?: string | null;
    connectionId: number;
    projectId?: number | null;
    sqlText: string;
    parameters?: unknown[];
    confirmed: boolean;
  }) => api.post<Dataset>("/report/datasets", { body }),
  dataset: (id: number) => api.get<Dataset>(`/report/datasets/${id}`),
  updateDataset: (id: number, body: Record<string, unknown>) =>
    api.patch<Dataset>(`/report/datasets/${id}`, { body }),
  deleteDataset: (id: number, confirmed: boolean) =>
    api.delete<void>(`/report/datasets/${id}`, { query: { confirmed } }),
  validateDataset: (id: number, params: RunParams) =>
    api.post<DatasetValidation>(`/report/datasets/${id}/validate`, { body: params }),

  charts: (datasetId: number | null, page: number, pageSize: number) =>
    api.get<PageResult<Chart>>("/report/charts", {
      query: datasetId === null ? { page, pageSize } : { datasetId, page, pageSize },
    }),
  createChart: (body: Record<string, unknown>) => api.post<Chart>("/report/charts", { body }),
  chart: (id: number) => api.get<Chart>(`/report/charts/${id}`),
  updateChart: (id: number, body: Record<string, unknown>) =>
    api.patch<Chart>(`/report/charts/${id}`, { body }),
  deleteChart: (id: number, confirmed: boolean) =>
    api.delete<void>(`/report/charts/${id}`, { query: { confirmed } }),
  chartData: (id: number, params: RunParams) =>
    api.post<ChartData>(`/report/charts/${id}/data`, { body: params }),

  dashboards: (page: number, pageSize: number) =>
    api.get<PageResult<Dashboard>>("/report/dashboards", { query: { page, pageSize } }),
  createDashboard: (body: Record<string, unknown>) =>
    api.post<Dashboard>("/report/dashboards", { body }),
  dashboard: (id: number) => api.get<Dashboard>(`/report/dashboards/${id}`),
  updateDashboard: (id: number, body: Record<string, unknown>) =>
    api.patch<Dashboard>(`/report/dashboards/${id}`, { body }),
  deleteDashboard: (id: number, confirmed: boolean) =>
    api.delete<void>(`/report/dashboards/${id}`, { query: { confirmed } }),
  dashboardData: (id: number, params: RunParams) =>
    api.post<DashboardData>(`/report/dashboards/${id}/data`, { body: params }),
};

/**
 * 导出 CSV（⚠️ 唯一需要「拿文件」的端点 —— 不能用共享客户端的 JSON 解析）。
 *
 * ⚠️ 这是本模块唯一的原生 `fetch`，理由与 M19 的上传同款：
 * 它返回的是**文件流**，不是 JSON 信封。
 */
export async function exportCsv(id: number, params: RunParams): Promise<Blob> {
  const response = await fetch(`/api/v1/report/charts/${id}/export.csv`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      ...buildContextHeaders(),
    },
    body: JSON.stringify(params),
  });
  if (!response.ok) {
    try {
      const json = (await response.json()) as {
        code?: string;
        message?: string;
        traceId?: string;
      };
      if (json && typeof json.message === "string" && json.message.trim() !== "") {
        throw new ApiError(
          json.code ?? `HTTP_${response.status}`,
          json.message,
          json.traceId ?? "",
          response.status,
        );
      }
    } catch (err) {
      if (err instanceof ApiError) {
        throw err;
      }
    }
    throw new Error(`导出失败（HTTP ${response.status}）`);
  }
  return response.blob();
}

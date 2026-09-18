/**
 * 高危操作视角相关 TanStack Query 封装。
 *
 * 服务端固定 `highRisk = true`，前端只给时间范围与分页。
 *
 * 该视角是「高危操作必须二次确认」这条规则的**核验入口**：
 * 安全人员用它检查「有没有高危动作没走二次确认」，
 * 因此 `result = DENIED` 的记录与 `SUCCEEDED` 必须能一眼分开。
 */
import { useQuery } from "@tanstack/react-query";

import { auditApi } from "../api";
import type { AuditPageParams } from "../types";

export const highRiskLogKeys = {
  all: ["audit", "high-risk-log"] as const,
  lists: () => [...highRiskLogKeys.all, "list"] as const,
  list: (params: AuditPageParams) => [...highRiskLogKeys.lists(), params] as const,
};

/** 高危操作列表。 */
export function useHighRiskLogList(params: AuditPageParams) {
  return useQuery({
    queryKey: highRiskLogKeys.list(params),
    queryFn: () => auditApi.highRiskLogs(params),
  });
}

/**
 * 登录日志视角相关 TanStack Query 封装。
 *
 * 视角接口与主列表**共享同一个后端查询实现**，只是固定了部分过滤条件
 * （服务端固定动作前缀）。前端因此不传任何维度过滤——传了也不会被采纳，
 * 反而会让人误以为界面上能筛。
 *
 * 统计卡的数据来自 `GET /statistics`：它的窗口上限更严（默认 31 天），
 * 因此 `useLoginStatistics` 需要调用方给出 `enabled`，
 * 在超窗时**不发请求**（而不是发出去等 400）。
 */
import { useQuery } from "@tanstack/react-query";

import { auditApi } from "../api";
import { statisticsAvailable } from "../lib/audit-query";
import type { AuditPageParams, AuditTimeRange } from "../types";

export const loginLogKeys = {
  all: ["audit", "login-log"] as const,
  lists: () => [...loginLogKeys.all, "list"] as const,
  list: (params: AuditPageParams) => [...loginLogKeys.lists(), params] as const,
  statistics: (range: AuditTimeRange) =>
    [...loginLogKeys.all, "statistics", range.from, range.to] as const,
};

/** 登录日志列表。 */
export function useLoginLogList(params: AuditPageParams) {
  return useQuery({
    queryKey: loginLogKeys.list(params),
    queryFn: () => auditApi.loginLogs(params),
  });
}

/**
 * 登录日志的统计卡数据（成功 / 失败 / 登出）。
 *
 * 统计接口不按动作过滤，只给 Top N；三项登录动作从中取，
 * 取不到时界面显示「—」而不是 0——「未进入 Top N」与「确实是 0 条」是两回事。
 */
export function useLoginStatistics(range: AuditTimeRange) {
  return useQuery({
    queryKey: loginLogKeys.statistics(range),
    queryFn: () => auditApi.statistics(range.from, range.to),
    enabled: statisticsAvailable(range),
  });
}

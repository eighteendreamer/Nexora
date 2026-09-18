/**
 * 审计查询相关 TanStack Query 封装（主接口）。
 *
 * queryKey 集中定义，避免缓存失效不干净。审计数据**只读且不可变**，
 * 因此本文件没有 mutation——这也是一个设计声明：没有写入入口可写。
 *
 * 详情接口（`GET /logs/{id}?occurredAt=`）不在本文件提供 hook：
 * 详情响应与列表项**同构**，而审计记录不可变，因此详情抽屉直接用列表行即可，
 * 再发一次请求纯属浪费。确需按分区键重新取权威数据时，
 * 用 `auditApi.logDetail` 即可（`occurredAt` 是必填的定位参数）。
 */
import { useQuery } from "@tanstack/react-query";

import { auditApi } from "../api";
import type { AuditListParams } from "../types";

export const auditLogKeys = {
  all: ["audit", "log"] as const,
  lists: () => [...auditLogKeys.all, "list"] as const,
  list: (params: AuditListParams) => [...auditLogKeys.lists(), params] as const,
};

/**
 * 审计列表。
 *
 * `params.from` / `params.to` 必须非空：后端强制要求时间范围，
 * 缺失会返回 `AUDIT_QUERY_TIME_RANGE_REQUIRED`。调用方（页面）负责
 * 用 `validateTimeRange` 在提交前就拦住空值与超限。
 */
export function useAuditLogList(params: AuditListParams) {
  return useQuery({
    queryKey: auditLogKeys.list(params),
    queryFn: () => auditApi.logs(params),
  });
}

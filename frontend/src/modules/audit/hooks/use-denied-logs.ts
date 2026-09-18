/**
 * 权限拒绝视角相关 TanStack Query 封装。
 *
 * 服务端固定 `result = DENIED`，前端只给时间范围与分页。
 *
 * **刻意不做去重**（与后端一致）：重复的拒绝记录是真实信号。
 * 「连续多条同一用户对同一权限的拒绝」是异常信号，去重会把它抹平。
 */
import { useQuery } from "@tanstack/react-query";

import { auditApi } from "../api";
import type { AuditPageParams } from "../types";

export const deniedLogKeys = {
  all: ["audit", "denied-log"] as const,
  lists: () => [...deniedLogKeys.all, "list"] as const,
  list: (params: AuditPageParams) => [...deniedLogKeys.lists(), params] as const,
};

/** 权限拒绝列表。 */
export function useDeniedLogList(params: AuditPageParams) {
  return useQuery({
    queryKey: deniedLogKeys.list(params),
    queryFn: () => auditApi.deniedLogs(params),
  });
}

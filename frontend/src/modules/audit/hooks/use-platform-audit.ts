/**
 * 平台级审计（跨租户）相关 TanStack Query 封装。
 *
 * **每次查询都会在后端产生一条审计记录**（`highRisk = true`，决策 D69），
 * 这是设计意图而不是副作用：平台方看谁的审计，这件事本身要被记录。
 * 界面必须把这一点显示出来（`07-ui-pages.md` §4.6）——它是行为约束，
 * 不是说明文字。
 *
 * 与其它查询一样**不传 `tenantId`**：后端平台级接口的当前实现不接受它，
 * 范围由服务端上下文决定（契约 §5 与实现的差异见 `api.ts` 顶部说明）。
 */
import { useQuery } from "@tanstack/react-query";

import { auditApi } from "../api";
import type { PlatformAuditParams } from "../types";

export const platformAuditKeys = {
  all: ["audit", "platform"] as const,
  lists: () => [...platformAuditKeys.all, "list"] as const,
  list: (params: PlatformAuditParams) => [...platformAuditKeys.lists(), params] as const,
};

/** 平台级 / 跨租户审计列表。 */
export function usePlatformAuditList(params: PlatformAuditParams) {
  return useQuery({
    queryKey: platformAuditKeys.list(params),
    queryFn: () => auditApi.platformLogs(params),
  });
}

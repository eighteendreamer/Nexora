/**
 * 归档批次相关 TanStack Query 封装。
 *
 * 归档是**平台级且高危**的运维流程，状态机不允许跳步：
 *
 * ```text
 * PENDING ──导出──▶ EXPORTED ──校验──▶ VERIFIED ──detach──▶ DETACHED ──purge──▶ PURGED
 *    └──────────────────────── 任一步失败 ────────────────────────▶ FAILED
 * ```
 *
 * 前端不提供任何跳步入口（后端也会拒绝，`AUDIT_ARCHIVE_STATE_INVALID`）；
 * 界面按批次状态**只显示合法的下一步操作**。
 *
 * 每一次状态推进都让列表失效——归档是可观察的多步流程，
 * 缓存过期会让管理员对着一个已经推进过的批次再点一次。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { auditApi } from "../api";
import type { CreateArchiveBatchPayload } from "../types";

export const archiveBatchKeys = {
  all: ["audit", "archive-batch"] as const,
  lists: () => [...archiveBatchKeys.all, "list"] as const,
  list: (page: number, pageSize: number) => [...archiveBatchKeys.lists(), page, pageSize] as const,
};

/** 归档批次分页列表。 */
export function useArchiveBatchList(page: number, pageSize: number) {
  return useQuery({
    queryKey: archiveBatchKeys.list(page, pageSize),
    queryFn: () => auditApi.archiveBatches(page, pageSize),
  });
}

function useInvalidateArchiveBatches() {
  const queryClient = useQueryClient();
  return () => {
    void queryClient.invalidateQueries({ queryKey: archiveBatchKeys.all });
  };
}

/** 创建归档批次（高危，`confirmed` 必填）；后端会立即导出该分区。 */
export function useCreateArchiveBatch() {
  const invalidate = useInvalidateArchiveBatches();
  return useMutation({
    mutationFn: (payload: CreateArchiveBatchPayload) => auditApi.createArchiveBatch(payload),
    onSuccess: invalidate,
  });
}

/** 校验归档文件：`EXPORTED → VERIFIED`。校验是「先校验再删」的唯一保障。 */
export function useVerifyArchiveBatch() {
  const invalidate = useInvalidateArchiveBatches();
  return useMutation({
    mutationFn: (batchId: number) => auditApi.verifyArchiveBatch(batchId),
    onSuccess: invalidate,
  });
}

/** 分离归档分区：`VERIFIED → DETACHED`。数据仍在库中，处于可回滚窗口内。 */
export function useDetachArchiveBatch() {
  const invalidate = useInvalidateArchiveBatches();
  return useMutation({
    mutationFn: (batchId: number) => auditApi.detachArchiveBatch(batchId),
    onSuccess: invalidate,
  });
}

/**
 * 清除归档分区：`DETACHED → PURGED`（终态，不可逆）。
 *
 * **这是本模块唯一能真正删除审计数据的入口**，因此需要二次确认。
 */
export function usePurgeArchiveBatch() {
  const invalidate = useInvalidateArchiveBatches();
  return useMutation({
    mutationFn: (vars: { batchId: number; confirmed: boolean }) =>
      auditApi.purgeArchiveBatch(vars.batchId, vars.confirmed),
    onSuccess: invalidate,
  });
}

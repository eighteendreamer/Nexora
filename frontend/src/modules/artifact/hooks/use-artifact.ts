/**
 * Nexora_Artifact 的查询与写操作 hook。
 *
 * ## ⚠️ 写操作**不失效全模块**
 *
 * 每个 mutation 精确失效它影响的那组 key —— 一次「登记制品」不该把限额也重拉。
 *
 * ## ⚠️ 没有轮询
 *
 * 本模块**没有「正在变化的状态」**：制品只有 AVAILABLE / DELETED 两态，
 * 过期是**派生值**（每次读现算）。因此不存在「等它跑完」的场景，
 * 也就不需要 `refetchInterval`（与 M15 的发布列表相反）。
 */
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { artifactApi, type PageQuery } from "../api";
import { artifactKeys } from "../lib/artifact-keys";
import type {
  ArtifactFilters,
  RegisterArtifactPayload,
  SaveRepositoryPayload,
  UpdateRepositoryPayload,
} from "../types";

/** 列表页的统一页大小。 */
export const ARTIFACT_PAGE_SIZE = 20;

/** 把页码转成查询参数。 */
function pageQuery(page: number): PageQuery {
  return { page, pageSize: ARTIFACT_PAGE_SIZE };
}

/** 仓库列表（**不分页** —— 个位数）。 */
export function useRepositories() {
  return useQuery({
    queryKey: artifactKeys.repositories(),
    queryFn: () => artifactApi.repositories(),
    staleTime: 10_000,
  });
}

/** 限额（表单的上下界 —— **不硬编码**）。 */
export function useArtifactLimits() {
  return useQuery({
    queryKey: artifactKeys.limits(),
    queryFn: () => artifactApi.limits(),
    staleTime: 60_000,
  });
}

/**
 * 制品列表。
 *
 * @param filters 筛选（⚠️ 全是服务端参数）
 * @param page    页码
 */
export function useArtifacts(filters: ArtifactFilters, page: number) {
  return useQuery({
    queryKey: artifactKeys.artifacts(
      {
        repositoryId: filters.repositoryId ?? null,
        kind: filters.kind ?? null,
        status: filters.status ?? null,
        expired: filters.expired ?? null,
        sourceRunId: filters.sourceRunId ?? null,
        q: filters.q ?? null,
      },
      page,
      ARTIFACT_PAGE_SIZE,
    ),
    queryFn: () => artifactApi.artifacts(filters, pageQuery(page)),
    staleTime: 5_000,
  });
}

/**
 * 制品详情。
 *
 * @param id 标识
 */
export function useArtifact(id: number) {
  return useQuery({
    queryKey: artifactKeys.artifact(id),
    queryFn: () => artifactApi.artifact(id),
    staleTime: 5_000,
    enabled: Number.isFinite(id) && id > 0,
  });
}

/** 新建仓库（⚠️ 高危：保留期决定字节留多久）。 */
export function useCreateRepository() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: SaveRepositoryPayload) => artifactApi.createRepository(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: artifactKeys.repositories() });
    },
  });
}

/** 修改仓库（⚠️ 高危：缩短保留期会让一批制品立刻待清理）。 */
export function useUpdateRepository() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, payload }: { id: number; payload: UpdateRepositoryPayload }) =>
      artifactApi.updateRepository(id, payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: artifactKeys.repositories() });
      // ⚠️ 保留期变了 → 每个制品的 `expired` / `expiresAt` 都变了（派生值）
      void queryClient.invalidateQueries({ queryKey: [...artifactKeys.all, "artifacts"] });
    },
  });
}

/** 登记制品（⚠️ 高危）。 */
export function useRegisterArtifact() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: RegisterArtifactPayload) => artifactApi.register(payload),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...artifactKeys.all, "artifacts"] });
      // 仓库行的 `artifactCount` 变了
      void queryClient.invalidateQueries({ queryKey: artifactKeys.repositories() });
    },
  });
}

/** 删除制品（⚠️ 只删登记记录）。 */
export function useDeleteArtifact() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, confirmed }: { id: number; confirmed: boolean }) =>
      artifactApi.deleteArtifact(id, confirmed),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...artifactKeys.all, "artifacts"] });
      void queryClient.invalidateQueries({ queryKey: artifactKeys.repositories() });
    },
  });
}

/** 批量清理过期（⚠️ 不可逆）。 */
export function usePurgeArtifacts() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({
      repositoryId,
      confirmed,
    }: {
      repositoryId: number | null;
      confirmed: boolean;
    }) => artifactApi.purge(repositoryId, confirmed),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: [...artifactKeys.all, "artifacts"] });
      void queryClient.invalidateQueries({ queryKey: artifactKeys.repositories() });
    },
  });
}

/** 核对字节（不改状态 —— 因此不失效任何查询）。 */
export function useVerifyArtifact() {
  return useMutation({
    mutationFn: (id: number) => artifactApi.verify(id),
  });
}

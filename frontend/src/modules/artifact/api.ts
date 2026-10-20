/**
 * Nexora_Artifact 接口调用。
 *
 * 与后端 3 个 Controller 及 `04-api-contract.md` §二 的 **12 条端点**对应。
 * 本文件只做「路径 + 入参 + 返回类型」映射，**不含业务判断**。
 *
 * ## ⚠️ 必须走共享客户端
 *
 * 与 M08–M15 同一条纪律：**本模块不得出现任何原生 `fetch`** ——
 * 唯一的例外是 M19 的 `uploadFile`（它打的是对象存储域名，**不带平台令牌**），
 * 而本模块**不自己实现上传**（`07` §3.4）。
 *
 * ## ⚠️ 二次确认的**位置规则**（`04` §一 —— 5 处）
 *
 * - **有正文的走 body**（`confirmed: true`）：建仓库 / 改仓库 / 登记；
 * - **无正文的动作 / 删除走 query**（`?confirmed=true`）：删制品 / 批量清理；
 * - **刻意不确认**：下载（读动作）、核对（不改状态）、引用（只读）。
 *
 * ## ⚠️ 过期是**查询条件**，不是状态
 *
 * 列表用 `expired=true/false`；⚠️ **没有 `status=EXPIRED`**（后端会 400）。
 */

import { api, type PageResult } from "@/lib/api-client";

import type {
  Artifact,
  ArtifactDownload,
  ArtifactFilters,
  ArtifactLimits,
  ArtifactPurgeResult,
  ArtifactReference,
  ArtifactRepository,
  ArtifactVerify,
  RegisterArtifactPayload,
  SaveRepositoryPayload,
  UpdateRepositoryPayload,
} from "./types";

/** 分页查询参数。 */
export interface PageQuery {
  page: number;
  pageSize: number;
}

/**
 * 去掉空值（⚠️ **不发空串** —— 那会变成「按空值筛」，依赖隐式约定）。
 *
 * @param params 原始参数
 * @returns 去掉空值后的 query
 */
function toQuery(
  params: Record<string, string | number | boolean | undefined | null>,
): Record<string, string | number | boolean | undefined | null> {
  const query: Record<string, string | number | boolean | undefined | null> = {};
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== "") {
      query[key] = value;
    }
  }
  return query;
}

export const artifactApi = {
  // ── 仓库（端点 1–3）──────────────────────────────────────

  /** 仓库列表（**不分页** —— 个位数；含 `artifactCount` / `expiredCount`）。 */
  repositories: () => api.get<ArtifactRepository[]>("/artifact/repositories"),

  /** 新建仓库（⚠️ 高危：保留期决定字节留多久）。 */
  createRepository: (payload: SaveRepositoryPayload) =>
    api.post<ArtifactRepository>("/artifact/repositories", { body: payload }),

  /** 修改仓库（`version` 必填；⚠️ **不能改 `kind`**）。 */
  updateRepository: (id: number, payload: UpdateRepositoryPayload) =>
    api.patch<ArtifactRepository>(`/artifact/repositories/${id}`, { body: payload }),

  // ── 制品（端点 4–10）─────────────────────────────────────

  /** 制品列表（⚠️ 筛选全是**服务端**参数）。 */
  artifacts: (filters: ArtifactFilters, query: PageQuery) =>
    api.get<PageResult<Artifact>>("/artifact/artifacts", {
      query: toQuery({
        repositoryId: filters.repositoryId,
        kind: filters.kind,
        status: filters.status,
        expired: filters.expired,
        sourceRunId: filters.sourceRunId,
        q: filters.q,
        page: query.page,
        pageSize: query.pageSize,
      }),
    }),

  /** 登记制品（⚠️ 高危；三段式的第三段 —— `storageKey` 必须来自 M19）。 */
  register: (payload: RegisterArtifactPayload) =>
    api.post<Artifact>("/artifact/artifacts", { body: payload }),

  /** 制品详情。 */
  artifact: (id: number) => api.get<Artifact>(`/artifact/artifacts/${id}`),

  /** 软删（⚠️ 只删登记记录，字节在对象存储里）。 */
  deleteArtifact: (id: number, confirmed: boolean) =>
    api.delete<void>(`/artifact/artifacts/${id}`, { query: { confirmed } }),

  /** 签发下载跳转（⚠️ 文件类返回 `storageKey`，字节走 M19）。 */
  download: (id: number) => api.get<ArtifactDownload>(`/artifact/artifacts/${id}/download`),

  /** 规范引用（只读拼装）。 */
  reference: (id: number) => api.get<ArtifactReference>(`/artifact/artifacts/${id}/reference`),

  /** 核对字节是否还在（⚠️ 不改状态）。 */
  verify: (id: number) => api.post<ArtifactVerify>(`/artifact/artifacts/${id}/verify`),

  // ── 运维（端点 11）──────────────────────────────────────

  /** 批量清理过期（⚠️ 不可逆；`repositoryId` 为空 = 全部仓库）。 */
  purge: (repositoryId: number | null, confirmed: boolean) =>
    api.post<ArtifactPurgeResult>("/artifact/artifacts/purge", {
      query: toQuery({ repositoryId, confirmed }),
    }),

  // ── 限额（端点 12）──────────────────────────────────────

  /** 限额（前端渲染上下界用 —— **不硬编码**）。 */
  limits: () => api.get<ArtifactLimits>("/artifact/limits"),
};

/**
 * Nexora_Deployment 接口调用。
 *
 * 与后端 4 个 Controller 及 `04-api-contract.md` §二 的 **18 条端点**对应。
 * 本文件只做「路径 + 入参 + 返回类型」映射，**不含业务判断**。
 *
 * ## ⚠️ 必须走共享客户端
 *
 * 与 M08–M15 同一条纪律：**本模块不得出现任何原生 `fetch`** ——
 * 同一个规则两个实现，必然有一条忘了带头（M08 的 O-24）。
 *
 * ## ⚠️ 租户一律取自服务端上下文
 *
 * 所有调用都**不传 `tenantId`**（由后端从会话推导）。
 *
 * ## ⚠️⚠️ 二次确认的**位置规则**（`04` §一 —— 9 处）
 *
 * - **有正文的走 body**（`confirmed: true`）：建环境 / 改环境 / 建目标 / 改目标 / 发起发布；
 * - **无正文的动作 / 删除走 query**（`?confirmed=true`）：删目标 / 审批 / 开始执行 / 回滚；
 * - **刻意不确认**：拒绝（「不做」是安全方向）、取消（只是置位，且只在执行前）。
 *
 * ## ⚠️ 目标列表用 `getEnvelope`
 *
 * M10 不可用时后端返回 **200 + `degradations`**（读可降级）—— 页面必须能区分
 * 「M10 里没有服务器」与「M10 挂了」。
 */

import { api, type ApiEnvelope, type PageResult } from "@/lib/api-client";

import type {
  CreateReleasePayload,
  DeployLimits,
  DeployStep,
  DeployTarget,
  Environment,
  Release,
  SaveEnvironmentPayload,
  SaveTargetPayload,
} from "./types";

/** 分页查询参数。 */
export interface PageQuery {
  page: number;
  pageSize: number;
}

/** 发布列表的筛选参数（⚠️ 三个都是**服务端**参数）。 */
export interface ReleaseFilters {
  environmentId?: number | null;
  targetId?: number | null;
  status?: string | null;
}

/**
 * 把值为 `undefined` / `null` / `""` 的项去掉。
 *
 * ⚠️ **不要发空串**：会变成「按空值筛」（后端把空串当 `null` 处理，但依赖它
 * 就是依赖一个隐式约定 —— 这里显式去掉）。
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

export const deploymentApi = {
  // ── 环境（端点 1–3）─────────────────────────────────────

  /** 环境列表（**不分页** —— 个位数；含 `targetCount`）。 */
  environments: () => api.get<Environment[]>("/deployment/environments"),

  /** 新建环境（⚠️ 高危：定义审批策略）。 */
  createEnvironment: (payload: SaveEnvironmentPayload) =>
    api.post<Environment>("/deployment/environments", { body: payload }),

  /** 修改环境（⚠️ 高危：可关掉审批；`version` 必填）。 */
  updateEnvironment: (id: number, payload: SaveEnvironmentPayload) =>
    api.patch<Environment>(`/deployment/environments/${id}`, { body: payload }),

  // ── 部署目标（端点 4–8）──────────────────────────────────

  /** 目标列表（行含 `environmentName` / `serverName`（可空））。 */
  targets: (query: PageQuery, environmentId?: number | null) =>
    api.getEnvelope<PageResult<DeployTarget>>("/deployment/targets", {
      query: toQuery({
        page: query.page,
        pageSize: query.pageSize,
        environmentId,
      }),
    }),

  /** 新建目标（⚠️ 高危：定义在目标机执行什么命令）。 */
  createTarget: (payload: SaveTargetPayload) =>
    api.post<DeployTarget>("/deployment/targets", { body: payload }),

  /** 目标详情（五段命令全文）。 */
  target: (id: number) => api.get<DeployTarget>(`/deployment/targets/${id}`),

  /** 修改目标（`version` 必填；`null` = 不改、`""` = 清空可空段）。 */
  updateTarget: (id: number, payload: SaveTargetPayload) =>
    api.patch<DeployTarget>(`/deployment/targets/${id}`, { body: payload }),

  /** 软删目标（⚠️ `version` 与 `confirmed` 走 **query**；发布历史保留）。 */
  deleteTarget: (id: number, version: number, confirmed: boolean) =>
    api.delete<void>(`/deployment/targets/${id}`, { query: { version, confirmed } }),

  // ── 发布（端点 9–17）────────────────────────────────────

  /** 发布列表（租户 + `created_at DESC`）。 */
  releases: (filters: ReleaseFilters, query: PageQuery) =>
    api.get<PageResult<Release>>("/deployment/releases", {
      query: toQuery({
        environmentId: filters.environmentId,
        targetId: filters.targetId,
        status: filters.status,
        page: query.page,
        pageSize: query.pageSize,
      }),
    }),

  /** 发起发布（⚠️ 高危；受保护环境落 `PENDING_APPROVAL`）。 */
  createRelease: (payload: CreateReleasePayload) =>
    api.post<Release>("/deployment/releases", { body: payload }),

  /** 发布详情（快照 + 审批字段 + 状态）。 */
  release: (id: number) => api.get<Release>(`/deployment/releases/${id}`),

  /** 部署历史（按 `id` 升序；健康检查重试有多条）。 */
  steps: (id: number) => api.get<{ steps: DeployStep[] }>(`/deployment/releases/${id}/steps`),

  /** 审批通过（⚠️ 自批 → 409）。 */
  approve: (id: number, confirmed: boolean) =>
    api.post<Release>(`/deployment/releases/${id}/approve`, { query: { confirmed } }),

  /** 拒绝（理由必填；⚠️ **不要 428**）。 */
  reject: (id: number, reason: string) =>
    api.post<Release>(`/deployment/releases/${id}/reject`, { body: { reason } }),

  /** 取消（仅 `PENDING_APPROVAL` / `APPROVED`；`RUNNING` → 409）。 */
  cancel: (id: number) => api.post<Release>(`/deployment/releases/${id}/cancel`),

  /** 开始执行（**202 即返** —— 执行在专用线程）。 */
  start: (id: number, confirmed: boolean) =>
    api.post<Release>(`/deployment/releases/${id}/start`, { query: { confirmed } }),

  /** 发起回滚（⚠️ 返回**一次新发布**，原单保持原状态）。 */
  rollback: (id: number, confirmed: boolean) =>
    api.post<Release>(`/deployment/releases/${id}/rollback`, { query: { confirmed } }),

  // ── 限额（端点 18）──────────────────────────────────────

  /** 限额（前端渲染上下界用 —— **不硬编码**）。 */
  limits: () => api.get<DeployLimits>("/deployment/limits"),
};

/** 供 hooks 复用的信封类型（目标列表的降级形态）。 */
export type TargetsEnvelope = ApiEnvelope<PageResult<DeployTarget>>;

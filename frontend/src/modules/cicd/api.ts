/**
 * Nexora_CICD 接口调用。
 *
 * 与后端 6 个 Controller 及 `04-api-contract.md` §二 的端点对应。
 * 本文件只做「路径 + 入参 + 返回类型」映射，**不含业务判断**。
 *
 * ## ⚠️ 25 条端点里的 24 条 —— webhook（#17）**不在这里**
 *
 * 端点 17（`POST /ci/webhooks/{provider}/{token}`）是**外部 Git 提供商**调用的
 * **入站**端点（唯一无会话路径）。前端**不调用它**，只在仓库页**展示**它的 URL
 * （`07-ui-pages.md` §7.2：后端只回相对路径，host 由前端拼 `window.location.origin`）。
 * 给它写一个前端调用函数就是**死代码** —— 不存在的东西不要画入口。
 *
 * ## ⚠️ 必须走共享客户端
 *
 * 与 M08–M17 同一条纪律：**本模块不得出现任何原生 `fetch`** ——
 * 同一个规则两个实现，必然有一条忘了带头（M08 的 O-24）。
 *
 * ## ⚠️ 租户一律取自服务端上下文
 *
 * 所有调用都**不传 `tenantId`**（由后端从会话推导）。
 *
 * ## ⚠️⚠️ 二次确认的**位置规则**（`04` §一 —— 照 M17 的既有形状）
 *
 * - **有正文的走 body**（`confirmed: true`）：建仓 / 改仓 / 建 pipeline / 改 pipeline /
 *   触发 / 建秘密；
 * - **无正文的动作 / 删除走 query**（`?confirmed=true`）：删仓 / 删 pipeline /
 *   **轮换 token** / **重试** / 删秘密；
 * - **刻意不确认**：变量（#19/#20 —— 明文值，与秘密同权限点但不同危险面）、
 *   取消（#15 —— 只是置位，尽力而为）。
 *
 * ## ⚠️ runners 用 `getEnvelope`
 *
 * M10 不可用时后端返回 **200 + `degradations`**（读可降级）—— 页面必须能区分
 * 「M10 里没有服务器」与「M10 挂了」。
 */

import { api, type ApiEnvelope, type PageResult } from "@/lib/api-client";

import type {
  Limits,
  LogsPage,
  Pipeline,
  PipelineDetail,
  Repository,
  RepositoryCreated,
  Runner,
  Run,
  RunDetail,
  SavePipelinePayload,
  SaveRepositoryPayload,
  SaveSecretPayload,
  SaveVariablePayload,
  Secret,
  TriggerRunPayload,
  TriggerRunResult,
  UpdatePipelinePayload,
  UpdateRepositoryPayload,
  Variable,
  WebhookToken,
} from "./types";

/**
 * 把值为 `undefined` / `null` / `""` 的项去掉。
 *
 * ⚠️ `api-client` 的 `buildUrl` 已会忽略它们 —— 本函数只为**调用处**读起来明确。
 * ⚠️ **不要发空串**：会变成「按空值筛」。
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

/** 分页查询参数。 */
export interface PageQuery {
  page: number;
  pageSize: number;
}

/** 运行列表的筛选参数（⚠️ 三个都是**服务端**参数）。 */
export interface RunFilters {
  pipelineId?: number | null;
  status?: string | null;
  triggerKind?: string | null;
}

export const cicdApi = {
  // ── 仓库（端点 1–5）─────────────────────────────────────

  /** 仓库列表（⚠️ 不含 token 哈希）。 */
  repositories: (query: PageQuery) =>
    api.get<PageResult<Repository>>("/ci/repositories", {
      query: { page: query.page, pageSize: query.pageSize },
    }),

  /** 新建仓库（⚠️ 高危；响应**回显一次** `webhookToken`）。 */
  createRepository: (payload: SaveRepositoryPayload) =>
    api.post<RepositoryCreated>("/ci/repositories", { body: payload }),

  /** 修改仓库（改名 / 分支 / 启停；`version` 必填）。 */
  updateRepository: (id: number, payload: UpdateRepositoryPayload) =>
    api.patch<Repository>(`/ci/repositories/${id}`, { body: payload }),

  /** 软删仓库（⚠️ `version` 与 `confirmed` 走 **query**）。 */
  deleteRepository: (id: number, version: number, confirmed: boolean) =>
    api.delete<void>(`/ci/repositories/${id}`, { query: { version, confirmed } }),

  /** 轮换 webhook token（⚠️ **旧 token 立即失效**；`confirmed` 走 **query**）。 */
  rotateWebhook: (id: number, confirmed: boolean) =>
    api.post<WebhookToken>(`/ci/repositories/${id}/rotate-webhook`, {
      query: { confirmed },
    }),

  // ── 流水线（端点 6–10）──────────────────────────────────

  /**
   * 流水线列表（行含 `repositoryName` / `runnerServerName`（可空）/ `lastRun`）。
   *
   * ⚠️ 用 `getEnvelope` —— M10 不可用时后端返回 200 + `CI_RUNNER_NAME_UNAVAILABLE`，
   * 行里的 `runnerServerName` 全为 null。**行内只写了「（名称不可用）」，说不出原因**；
   * 原因只有信封上的降级记录里有。此前这里是 `api.get`，于是那一整列降级在
   * 客户端第一层就被丢掉了（2026-10-31）。
   */
  pipelines: (query: PageQuery) =>
    api.getEnvelope<PageResult<Pipeline>>("/ci/pipelines", {
      query: { page: query.page, pageSize: query.pageSize },
    }),

  /** 新建流水线（⚠️ 高危 —— YAML 校验在服务层，400 带行 / 列）。 */
  createPipeline: (payload: SavePipelinePayload) =>
    api.post<PipelineDetail>("/ci/pipelines", { body: payload }),

  /** 流水线详情（含 `yamlText`）。 */
  pipeline: (id: number) => api.get<PipelineDetail>(`/ci/pipelines/${id}`),

  /** 修改流水线（⚠️ 保存 = 解析 + `revisionNo + 1`；`version` 必填）。 */
  updatePipeline: (id: number, payload: UpdatePipelinePayload) =>
    api.patch<PipelineDetail>(`/ci/pipelines/${id}`, { body: payload }),

  /** 软删流水线（⚠️ `version` 与 `confirmed` 走 **query**）。 */
  deletePipeline: (id: number, version: number, confirmed: boolean) =>
    api.delete<void>(`/ci/pipelines/${id}`, { query: { version, confirmed } }),

  // ── 运行（端点 11–16）───────────────────────────────────

  /** Manual 触发（⚠️ 202 即返；`variablesOverride` 只影响本次、不落库）。 */
  trigger: (pipelineId: number, payload: TriggerRunPayload) =>
    api.post<TriggerRunResult>(`/ci/pipelines/${pipelineId}/runs`, { body: payload }),

  /** 运行列表（筛选 `pipelineId` / `status` / `triggerKind`）。 */
  runs: (filters: RunFilters, query: PageQuery) =>
    api.get<PageResult<Run>>("/ci/runs", {
      query: toQuery({
        pipelineId: filters.pipelineId,
        status: filters.status,
        triggerKind: filters.triggerKind,
        page: query.page,
        pageSize: query.pageSize,
      }),
    }),

  /** 运行详情（⚠️ 不含日志正文）。 */
  run: (id: number) => api.get<RunDetail>(`/ci/runs/${id}`),

  /**
   * 分段日志增量（⚠️ `afterSeq` 为空 = 取全部段）。
   *
   * @param id       运行标识
   * @param afterSeq 只取 `seq > afterSeq` 的段
   * @param signal   中止信号（轮询清理用）
   */
  runLogs: (id: number, afterSeq: number | null, signal?: AbortSignal) =>
    api.get<LogsPage>(`/ci/runs/${id}/logs`, {
      query: toQuery({ afterSeq }),
      signal,
    }),

  /** 置取消位（⚠️ **无 428** —— 尽力而为，不说「立即停止」）。 */
  cancelRun: (id: number) => api.post<void>(`/ci/runs/${id}/cancel`),

  /** 重试（⚠️ **428 确认** —— `confirmed` 走 **query**；202 返回新 `runId`）。 */
  retryRun: (id: number, confirmed: boolean) =>
    api.post<TriggerRunResult>(`/ci/runs/${id}/retry`, { query: { confirmed } }),

  // ── 变量（端点 18–20）───────────────────────────────────

  /** 变量列表（⚠️ **含 value** —— 变量是明文）。 */
  variables: (pipelineId: number | null, query: PageQuery) =>
    api.get<PageResult<Variable>>("/ci/variables", {
      query: toQuery({ pipelineId, page: query.page, pageSize: query.pageSize }),
    }),

  /** 新建 / 更新变量（端点 19 = **upsert**；⚠️ 无 428）。 */
  saveVariable: (payload: SaveVariablePayload) =>
    api.post<Variable>("/ci/variables", { body: payload }),

  /** 删除变量（⚠️ 无 428）。 */
  deleteVariable: (id: number) => api.delete<void>(`/ci/variables/${id}`),

  // ── 秘密（端点 21–23）───────────────────────────────────

  /** 秘密列表（⚠️ **只有 key + rotationNo** —— 没有任何值字段）。 */
  secrets: (pipelineId: number | null, query: PageQuery) =>
    api.get<PageResult<Secret>>("/ci/secrets", {
      query: toQuery({ pipelineId, page: query.page, pageSize: query.pageSize }),
    }),

  /** 新建秘密（⚠️ 高危 —— `confirmed` 必带；write-only）。 */
  createSecret: (payload: SaveSecretPayload) => api.post<Secret>("/ci/secrets", { body: payload }),

  /** 删除秘密（⚠️ 428 确认 —— `confirmed` 走 **query**）。 */
  deleteSecret: (id: number, confirmed: boolean) =>
    api.delete<void>(`/ci/secrets/${id}`, { query: { confirmed } }),

  // ── Runner 投影与限额（端点 24–25）──────────────────────

  /**
   * 执行器列表（M10 服务器投影）。
   *
   * ⚠️ 用 `getEnvelope` —— M10 不可用时后端返回 200 + `degradations`，
   * 页面据它区分「没有服务器」与「M10 挂了」。
   */
  runners: () => api.getEnvelope<Runner[]>("/ci/runners"),

  /** 有效限额（前端**不硬编码** —— 页面文案里的上限值都从这里来）。 */
  limits: () => api.get<Limits>("/ci/limits"),
};

/** 供 hooks 复用的信封类型。 */
export type RunnersEnvelope = ApiEnvelope<Runner[]>;

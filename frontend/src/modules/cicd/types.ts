/**
 * Nexora_CICD 的前端类型 —— 与后端 DTO（`04-api-contract.md` §二/§三）**逐字对应**。
 *
 * ⚠️ 这里的字段名与后端 record 分量一一对应（拼错不报错，只是页面显示 `undefined`）。
 */

/** 运行状态（五态 —— `02` 的状态机）。 */
export type RunStatus = "PENDING" | "RUNNING" | "SUCCEEDED" | "FAILED" | "CANCELLED";

/** 触发来源（三态）。 */
export type TriggerKind = "MANUAL" | "WEBHOOK" | "SCHEDULE";

/** Git 提供商（三态）。 */
export type GitProviderKind = "GITEA" | "GITLAB" | "GITHUB";

/** 日志段种类（四态 —— `06` §二 的日志形状）。 */
export type RunLogKind = "RUN_META" | "STEP_STARTED" | "STEP_OUTPUT" | "STEP_FINISHED";

/**
 * 触发配置（`ci_pipeline.triggers` 的 jsonb 形状）。
 *
 * ⚠️ 后端不变式：**至少启用一种**（`02` §3.3 不变式 4）；`webhook` 存在 → `events` **非空**。
 * 前端提前告知（保存按钮禁用），但**不复制校验器**（后端仍会拒 `CI_DEFINITION_INVALID`）。
 */
export interface PipelineTriggers {
  manual: boolean;
  webhook: PipelineWebhookTrigger | null;
  schedule: PipelineScheduleTrigger | null;
}

/** Webhook 触发（`branches` 空 = 全部分支）。 */
export interface PipelineWebhookTrigger {
  events: string[];
  branches: string[];
}

/** 定时触发（5 段式 cron）。 */
export interface PipelineScheduleTrigger {
  cron: string;
}

/** 仓库（列表 / 详情行 —— ⚠️ **没有 token 字段**：形状即防线）。 */
export interface Repository {
  id: number;
  name: string;
  providerKind: GitProviderKind;
  repoUrl: string;
  defaultBranch: string;
  checkoutSecretKey: string | null;
  enabled: boolean;
  version: number;
  createdAt: string;
  updatedAt: string;
}

/**
 * 新建仓库的响应 —— ⚠️⚠️ **全生命周期只出现这一次** `webhookToken`（库里只有哈希）。
 */
export interface RepositoryCreated extends Repository {
  webhookToken: string;
  webhookUrl: string;
}

/** 轮换 token 的响应（新明文只回显一次）。 */
export interface WebhookToken {
  webhookToken: string;
  webhookUrl: string;
}

/** 最近运行摘要（⚠️ `null` = **从未运行** —— 与「很久以前」是两句不同的话）。 */
export interface LastRun {
  runId: number;
  status: RunStatus;
  createdAt: string;
  finishedAt: string | null;
}

/** 流水线列表行（端点 6）。 */
export interface Pipeline {
  id: number;
  name: string;
  repositoryId: number;
  repositoryName: string | null;
  triggers: PipelineTriggers;
  runnerServerId: number;
  /** ⚠️ M10 不可用时为 `null`（降级 —— 不 500）。 */
  runnerServerName: string | null;
  enabled: boolean;
  version: number;
  revisionNo: number;
  lastRun: LastRun | null;
  projectId?: number | null;
}

/** 流水线详情（端点 8 —— 含 `yamlText`）。 */
export interface PipelineDetail {
  id: number;
  name: string;
  repositoryId: number;
  repositoryName: string | null;
  yamlText: string;
  revisionNo: number;
  triggers: PipelineTriggers;
  runnerServerId: number;
  runnerServerName: string | null;
  enabled: boolean;
  version: number;
  createdAt: string;
  updatedAt: string;
  projectId?: number | null;
}

/** 运行列表行（端点 12 —— ⚠️ 不含日志正文）。 */
export interface Run {
  id: number;
  pipelineId: number;
  pipelineNameSnapshot: string;
  status: RunStatus;
  triggerKind: TriggerKind;
  triggeredBy: string | null;
  revisionNo: number;
  gitBranch?: string | null;
  commitSha?: string | null;
  failedStepName: string | null;
  startedAt: string | null;
  finishedAt: string | null;
  createdAt: string;
}

/** 运行详情（端点 13 —— ⚠️ 不含日志正文）。 */
export interface RunDetail extends Run {
  repositoryId: number;
  runnerServerId: number;
  runnerServerName: string | null;
  /** ⚠️ 「已请求取消」（尽力而为 —— **不说「立即停止」**）。 */
  cancelRequested: boolean;
  retryOfRunId: number | null;
}

/** 一段日志（端点 14）。 */
export interface LogSegment {
  seq: number;
  kind: RunLogKind;
  stepName: string | null;
  /** ⚠️ **已脱敏**（脱敏在写侧 —— 平台只脱敏自己注入的原始值）。 */
  payload: string;
  /** ⚠️ 截断是**状态位不是错误**。 */
  truncated: boolean;
  createdAt: string;
}

/**
 * 日志增量响应。
 *
 * ⚠️ `runStatus` 让轮询**一次拿到「状态 + 新日志」**（少一半请求）；
 * 变终态时停止轮询。
 */
export interface LogsPage {
  segments: LogSegment[];
  runStatus: RunStatus;
  nextAfterSeq: number;
}

/** 执行器（M10 服务器投影 —— 全只读）。 */
export interface Runner {
  serverId: number;
  name: string;
  online: boolean;
  usedByPipelines: Array<{ id: number; name: string }>;
}

/** 上限（端点 25 —— 前端**不硬编码**）。 */
export interface Limits {
  stepTimeoutSeconds: number;
  runRetentionDays: number;
  logSegmentMaxKb: number;
}

/** 变量（⚠️ v1 列表**含 value** —— 变量非秘密）。 */
export interface Variable {
  id: number;
  key: string;
  pipelineId: number | null;
  value: string;
  updatedAt: string;
}

/** 秘密（⚠️ **没有任何值字段** —— write-only）。 */
export interface Secret {
  id: number;
  key: string;
  pipelineId: number | null;
  rotationNo: number;
  updatedAt: string;
}

/** 触发的响应（⚠️ 202 即返）。 */
export interface TriggerRunResult {
  runId: number;
  status: RunStatus;
}

/** webhook 的响应（外部侧 —— 恒 202）。 */
export interface WebhookResult {
  triggered: boolean;
  runIds: number[];
}

// ── 请求体 ─────────────────────────────────────────────────────

/** 新建仓库（⚠️ 高危 —— `confirmed` 必带）。 */
export interface SaveRepositoryPayload {
  name: string;
  providerKind: GitProviderKind;
  repoUrl: string;
  defaultBranch?: string;
  checkoutSecretKey?: string | null;
  confirmed: boolean;
}

/** 修改仓库（⚠️ 改名 / 分支 / 启停 —— **无 URL / 无 provider**；`version` 必填）。 */
export interface UpdateRepositoryPayload {
  name?: string;
  defaultBranch?: string;
  enabled?: boolean;
  version: number;
  confirmed: boolean;
}

/** 新建流水线（⚠️ 高危 —— YAML 校验在服务层）。 */
export interface SavePipelinePayload {
  name: string;
  repositoryId: number;
  yamlText: string;
  triggers: PipelineTriggers;
  runnerServerId: number;
  confirmed: boolean;
  projectId?: number | null;
}

/** 修改流水线（⚠️ `version` 必填；保存 = 解析 + `revisionNo + 1`）。 */
export interface UpdatePipelinePayload {
  yamlText?: string;
  triggers?: PipelineTriggers;
  runnerServerId?: number;
  enabled?: boolean;
  version: number;
  confirmed: boolean;
  projectId?: number | null;
  clearProject?: boolean;
}

/** 手动触发（⚠️ 高危；`variablesOverride` **只影响本次、不落库**）。 */
export interface TriggerRunPayload {
  variablesOverride?: Record<string, string>;
  confirmed: boolean;
  gitBranch?: string | null;
  commitSha?: string | null;
}

/** 保存变量（端点 19 = **upsert**；⚠️ 无 428）。 */
export interface SaveVariablePayload {
  key: string;
  pipelineId: number | null;
  value: string;
}

/** 新建秘密（⚠️ 高危 —— `confirmed` 必带，428）。 */
export interface SaveSecretPayload {
  key: string;
  pipelineId: number | null;
  value: string;
  confirmed: boolean;
}

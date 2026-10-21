/**
 * M22 的数据形状（与后端 `AiViews` / `AiRequests` 逐字对应）。
 *
 * ⚠️ 没有任何字段承载密钥 —— 后端连掩码都不返回（`01` D2205）。
 */

/** 用途（与后端 `InvocationPurpose` 一致）。 */
export type InvocationPurpose = "OPS_ANALYSIS" | "SQL_GENERATION" | "REPORT_DRAFT";

/** 调用状态（2 态，没有 PENDING）。 */
export type InvocationStatus = "SUCCEEDED" | "FAILED";

/** 结论种类（与后端 `FindingKind` 一致 —— 漏一个 = 页面上一个空白标签）。 */
export type FindingKind = "ANOMALY" | "ROOT_CAUSE" | "RECOMMENDATION" | "RISK" | "SUGGESTED_ACTION";

/** 提案状态（4 态）。 */
export type ProposalStatus = "PROPOSED" | "EXECUTED" | "REJECTED" | "FAILED";

/** 模型配置（⚠️ 没有 apiKey 字段）。 */
export interface AiProvider {
  id: number;
  code: string;
  kind: string;
  baseUrl: string;
  model: string;
  timeoutSeconds: number;
  maxOutputTokens: number;
  supportsJsonSchema: boolean;
  enabled: boolean;
  hasApiKey: boolean;
  version: number;
}

/** 调用记录。 */
export interface AiInvocation {
  id: number;
  purpose: InvocationPurpose;
  status: InvocationStatus;
  providerCode: string;
  model: string;
  promptTokens: number;
  completionTokens: number;
  tokensEstimated: boolean;
  latencyMs: number;
  errorCode: string | null;
  createdAt: string;
}

/** 一条结论。 */
export interface AiFinding {
  kind: FindingKind;
  summary: string;
}

/** 分析结果。 */
export interface AiAnalysis {
  id: number;
  subject: string;
  summary: string;
  findings: AiFinding[];
  invocationId: number;
  createdAt: string;
}

/** SQL 提案。 */
export interface SqlProposal {
  id: number;
  connectionId: number;
  naturalLanguage: string;
  generatedSql: string;
  validationPassed: boolean;
  validationMessage: string | null;
  status: ProposalStatus;
  executedRows: number | null;
  invocationId: number;
  version: number;
  createdAt: string;
}

/** M17 的查询结果快照（⚠️ 后端直接复用 M17 的形状）。 */
export interface QueryResultSnapshot {
  columns: { name: string; typeName: string; kind: string }[];
  rows: string[][];
  truncated: boolean;
}

/** 执行结果。 */
export interface ExecuteResult {
  proposal: SqlProposal;
  result: QueryResultSnapshot;
}

/** 报表草稿（⚠️ 不落库，只用于预填 M18 表单）。 */
export interface ReportDraft {
  datasetName: string;
  sql: string;
  dimensions: string[];
  metrics: { column: string; aggregation: string; label: string }[];
  chartType: string;
}

/** 草稿响应。 */
export interface ReportDraftResponse {
  draft: ReportDraft;
  invocationId: number;
}

/** 限额。 */
export interface AiLimits {
  maxContextChars: number;
  maxOutputTokens: number;
  dailyCallLimit: number;
  pageMaxSize: number;
}

/** 今日用量。 */
export interface AiUsage {
  todayCalls: number;
  dailyCallLimit: number;
  todayFailed: number;
}

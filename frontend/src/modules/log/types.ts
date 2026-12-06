/**
 * Nexora_Log 的前端类型 —— 与后端 DTO（`04-api-contract.md`）**逐字对应**。
 */

/** 日志源类型。 */
export type SourceKind = "SYSTEMD" | "FILE" | "DOCKER";

/** 规则条件类型。 */
export type ConditionKind = "KEYWORD" | "REGEX" | "VOLUME";

/** 告警级别。 */
export type AlertSeverity = "WARNING" | "CRITICAL";

/** 告警状态（两态 —— 与 M12 的四态刻意不同）。 */
export type LogRuleState = "FIRING" | "RESOLVED";

/** 检索方向。 */
export type SearchDirection = "BACKWARD" | "FORWARD";

/**
 * 游标摘要。
 *
 * ⚠️ `lastSuccessAt: null` = **从未成功采集过**（不是「很久以前」）——
 * 与「连续失败 N 次」是**两句不同的话**。
 */
export interface CursorSummary {
  lastSuccessAt: string | null;
  consecutiveFailures: number;
  lastFailureKind: string | null;
}

/** 日志源（列表行 —— 带游标摘要与服务器名）。 */
export interface LogSource {
  id: number;
  serverId: number;
  serverName: string | null;
  name: string;
  kind: SourceKind;
  unitName: string | null;
  logPath: string | null;
  containerName: string | null;
  intervalSeconds: number;
  multilinePattern?: string | null;
  enabled: boolean;
  version: number;
  cursor: CursorSummary | null;
}

/**
 * 告警摘要。
 *
 * ⚠️ 三联：`alert: null` = **从未触发**；`state: "FIRING"` = 正在响；
 * `state: "RESOLVED"` = 已恢复（`resolvedAt` 非空）。
 */
export interface AlertSummary {
  state: LogRuleState;
  firedAt: string | null;
  resolvedAt: string | null;
  hitCount: number;
  lastNotifiedAt: string | null;
}

/** 日志规则。 */
export interface LogRule {
  id: number;
  name: string;
  sourceId: number;
  sourceName: string | null;
  conditionKind: ConditionKind;
  pattern: string | null;
  windowSeconds: number;
  threshold: number;
  severity: AlertSeverity;
  silenceMinutes: number;
  channels: string[];
  enabled: boolean;
  version: number;
  alert: AlertSummary | null;
}

/** 一行日志。 */
export interface LogLine {
  timestamp: string;
  line: string;
  sourceId: number;
  sourceName: string | null;
}

/** 一页检索结果（游标分页）。 */
export interface SearchPage {
  lines: LogLine[];
  hasMore: boolean;
  /** ⚠️ 游标 = 本批最后一行的 ts + `|k` 后缀（**平台内部格式，原样回传**，不要解析）。 */
  nextFrom: string | null;
}

/** 上限（端点 9 —— 前端不硬编码）。 */
export interface Limits {
  retentionDays: number;
  maxSpanHours: number;
  maxLimit: number;
}

/** 立即采集的结果（⚠️ 失败也是 200）。 */
export interface CollectResult {
  success: boolean;
  linesRead: number;
  linesPushed: number;
  failureKind: string | null;
  detail: string | null;
}

/** 保存源的请求体。 */
export interface SaveLogSourcePayload {
  serverId?: number;
  name?: string;
  kind?: SourceKind;
  unitName?: string | null;
  logPath?: string | null;
  containerName?: string | null;
  intervalSeconds?: number;
  multilinePattern?: string | null;
  clearMultilinePattern?: boolean;
  enabled?: boolean | null;
  version?: number;
  /** ⚠️ 高危 —— 必须显式带 `true`，否则后端 428。 */
  confirmed: boolean;
}

/** 保存规则的请求体。 */
export interface SaveLogRulePayload {
  name?: string;
  sourceId?: number;
  conditionKind?: ConditionKind;
  /** ⚠️ `null` = 不改；**空串 = 清空**（配合改成 VOLUME）。 */
  pattern?: string | null;
  windowSeconds?: number;
  threshold?: number;
  severity?: AlertSeverity;
  silenceMinutes?: number;
  channels?: string[];
  enabled?: boolean | null;
  version?: number;
  /** ⚠️ 高危 —— 必须显式带 `true`，否则后端 428。 */
  confirmed: boolean;
}

/** 检索参数。 */
export interface SearchParams {
  serverId?: number | null;
  sourceId?: number | null;
  keyword?: string;
  regex?: boolean;
  caseSensitive?: boolean;
  /** ⚠️ 必填；ISO-8601（或上一批的 `nextFrom` 游标 —— 原样回传）。 */
  from: string;
  to: string;
  limit?: number;
  direction?: SearchDirection;
}

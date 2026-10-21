/**
 * M22 的展示层格式化（`07` §七）。
 *
 * ⚠️ 这里**没有** `formatMoney` —— AI 模块不碰钱（token 不是钱，`02` §一）。
 */
import type { FindingKind, InvocationPurpose, InvocationStatus, ProposalStatus } from "../types";

/** 色调（与页面里的 TONE_CLASS 对齐）。 */
export type Tone = "info" | "success" | "danger" | "warning" | "muted";

/**
 * token 数格式化。
 *
 * @param tokens 数量
 * @param estimated 是否估算值
 * @returns 文本（估算值前置 `~`）
 */
export function formatTokens(tokens: number, estimated = false): string {
  const text = tokens.toLocaleString("zh-CN");
  // ⚠️ 估算值必须带标记：它不能用来对账（`02` §4.2 的 estimated）
  return estimated ? `~${text}` : text;
}

/**
 * 延迟格式化（毫秒 → 人类可读）。
 *
 * @param latencyMs 毫秒
 * @returns 文本
 */
export function formatLatency(latencyMs: number): string {
  if (latencyMs < 1000) {
    return `${latencyMs} ms`;
  }
  return `${(latencyMs / 1000).toFixed(1)} s`;
}

/**
 * 用途文案。
 *
 * @param purpose 用途
 * @returns 文本
 */
export function describePurpose(purpose: InvocationPurpose): string {
  switch (purpose) {
    case "OPS_ANALYSIS":
      return "运维分析";
    case "SQL_GENERATION":
      return "生成 SQL";
    case "REPORT_DRAFT":
      return "起草报表";
    default:
      return String(purpose);
  }
}

/**
 * 调用状态文案。
 *
 * @param status 状态
 * @returns 文案与色调
 */
export function describeInvocationStatus(status: InvocationStatus): {
  label: string;
  tone: Tone;
} {
  switch (status) {
    case "SUCCEEDED":
      return { label: "成功", tone: "success" };
    case "FAILED":
      return { label: "失败", tone: "danger" };
    default:
      return { label: String(status), tone: "muted" };
  }
}

/**
 * 提案状态文案。
 *
 * @param status 状态
 * @returns 文案与色调
 */
export function describeProposalStatus(status: ProposalStatus): {
  label: string;
  tone: Tone;
} {
  switch (status) {
    case "PROPOSED":
      return { label: "待处置", tone: "info" };
    case "EXECUTED":
      return { label: "已执行", tone: "success" };
    case "REJECTED":
      return { label: "已拒绝", tone: "muted" };
    case "FAILED":
      return { label: "执行失败", tone: "danger" };
    default:
      return { label: String(status), tone: "muted" };
  }
}

/**
 * ⚠️ 结论种类文案（**5 类必须全覆盖** —— 漏一个就是页面上一个空白标签）。
 *
 * @param kind 种类
 * @returns 文案与色调
 */
export function describeFindingKind(kind: FindingKind): { label: string; tone: Tone } {
  switch (kind) {
    case "ANOMALY":
      return { label: "异常", tone: "warning" };
    case "ROOT_CAUSE":
      return { label: "根因", tone: "info" };
    case "RECOMMENDATION":
      return { label: "建议", tone: "info" };
    case "RISK":
      return { label: "风险", tone: "danger" };
    case "SUGGESTED_ACTION":
      return { label: "建议动作", tone: "muted" };
    default:
      return { label: String(kind), tone: "muted" };
  }
}

/**
 * ⚠️ 「建议动作」必须标注**不会自动执行**（`07` §3.2）。
 *
 * <p>用户看到「回滚 release-x」很容易以为平台会去做 —— v1 没有任何自动执行（D2203）。
 *
 * @param kind 种类
 * @returns 需要附加的提示；不需要时返回 `null`
 */
export function actionCaveat(kind: FindingKind): string | null {
  return kind === "SUGGESTED_ACTION" ? "平台不会自动执行，请人工确认后操作" : null;
}

/**
 * 上下文用量文案（`07` §3.1 —— 输入框必须显示字符数与上限）。
 *
 * @param chars 当前字符数
 * @param max 上限
 * @returns 文本与是否超限
 */
export function describeContextUsage(
  chars: number,
  max: number,
): { text: string; exceeded: boolean } {
  return {
    text: `${chars.toLocaleString("zh-CN")} / ${max.toLocaleString("zh-CN")} 字符`,
    exceeded: chars > max,
  };
}

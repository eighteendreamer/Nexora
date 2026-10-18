/**
 * Nexora_Deployment 的展示映射（**纯函数** —— 可直测）。
 *
 * ## ⚠️ 状态文案的判据：如实、不夸大
 *
 * 与 M14 的 `ci-display` 同一条纪律：文案不写平台做不到的事。
 * 本模块最典型的一处是 **`RUNNING`** —— 它<strong>不能取消</strong>
 * （`02` §4.2 的刻意决定），文案必须说「结束后可发起回滚」，
 * 而不是「执行中，请稍候」这种让人以为「再等等就能停」的话。
 */

import type { DeployStage, ProtectionLevel, ReleaseStatus, StepStatus } from "../types";

/** 发布列表的自动刷新间隔（`RUNNING` 时 —— 部署阶段比 CI 慢，5 秒足够）。 */
export const DEPLOY_RELEASE_REFETCH_MS = 5000;

/** 色调（与平台既有 `CI_TONE_CLASS` 同形）。 */
export const DEPLOY_TONE_CLASS = {
  muted: "text-muted-foreground",
  info: "text-sky-600",
  success: "text-emerald-600",
  warning: "text-amber-600",
  danger: "text-red-600",
} as const;

export type DeployTone = keyof typeof DEPLOY_TONE_CLASS;

/**
 * 发布状态 → 中文（八态，`02` §4.2）。
 *
 * @param status 状态
 * @returns 中文文案
 */
export function formatReleaseStatus(status: ReleaseStatus): string {
  switch (status) {
    case "PENDING_APPROVAL":
      return "待审批";
    case "APPROVED":
      return "已批准";
    case "RUNNING":
      return "执行中";
    case "SUCCEEDED":
      return "成功";
    case "FAILED":
      return "失败";
    case "ROLLED_BACK":
      return "已回滚";
    case "REJECTED":
      return "已拒绝";
    case "CANCELLED":
      return "已取消";
    default:
      return status;
  }
}

/**
 * 发布状态 → 色调。
 *
 * ⚠️ `PENDING_APPROVAL` 用 **warning**（醒目）：它是「有人在等」——
 * 列表里最该被看见的状态。
 *
 * @param status 状态
 * @returns 色调
 */
export function releaseStatusTone(status: ReleaseStatus): DeployTone {
  switch (status) {
    case "PENDING_APPROVAL":
      return "warning";
    case "APPROVED":
      return "info";
    case "RUNNING":
      return "info";
    case "SUCCEEDED":
      return "success";
    case "FAILED":
      return "danger";
    case "ROLLED_BACK":
      return "warning";
    case "REJECTED":
      return "danger";
    case "CANCELLED":
      return "muted";
    default:
      return "muted";
  }
}

/**
 * 是否活跃（占并发闸门 —— 与后端 `ReleaseStatus.isActive()` 逐字一致）。
 *
 * @param status 状态
 * @returns 是否活跃
 */
export function isActiveStatus(status: ReleaseStatus): boolean {
  return status === "PENDING_APPROVAL" || status === "APPROVED" || status === "RUNNING";
}

/**
 * 是否终态（**五个** —— 与后端 `ReleaseStatus.isTerminal()` 一致）。
 *
 * @param status 状态
 * @returns 是否终态
 */
export function isTerminalStatus(status: ReleaseStatus): boolean {
  return !isActiveStatus(status);
}

/**
 * 阶段 → 中文（五段）。
 *
 * @param stage 阶段
 * @returns 中文文案
 */
export function formatStage(stage: DeployStage): string {
  switch (stage) {
    case "PRE_CHECK":
      return "前置检查";
    case "BACKUP":
      return "备份";
    case "DEPLOY":
      return "部署";
    case "HEALTH_CHECK":
      return "健康检查";
    case "ROLLBACK":
      return "回滚";
    default:
      return stage;
  }
}

/**
 * 阶段结果 → 中文。
 *
 * ⚠️ `SKIPPED` 的文案是「未配置 / 跳过」—— 它**不是**「成功」
 * （`exitCode` 是 null 而不是 0，页面也不该显示退出码）。
 *
 * @param status 结果
 * @returns 中文文案
 */
export function formatStepStatus(status: StepStatus): string {
  switch (status) {
    case "SUCCEEDED":
      return "成功";
    case "FAILED":
      return "失败";
    case "SKIPPED":
      return "未配置 / 跳过";
    default:
      return status;
  }
}

/**
 * 阶段结果 → 色调。
 *
 * @param status 结果
 * @returns 色调
 */
export function stepStatusTone(status: StepStatus): DeployTone {
  switch (status) {
    case "SUCCEEDED":
      return "success";
    case "FAILED":
      return "danger";
    case "SKIPPED":
      return "muted";
    default:
      return "muted";
  }
}

/**
 * 保护级别 → 中文（**这是本模块最危险的一个开关** —— `05` §1.2）。
 *
 * @param level 级别
 * @returns 文案
 */
export function describeProtection(level: ProtectionLevel): string {
  return level === "PROTECTED" ? "受保护 · 发布需审批" : "普通";
}

/**
 * 保护级别 → 色调。
 *
 * @param level 级别
 * @returns 色调
 */
export function protectionTone(level: ProtectionLevel): DeployTone {
  return level === "PROTECTED" ? "warning" : "muted";
}

/**
 * 健康检查配置 → 文案（「3 次 / 5s」或「未配置」）。
 *
 * @param command 健康检查命令（可空）
 * @param retries 重试
 * @param intervalSeconds 间隔（秒）
 * @returns 文案
 */
export function describeHealthCheck(
  command: string | null,
  retries: number,
  intervalSeconds: number,
): string {
  if (command === null) {
    return "未配置";
  }
  return `${retries} 次 / ${intervalSeconds}s`;
}

/**
 * 相对时间（与 M13/M14 同形 —— ⚠️ 见 `ROADMAP` TD-18）。
 *
 * @param iso ISO 时间（null → `—`）
 * @param now 当前时间（测试注入）
 * @returns 文案
 */
export function formatRelativeTime(iso: string | null, now: Date = new Date()): string {
  if (iso === null) {
    return "—";
  }
  const millis = now.getTime() - new Date(iso).getTime();
  const seconds = Math.round(millis / 1000);
  if (seconds < 0) {
    return formatDeployTime(iso);
  }
  if (seconds < 60) {
    return "刚刚";
  }
  const minutes = Math.floor(seconds / 60);
  if (minutes < 60) {
    return `${minutes} 分钟前`;
  }
  const hours = Math.floor(minutes / 60);
  if (hours < 24) {
    return `${hours} 小时前`;
  }
  const days = Math.floor(hours / 24);
  if (days < 30) {
    return `${days} 天前`;
  }
  return formatDeployTime(iso);
}

/**
 * 绝对时间（`zh-CN`，24 小时制 —— 与平台其余模块一致）。
 *
 * @param iso ISO 时间（null → `—`）
 * @returns 文案
 */
export function formatDeployTime(iso: string | null): string {
  if (iso === null) {
    return "—";
  }
  return new Date(iso).toLocaleString("zh-CN", { hour12: false });
}

/**
 * 耗时（`12s` / `3m 5s` / `1h 2m`）。
 *
 * @param startedAt 开始（null → `—`）
 * @param finishedAt 结束（null = 还在跑 → 用 now）
 * @param now 当前时间（测试注入）
 * @returns 文案
 */
export function formatDuration(
  startedAt: string | null,
  finishedAt: string | null,
  now: Date = new Date(),
): string {
  if (startedAt === null) {
    return "—";
  }
  const start = new Date(startedAt).getTime();
  const end = finishedAt === null ? now.getTime() : new Date(finishedAt).getTime();
  const seconds = Math.max(0, Math.round((end - start) / 1000));
  if (seconds < 60) {
    return `${seconds}s`;
  }
  if (seconds < 3600) {
    const minutes = Math.floor(seconds / 60);
    const rest = seconds % 60;
    return rest === 0 ? `${minutes}m` : `${minutes}m ${rest}s`;
  }
  const hours = Math.floor(seconds / 3600);
  const minutes = Math.floor((seconds % 3600) / 60);
  return minutes === 0 ? `${hours}h` : `${hours}h ${minutes}m`;
}

/**
 * ⚠️ 动作区说明（`RUNNING` / 终态 —— `07` §4.3 的文案逐字）。
 *
 * 返回 `null` 表示「有动作可做」（由页面按状态渲染按钮）。
 *
 * @param status 状态
 * @returns 说明文案或 null
 */
export function describeActionHint(status: ReleaseStatus): string | null {
  if (status === "RUNNING") {
    return (
      "执行中不能取消 —— 中途打断会留下「目标机上不知道是哪个版本」的状态；" +
      "等它结束后可发起回滚。"
    );
  }
  if (status === "SUCCEEDED") {
    return null;
  }
  if (status === "FAILED" || status === "ROLLED_BACK") {
    return "这次发布已结束 —— 要再发一次请到列表新建。";
  }
  if (status === "REJECTED" || status === "CANCELLED") {
    return "这次发布已结束（没有对目标机做任何变更）。";
  }
  return null;
}

/** 发布状态下拉的选项（⚠️ 与 `formatReleaseStatus` 同源）。 */
export const RELEASE_STATUS_OPTIONS: ReadonlyArray<{ value: ReleaseStatus; label: string }> = (
  [
    "PENDING_APPROVAL",
    "APPROVED",
    "RUNNING",
    "SUCCEEDED",
    "FAILED",
    "ROLLED_BACK",
    "REJECTED",
    "CANCELLED",
  ] as const
).map((value) => ({ value, label: formatReleaseStatus(value) }));

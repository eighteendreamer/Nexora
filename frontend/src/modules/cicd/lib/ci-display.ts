/**
 * Nexora_CICD 的展示层派生（**不散写** —— 中文映射 / 时间 / 时长 / 模板都从这里来）。
 *
 * ## ⚠️ 两种「派生」要分清（`MEMORY.md` 5.7 的同族判据）
 *
 * 1. **结构化派生**（可靠）：状态、触发来源、提供商、上限 —— 从**枚举字段**来；
 * 2. **文本派生**（脆弱，仅用于图标）：`describeStepFinished` 从 payload 的**首词**
 *    判断成功 / 失败 —— 只为画一个 ✓ / ✗。⚠️ 措辞归**写侧**（后端），
 *    所以它**可能漂移**；漂移的代价只是**图标画错**（不改变任何事实、不影响任何判定）。
 *    ⚠️ 不要用它做任何业务判断（`07-ui-pages.md` §6.4：前端不做错误码的再解释）。
 */
import type { Limits, PipelineTriggers, RunLogKind, RunStatus, TriggerKind } from "../types";

/** 展示色调（与 M17 的 `DisplayTone` 同款 —— 页面据它选样式）。 */
export type DisplayTone = "ok" | "info" | "warn" | "danger" | "muted";

/** 色调 → 文本类名（**唯一映射处** —— 页面不再各写一份）。 */
export const CI_TONE_CLASS: Record<DisplayTone, string> = {
  ok: "text-emerald-600",
  info: "text-sky-600",
  warn: "text-amber-600",
  danger: "text-destructive",
  muted: "text-muted-foreground",
};

/** 日志轮询间隔（ms）—— 与 M13 的跟随同值（`07-ui-pages.md` §6.3）。 */
export const LOG_POLL_INTERVAL_MS = 3000;

/** 运行列表的自动刷新间隔（ms）—— ⚠️ **仅在有活跃 run 时**（§5.2）。 */
export const RUNS_REFETCH_MS = 5000;

/**
 * 新建流水线的脚手架模板（⚠️ 纯字符串常量 —— 可直测；不含任何危险语法）。
 *
 * ⚠️ 注释里刻意**不写** `**`（markdown 强调）与反引号 —— 它是给用户直接编辑的 YAML，
 * 星号与反引号在 YAML 里只是普通字符，但会让人误以为编辑器支持 markdown 渲染。
 */
export const PIPELINE_TEMPLATE = `# 最小可用的流水线定义（改成你自己的即可）。
# 注意：每一步的退出码看最后一条命令 —— 多命令请用 set -e 或 && 串起来，
#       否则中间命令的失败会被忽略（平台只看末条的退出码）。
stages:
  - name: build
    steps:
      - name: hello
        run: echo "hello from Nexora CI"
`;

/** 五态中文（列表 / 徽标用）。 */
export function formatRunStatus(status: RunStatus): string {
  switch (status) {
    case "PENDING":
      return "已排队";
    case "RUNNING":
      return "执行中";
    case "SUCCEEDED":
      return "成功";
    case "FAILED":
      return "失败";
    case "CANCELLED":
      return "已取消";
    default:
      return status;
  }
}

/** 五态色调（⚠️ 与 `formatRunStatus` **同源**：改一个必须改另一个）。 */
export function runStatusTone(status: RunStatus): DisplayTone {
  switch (status) {
    case "PENDING":
      return "muted";
    case "RUNNING":
      return "info";
    case "SUCCEEDED":
      return "ok";
    case "FAILED":
      return "danger";
    case "CANCELLED":
      return "muted";
    default:
      return "muted";
  }
}

/** 活跃（未终态）—— 自动刷新与「取消按钮是否渲染」都用它。 */
export function isRunActive(status: RunStatus): boolean {
  return status === "PENDING" || status === "RUNNING";
}

/** 五态下拉的选项（⚠️ **不散写** —— 与 `formatRunStatus` 同源）。 */
export const RUN_STATUS_OPTIONS: ReadonlyArray<{ value: RunStatus; label: string }> = (
  ["PENDING", "RUNNING", "SUCCEEDED", "FAILED", "CANCELLED"] as const
).map((value) => ({ value, label: formatRunStatus(value) }));

/** 触发来源中文。 */
export function formatTriggerKind(kind: TriggerKind): string {
  switch (kind) {
    case "MANUAL":
      return "手动";
    case "WEBHOOK":
      return "Webhook";
    case "SCHEDULE":
      return "定时";
    default:
      return kind;
  }
}

/** 触发来源下拉的选项。 */
export const TRIGGER_KIND_OPTIONS: ReadonlyArray<{ value: TriggerKind; label: string }> = (
  ["MANUAL", "WEBHOOK", "SCHEDULE"] as const
).map((value) => ({ value, label: formatTriggerKind(value) }));

/**
 * 「谁触发的」的展示文案（`triggeredBy` 的**三种形态**各有含义）。
 *
 * | `triggerKind` | `triggeredBy` 的形态 | 展示 |
 * |---|---|---|
 * | `MANUAL` | **操作人 id**（数字字符串） | ⚠️ **不显示** —— 一个裸 id 对用户没有意义，审计里有 |
 * | `WEBHOOK` | `webhook:<repoId>` | 「仓库 #N 的 webhook」 |
 * | `SCHEDULE` | 调度器标识 | 「定时扫描」 |
 *
 * ⚠️ 这条是 **e2e 实测发现**的：列表里曾显示成「手动 · 2」——
 * 那个 `2` 是 `iam_user.id`，用户完全无法理解（`MEMORY.md` 1.11 的「结论对但理由错」同族：
 * 显示一个字段 ≠ 显示一条信息）。
 *
 * @param kind        触发来源
 * @param triggeredBy 后端记录值
 * @returns 展示文案；`null` = 不显示
 */
export function describeTriggeredBy(kind: TriggerKind, triggeredBy: string | null): string | null {
  if (kind === "MANUAL") {
    return null;
  }
  if (kind === "SCHEDULE") {
    return "定时扫描";
  }
  if (triggeredBy === null || triggeredBy === "") {
    return null;
  }
  const prefix = "webhook:";
  if (triggeredBy.startsWith(prefix)) {
    return `仓库 #${triggeredBy.slice(prefix.length)} 的 webhook`;
  }
  return triggeredBy;
}

/**
 * `describeRunStatus` 需要的**事实**（结构子集 —— 运行详情与「日志轮询拿到的状态」都能满足）。
 *
 * ⚠️ 用结构子集而不是 `RunDetail`：详情页的状态以**日志轮询**的 `runStatus` 为准
 * （它每 3 秒更新一次），因此调用方会传「详情 + 覆盖后的状态」—— 那是个合法形状，
 * 但不一定是 `RunDetail` 实例。
 */
export interface RunStatusFacts {
  status: RunStatus;
  cancelRequested: boolean;
  failedStepName: string | null;
}

/**
 * 运行详情的状态文案（`07-ui-pages.md` §6.2 —— ⚠️ **如实、不夸大**）。
 *
 * ⚠️ 「已请求取消」是**尽力而为**：正在执行的步骤会跑完才停 —— 文案不写「立即停止」。
 *
 * @param run 状态事实
 * @returns 状态文案
 */
export function describeRunStatus(run: RunStatusFacts): string {
  if (run.status === "RUNNING" && run.cancelRequested) {
    return "已请求取消——正在执行的步骤会跑完才停";
  }
  switch (run.status) {
    case "PENDING":
      return "已排队（等待执行线程接单）";
    case "RUNNING":
      return "执行中";
    case "SUCCEEDED":
      return "成功";
    case "FAILED":
      return run.failedStepName === null ? "失败" : `失败于步骤 ${run.failedStepName}`;
    case "CANCELLED":
      return "已取消";
    default:
      return run.status;
  }
}

/**
 * 触发配置的徽标组（派生自 `triggers` —— ⚠️ 至少一种由后端不变式保证，不会是空组）。
 *
 * @param triggers 触发配置
 * @returns 徽标文案（可能多项）
 */
export function describePipelineTriggers(triggers: PipelineTriggers): string[] {
  const labels: string[] = [];
  if (triggers.manual) {
    labels.push("手动");
  }
  if (triggers.webhook !== null) {
    const count = triggers.webhook.events.length;
    const branches =
      triggers.webhook.branches.length === 0 ? "全部分支" : triggers.webhook.branches.join(", ");
    labels.push(`Webhook · ${count} 种事件 · ${branches}`);
  }
  if (triggers.schedule !== null) {
    labels.push(`定时 ${triggers.schedule.cron}`);
  }
  return labels;
}

/**
 * 时长（`startedAt → finishedAt`；**活跃时算到「现在」**）。
 *
 * @param startedAt  开始时间（ISO；null = 还没开始）
 * @param finishedAt 结束时间（ISO；null = 还没结束）
 * @param now        当前时刻（默认 `new Date()`；测试可注入）
 * @returns 人类可读时长；未开始为 `—`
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
 * 相对时间（列表列用 —— 绝对时间进 `title` 属性）。
 *
 * @param iso ISO 时间（null → `—`）
 * @param now 当前时刻（默认 `new Date()`）
 * @returns 相对时间文案
 */
export function formatRelativeTime(iso: string | null, now: Date = new Date()): string {
  if (iso === null) {
    return "—";
  }
  const millis = now.getTime() - new Date(iso).getTime();
  const seconds = Math.round(millis / 1000);
  if (seconds < 0) {
    return formatCiTime(iso);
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
  return formatCiTime(iso);
}

/**
 * 绝对时间（`zh-CN`，24 小时制 —— 与平台其余模块一致）。
 *
 * @param iso ISO 时间（null → `—`）
 * @returns 本地时间字符串
 */
export function formatCiTime(iso: string | null): string {
  if (iso === null) {
    return "—";
  }
  return new Date(iso).toLocaleString("zh-CN", { hour12: false });
}

/** 日志段种类 → 中文（仅用于 RUN_META / 未知种类的兜底展示）。 */
export function formatLogKind(kind: RunLogKind): string {
  switch (kind) {
    case "RUN_META":
      return "运行";
    case "STEP_STARTED":
      return "步骤开始";
    case "STEP_OUTPUT":
      return "输出";
    case "STEP_FINISHED":
      return "步骤结束";
    default:
      return kind;
  }
}

/**
 * `STEP_FINISHED` 段 → 状态行（✓ / ✗ + payload 原文）。
 *
 * ⚠️ **仅用于图标**：`ok` 判据是 payload 以「结束」开头（写侧的成功文案）。
 * 措辞漂移的代价只是**图标画错** —— 文本始终是 payload 原文（不解释、不裁剪）。
 *
 * @param payload 段原文
 * @returns `{ ok, text }`
 */
export function describeStepFinished(payload: string): { ok: boolean; text: string } {
  return { ok: payload.startsWith("结束"), text: payload };
}

/** 提供商中文。 */
export function formatProviderKind(kind: string): string {
  switch (kind) {
    case "GITEA":
      return "Gitea";
    case "GITLAB":
      return "GitLab";
    case "GITHUB":
      return "GitHub";
    default:
      return kind;
  }
}

/** 作用域文案（`pipelineId: null` = 租户级）。 */
export function formatScope(pipelineId: number | null, pipelineName?: string | null): string {
  if (pipelineId === null) {
    return "租户级";
  }
  return pipelineName === undefined || pipelineName === null
    ? `流水线 #${pipelineId}`
    : pipelineName;
}

/** 被引用关系文案（执行器页）。 */
export function describeUsedBy(usedByPipelines: Array<{ id: number; name: string }>): string {
  return usedByPipelines.length === 0 ? "未被任何流水线使用" : `${usedByPipelines.length} 条`;
}

/** 上限的展示摘要（页面文案里的上限值都从这里来 —— 前端不硬编码）。 */
export function describeLimits(limits: Limits | undefined): string {
  if (limits === undefined) {
    return "";
  }
  return `单步超时 ${limits.stepTimeoutSeconds}s · 运行保留 ${limits.runRetentionDays} 天 · 单段上限 ${limits.logSegmentMaxKb} KB`;
}

/**
 * Nexora_Log 的展示层纯函数。
 *
 * ## ⚠️⚠️ 三处「必须分得开」的文案都在这里（本模块最容易做错的一族）
 *
 * 1. **游标摘要三联**：从未成功 / 连续失败 N 次 / 最近成功 —— 合成一句会让
 *    「源还没启动过」与「源坏了」看起来一样；
 * 2. **告警状态三联**：从未触发 / FIRING / RESOLVED —— 合成一句会让
 *    「配置了但没响过」与「响过了已恢复」看起来一样；
 * 3. **采集失败七种 `failureKind`**：每种配「然后我该做什么」——
 *    只说「失败了」用户不知道去 M10 配凭据还是查 Loki。
 */

import type {
  AlertSummary,
  CollectResult,
  ConditionKind,
  CursorSummary,
  SourceKind,
} from "../types";

/** 类型的中文名。 */
export function formatSourceKind(kind: SourceKind): string {
  switch (kind) {
    case "SYSTEMD":
      return "系统单元";
    case "FILE":
      return "日志文件";
    case "DOCKER":
      return "容器日志";
    default:
      return kind;
  }
}

/** 条件类型的中文名。 */
export function formatConditionKind(kind: ConditionKind): string {
  switch (kind) {
    case "KEYWORD":
      return "关键字";
    case "REGEX":
      return "正则";
    case "VOLUME":
      return "日志条数";
    default:
      return kind;
  }
}

/** 秒 → 人类可读（60 → 「1 分钟」，90 → 「90 秒」）。 */
export function formatIntervalSeconds(seconds: number): string {
  if (seconds % 60 === 0 && seconds >= 60) {
    return `${seconds / 60} 分钟`;
  }
  return `${seconds} 秒`;
}

/** 日志时间显示（⚠️ 到**毫秒** —— 日志的排序精度远高于秒）。 */
export function formatLogTime(iso: string | null): string {
  if (!iso) {
    return "—";
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  const pad = (value: number, width = 2) => String(value).padStart(width, "0");
  return (
    `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ` +
    `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}.` +
    `${pad(date.getMilliseconds(), 3)}`
  );
}

/** 简短时间（到分钟 —— 列表里的次要信息）。 */
export function formatShortTime(iso: string | null): string {
  if (!iso) {
    return "—";
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  const pad = (value: number) => String(value).padStart(2, "0");
  return (
    `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ` +
    `${pad(date.getHours())}:${pad(date.getMinutes())}`
  );
}

/** 游标摘要的形态（供样式区分）。 */
export type CursorSummaryKind = "never" | "failing" | "ok";

/** 游标摘要（⚠️ **三联** —— 三句话各不相同）。 */
export function describeCursor(cursor: CursorSummary | null): {
  kind: CursorSummaryKind;
  text: string;
} {
  if (!cursor || cursor.lastSuccessAt === null) {
    // ⚠️ 「从未成功采集」≠「很久以前成功过」——不能被格式化成同一个「—」。
    if (cursor && cursor.consecutiveFailures > 0) {
      return {
        kind: "failing",
        text: `尚未成功过 · 已连续失败 ${cursor.consecutiveFailures} 次（${formatFailureKind(
          cursor.lastFailureKind,
        )}）`,
      };
    }
    return { kind: "never", text: "从未成功采集" };
  }
  if (cursor.consecutiveFailures > 0) {
    return {
      kind: "failing",
      text: `已连续失败 ${cursor.consecutiveFailures} 次（${formatFailureKind(
        cursor.lastFailureKind,
      )}）· 最近成功 ${formatShortTime(cursor.lastSuccessAt)}`,
    };
  }
  return { kind: "ok", text: `最近成功 ${formatShortTime(cursor.lastSuccessAt)}` };
}

/** 告警状态的形态。 */
export type AlertSummaryKind = "never" | "firing" | "resolved";

/** 告警摘要（⚠️ **三联**：从未触发 / 正在响 / 已恢复）。 */
export function describeAlert(alert: AlertSummary | null): {
  kind: AlertSummaryKind;
  text: string;
} {
  if (!alert) {
    return { kind: "never", text: "从未触发" };
  }
  if (alert.state === "FIRING") {
    return {
      kind: "firing",
      text: `正在响（命中 ${alert.hitCount} 次 · 自 ${formatShortTime(alert.firedAt)}）`,
    };
  }
  return { kind: "resolved", text: `已恢复（${formatShortTime(alert.resolvedAt)}）` };
}

/**
 * 采集失败分类的中文（⚠️ **不带「然后做什么」** —— 那是 {@link describeFailureKind} 的事）。
 *
 * @param failureKind 失败分类
 * @returns 中文名
 */
export function formatFailureKind(failureKind: string | null): string {
  switch (failureKind) {
    case "UNREACHABLE":
      return "服务器不可达";
    case "TIMEOUT":
      return "执行超时";
    case "NO_CREDENTIAL":
      return "未配置凭据";
    case "BLOCKED":
      return "命令被平台策略拒绝";
    case "STORAGE_DOWN":
      return "日志存储不可达";
    case "SERVER_GONE":
      return "服务器不存在";
    case "READ_FAILED":
      return "读取命令失败";
    default:
      return failureKind ?? "未知原因";
  }
}

/**
 * 每种失败「然后我该做什么」（⚠️ 只说「失败了」用户不知道往哪查）。
 *
 * @param failureKind 失败分类
 * @returns 可展示的一句话
 */
export function describeFailureKind(failureKind: string | null): string {
  switch (failureKind) {
    case "UNREACHABLE":
      return "服务器不可达：到「服务器」页检查它是否在线、网络是否通。";
    case "TIMEOUT":
      return "执行超时：服务器无响应或负载过高 —— 请检查目标机状态。";
    case "NO_CREDENTIAL":
      return "未配置凭据：到「服务器」详情配置 SSH 凭据后重试。";
    case "BLOCKED":
      return "命令被平台策略拒绝：这通常意味着源配置里有被安全策略拦下的内容，请联系管理员。";
    case "STORAGE_DOWN":
      return "日志存储（Loki）不可达：采集读到了但推不进去 —— 请运维检查 Loki 服务。";
    case "SERVER_GONE":
      return "服务器不存在（可能已被删除）：停用这个源，或把源改到另一台服务器（需新建）。";
    case "READ_FAILED":
      return "读取命令失败：文件/单元/容器可能不存在或没有权限 —— 请到目标机上确认。";
    default:
      return "采集失败：请查看详情或稍后重试。";
  }
}

/** 立即采集结果的展示文案（成功 / 失败两态）。 */
export function describeCollectResult(result: CollectResult): string {
  if (result.success) {
    return `采集成功：读到 ${result.linesRead} 行，推送 ${result.linesPushed} 行。`;
  }
  return `采集失败（${formatFailureKind(result.failureKind)}）：${describeFailureKind(
    result.failureKind,
  )}${result.detail ? `（${result.detail}）` : ""}`;
}

/** 行数显示（大数字加千分位）。 */
export function formatCount(value: number): string {
  return value.toLocaleString("zh-CN");
}

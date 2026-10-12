/**
 * Nexora_Monitor 的展示常量与格式化（**纯函数，可脱离组件测试**）。
 *
 * ## ⚠️ `formatDateTime` 是「本模块自己的一份」（既有约定，不是疏忽）
 *
 * 与 M20 的 `notification-format.ts` 头注释同一处置：M06/M07/M11/M20 都各自
 * 实现了一份 `formatDateTime`。本模块沿既有约定**也写一份**，
 * 不当场做跨模块重构（`AGENTS.md`：不做无关重构、不污染 diff）。
 * ⚠️ 如实登记：这一处**存在多份实现**，将来若要统一，应作为独立任务。
 *
 * ## ⚠️ 标签集中在**一处**
 *
 * 告警状态 / 级别的中文名与配色被三个页面用到（总览、告警、规则）——
 * 散在各页会让「同一状态在 A 页叫『触发中』、在 B 页叫『告警中』」。
 */
import type { AlertSeverity, AlertState, ProbeKind } from "../types";

/** 告警状态 → 中文名 + 配色。 */
export const ALERT_STATE_LABELS: Record<AlertState, { label: string; tone: string }> = {
  OK: { label: "正常", tone: "bg-muted text-muted-foreground" },
  PENDING: { label: "待触发", tone: "bg-amber-100 text-amber-900" },
  FIRING: { label: "触发中", tone: "bg-red-100 text-red-900" },
  RESOLVED: { label: "已恢复", tone: "bg-emerald-100 text-emerald-900" },
};

/** 告警级别 → 中文名 + 配色。 */
export const SEVERITY_LABELS: Record<AlertSeverity, { label: string; tone: string }> = {
  WARNING: { label: "警告", tone: "bg-amber-100 text-amber-900" },
  CRITICAL: { label: "严重", tone: "bg-red-100 text-red-900" },
};

/** 探测类型 → 中文名。 */
export const PROBE_KIND_LABELS: Record<ProbeKind, string> = {
  HTTP: "HTTP",
  TCP: "TCP",
  PORT: "端口",
};

/**
 * 格式化时刻。
 *
 * ⚠️ `null` / 非法值 → `"—"`（**不是**「1970」之类的兜底时间）——
 * 「不知道」与「某个具体时间」必须分得开。
 *
 * @param iso ISO 时间串（可为 `null`）
 * @returns 本地时间文本
 */
export function formatDateTime(iso: string | null | undefined): string {
  if (!iso) {
    return "—";
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return "—";
  }
  return date.toLocaleString("zh-CN", { hour12: false });
}

/**
 * 格式化延迟。
 *
 * @param ms 毫秒（可为 `null`）
 * @returns 形如 `128 ms`
 */
export function formatLatency(ms: number | null | undefined): string {
  if (ms === null || ms === undefined) {
    return "—";
  }
  return `${ms} ms`;
}

/**
 * 格式化「距现在多久」。
 *
 * ⚠️ 只在两个时刻都可解析时给出；否则 `"—"`（不去猜）。
 *
 * @param iso   目标时刻
 * @param nowMs 当前时刻（毫秒，便于测试注入）
 * @returns 形如 `3 分钟前`
 */
export function formatRelative(iso: string | null | undefined, nowMs: number = Date.now()): string {
  if (!iso) {
    return "—";
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return "—";
  }
  const seconds = Math.max(0, Math.floor((nowMs - date.getTime()) / 1000));
  if (seconds < 60) {
    return `${seconds} 秒前`;
  }
  if (seconds < 3600) {
    return `${Math.floor(seconds / 60)} 分钟前`;
  }
  if (seconds < 86400) {
    return `${Math.floor(seconds / 3600)} 小时前`;
  }
  return `${Math.floor(seconds / 86400)} 天前`;
}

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

/**
 * 格式化百分比（容器 CPU 使用率等）。
 *
 * ⚠️⚠️ `null` / `NaN` → `"—"`（**不是 `0%`**）：容器的速率字段是**两个抓取点的差分**，
 * 「采不到 / 计数器重置」与「真的是 0%」必须分得开 ——
 * 补 0 会把「采不到」说成「容器空闲」（与 `formatDateTime` 同一条判据）。
 *
 * ⚠️ 容器的 CPU 是**单核百分比**（与 `docker stats` 同口径）——
 * 多核容器可超 100%，调用方在列头标明口径，本函数不做截断。
 *
 * @param value  百分比数值（可为 `null`）
 * @param digits 小数位（默认 1）
 * @returns 展示串
 */
export function formatPercent(value: number | null | undefined, digits = 1): string {
  if (value === null || value === undefined || Number.isNaN(value)) {
    return "—";
  }
  return `${value.toFixed(digits)}%`;
}

/**
 * 格式化字节数。
 *
 * ⚠️ 与 M10 的 `server-format.formatBytes` **同一口径**（`B` / `KiB` / … / `TiB`，1 位小数）——
 * 但**本模块自己一份**：与 `formatDateTime` 同一条「既有约定」（各模块一份，不当场做跨模块重构）。
 * ⚠️ 如实登记：这一处**存在多份实现**，将来若要统一，应作为独立任务。
 *
 * @param bytes 字节数（可为 `null`）
 * @returns 展示串（`null` / `NaN` → `"—"`）
 */
export function formatBytes(bytes: number | null | undefined): string {
  if (bytes === null || bytes === undefined || Number.isNaN(bytes)) {
    return "—";
  }
  if (bytes < 1024) {
    return `${bytes} B`;
  }
  const units = ["KiB", "MiB", "GiB", "TiB"];
  let value = bytes / 1024;
  let index = 0;
  while (value >= 1024 && index < units.length - 1) {
    value /= 1024;
    index += 1;
  }
  return `${value.toFixed(1)} ${units[index]}`;
}

/**
 * 格式化每秒字节速率（容器的网络 / 磁盘 IO）。
 *
 * ⚠️ `null` → `"—"`（不可得）；`0` → `"0 B/s"`（真的是零流量）—— 两者必须分得开。
 *
 * @param value 每秒字节数（可为 `null`）
 * @returns 形如 `1.2 MiB/s`
 */
export function formatBytesPerSecond(value: number | null | undefined): string {
  if (value === null || value === undefined || Number.isNaN(value)) {
    return "—";
  }
  return `${formatBytes(value)}/s`;
}

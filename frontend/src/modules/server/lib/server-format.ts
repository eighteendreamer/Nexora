/**
 * 服务器模块的格式化与错误识别辅助。
 *
 * ## ⚠️⚠️ 本文件最要紧的一条：`null` 渲染成「—」，**不是 0**
 *
 * `03-database-design.md` §3.6：指标的所有数值列都可为 `null`，
 * 因为「**采集不到**」与「**值是 0**」是两件事。
 * 若把 `null` 渲染成 `0%`，那么「CPU 空闲」与「agent 挂了」在界面上**不可区分** ——
 * 而用户会据此判断「这台机器很闲」。
 *
 * 因此 {@link formatMetric} 对 `null` 恒返回 `"—"`，
 * 且**没有**「默认值」参数 —— 那会让调用方有机会传 0。
 *
 * ## 为什么版本冲突的判定放在这里而不是 hook 里
 *
 * 与 M08 / M09 同一取舍：`isVersionConflict` / `conflictSnapshot` 会被
 * **多个**写操作的错误处理共用，放在某一个 hook 里会让别处 import 那个 hook
 * 只为拿两个纯函数。
 *
 * ## ⚠️ 为什么模块错误码比对**字面量**
 *
 * `@/lib/api-client` 的 `ERROR_CODE` 是**平台通用**的那一组，
 * 里面**没有**模块级错误码（`SERVER_VERSION_CONFLICT` 等属于本模块）。
 *
 * ⚠️ 但 `CONFIRMATION_REQUIRED` **在**那一组里 —— 因为它是**平台**的 428 语义，
 * 不是 M10 发明的（`04-api-contract.md` §2.6 记录了这个坑的来龙去脉）。
 * 因此本文件对 428 用 `ERROR_CODE.CONFIRMATION_REQUIRED`，
 * 对其余用字面量。
 *
 * ## ⚠️ 跨进程契约的边界上**不用类型断言**
 *
 * {@link conflictSnapshot} / {@link commandDeniedData} 逐字段校验类型，
 * 任何一项不符即返回 `null`（调用方退回更保守的路径）。
 * 断言会让「后端改了形状」变成一个**不报错**的坏值。
 */

import { ApiError, ERROR_CODE } from "@/lib/api-client";

import type {
  ConnectionFailureReason,
  OnlineStatus,
  ServerEnvironment,
} from "../types";

/** 版本冲突错误码（与后端 `ServerErrorCode` 逐字一致）。 */
export const SERVER_VERSION_CONFLICT = "SERVER_VERSION_CONFLICT";

/** 命令命中危险规则（403）。 */
export const SERVER_COMMAND_DENIED = "SERVER_COMMAND_DENIED";

/** 服务器不可达（502）。 */
export const SERVER_UNREACHABLE = "SERVER_UNREACHABLE";

/** 认证失败（502）。 */
export const SERVER_AUTH_FAILED = "SERVER_AUTH_FAILED";

/** 主机密钥变更，连接被拒（409，**安全事件**）。 */
export const SERVER_HOST_KEY_CHANGED = "SERVER_HOST_KEY_CHANGED";

/** 文件路径非法（400，含 `..` 或非绝对路径）。 */
export const SERVER_FILE_PATH_INVALID = "SERVER_FILE_PATH_INVALID";

/** 目标目录不在允许上传的范围内（403）。 */
export const SERVER_FILE_PATH_FORBIDDEN = "SERVER_FILE_PATH_FORBIDDEN";

/** 终端票据无效 / 过期 / 已用（401）。 */
export const SERVER_TERMINAL_TICKET_INVALID = "SERVER_TERMINAL_TICKET_INVALID";

/** 版本冲突时服务端带回的现状快照。 */
export interface ConflictSnapshot {
  version: number;
  status: string;
}

/** 命令被拦截 / 需要确认时服务端带回的现场。 */
export interface CommandDeniedData {
  ruleId: string | null;
  mode: string;
  digest: string | null;
}

/**
 * 判断一个错误是否为服务器的版本冲突（409）。
 *
 * @param error 捕获到的错误
 * @returns 是版本冲突返回 `true`
 */
export function isVersionConflict(error: unknown): boolean {
  return error instanceof ApiError && error.code === SERVER_VERSION_CONFLICT;
}

/**
 * 判断一个错误是否为「需要二次确认」（428）。
 *
 * ⚠️ 用**平台**的 `CONFIRMATION_REQUIRED`，不是 `SERVER_CONFIRMATION_REQUIRED`
 * —— 后者不存在（`04-api-contract.md` §2.6）。
 *
 * @param error 捕获到的错误
 * @returns 需要二次确认返回 `true`
 */
export function isConfirmationRequired(error: unknown): boolean {
  return error instanceof ApiError && error.code === ERROR_CODE.CONFIRMATION_REQUIRED;
}

/**
 * 判断一个错误是否为「命令命中危险规则」（403）。
 *
 * @param error 捕获到的错误
 * @returns 被拒绝返回 `true`
 */
export function isCommandDenied(error: unknown): boolean {
  return error instanceof ApiError && error.code === SERVER_COMMAND_DENIED;
}

/**
 * 从版本冲突错误里取出现场快照（**逐字段校验形状**）。
 *
 * @param error 捕获到的错误
 * @returns 快照；形状不符时返回 `null`
 */
export function conflictSnapshot(error: unknown): ConflictSnapshot | null {
  if (!isVersionConflict(error)) {
    return null;
  }
  const data = (error as ApiError).data;
  if (typeof data !== "object" || data === null) {
    return null;
  }
  const { version, status } = data as Record<string, unknown>;
  if (typeof version !== "number" || typeof status !== "string") {
    return null;
  }
  return { version, status };
}

/**
 * 从 403 / 428 错误里取出「命中的规则」（**逐字段校验形状**）。
 *
 * @param error 捕获到的错误
 * @returns 现场；形状不符时返回 `null`
 */
export function commandDeniedData(error: unknown): CommandDeniedData | null {
  if (!isCommandDenied(error) && !isConfirmationRequired(error)) {
    return null;
  }
  const data = (error as ApiError).data;
  if (typeof data !== "object" || data === null) {
    return null;
  }
  const { ruleId, mode, digest } = data as Record<string, unknown>;
  if (typeof mode !== "string") {
    return null;
  }
  return {
    ruleId: typeof ruleId === "string" ? ruleId : null,
    mode,
    digest: typeof digest === "string" ? digest : null,
  };
}

/** 在线状态的展示元数据。 */
export const ONLINE_STATUS_META: Record<
  OnlineStatus,
  { label: string; className: string; title: string }
> = {
  ONLINE: {
    label: "在线",
    className: "bg-emerald-100 text-emerald-800 border-emerald-200",
    title: "最近一次心跳成功",
  },
  OFFLINE: {
    label: "离线",
    className: "bg-red-100 text-red-800 border-red-200",
    title: "最近一次心跳失败",
  },
  // ⚠️ UNKNOWN 用**灰色**且 title 明确写「尚未探测」——
  //    它不是「离线」。显示成离线会让用户以为「服务器挂了」
  UNKNOWN: {
    label: "未知",
    className: "bg-slate-100 text-slate-600 border-slate-200",
    title: "尚未探测（还没有连过或刚改过配置）",
  },
};

/** 环境的展示元数据。 */
export const ENVIRONMENT_META: Record<
  ServerEnvironment,
  { label: string; className: string }
> = {
  DEV: { label: "开发", className: "bg-slate-100 text-slate-700 border-slate-200" },
  STAGING: { label: "预发", className: "bg-amber-100 text-amber-800 border-amber-200" },
  // ⚠️ PROD 用醒目色：它是唯一「删除需要二次确认」的环境
  PROD: { label: "生产", className: "bg-red-100 text-red-800 border-red-200" },
};

/** 连接失败的分类说明（**分类而不是原始报错**）。 */
export const FAILURE_REASON_LABELS: Record<ConnectionFailureReason, string> = {
  CONNECTION_REFUSED: "连接被拒（端口没开或服务没起）",
  TIMEOUT: "超时（网络不通或被防火墙丢包）",
  DNS_FAILURE: "域名解析失败",
  AUTH_FAILED: "认证失败（用户名或凭据不对）",
  HOST_KEY_REJECTED: "主机密钥校验失败（指纹已变更或未知）",
  OTHER: "其他失败",
};

/**
 * 格式化时间（与 M06–M09 同形）。
 *
 * @param iso ISO 时间串，可为 `null`
 * @returns 本地时间串；`null` 时返回「—」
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
 * 格式化指标数值。
 *
 * ⚠️ **`null` 恒返回「—」**，且**没有**默认值参数 ——
 * 见文件头：把「采不到」渲染成 0 会让用户误判机器状态。
 *
 * @param value 数值，可为 `null`
 * @param suffix 单位后缀（如 `%` / ` KB`）
 * @param digits 小数位
 * @returns 展示串
 */
export function formatMetric(
  value: number | null | undefined,
  suffix = "",
  digits = 2,
): string {
  if (value === null || value === undefined || Number.isNaN(value)) {
    return "—";
  }
  return `${value.toFixed(digits)}${suffix}`;
}

/**
 * 格式化字节数。
 *
 * @param bytes 字节数，可为 `null`
 * @returns 展示串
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
 * 把 KB 值格式化成人类可读的大小。
 *
 * @param kb KB 值，可为 `null`
 * @returns 展示串
 */
export function formatKb(kb: number | null | undefined): string {
  if (kb === null || kb === undefined || Number.isNaN(kb)) {
    return "—";
  }
  return formatBytes(kb * 1024);
}

/**
 * 格式化运行时长。
 *
 * @param seconds 秒数，可为 `null`
 * @returns 形如 `3 天 4 小时`
 */
export function formatUptime(seconds: number | null | undefined): string {
  if (seconds === null || seconds === undefined || Number.isNaN(seconds)) {
    return "—";
  }
  const days = Math.floor(seconds / 86400);
  const hours = Math.floor((seconds % 86400) / 3600);
  const minutes = Math.floor((seconds % 3600) / 60);
  if (days > 0) {
    return `${days} 天 ${hours} 小时`;
  }
  if (hours > 0) {
    return `${hours} 小时 ${minutes} 分钟`;
  }
  return `${minutes} 分钟`;
}

/** 磁盘用量（`diskJson` 的元素）。 */
export interface DiskUsage {
  mount: string;
  totalKb: number | null;
  usedKb: number | null;
}

/** 网卡累计计数（`netJson` 的元素）。 */
export interface NetworkUsage {
  iface: string;
  rxBytes: number | null;
  txBytes: number | null;
}

/**
 * 解析 `diskJson`。
 *
 * ⚠️ 后端下发的是 **jsonb 的字符串**，因此必须解析并**逐字段校验**：
 * 后端改了形状时，断言会静默拿到坏值，而坏值在界面上表现为「表格里一堆 undefined」。
 *
 * @param json jsonb 字符串，可为 `null`
 * @returns 解析结果；解析失败或形状不符时返回空数组
 */
export function parseDiskJson(json: string | null | undefined): DiskUsage[] {
  return parseArray(json, (item) => {
    const { mount, totalKb, usedKb } = item;
    if (typeof mount !== "string") {
      return null;
    }
    return {
      mount,
      totalKb: typeof totalKb === "number" ? totalKb : null,
      usedKb: typeof usedKb === "number" ? usedKb : null,
    };
  });
}

/**
 * 解析 `netJson`。
 *
 * @param json jsonb 字符串，可为 `null`
 * @returns 解析结果；解析失败或形状不符时返回空数组
 */
export function parseNetJson(json: string | null | undefined): NetworkUsage[] {
  return parseArray(json, (item) => {
    const { iface, rxBytes, txBytes } = item;
    if (typeof iface !== "string") {
      return null;
    }
    return {
      iface,
      rxBytes: typeof rxBytes === "number" ? rxBytes : null,
      txBytes: typeof txBytes === "number" ? txBytes : null,
    };
  });
}

/**
 * 解析 `osInfo`（一个 JSON 对象）。
 *
 * @param json jsonb 字符串，可为 `null`
 * @returns 键值对；解析失败时返回 `null`
 */
export function parseOsInfo(
  json: string | null | undefined,
): Record<string, string> | null {
  if (!json) {
    return null;
  }
  try {
    const parsed: unknown = JSON.parse(json);
    if (typeof parsed !== "object" || parsed === null || Array.isArray(parsed)) {
      return null;
    }
    const result: Record<string, string> = {};
    for (const [key, value] of Object.entries(parsed as Record<string, unknown>)) {
      result[key] = Array.isArray(value) ? value.join(", ") : String(value);
    }
    return result;
  } catch {
    return null;
  }
}

/**
 * 计算磁盘使用率。
 *
 * ⚠️ 任一分量为 `null` 时返回 `null`（**不是 0**）。
 *
 * @param disk 磁盘用量
 * @returns 百分比（0–100）；算不出时返回 `null`
 */
export function diskUsagePercent(disk: DiskUsage): number | null {
  if (disk.totalKb === null || disk.usedKb === null || disk.totalKb <= 0) {
    return null;
  }
  return (disk.usedKb / disk.totalKb) * 100;
}

/**
 * 通用的「jsonb 数组」解析（**逐元素校验，坏元素被丢掉而不是让整段失败**）。
 *
 * @param json   jsonb 字符串
 * @param mapper 单元素映射；形状不符时返回 `null`
 * @returns 解析结果
 */
function parseArray<T>(
  json: string | null | undefined,
  mapper: (item: Record<string, unknown>) => T | null,
): T[] {
  if (!json) {
    return [];
  }
  try {
    const parsed: unknown = JSON.parse(json);
    if (!Array.isArray(parsed)) {
      return [];
    }
    const result: T[] = [];
    for (const item of parsed) {
      if (typeof item !== "object" || item === null) {
        continue;
      }
      const mapped = mapper(item as Record<string, unknown>);
      if (mapped !== null) {
        result.push(mapped);
      }
    }
    return result;
  } catch {
    return [];
  }
}

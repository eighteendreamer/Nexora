/**
 * Nexora_Database 的展示层纯函数。
 *
 * ## ⚠️⚠️ 三处「必须分得开」的文案都在这里（本模块最容易做错的一族）
 *
 * 1. **测试连接的六类结论**：每种配「然后我该做什么」——只说「失败了」用户不知道
 *    是去核对凭据（AUTH_FAILED）还是查网络（HOST_UNREACHABLE）；
 * 2. **历史五态**：SUCCEEDED / TRUNCATED / TIMEOUT / REJECTED / FAILED ——
 *    ⚠️ **TRUNCATED 的黄色与「错误红」刻意分开**（`03` §2.3 的独立状态在 UI 的落点）；
 * 3. **`accountReadOnly` 三态**：true（好）/ false（建议换只读账号）/ null（探不出，**不猜**）。
 */
import { CUSTOM_PRESET_VALUE, type TimeRangePreset } from "@/components/time-range/time-range";

import type { ConnectionStatus, DatabaseKind, HistoryStatus, TestConnectionResult } from "../types";

/** 展示用基调（页面据此选徽标色 —— 与平台 `Badge` 的既有用法对齐）。 */
export type DisplayTone = "ok" | "warn" | "danger" | "muted";

/** 家族的展示名（数据库里存的是枚举名，界面给规范拼写）。 */
export function formatDatabaseKind(kind: DatabaseKind): string {
  switch (kind) {
    case "POSTGRESQL":
      return "PostgreSQL";
    case "MYSQL":
      return "MySQL";
    default:
      return kind;
  }
}

/** 家族的默认端口（新建表单用 —— 与后端 `DatabaseKind` 的默认一致）。 */
export function defaultPortOf(kind: DatabaseKind): number {
  return kind === "MYSQL" ? 3306 : 5432;
}

/** 连接状态 → 徽标。 */
export function describeConnectionStatus(status: ConnectionStatus): {
  label: string;
  tone: DisplayTone;
} {
  switch (status) {
    case "ENABLED":
      return { label: "启用", tone: "ok" };
    case "DISABLED":
      return { label: "停用", tone: "muted" };
    default:
      return { label: status, tone: "muted" };
  }
}

/**
 * 测试连接的结论 → 徽标 + 「然后我该做什么」。
 *
 * ⚠️ 六类全列（`04` §3.5 的「恰好六个」在 UI 侧也要穷举——漏一类会落到 default，
 * 而 default 的文案说不出「怎么办」）。
 *
 * @param result 结论信封
 * @returns 文案（label 给徽标、suggestion 给建议行）
 */
export function describeTestConclusion(result: TestConnectionResult): {
  label: string;
  tone: DisplayTone;
  suggestion: string;
} {
  switch (result.kind) {
    case "CONNECTED":
      return {
        label: "连通",
        tone: "ok",
        suggestion:
          result.serverVersion === null
            ? "连接成功。"
            : `连接成功（目标库版本 ${result.serverVersion}）。`,
      };
    case "AUTH_FAILED":
      return {
        label: "认证失败",
        tone: "danger",
        suggestion:
          "目标库拒绝了这个账号 —— 到「编辑」里核对账号与密码（也可能是账号被目标库锁定）。",
      };
    case "HOST_UNREACHABLE":
      return {
        label: "网络不可达",
        tone: "danger",
        suggestion: "主机或端口不通 —— 确认地址拼写、目标库在监听、以及防火墙/安全组放行。",
      };
    case "DATABASE_NOT_FOUND":
      return {
        label: "库不存在",
        tone: "danger",
        suggestion: "连接串里的「默认库」在目标库里找不到 —— 核对库名，或留空（PG 可留空）。",
      };
    case "TLS_FAILED":
      return {
        label: "TLS 不匹配",
        tone: "danger",
        suggestion:
          "SSL 档位与服务器不一致 —— 按目标库的实际要求调整 SSL 档位（或确认证书链完整）。",
      };
    case "TIMEOUT":
      return {
        label: "连接超时",
        tone: "warn",
        suggestion: "在超时前没连上 —— 通常是网络慢或被阻断；确认目标库从本平台可达。",
      };
    default:
      return { label: result.kind, tone: "muted", suggestion: result.message };
  }
}

/** `accountReadOnly` 三态说明（⚠️ null = 探不出，**不猜**）。 */
export function describeAccountReadOnly(accountReadOnly: boolean | null): string {
  if (accountReadOnly === true) {
    return "账号为只读权限（推荐状态——平台的第三层防线）。";
  }
  if (accountReadOnly === false) {
    return "⚠️ 该账号不是只读的：平台仍会强制会话只读，但建议为目标库单独准备只读账号。";
  }
  return "未能探测账号是否只读（探不出不猜）——可到目标库侧确认。";
}

/** 历史五态 → 徽标（⚠️ TRUNCATED 是黄不是红 —— 它不是错误）。 */
export function describeHistoryStatus(status: HistoryStatus): {
  label: string;
  tone: DisplayTone;
} {
  switch (status) {
    case "SUCCEEDED":
      return { label: "成功", tone: "ok" };
    case "TRUNCATED":
      return { label: "已截断", tone: "warn" };
    case "TIMEOUT":
      return { label: "超时", tone: "warn" };
    case "REJECTED":
      return { label: "被拒", tone: "danger" };
    case "FAILED":
      return { label: "失败", tone: "danger" };
    default:
      return { label: status, tone: "muted" };
  }
}

/** 耗时显示（<1s 用毫秒；≥1s 用秒 —— 与状态条同一口径）。 */
export function formatElapsed(millis: number | null): string {
  if (millis === null || millis < 0) {
    return "—";
  }
  if (millis < 1000) {
    return `${millis}ms`;
  }
  return `${(millis / 1000).toFixed(1)}s`;
}

/** 行数显示（null = 不适用）。 */
export function formatRowCount(rowCount: number | null): string {
  return rowCount === null ? "—" : rowCount.toLocaleString("zh-CN");
}

/** SQL 单行摘要（列表列用 —— 折叠空白 + 截断；完整原文在详情里）。 */
export function summarizeSql(sql: string, maxLength = 80): string {
  const oneLine = sql.replace(/\s+/g, " ").trim();
  return oneLine.length <= maxLength ? oneLine : `${oneLine.slice(0, maxLength)}…`;
}

/**
 * 历史页的时间档位（⚠️ **只是数据** —— 函数一律来自共享组件，TD-14 守卫会扫全仓）。
 *
 * 保留期缺省 30 天（服务端配置）→ 档位不超过 30 天是安全侧；自定义档仍可越过，
 * 由服务端保留期自然过滤（夹紧）。
 */
export const DATABASE_TIME_PRESETS: TimeRangePreset[] = [
  { value: "1h", label: "最近 1 小时", hours: 1 },
  { value: "24h", label: "最近 24 小时", hours: 24 },
  { value: "7d", label: "最近 7 天", hours: 24 * 7 },
  { value: "30d", label: "最近 30 天", hours: 24 * 30 },
  { value: CUSTOM_PRESET_VALUE, label: "自定义" },
];

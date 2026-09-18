/**
 * Nexora_Audit 查询相关的纯函数。
 *
 * 单独成文件而不是塞进页面或组件：这些规则（时间范围上限、动作前缀识别、
 * 时间显示格式）被筛选栏、导出对话框、六个页面共用，
 * 各写一份必然漂移——而「同一个规则只有一个可信实现」是工程的硬要求。
 *
 * 本文件不依赖 React，也不发起请求。
 */
import {
  ACTOR_TYPE_LABELS,
  AUDIT_RESULT_LABELS,
  AUDIT_STATISTICS_MAX_DAYS,
  type AuditFilters,
  type AuditTimeRange,
} from "../types";

// ------------------------------------------------------------ 时间范围

/** 时间范围快捷项。`custom` 表示由用户手填起止时间。 */
export type TimeRangePreset = "1h" | "24h" | "7d" | "30d" | "custom";

/**
 * 快捷项定义。
 *
 * `30d` 是列表能一次看满的最长常用窗口（上限 90 天）；
 * 没有 `90d` 快捷项：那是上限而不是常用值，一按就顶格，查询代价最大。
 */
export const TIME_RANGE_PRESETS: { value: TimeRangePreset; label: string; hours?: number }[] = [
  { value: "1h", label: "最近 1 小时", hours: 1 },
  { value: "24h", label: "最近 24 小时", hours: 24 },
  { value: "7d", label: "最近 7 天", hours: 24 * 7 },
  { value: "30d", label: "最近 30 天", hours: 24 * 30 },
  { value: "custom", label: "自定义" },
];

/** 默认时间范围：最近 7 天。既覆盖「刚才发生了什么」，也不会一上来就顶到上限。 */
export const DEFAULT_TIME_RANGE_PRESET: TimeRangePreset = "7d";

const HOUR_MS = 60 * 60 * 1000;

/** 按快捷项算出具体时间范围。`custom` 回落到默认 7 天（调用方应改用用户输入的值）。 */
export function presetRange(preset: TimeRangePreset, now: Date = new Date()): AuditTimeRange {
  const hours = TIME_RANGE_PRESETS.find((item) => item.value === preset)?.hours ?? 24 * 7;
  return {
    from: new Date(now.getTime() - hours * HOUR_MS).toISOString(),
    to: now.toISOString(),
  };
}

/** 时间范围跨度（天）。任一端不可解析时返回 0。 */
export function rangeSpanDays(range: AuditTimeRange): number {
  const from = Date.parse(range.from);
  const to = Date.parse(range.to);
  if (Number.isNaN(from) || Number.isNaN(to)) {
    return 0;
  }
  return (to - from) / (24 * HOUR_MS);
}

/**
 * 校验时间范围。
 *
 * **在前端就拦住超限**（决策 D86）：让用户填完一堆条件后才收到 400 是糟糕的体验，
 * 且会让人误以为系统坏了。返回 null 表示可用，否则返回给用户看的中文提示。
 *
 * @param range   时间范围
 * @param maxDays 窗口上限（列表 90 天、统计 31 天）
 */
export function validateTimeRange(range: AuditTimeRange, maxDays: number): string | null {
  const from = Date.parse(range.from);
  const to = Date.parse(range.to);
  if (Number.isNaN(from) || Number.isNaN(to)) {
    return "请选择查询的时间范围";
  }
  if (from >= to) {
    return "起始时间必须早于结束时间";
  }
  if (rangeSpanDays(range) > maxDays) {
    return `时间范围上限 ${maxDays} 天，请缩小范围后重试（当前约 ${Math.ceil(
      rangeSpanDays(range),
    )} 天）`;
  }
  return null;
}

/** 判断统计视图是否可用：统计窗口比列表更严（默认 31 天）。 */
export function statisticsAvailable(range: AuditTimeRange): boolean {
  return validateTimeRange(range, AUDIT_STATISTICS_MAX_DAYS) === null;
}

function pad2(value: number): string {
  return String(value).padStart(2, "0");
}

/** 时间范围 → `datetime-local` 输入框的值（本地时区，精确到分钟）。 */
export function toLocalInputValue(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return "";
  }
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}T${pad2(
    date.getHours(),
  )}:${pad2(date.getMinutes())}`;
}

/** `datetime-local` 输入框的值 → ISO 字符串。空值或非法值返回空串。 */
export function fromLocalInputValue(value: string): string {
  if (!value) {
    return "";
  }
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? "" : date.toISOString();
}

/** 显示到秒的本地时间。审计的第一使用场景是「刚才发生了什么」，只到分钟会让相邻操作无法排序。 */
export function formatTimestamp(iso: string | null): string {
  if (!iso) {
    return "—";
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())} ${pad2(
    date.getHours(),
  )}:${pad2(date.getMinutes())}:${pad2(date.getSeconds())}`;
}

/** 显示到毫秒的本地时间，用于展示落库时间（写入延迟的证据）。 */
export function formatTimestampWithMillis(iso: string | null): string {
  if (!iso) {
    return "—";
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  return `${formatTimestamp(iso)}.${String(date.getMilliseconds()).padStart(3, "0")}`;
}

/** 只显示日期。 */
export function formatDate(iso: string | null): string {
  if (!iso) {
    return "—";
  }
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`;
}

/**
 * 写入延迟（毫秒）。
 *
 * `createdAt - occurredAt` 是「审计写入是否积压」的**唯一界面证据**，
 * 因此不返回 null 时一定要显示出来。时钟回拨导致的负值夹到 0。
 */
export function writeLatencyMs(occurredAt: string, createdAt: string): number | null {
  const occurred = Date.parse(occurredAt);
  const created = Date.parse(createdAt);
  if (Number.isNaN(occurred) || Number.isNaN(created)) {
    return null;
  }
  return Math.max(0, created - occurred);
}

// ------------------------------------------------------------ 过滤条件

/**
 * 动作输入 → 精确匹配或前缀匹配。
 *
 * 契约里 `action` 是精确匹配、`actionPrefix` 是前缀匹配，是两个参数（决策 D63：
 * 不支持无法走索引的 LIKE 模糊）。界面只给一个输入框，因此约定
 * **以 `.` 结尾视为前缀**（如 `iam.auth.`）——这正是用户表达「这一类动作」的自然写法。
 *
 * @param action 用户输入
 */
export function splitActionFilter(
  action: string | undefined,
): Pick<AuditFilters, "action" | "actionPrefix"> {
  const trimmed = action?.trim() ?? "";
  if (trimmed === "") {
    return {};
  }
  return trimmed.endsWith(".") ? { actionPrefix: trimmed } : { action: trimmed };
}

/** 资源显示：`resourceType #resourceId`，两者都可空。 */
export function formatResource(resourceType: string | null, resourceId: string | null): string {
  if (resourceType && resourceId) {
    return `${resourceType} #${resourceId}`;
  }
  if (resourceId) {
    return `#${resourceId}`;
  }
  return resourceType ?? "—";
}

/** 过滤条件的可读摘要，用于导出确认框回显「到底导了什么」。 */
export function describeFilters(params: AuditFilters): { label: string; value: string }[] {
  const items: { label: string; value: string }[] = [];
  if (params.operatorId) {
    items.push({ label: "操作人", value: params.operatorId });
  }
  if (params.action) {
    items.push({ label: "动作", value: params.action });
  }
  if (params.actionPrefix) {
    items.push({ label: "动作前缀", value: params.actionPrefix });
  }
  if (params.resourceType) {
    items.push({ label: "资源类型", value: params.resourceType });
  }
  if (params.resourceId) {
    items.push({ label: "资源标识", value: params.resourceId });
  }
  if (params.result) {
    items.push({ label: "结果", value: AUDIT_RESULT_LABELS[params.result] });
  }
  if (params.actorType) {
    items.push({ label: "主体", value: ACTOR_TYPE_LABELS[params.actorType] });
  }
  if (params.highRisk !== undefined) {
    items.push({ label: "高危", value: params.highRisk ? "只看高危" : "全部" });
  }
  if (params.traceId) {
    items.push({ label: "TraceId", value: params.traceId });
  }
  return items;
}

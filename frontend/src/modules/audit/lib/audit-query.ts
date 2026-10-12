/**
 * Nexora_Audit 查询相关的纯函数。
 *
 * 单独成文件而不是塞进页面或组件：这些规则（动作前缀识别、
 * 时间显示格式、过滤摘要）被筛选栏、导出对话框、六个页面共用，
 * 各写一份必然漂移——而「同一个规则只有一个可信实现」是工程的硬要求。
 *
 * ⚠️⚠️ **时间范围那一段已上提（2026-10-12，`ROADMAP` TD-14）**：
 * `presetRange` / `validateTimeRange` / `rangeSpanDays` / `toLocalInputValue` /
 * `fromLocalInputValue` 的**家**现在是 `@/components/time-range/time-range.ts` ——
 * M13（日志）需要与 audit **同形**的一份，第二份同形出现 → 按纪律上提
 * （M12 的 `07` §六 早已登记「若 M13 也需要，应上提」）。
 * 本文件只**转发**它们（同一批函数对象——守卫测试用 `toBe` 钉住）。
 * ⚠️ 而 `TIME_RANGE_PRESETS` 是 **audit 自己的数据**（各模块声明自己的预设集）——
 * 它**不是**共享层的，别把它当「共享预设」去别处引用。
 *
 * 本文件不依赖 React，也不发起请求。
 */
import {
  validateTimeRange,
  type TimeRangePreset as TimeRangePresetOption,
} from "@/components/time-range/time-range";

import {
  ACTOR_TYPE_LABELS,
  AUDIT_RESULT_LABELS,
  AUDIT_STATISTICS_MAX_DAYS,
  type AuditFilters,
  type AuditTimeRange,
} from "../types";

// ------------------------------------------------------------ 时间范围

// ⚠️ 转发共享层（见文件头注释）。⚠️ 不要在这里「顺手补一个默认参数」把它包一层——
//    包一层就不是同一个函数对象了，守卫会红（`guard/time-range-single-home.test.ts`）。
export {
  fromLocalInputValue,
  presetRange,
  rangeSpanDays,
  toLocalInputValue,
  validateTimeRange,
} from "@/components/time-range/time-range";

/**
 * ⚠️ **audit 的「预设键」**（用户选中的那一档的名字）。
 *
 * ⚠️ 它与共享层的 `TimeRangePreset`（**选项对象**：value/label/hours）是**两个概念**
 * ——「共享形状不共享名字」（`MEMORY.md` 1.8②）：本类型是 audit 自己的**键**联合，
 * 共享层的是「一份预设长什么样」。两者刻意不同名（此处借别名隔开）。
 */
export type TimeRangePreset = "1h" | "24h" | "7d" | "30d" | "custom";

/**
 * audit 的预设集（**audit 自己的取值**——「共享形状不共享取值」）。
 *
 * `30d` 是列表能一次看满的最长常用窗口（上限 90 天）；
 * 没有 `90d` 快捷项：那是上限而不是常用值，一按就顶格，查询代价最大。
 */
export const TIME_RANGE_PRESETS: TimeRangePresetOption[] = [
  { value: "1h", label: "最近 1 小时", hours: 1 },
  { value: "24h", label: "最近 24 小时", hours: 24 },
  { value: "7d", label: "最近 7 天", hours: 24 * 7 },
  { value: "30d", label: "最近 30 天", hours: 24 * 30 },
  { value: "custom", label: "自定义" },
];

/** 默认时间范围：最近 7 天。既覆盖「刚才发生了什么」，也不会一上来就顶到上限。 */
export const DEFAULT_TIME_RANGE_PRESET: TimeRangePreset = "7d";

/** 判断统计视图是否可用：统计窗口比列表更严（默认 31 天）。 */
export function statisticsAvailable(range: AuditTimeRange): boolean {
  return validateTimeRange(range, AUDIT_STATISTICS_MAX_DAYS) === null;
}

function pad2(value: number): string {
  return String(value).padStart(2, "0");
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

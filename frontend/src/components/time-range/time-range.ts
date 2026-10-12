/**
 * 时间范围选择（**查询窗口型**）的纯函数 —— 「形状的家」（`ROADMAP` TD-14）。
 *
 * ## ⚠️⚠️ 为什么它在共享层（上提的历史，别在这里「顺手复制一份」）
 *
 * 这组「预设 + 自定义 + **上限校验** + 跨度提示」的规则最早在 **M05（审计）**；
 * M12（监控）另建了一份**不同形状**的「**展示档位型**」（预设同时决定 `maxPoints`
 * 与聚合粒度 —— **刻意不合并**：形状相同 ≠ 概念相同，`MEMORY.md` 1.8②）；
 * M13（日志）需要的是与 audit **同形**的一份 → 第二份同形出现 → 按纪律**上提**
 * （M12 的 `07` §六 早已登记「若 M13 也需要，应上提」；
 * 与 TD-3 / TD-12 / TD-13 同一手法：**趁第 2 份还没写出来时上提，成本最低**）。
 *
 * ## ⚠️ 各模块**自己**声明预设集与默认档（共享的是<u>形状</u>，不是取值）
 *
 * 本文件提供**形状**：类型 + 校验规则 + 时间转换 + 计算函数。
 * 「各模块该有哪些档」是**各模块的事**：
 * - audit：`1h / 24h / 7d / 30d / 自定义`（缺省 7d——预算在列表 90 天上限内）；
 * - 日志（M13）：`15m / 1h / 6h / 24h / 7d / 自定义`（缺省 1h——日志量级更大，默认窗口更短）。
 *
 * 本文件不依赖 React，也不发起请求。
 */

/** 时间范围（ISO-8601 字符串对）。 */
export interface TimeRange {
  from: string;
  to: string;
}

/**
 * 快捷项定义。
 *
 * `hours` **缺省 = 自定义项**（由用户手填起止时间，见 {@link CUSTOM_PRESET_VALUE}）。
 */
export interface TimeRangePreset {
  /** 预设键（取值由各模块自定义，如 `"1h"` / `"7d"` / `"custom"`）。 */
  value: string;
  label: string;
  /** 窗口小时数；缺省表示「自定义」。 */
  hours?: number;
}

/** 自定义档的约定取值（组件据它决定是否显示手填输入框）。 */
export const CUSTOM_PRESET_VALUE = "custom";

const HOUR_MS = 60 * 60 * 1000;

/**
 * 按快捷项算出具体时间范围（`to` = 现在，`from` = 现在 − 窗口）。
 *
 * 找不到该项、或它是自定义档（没有 `hours`）时回落到 **7 天** ——
 * ⚠️ 调用方在自定义档下**应改用用户输入的值**（本函数只是兜底，避免出现空窗口）。
 *
 * @param preset 预设键
 * @param presets 该模块的预设集（**由调用方提供** —— 见文件头注释）
 * @param now 时间基准（测试可注入）
 * @returns 时间范围（ISO-8601）
 */
export function presetRange(
  preset: string,
  presets: TimeRangePreset[],
  now: Date = new Date(),
): TimeRange {
  const hours = presets.find((item) => item.value === preset)?.hours ?? 24 * 7;
  return {
    from: new Date(now.getTime() - hours * HOUR_MS).toISOString(),
    to: now.toISOString(),
  };
}

/** 时间范围跨度（天）。任一端不可解析时返回 0。 */
export function rangeSpanDays(range: TimeRange): number {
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
 * **在前端就拦住超限**：让用户填完一堆条件后才收到 400 是糟糕的体验，
 * 且会让人误以为系统坏了。返回 null 表示可用，否则返回给用户看的中文提示。
 *
 * @param range 时间范围
 * @param maxDays 窗口上限（**各调用点不同**：audit 列表 90 天 / 统计 31 天；日志按服务端配置）
 */
export function validateTimeRange(range: TimeRange, maxDays: number): string | null {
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

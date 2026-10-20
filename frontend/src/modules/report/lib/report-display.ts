import type { AggregateType, ChartType } from "../types";

/** 8 种图表类型 → 中文。 */
export function formatChartType(type: ChartType): string {
  switch (type) {
    case "TABLE":
      return "表格";
    case "LINE":
      return "折线";
    case "BAR":
      return "柱状";
    case "AREA":
      return "面积";
    case "PIE":
      return "饼图";
    case "FUNNEL":
      return "漏斗";
    case "KPI":
      return "指标";
    case "RANKING":
      return "排行";
  }
}

/** 5 种聚合 → 中文。 */
export function describeAggregate(aggregate: AggregateType): string {
  switch (aggregate) {
    case "SUM":
      return "求和";
    case "AVG":
      return "平均";
    case "COUNT":
      return "计数";
    case "MIN":
      return "最小";
    case "MAX":
      return "最大";
  }
}

/**
 * 单元格展示。
 *
 * ⚠️ `null` → `—`（不是空串）：「没有值」与「值是空」必须能区分。
 */
export function formatCellValue(value: string | null): string {
  return value === null ? "—" : value;
}

/** 三条警告的文案（⚠️ 三种必须**分开**说，不能合并成一句）。 */
export function describeWarnings(data: {
  sourceTruncated: boolean;
  truncated: boolean;
  skippedRows: number;
  sourceRows: number;
}): string[] {
  const out: string[] = [];
  if (data.sourceTruncated) {
    out.push(`源数据被数据库模块截断（只取到前 ${data.sourceRows} 行）—— 聚合只覆盖这些行`);
  }
  if (data.truncated) {
    out.push("分组超过上限，只显示前若干组");
  }
  if (data.skippedRows > 0) {
    out.push(`有 ${data.skippedRows} 行因该列不是数字被跳过`);
  }
  return out;
}

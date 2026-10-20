import { describe, expect, it } from "vitest";

import {
  describeAggregate,
  describeWarnings,
  formatCellValue,
  formatChartType,
} from "./report-display";

/** M18 展示格式化（8 种类型 / 5 种聚合 / null 处理 / 三条警告）。 */
describe("report-display", () => {
  it("8 种图表类型都有中文", () => {
    const types = ["TABLE", "LINE", "BAR", "AREA", "PIE", "FUNNEL", "KPI", "RANKING"] as const;
    for (const type of types) {
      expect(formatChartType(type)).not.toBe("");
    }
  });

  it("5 种聚合都有中文", () => {
    const aggregates = ["SUM", "AVG", "COUNT", "MIN", "MAX"] as const;
    for (const aggregate of aggregates) {
      expect(describeAggregate(aggregate)).not.toBe("");
    }
  });

  it("⚠️ null → —（不是空串）", () => {
    expect(formatCellValue(null)).toBe("—");
    expect(formatCellValue("")).toBe("");
    expect(formatCellValue("1")).toBe("1");
  });

  it("⚠️ 三条警告各自独立（不合并）", () => {
    expect(
      describeWarnings({
        sourceTruncated: false,
        truncated: false,
        skippedRows: 0,
        sourceRows: 10,
      }),
    ).toEqual([]);
    const all = describeWarnings({
      sourceTruncated: true,
      truncated: true,
      skippedRows: 3,
      sourceRows: 2000,
    });
    expect(all).toHaveLength(3);
    expect(all[0]).toContain("源数据被数据库模块截断");
    expect(all[1]).toContain("分组超过上限");
    expect(all[2]).toContain("3 行");
  });
});

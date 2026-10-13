import { describe, expect, it } from "vitest";

import { presetRange } from "@/components/time-range/time-range";

import {
  DATABASE_TIME_PRESETS,
  defaultPortOf,
  describeAccountReadOnly,
  describeConnectionStatus,
  describeHistoryStatus,
  describeTestConclusion,
  formatDatabaseKind,
  formatElapsed,
  formatRowCount,
  summarizeSql,
} from "./database-display";
import type { TestConnectionResult } from "../types";

/**
 * M17 展示层纯函数测试（`09-test-plan.md` §七 的前端组）。
 *
 * ## ⚠️ 钉住的三族「分得开」
 *
 * 1. **六类结论都被穷举**（漏一类会落到 default，而 default 说不出「怎么办」）；
 * 2. **历史五态的 tone 分组**：TRUNCATED 是黄（warn）**不是红**（danger）——
 *    它被混进「失败色」就等于把「查询成功了、只是被截断」说成错误；
 * 3. **`accountReadOnly` 三态**：null（探不出）不能显示成 true/false 的任何一句。
 */
describe("database-display", () => {
  it("家族名与默认端口", () => {
    expect(formatDatabaseKind("POSTGRESQL")).toBe("PostgreSQL");
    expect(formatDatabaseKind("MYSQL")).toBe("MySQL");
    expect(defaultPortOf("POSTGRESQL")).toBe(5432);
    expect(defaultPortOf("MYSQL")).toBe(3306);
  });

  it("⚠️ 六类结论逐一有专属文案（不落到 default）", () => {
    const kinds = [
      "CONNECTED",
      "AUTH_FAILED",
      "HOST_UNREACHABLE",
      "DATABASE_NOT_FOUND",
      "TLS_FAILED",
      "TIMEOUT",
    ] as const;
    for (const kind of kinds) {
      const result = { kind } as TestConnectionResult;
      const described = describeTestConclusion(result);
      expect(described.label, kind).not.toBe(kind); // 有中文标签
      expect(described.suggestion.length, kind).toBeGreaterThan(8); // 有「怎么办」
    }
    // 连通态：有版本时把版本带进建议
    expect(
      describeTestConclusion({ kind: "CONNECTED", serverVersion: "PostgreSQL 18.6" } as never)
        .suggestion,
    ).toContain("18.6");
  });

  it("⚠️ 历史五态：TRUNCATED 是 warn 不是 danger（截断≠失败）", () => {
    expect(describeHistoryStatus("SUCCEEDED")).toEqual({ label: "成功", tone: "ok" });
    expect(describeHistoryStatus("TRUNCATED")).toEqual({ label: "已截断", tone: "warn" });
    expect(describeHistoryStatus("TIMEOUT").tone).toBe("warn");
    expect(describeHistoryStatus("REJECTED").tone).toBe("danger");
    expect(describeHistoryStatus("FAILED").tone).toBe("danger");
  });

  it("⚠️ accountReadOnly 三态各有独立说明（null 不显示成 true/false）", () => {
    const yes = describeAccountReadOnly(true);
    const no = describeAccountReadOnly(false);
    const unknown = describeAccountReadOnly(null);
    expect(yes).toContain("只读权限");
    expect(no).toContain("建议");
    expect(unknown).toContain("未");
    expect(new Set([yes, no, unknown]).size).toBe(3);
  });

  it("连接状态两态 + 耗时/行数格式", () => {
    expect(describeConnectionStatus("ENABLED").tone).toBe("ok");
    expect(describeConnectionStatus("DISABLED").tone).toBe("muted");
    expect(formatElapsed(12)).toBe("12ms");
    expect(formatElapsed(1200)).toBe("1.2s");
    expect(formatElapsed(null)).toBe("—");
    expect(formatRowCount(null)).toBe("—");
    expect(formatRowCount(1234)).toBe("1,234");
  });

  it("SQL 摘要：折叠空白并截断", () => {
    expect(summarizeSql("SELECT 1\n  FROM t")).toBe("SELECT 1 FROM t");
    const long = "SELECT ".repeat(30);
    expect(summarizeSql(long, 40).length).toBeLessThanOrEqual(41);
  });

  it("⚠️ 时间档位是数据：共享组件的 presetRange 能按它算出窗口", () => {
    const base = new Date("2026-10-13T10:00:00Z");
    const day = presetRange("24h", DATABASE_TIME_PRESETS, base);
    expect(day.to).toBe(base.toISOString());
    expect(new Date(day.to).getTime() - new Date(day.from).getTime()).toBe(24 * 3600_000);
    // 自定义档回落到兜底窗口（调用方应改用用户输入 —— 这里只验证不炸）
    const custom = presetRange("custom", DATABASE_TIME_PRESETS, base);
    expect(custom.from).not.toBe("");
  });
});

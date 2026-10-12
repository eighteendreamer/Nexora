import { describe, expect, it } from "vitest";

import {
  CUSTOM_PRESET_VALUE,
  fromLocalInputValue,
  presetRange,
  rangeSpanDays,
  toLocalInputValue,
  validateTimeRange,
  type TimeRangePreset,
} from "./time-range";

/**
 * 共享时间范围纯函数的用例（`ROADMAP` TD-14 上提时**新建**——
 * 原 audit 的实现**没有**对应单测，这是上提顺带补上的缺口）。
 */

const PRESETS: TimeRangePreset[] = [
  { value: "1h", label: "最近 1 小时", hours: 1 },
  { value: "24h", label: "最近 24 小时", hours: 24 },
  { value: "7d", label: "最近 7 天", hours: 24 * 7 },
  { value: CUSTOM_PRESET_VALUE, label: "自定义" },
];

const NOW = new Date("2026-10-12T12:00:00.000Z");

describe("presetRange", () => {
  it("按预设的 hours 算出窗口（to = 基准时刻）", () => {
    const range = presetRange("24h", PRESETS, NOW);
    expect(range.to).toBe("2026-10-12T12:00:00.000Z");
    expect(range.from).toBe("2026-10-11T12:00:00.000Z");
  });

  it("⚠️ 自定义档（没有 hours）回落到 7 天 —— 兜底不为空窗口", () => {
    const range = presetRange(CUSTOM_PRESET_VALUE, PRESETS, NOW);
    expect(rangeSpanDays(range)).toBeCloseTo(7, 5);
  });

  it("⚠️ 未知预设键也回落（不抛、不产生空窗口）", () => {
    const range = presetRange("不存在", PRESETS, NOW);
    expect(rangeSpanDays(range)).toBeCloseTo(7, 5);
  });

  it("各模块传自己的预设集（共享的是形状，不是取值）", () => {
    const logPresets: TimeRangePreset[] = [
      { value: "15m", label: "最近 15 分钟", hours: 0.25 },
      { value: CUSTOM_PRESET_VALUE, label: "自定义" },
    ];
    // 15 分钟 = 0.25 小时 = 1/96 天（rangeSpanDays 的单位是**天**）
    expect(rangeSpanDays(presetRange("15m", logPresets, NOW))).toBeCloseTo(15 / (24 * 60), 5);
  });
});

describe("rangeSpanDays / validateTimeRange", () => {
  it("跨度按天计算；任一端不可解析 → 0", () => {
    expect(
      rangeSpanDays({ from: "2026-10-05T00:00:00.000Z", to: "2026-10-12T00:00:00.000Z" }),
    ).toBe(7);
    expect(rangeSpanDays({ from: "不是时间", to: "2026-10-12T00:00:00.000Z" })).toBe(0);
  });

  it("合法范围返回 null", () => {
    expect(
      validateTimeRange({ from: "2026-10-05T00:00:00.000Z", to: "2026-10-12T00:00:00.000Z" }, 90),
    ).toBeNull();
  });

  it("⚠️ 超限要拦住并给出跨度与上限（用户才知道缩到多小）", () => {
    const message = validateTimeRange(
      { from: "2026-01-01T00:00:00.000Z", to: "2026-10-12T00:00:00.000Z" },
      90,
    );
    expect(message).toContain("上限 90 天");
  });

  it("⚠️ 起点不早于终点 → 提示；不可解析 → 提示", () => {
    expect(
      validateTimeRange({ from: "2026-10-12T00:00:00.000Z", to: "2026-10-12T00:00:00.000Z" }, 90),
    ).toBe("起始时间必须早于结束时间");
    expect(validateTimeRange({ from: "", to: "" }, 90)).toBe("请选择查询的时间范围");
  });

  it("上限是「严格大于才拒绝」：恰好等于上限 → 通过（边界数据要真构成边界）", () => {
    expect(
      validateTimeRange({ from: "2026-10-05T00:00:00.000Z", to: "2026-10-12T00:00:00.000Z" }, 7),
    ).toBeNull();
  });
});

describe("datetime-local 往返", () => {
  it("ISO → 本地输入值（精确到分钟）→ ISO 往返稳定", () => {
    const iso = "2026-10-12T04:05:00.000Z";
    const local = toLocalInputValue(iso);
    expect(local).toMatch(/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/);
    // 往返回来应落在同一分钟（秒被截掉）
    expect(Math.abs(Date.parse(fromLocalInputValue(local)) - Date.parse(iso))).toBeLessThan(
      60 * 1000,
    );
  });

  it("⚠️ 空值与非法值安全返回空串（不是 Invalid Date 串）", () => {
    expect(fromLocalInputValue("")).toBe("");
    expect(fromLocalInputValue("不是时间")).toBe("");
    expect(toLocalInputValue("不是时间")).toBe("");
  });
});

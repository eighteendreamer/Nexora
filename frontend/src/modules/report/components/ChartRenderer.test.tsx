import { render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

/**
 * `ChartRenderer` 的 8 种渲染（M18 的「视觉」验证 —— **如实标注边界**）。
 *
 * ## ⚠️ 本文件验的是「**喂给 ECharts 的 option 对不对**」，不是「画出来好不好看」
 *
 * 判据：`echarts.init` 的替身收到 `setOption` 时，**series 的 type / data / name**
 * 与图表类型匹配。这能抓到「柱状图被当成饼图」「多度量只画了第一条」这类真缺陷，
 * 但抓不到「颜色 / 间距 / 标签重叠」——那需要**真浏览器 + 像素比对**，
 * 本轮**没做**（`09` §七 #3 已登记）。
 *
 * ## ⚠️ 为什么 mock `echarts/core`
 *
 * jsdom 没有 canvas：真 ECharts 在 `init` 时就会抛。用替身是**唯一**能在单测里
 * 观察 option 的办法（项目既有先例：M12 的 `MetricSeriesChart` 同理）。
 */
const setOption = vi.fn();
const dispose = vi.fn();

vi.mock("echarts/core", () => ({
  init: vi.fn(() => ({ setOption, dispose })),
  use: vi.fn(),
}));
vi.mock("echarts/charts", () => ({
  LineChart: {},
  BarChart: {},
  PieChart: {},
  FunnelChart: {},
}));
vi.mock("echarts/components", () => ({
  GridComponent: {},
  LegendComponent: {},
  TooltipComponent: {},
}));
vi.mock("echarts/renderers", () => ({ CanvasRenderer: {} }));

import { ChartRenderer } from "@/modules/report/components/ChartRenderer";
import type { ChartData, ChartType } from "@/modules/report/types";

/** 构造一份「维度 + 两个度量」的数据（与后端聚合结果同形）。 */
function dataOf(chartType: ChartType): ChartData {
  return {
    chartId: 1,
    chartType,
    columns: [
      { name: "region", typeName: null, kind: "TEXT" },
      { name: "合计", typeName: null, kind: "NUMBER" },
      { name: "平均", typeName: null, kind: "NUMBER" },
    ],
    rows: [
      ["华东", "15", "7.5"],
      ["华南", "3", "3"],
    ],
    totalRows: 2,
    sourceRows: 2,
    truncated: false,
    sourceTruncated: false,
    skippedRows: 0,
    elapsedMillis: 3,
    historyId: 1,
  };
}

/** 取最后一次 setOption 的入参。 */
function lastOption(): {
  series: Array<{ type?: string; name?: string; data?: unknown[] }>;
} {
  const calls = setOption.mock.calls;
  return calls[calls.length - 1][0] as {
    series: Array<{ type?: string; name?: string; data?: unknown[] }>;
  };
}

describe("ChartRenderer：8 种渲染", () => {
  beforeEach(() => {
    setOption.mockClear();
    dispose.mockClear();
  });

  it("LINE → series 全是 line，多度量各一条", () => {
    render(<ChartRenderer data={dataOf("LINE")} />);
    const option = lastOption();
    expect(option.series).toHaveLength(2);
    expect(option.series.every((item) => item.type === "line")).toBe(true);
    expect(option.series.map((item) => item.name)).toEqual(["合计", "平均"]);
  });

  it("BAR → series 全是 bar", () => {
    render(<ChartRenderer data={dataOf("BAR")} />);
    expect(lastOption().series.every((item) => item.type === "bar")).toBe(true);
  });

  it("⚠️ AREA → line + areaStyle（不是 bar）", () => {
    render(<ChartRenderer data={dataOf("AREA")} />);
    const option = lastOption() as unknown as {
      series: Array<{ type: string; areaStyle?: object }>;
    };
    expect(option.series[0].type).toBe("line");
    expect(option.series[0].areaStyle).toBeDefined();
  });

  it("PIE → 单条 pie，data 是 {name, value}", () => {
    render(<ChartRenderer data={dataOf("PIE")} />);
    const option = lastOption() as unknown as {
      series: Array<{ type: string; data: Array<{ name: string; value: number }> }>;
    };
    expect(option.series).toHaveLength(1);
    expect(option.series[0].type).toBe("pie");
    expect(option.series[0].data).toEqual([
      { name: "华东", value: 15 },
      { name: "华南", value: 3 },
    ]);
  });

  it("FUNNEL → 单条 funnel", () => {
    render(<ChartRenderer data={dataOf("FUNNEL")} />);
    const option = lastOption() as unknown as { series: Array<{ type: string }> };
    expect(option.series[0].type).toBe("funnel");
  });

  it("⚠️ TABLE → 不碰 ECharts，渲染表格", () => {
    render(<ChartRenderer data={dataOf("TABLE")} />);
    expect(setOption).not.toHaveBeenCalled();
    expect(screen.getByText("华东")).toBeDefined();
    expect(screen.getByText("region")).toBeDefined();
  });

  it("⚠️ KPI → 不碰 ECharts，渲染单个大数字与首列标签（第一行第一列）", () => {
    const data = {
      ...dataOf("KPI"),
      columns: [{ name: "总订单数", typeName: null, kind: "NUMBER" as const }],
      rows: [["15"]],
    };
    render(<ChartRenderer data={data} />);
    expect(setOption).not.toHaveBeenCalled();
    expect(screen.getByText("15")).toBeDefined();
    expect(screen.getByText("总订单数")).toBeDefined();
  });

  it("双维度 LINE → 两列维度拼为 X 轴类目，只将数值列作为度量序列", () => {
    const data: ChartData = {
      ...dataOf("LINE"),
      columns: [
        { name: "month", typeName: null, kind: "TEXT" },
        { name: "region", typeName: null, kind: "TEXT" },
        { name: "合计", typeName: null, kind: "NUMBER" },
      ],
      rows: [
        ["2026-11", "华东", "15"],
        ["2026-11", "华南", "3"],
      ],
    };
    render(<ChartRenderer data={data} />);
    const option = lastOption() as unknown as {
      xAxis: { data: string[] };
      series: Array<{ name: string; data: number[] }>;
    };
    expect(option.xAxis.data).toEqual(["2026-11 / 华东", "2026-11 / 华南"]);
    expect(option.series).toHaveLength(1);
    expect(option.series[0].name).toBe("合计");
    expect(option.series[0].data).toEqual([15, 3]);
  });

  it("⚠️ RANKING → 不碰 ECharts，渲染有序列表", () => {
    render(<ChartRenderer data={dataOf("RANKING")} />);
    expect(setOption).not.toHaveBeenCalled();
    expect(screen.getByText(/1\. 华东/)).toBeDefined();
    expect(screen.getByText(/2\. 华南/)).toBeDefined();
  });

  it("⚠️ 数值单元格为 null → 传给 ECharts 的是 null（不连线/不画点），不是 0", () => {
    const data = {
      ...dataOf("LINE"),
      rows: [
        ["华东", "15", "7.5"],
        ["华南", null as unknown as string, "3"],
      ],
    };
    render(<ChartRenderer data={data} />);
    expect(lastOption().series[0].data).toEqual([15, null]);
  });
});

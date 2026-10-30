import { render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { MetricPoint } from "../types";

const mocks = vi.hoisted(() => ({
  init: vi.fn(),
  setOption: vi.fn(),
  dispose: vi.fn(),
}));

vi.mock("echarts/core", () => ({
  init: mocks.init,
  use: vi.fn(),
}));
vi.mock("echarts/charts", () => ({ LineChart: {} }));
vi.mock("echarts/components", () => ({
  GridComponent: {},
  LegendComponent: {},
  TooltipComponent: {},
}));
vi.mock("echarts/renderers", () => ({ CanvasRenderer: {} }));

vi.stubGlobal(
  "ResizeObserver",
  class {
    observe = vi.fn();
    disconnect = vi.fn();

    constructor(_callback: ResizeObserverCallback) {}
  },
);

import { MetricSeriesChart } from "./MetricSeriesChart";

describe("MetricSeriesChart", () => {
  beforeEach(() => {
    mocks.init.mockClear();
    mocks.init.mockImplementation(() => ({ setOption: mocks.setOption, dispose: mocks.dispose }));
    mocks.setOption.mockClear();
    mocks.dispose.mockClear();
  });

  it("points 为空时显示空态且不初始化 ECharts", () => {
    render(<MetricSeriesChart points={[]} unit="%" />);

    expect(
      screen.getByText("该时间范围内没有数据 —— 心跳可能还没跑，或服务器不可达"),
    ).toBeInTheDocument();
    expect(mocks.init).not.toHaveBeenCalled();
    expect(mocks.setOption).not.toHaveBeenCalled();
  });

  it("将 avg 的 null 原样交给 ECharts 作为断点，不补 0 或跨点连线", () => {
    const points: MetricPoint[] = [
      {
        bucketStart: "2026-10-30T08:00:00+08:00",
        avg: 15,
        min: 12,
        max: 18,
        sampleCount: 3,
      },
      {
        bucketStart: "2026-10-30T08:05:00+08:00",
        avg: null,
        min: null,
        max: null,
        sampleCount: 2,
      },
      {
        bucketStart: "2026-10-30T08:10:00+08:00",
        avg: 0,
        min: 0,
        max: 0,
        sampleCount: 3,
      },
    ];

    render(<MetricSeriesChart points={points} unit="%" />);

    const option = mocks.setOption.mock.calls.at(-1)?.[0] as {
      series: Array<{ name: string; data: Array<number | null>; connectNulls: boolean }>;
    };
    const average = option.series.find((series) => series.name === "平均");

    expect(average).toBeDefined();
    expect(average?.data).toEqual([15, null, 0]);
    expect(average?.connectNulls).toBe(false);
  });
});

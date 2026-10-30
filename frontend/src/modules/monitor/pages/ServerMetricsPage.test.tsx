import type { ReactNode } from "react";

import { useEffect } from "react";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes, useLocation } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { MetricSeriesQuery } from "../api";
import type { LatestSample, MetricKindInfo, MetricSeries } from "../types";

const mocks = vi.hoisted(() => ({
  useMetricKinds: vi.fn(),
  useMetricSeries: vi.fn(),
  useLatestSample: vi.fn(),
  pageMount: vi.fn(),
  pageUnmount: vi.fn(),
  chartInit: vi.fn(),
  chartSetOption: vi.fn(),
  chartDispose: vi.fn(),
}));

vi.mock("echarts/core", () => ({ init: mocks.chartInit, use: vi.fn() }));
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

vi.mock("../hooks/use-monitor", () => ({
  useMetricKinds: mocks.useMetricKinds,
  useMetricSeries: mocks.useMetricSeries,
  useLatestSample: mocks.useLatestSample,
}));

vi.mock("@/components/ui/select", async () => {
  const React = await vi.importActual<typeof import("react")>("react");
  const SelectTrigger = () => null;
  const SelectContent = () => null;
  const SelectItem = ({ children, value }: { children: ReactNode; value: string }) => (
    <option value={value}>{children}</option>
  );

  return {
    Select: ({
      children,
      value,
      onValueChange,
    }: {
      children: ReactNode;
      value: string;
      onValueChange: (value: string) => void;
    }) => {
      const selectChildren = React.Children.toArray(children).filter(React.isValidElement);
      const trigger = selectChildren.find((child) => child.type === SelectTrigger);
      const content = selectChildren.find((child) => child.type === SelectContent);
      const triggerProps = trigger?.props as { id?: string } | undefined;
      const contentProps = content?.props as { children?: ReactNode } | undefined;

      return (
        <select
          id={triggerProps?.id}
          value={value}
          onChange={(event) => onValueChange(event.target.value)}
        >
          {contentProps?.children}
        </select>
      );
    },
    SelectContent,
    SelectItem,
    SelectTrigger,
    SelectValue: () => null,
  };
});

import { ServerMetricsPage } from "./ServerMetricsPage";

describe("ServerMetricsPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.useMetricKinds.mockReturnValue(metricKindsResult());
    mocks.useMetricSeries.mockReturnValue(metricSeriesResult());
    mocks.useLatestSample.mockReturnValue(latestSampleResult());
    mocks.chartInit.mockImplementation(() => ({
      setOption: mocks.chartSetOption,
      dispose: mocks.chartDispose,
    }));
  });

  it("指标清单来自 metric-kinds 端点：前端不认识的指标也能选并进入查询", () => {
    mocks.useMetricKinds.mockReturnValue(
      metricKindsResult([
        { code: "CPU_USAGE", unit: "%", aggregation: "GAUGE", needsDimension: false },
        { code: "GPU_UTIL", unit: "%", aggregation: "GAUGE", needsDimension: false },
      ]),
    );

    renderPage();

    expect(screen.getByRole("option", { name: "GPU_UTIL（%）" })).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("指标"), { target: { value: "GPU_UTIL" } });

    expect(lastSeriesQuery()?.kind).toBe("GPU_UTIL");
  });

  it("计数器指标的 y 轴单位取端点回显的速率单位（B/s），不写死百分号", () => {
    mocks.useMetricSeries.mockReturnValue(
      metricSeriesResult({
        kind: "CPU_USAGE",
        unit: "B/s",
        aggregation: "COUNTER",
        granularity: "M5",
        points: [
          {
            bucketStart: "2026-10-30T08:00:00+08:00",
            avg: 1536,
            min: 1024,
            max: 2048,
            sampleCount: 3,
          },
        ],
      }),
    );

    renderPage();

    expect(screen.getByText(/计数器的值是速率/)).toBeInTheDocument();

    const option = mocks.chartSetOption.mock.calls.at(-1)?.[0] as {
      yAxis: { name: string };
      series: Array<{ name: string; data: Array<number | null> }>;
    };
    expect(option.yAxis.name).toBe("B/s");
    expect(option.series.find((series) => series.name === "平均")?.data).toEqual([1536]);
  });

  it("切换时间范围后以对应 from、to 和 maxPoints 查询曲线", async () => {
    renderPage();

    expect(mocks.useMetricSeries.mock.calls.at(-1)?.[0]).toBe(42);
    const rangeSelect = screen.getByLabelText("时间范围");

    fireEvent.change(rangeSelect, { target: { value: "7d" } });
    await waitFor(() => expectLastQueryRange(7 * 24 * 60 * 60 * 1000));

    fireEvent.change(rangeSelect, { target: { value: "24h" } });
    await waitFor(() => expectLastQueryRange(24 * 60 * 60 * 1000));
  });

  it("切换网络和流量标签时保持页面挂载和服务器指标路由", () => {
    renderPage();

    expect(mocks.pageMount).toHaveBeenCalledTimes(1);
    expect(screen.getByTestId("current-path")).toHaveTextContent("/monitor/servers/42");
    fireEvent.mouseDown(screen.getByRole("tab", { name: "网络" }), {
      button: 0,
      ctrlKey: false,
    });

    expect(screen.getByRole("tab", { name: "网络" })).toHaveAttribute("data-state", "active");
    expect(mocks.pageMount).toHaveBeenCalledTimes(1);
    expect(mocks.pageUnmount).not.toHaveBeenCalled();
    expect(screen.getByTestId("current-path")).toHaveTextContent("/monitor/servers/42");

    fireEvent.mouseDown(screen.getByRole("tab", { name: "流量 / 连接" }), {
      button: 0,
      ctrlKey: false,
    });

    expect(screen.getByRole("tab", { name: "流量 / 连接" })).toHaveAttribute(
      "data-state",
      "active",
    );
    expect(mocks.pageMount).toHaveBeenCalledTimes(1);
    expect(mocks.pageUnmount).not.toHaveBeenCalled();
    expect(screen.getByTestId("current-path")).toHaveTextContent("/monitor/servers/42");
  });
});

function LocationProbe() {
  const location = useLocation();
  useEffect(() => {
    mocks.pageMount();
    return () => mocks.pageUnmount();
  }, []);
  return <output data-testid="current-path">{location.pathname}</output>;
}

function renderPage() {
  return render(
    <MemoryRouter initialEntries={["/monitor/servers/42"]}>
      <LocationProbe />
      <Routes>
        <Route path="/monitor/servers/:id" element={<ServerMetricsPage />} />
      </Routes>
    </MemoryRouter>,
  );
}

function expectLastQueryRange(expectedMillis: number) {
  const query = lastSeriesQuery();
  expect(query).toEqual(expect.objectContaining({ kind: "CPU_USAGE", maxPoints: 500 }));
  expect(query?.from).toEqual(expect.any(String));
  expect(query?.to).toEqual(expect.any(String));
  expect(new Date(query!.to!).getTime() - new Date(query!.from!).getTime()).toBe(expectedMillis);
}

function lastSeriesQuery(): MetricSeriesQuery | null | undefined {
  const call = mocks.useMetricSeries.mock.calls.at(-1) as
    [number | null, MetricSeriesQuery | null] | undefined;
  return call?.[1];
}

function metricKindsResult(
  data: MetricKindInfo[] = [
    { code: "CPU_USAGE", unit: "%", aggregation: "GAUGE", needsDimension: false },
    { code: "NETWORK_RX_BYTES", unit: "B/s", aggregation: "COUNTER", needsDimension: true },
  ],
) {
  return { data, isError: false, isPending: false, error: null };
}

function metricSeriesResult(overrides: Partial<MetricSeries> = {}) {
  const data: MetricSeries = {
    kind: "CPU_USAGE",
    unit: "%",
    aggregation: "GAUGE",
    granularity: "M5",
    points: [],
    ...overrides,
  };
  return { data, isError: false, isPending: false, error: null };
}

function latestSampleResult() {
  const data: LatestSample | null = null;
  return { data, isError: false, isPending: false, error: null };
}

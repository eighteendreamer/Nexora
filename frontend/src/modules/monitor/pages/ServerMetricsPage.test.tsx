import type { ReactNode } from "react";

import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { MetricSeriesQuery } from "../api";
import type { LatestSample, MetricKindInfo, MetricSeries } from "../types";

const mocks = vi.hoisted(() => ({
  useMetricKinds: vi.fn(),
  useMetricSeries: vi.fn(),
  useLatestSample: vi.fn(),
}));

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
});

function renderPage() {
  return render(
    <MemoryRouter initialEntries={["/monitor/servers/42"]}>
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

function metricKindsResult() {
  const data: MetricKindInfo[] = [
    { code: "CPU_USAGE", unit: "%", aggregation: "GAUGE", needsDimension: false },
    { code: "NETWORK_RX_BYTES", unit: "B/s", aggregation: "COUNTER", needsDimension: true },
  ];
  return { data, isError: false, isPending: false, error: null };
}

function metricSeriesResult() {
  const data: MetricSeries = {
    kind: "CPU_USAGE",
    unit: "%",
    aggregation: "GAUGE",
    granularity: "M5",
    points: [],
  };
  return { data, isError: false, isPending: false, error: null };
}

function latestSampleResult() {
  const data: LatestSample | null = null;
  return { data, isError: false, isPending: false, error: null };
}

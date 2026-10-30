import { render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { Probe, ProbeResult } from "../types";

const mocks = vi.hoisted(() => ({
  useProbes: vi.fn(),
  useProbeResults: vi.fn(),
}));

vi.mock("../hooks/use-monitor", () => ({
  MONITOR_PAGE_SIZE: 20,
  useProbes: mocks.useProbes,
  useProbeResults: mocks.useProbeResults,
}));

import { ProbeDetailPage } from "./ProbeDetailPage";

describe("ProbeDetailPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.useProbes.mockReturnValue(probesResult([probe()]));
    mocks.useProbeResults.mockReturnValue(probeResultsResult(probeResults(7, 20), 40));
  });

  it("按当前页记录计算可用率，并标明统计口径", () => {
    renderPage();

    expect(mocks.useProbes).toHaveBeenCalledWith(1, 100);
    expect(mocks.useProbeResults).toHaveBeenCalledWith(42, 1);
    expect(screen.getByText("35%")).toBeInTheDocument();
    expect(screen.getByText("（当前页 20 次中成功 7 次）")).toBeInTheDocument();
  });

  it("没有探测记录时显示空态，不把可用率伪装成 0%", () => {
    mocks.useProbeResults.mockReturnValue(probeResultsResult([], 0));

    renderPage();

    expect(screen.getByText("还没有探测记录。")).toBeInTheDocument();
    expect(
      screen.getByText("还没有探测记录 —— 定时探测到点后会写，或在列表页点「立即探测」。"),
    ).toBeInTheDocument();
    expect(screen.queryByText("可用率")).not.toBeInTheDocument();
    expect(screen.queryByText("0%")).not.toBeInTheDocument();
  });
});

function renderPage() {
  return render(
    <MemoryRouter initialEntries={["/monitor/applications/42"]}>
      <Routes>
        <Route path="/monitor/applications/:id" element={<ProbeDetailPage />} />
      </Routes>
    </MemoryRouter>,
  );
}

function probe(): Probe {
  return {
    id: 42,
    serverId: null,
    kind: "HTTP",
    target: "https://example.com/health",
    intervalSeconds: 60,
    timeoutMillis: 3000,
    failureThreshold: 3,
    enabled: true,
    version: 1,
  };
}

function probeResults(successCount: number, count: number): ProbeResult[] {
  return Array.from({ length: count }, (_, index) => ({
    probedAt: `2026-10-30T08:${String(index).padStart(2, "0")}:00Z`,
    success: index < successCount,
    latencyMs: index < successCount ? 120 : null,
    statusCode: index < successCount ? 200 : null,
    failureReason: index < successCount ? null : "CONNECT_REFUSED",
  }));
}

function probesResult(records: Probe[]) {
  return {
    data: { records, page: 1, pageSize: 100, total: records.length },
    isSuccess: true,
  };
}

function probeResultsResult(records: ProbeResult[], total: number) {
  return {
    data: { records, page: 1, pageSize: 20, total },
    isLoading: false,
    isError: false,
    error: null,
    isSuccess: true,
    refetch: vi.fn(),
  };
}

import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { MonitorOverview, ServerCard } from "../types";

const mocks = vi.hoisted(() => ({ useMonitorOverview: vi.fn() }));

vi.mock("../hooks/use-monitor", () => ({ useMonitorOverview: mocks.useMonitorOverview }));

import { OverviewPage } from "./OverviewPage";

describe("OverviewPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.useMonitorOverview.mockReturnValue(overviewResult([]));
  });

  it("指标 null 显示为破折号，真实零值仍显示为 0", () => {
    mocks.useMonitorOverview.mockReturnValue(
      overviewResult([
        {
          serverId: 12,
          name: "prod-web-01",
          online: true,
          sampledAt: "2026-10-30T08:00:00+08:00",
          metrics: {
            CPU_USAGE: null,
            MEMORY_AVAILABLE: 0,
            LOAD_1: 1.5,
            TCP_CONNECTIONS: 0,
          },
        },
      ]),
    );

    renderPage();

    expect(screen.getByText("CPU").parentElement).toHaveTextContent("CPU—");
    expect(screen.getByText("可用内存").parentElement).toHaveTextContent("可用内存0");
    expect(screen.getByText("负载(1m)").parentElement).toHaveTextContent("负载(1m)1.5");
    expect(screen.getByText("TCP 连接").parentElement).toHaveTextContent("TCP 连接0");
  });

  it("未采样的服务器显示无数据，而不是伪造采样值", () => {
    mocks.useMonitorOverview.mockReturnValue(
      overviewResult([
        {
          serverId: 34,
          name: "prod-web-unseen",
          online: false,
          sampledAt: null,
          metrics: {},
        },
      ]),
    );

    renderPage();

    expect(screen.getByText("无数据")).toBeInTheDocument();
    expect(screen.getByText("CPU").parentElement).toHaveTextContent("CPU—");
    expect(screen.queryByText("采样于")).toBeNull();
  });
});

function renderPage() {
  return render(
    <MemoryRouter>
      <OverviewPage />
    </MemoryRouter>,
  );
}

function overviewResult(servers: ServerCard[]) {
  const data: MonitorOverview = {
    servers,
    alertCounts: { OK: 0, PENDING: 0, FIRING: 0, RESOLVED: 0 },
  };

  return { data, isPending: false, isError: false, error: null };
}

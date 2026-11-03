import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { Alert, MonitorOverview, ServerCard } from "../types";

const mocks = vi.hoisted(() => ({ useMonitorOverview: vi.fn(), useAlerts: vi.fn() }));

// ⚠️ 2026-11-03 总览页加了「最近告警」区块 ⇒ 这里必须一并桩掉 `useAlerts`。
//    漏掉它会让整页渲染直接抛错（`No "useAlerts" export is defined on the mock`），
//    而报错信息指向的是「mock 缺导出」，不是「页面改坏了」—— 很容易误判。
vi.mock("../hooks/use-monitor", () => ({
  useMonitorOverview: mocks.useMonitorOverview,
  useAlerts: mocks.useAlerts,
}));

import { OverviewPage } from "./OverviewPage";

describe("OverviewPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.useMonitorOverview.mockReturnValue(overviewResult([]));
    mocks.useAlerts.mockReturnValue(alertsResult([]));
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
  it("最近告警区渲染真实告警行（不是永远的空态）", () => {
    mocks.useAlerts.mockReturnValue(
      alertsResult([
        {
          id: 7,
          ruleId: 3,
          ruleName: "CPU 持续过高",
          severity: "CRITICAL",
          subjectKey: "server:12",
          state: "FIRING",
          consecutiveBreaches: 5,
          firstBreachAt: "2026-11-03T10:00:00+08:00",
          startedAt: "2026-11-03T10:00:00+08:00",
          resolvedAt: null,
          silencedUntil: null,
          notifiedAt: null,
          acknowledgedAt: null,
          acknowledgedBy: null,
          version: 1,
        },
      ]),
    );

    renderPage();

    expect(screen.getByText("CPU 持续过高")).toBeInTheDocument();
    expect(screen.getByText("触发中")).toBeInTheDocument();
    expect(screen.getByText("严重")).toBeInTheDocument();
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

function alertsResult(records: Alert[]) {
  return {
    data: { records, total: records.length },
    isPending: false,
    isError: false,
    error: null,
  };
}

import type { ReactNode } from "react";

import { fireEvent, render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { Degradation } from "@/lib/api-client";
import type { ContainerMetric } from "../types";
import { MONITOR_CADVISOR_UNAVAILABLE_IMPACT } from "../lib/monitor-error-messages";

import { ContainersPage } from "./ContainersPage";

const mocks = vi.hoisted(() => ({
  useContainerMetrics: vi.fn(),
  useMonitorOverview: vi.fn(),
}));

vi.mock("../hooks/use-monitor", () => ({
  useContainerMetrics: mocks.useContainerMetrics,
  useMonitorOverview: mocks.useMonitorOverview,
}));

vi.mock("@/components/ui/select", () => ({
  Select: ({
    children,
    onValueChange,
    value,
  }: {
    children: ReactNode;
    onValueChange: (value: string) => void;
    value: string;
  }) => (
    <div>
      <select
        aria-label="服务器"
        value={value}
        onChange={(event) => onValueChange(event.target.value)}
      >
        <option value="12">prod-web-01</option>
        <option value="34">prod-web-02</option>
      </select>
      {children}
    </div>
  ),
  SelectContent: ({ children }: { children: ReactNode }) => <>{children}</>,
  SelectItem: ({ children }: { children: ReactNode }) => <>{children}</>,
  SelectTrigger: ({ children }: { children: ReactNode }) => <>{children}</>,
  SelectValue: () => null,
}));

describe("ContainersPage", () => {
  beforeEach(() => {
    mocks.useMonitorOverview.mockReturnValue({
      data: { servers: [{ serverId: 12, name: "prod-web-01", online: true }] },
    });
    mocks.useContainerMetrics.mockReturnValue(containerResult([]));
  });

  it("真实空列表显示没有容器，且不显示降级提示", () => {
    render(<ContainersPage />);

    expect(screen.getByText("这台服务器上没有容器")).toBeDefined();
    expect(screen.queryByText("部分信息暂时不可用")).toBeNull();
  });

  it("cAdvisor 降级时显示独立的提示与空态文案", () => {
    const hint = "在服务器 prod-web-01 上读取 cAdvisor 失败（CONNECT_REFUSED）";
    mocks.useContainerMetrics.mockReturnValue(
      containerResult(
        [],
        [
          {
            dependency: "cadvisor",
            impact: MONITOR_CADVISOR_UNAVAILABLE_IMPACT,
            hint,
          },
        ],
      ),
    );

    render(<ContainersPage />);

    expect(screen.getByText(hint)).toBeDefined();
    expect(screen.getByText("未取得容器列表（见上方说明）")).toBeDefined();
    expect(screen.queryByText("这台服务器上没有容器")).toBeNull();
  });

  it("只显示 cAdvisor impact，不提示其它依赖的降级", () => {
    mocks.useContainerMetrics.mockReturnValue(
      containerResult(
        [],
        [{ dependency: "organization", impact: "DEPENDENCY_UNAVAILABLE", hint: "组织服务不可用" }],
      ),
    );

    render(<ContainersPage />);

    expect(screen.getByText("这台服务器上没有容器")).toBeDefined();
    expect(screen.queryByText("组织服务不可用")).toBeNull();
    expect(screen.queryByText("部分信息暂时不可用")).toBeNull();
  });

  it("标明 CPU 单核口径且不截断超过 100% 的值", () => {
    mocks.useContainerMetrics.mockReturnValue(containerResult([container({ cpuPercent: 250 })]));

    render(<ContainersPage />);

    expect(screen.getByRole("columnheader", { name: "CPU%（单核）" })).toBeDefined();
    expect(screen.getByText("250.0%")).toBeDefined();
  });

  it("速率 null 显示为不可得，真实 0 仍显示为零", () => {
    mocks.useContainerMetrics.mockReturnValue(
      containerResult([
        container({
          name: "web-unknown",
          networkRxBytesPerSecond: null,
          networkTxBytesPerSecond: 0,
        }),
      ]),
    );

    render(<ContainersPage />);

    expect(screen.getByText("↓ — · ↑ 0 B/s")).toBeDefined();
  });

  it("服务器选择变化后将新 serverId 交给容器查询 hook", () => {
    mocks.useMonitorOverview.mockReturnValue({
      data: {
        servers: [
          { serverId: 12, name: "prod-web-01", online: true },
          { serverId: 34, name: "prod-web-02", online: true },
        ],
      },
    });

    render(<ContainersPage />);
    expect(mocks.useContainerMetrics).toHaveBeenLastCalledWith(12);

    fireEvent.change(screen.getByRole("combobox", { name: "服务器" }), { target: { value: "34" } });

    expect(mocks.useContainerMetrics).toHaveBeenLastCalledWith(34);
  });
});

function container(overrides: Partial<ContainerMetric> = {}): ContainerMetric {
  return {
    containerId: "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
    name: "web-1",
    image: "nginx:1.27",
    cpuPercent: 12.5,
    memoryUsedBytes: 1024,
    memoryLimitBytes: null,
    networkRxBytesPerSecond: 0,
    networkTxBytesPerSecond: 0,
    diskReadBytesPerSecond: 0,
    diskWriteBytesPerSecond: 0,
    restartCount: 0,
    ...overrides,
  };
}

function containerResult(containers: ContainerMetric[], degradations: Degradation[] = []) {
  return {
    data: { data: { containers }, degradations, traceId: "trace-1" },
    isLoading: false,
    isFetching: false,
    isError: false,
    error: null,
    refetch: vi.fn(),
  };
}

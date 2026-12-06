import { fireEvent, render, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { PermissionContext } from "@/app/permissions/permission-context";
import { MONITOR_PERMISSIONS } from "../permissions";
import type { Probe, ProbeRunResult } from "../types";

const mocks = vi.hoisted(() => ({
  useProbes: vi.fn(),
  useSaveProbe: vi.fn(),
  useRunProbe: vi.fn(),
}));

vi.mock("../hooks/use-monitor", () => ({
  MONITOR_PAGE_SIZE: 20,
  useProbes: mocks.useProbes,
  useSaveProbe: mocks.useSaveProbe,
  useRunProbe: mocks.useRunProbe,
}));

vi.mock("@/modules/server/hooks/use-servers", () => ({
  useServers: () => ({ data: { records: [] }, isLoading: false, error: null }),
}));

import { ProbesPage } from "./ProbesPage";

describe("ProbesPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.useProbes.mockReturnValue(probesResult());
    mocks.useSaveProbe.mockReturnValue({ isPending: false, error: null, mutate: vi.fn() });
    mocks.useRunProbe.mockReturnValue({ isPending: false, error: null, mutate: vi.fn() });
  });

  it("有探测管理权限时显示新建、编辑和立即探测按钮", () => {
    renderPage([MONITOR_PERMISSIONS.VIEW, MONITOR_PERMISSIONS.PROBE_MANAGE]);

    expect(screen.getByRole("button", { name: "新建探测项" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "编辑" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "立即探测" })).toBeInTheDocument();
  });

  it("只有查看权限时不渲染新建、编辑和立即探测按钮", () => {
    renderPage([MONITOR_PERMISSIONS.VIEW]);

    expect(screen.getByRole("heading", { name: "探测项" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "新建探测项" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "编辑" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "立即探测" })).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: "记录" })).toBeInTheDocument();
  });

  it("立即探测成功时用结果条展示延迟与状态码", () => {
    mocks.useRunProbe.mockReturnValue({
      isPending: false,
      error: null,
      mutate: runMutateReturning({
        success: true,
        latencyMs: 120,
        statusCode: 200,
        failureReason: null,
      }),
    });

    renderPage([MONITOR_PERMISSIONS.VIEW, MONITOR_PERMISSIONS.PROBE_MANAGE]);
    confirmRunProbe();

    expect(screen.getByText("探测成功：120 ms · HTTP 200")).toBeInTheDocument();
  });

  it("立即探测失败（200 + success=false）是结果而不是错误", () => {
    const mutate = runMutateReturning({
      success: false,
      latencyMs: null,
      statusCode: null,
      failureReason: "CONNECT_REFUSED",
    });
    mocks.useRunProbe.mockReturnValue({ isPending: false, error: null, mutate });

    renderPage([MONITOR_PERMISSIONS.VIEW, MONITOR_PERMISSIONS.PROBE_MANAGE]);
    confirmRunProbe();

    expect(mutate).toHaveBeenCalledWith({ id: 42, confirmed: true }, expect.any(Object));
    expect(screen.getByText("探测失败：CONNECT_REFUSED")).toBeInTheDocument();
  });

  it("没有探测项时显示引导文案，不渲染空表格", () => {
    mocks.useProbes.mockReturnValue(probesResult([]));

    renderPage([MONITOR_PERMISSIONS.VIEW, MONITOR_PERMISSIONS.PROBE_MANAGE]);

    expect(screen.getByText("暂无探测项")).toBeInTheDocument();
    expect(screen.queryByRole("table")).not.toBeInTheDocument();
  });
});

function renderPage(permissionList: string[]) {
  const permissions: ReadonlySet<string> = new Set(permissionList);

  return render(
    <PermissionContext.Provider
      value={{
        permissions,
        mode: "strict",
        can: (permission) => permissions.has(permission),
      }}
    >
      <MemoryRouter>
        <ProbesPage />
      </MemoryRouter>
    </PermissionContext.Provider>,
  );
}

function confirmRunProbe() {
  fireEvent.click(screen.getByRole("button", { name: "立即探测" }));
  fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "发起探测" }));
}

/** 让 mutation 立即以给定结果回调 `onSuccess`（模拟后端 200 + success 字段）。 */
function runMutateReturning(result: ProbeRunResult) {
  return vi.fn(
    (
      _variables: { id: number; confirmed: boolean },
      options?: { onSuccess?: (value: ProbeRunResult) => void },
    ) => {
      options?.onSuccess?.(result);
    },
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

function probesResult(records: Probe[] = [probe()]) {
  return {
    data: { records, page: 1, pageSize: 20, total: records.length },
    isLoading: false,
    isError: false,
    error: null,
    refetch: vi.fn(),
  };
}

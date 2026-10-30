import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { PermissionContext } from "@/app/permissions/permission-context";
import { MONITOR_PERMISSIONS } from "../permissions";
import type { Probe } from "../types";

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

function probesResult() {
  return {
    data: { records: [probe()], page: 1, pageSize: 20, total: 1 },
    isLoading: false,
    isError: false,
    error: null,
    refetch: vi.fn(),
  };
}

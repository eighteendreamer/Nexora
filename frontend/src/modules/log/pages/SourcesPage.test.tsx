import { render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { PermissionContext } from "@/app/permissions/permission-context";
import { LOG_PERMISSIONS } from "../permissions";
import type { LogSource } from "../types";

const mocks = vi.hoisted(() => ({
  useLogSources: vi.fn(),
  useCreateLogSource: vi.fn(),
  useUpdateLogSource: vi.fn(),
  useCollectLogSource: vi.fn(),
  useServers: vi.fn(),
}));

vi.mock("../hooks/use-log", () => ({
  LOG_PAGE_SIZE: 20,
  useLogSources: mocks.useLogSources,
  useCreateLogSource: mocks.useCreateLogSource,
  useUpdateLogSource: mocks.useUpdateLogSource,
  useCollectLogSource: mocks.useCollectLogSource,
}));

vi.mock("@/modules/server/hooks/use-servers", () => ({ useServers: mocks.useServers }));

import { SourcesPage } from "./SourcesPage";

describe("SourcesPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.useLogSources.mockReturnValue(sourcesResult());
    mocks.useCreateLogSource.mockReturnValue({ isPending: false, error: null, mutate: vi.fn() });
    mocks.useUpdateLogSource.mockReturnValue({ isPending: false, error: null, mutate: vi.fn() });
    mocks.useCollectLogSource.mockReturnValue({
      isPending: false,
      error: null,
      mutateAsync: vi.fn(),
    });
    mocks.useServers.mockReturnValue({ data: { records: [] }, isError: false, error: null });
  });

  it("有 log:source:manage 时显示写按钮，且全页没有「删除」（源只停用）", () => {
    renderPage([LOG_PERMISSIONS.VIEW, LOG_PERMISSIONS.SOURCE_MANAGE]);

    expect(screen.getByRole("button", { name: "新建源" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "编辑" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "立即采集" })).toBeInTheDocument();

    // ⚠️ 用例 788：删了配置，过去的日志就永远失去「它是什么」—— 只能停用。
    expect(screen.queryByRole("button", { name: "删除" })).not.toBeInTheDocument();
    expect(screen.getByText(/源只停用、不删除/)).toBeInTheDocument();
  });

  it("只有 log:view 时不渲染新建、编辑、立即采集，列表仍可查看", () => {
    renderPage([LOG_PERMISSIONS.VIEW]);

    expect(screen.queryByRole("button", { name: "新建源" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "编辑" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "立即采集" })).not.toBeInTheDocument();

    expect(screen.getByText("app.log")).toBeInTheDocument();
    expect(screen.getByText(/已连续失败 3 次/)).toBeInTheDocument();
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
      <SourcesPage />
    </PermissionContext.Provider>,
  );
}

function source(): LogSource {
  return {
    id: 7,
    serverId: 3,
    serverName: "web-01",
    name: "app.log",
    kind: "FILE",
    unitName: null,
    logPath: "/var/log/app.log",
    containerName: null,
    intervalSeconds: 60,
    enabled: true,
    version: 1,
    cursor: {
      lastSuccessAt: null,
      consecutiveFailures: 3,
      lastFailureKind: "STORAGE_DOWN",
    },
  };
}

function sourcesResult() {
  const records = [source()];
  return {
    data: { records, page: 1, pageSize: 20, total: records.length },
    isLoading: false,
    isError: false,
    error: null,
    refetch: vi.fn(),
  };
}

import type { ReactNode } from "react";

import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { PermissionContext } from "@/app/permissions/permission-context";
import { ApiError } from "@/lib/api-client";
import { LOG_PERMISSIONS } from "../permissions";
import type { CollectResult, LogSource } from "../types";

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

/** 弹窗的失败提示已统一走 toast，断言点在 toast 而不是 DOM 文本上。 */
const toastSpies = vi.hoisted(() => ({ error: vi.fn(), success: vi.fn() }));
vi.mock("sonner", () => ({ toast: toastSpies }));

/** 表单里的「类型 / 服务器」是 Radix Select —— 换成原生 select 以便直接选值。 */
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
      disabled,
      onValueChange,
    }: {
      children: ReactNode;
      value: string;
      disabled?: boolean;
      onValueChange: (value: string) => void;
    }) => {
      const items = React.Children.toArray(children).filter(React.isValidElement);
      const trigger = items.find((child) => child.type === SelectTrigger);
      const content = items.find((child) => child.type === SelectContent);
      const triggerProps = trigger?.props as { id?: string } | undefined;
      const contentProps = content?.props as { children?: ReactNode } | undefined;

      return (
        <select
          id={triggerProps?.id}
          value={value}
          disabled={disabled}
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
  });

  it("只有 log:view 时不渲染新建、编辑、立即采集，列表仍可查看", () => {
    renderPage([LOG_PERMISSIONS.VIEW]);

    expect(screen.queryByRole("button", { name: "新建源" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "编辑" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "立即采集" })).not.toBeInTheDocument();

    expect(screen.getByText("app.log")).toBeInTheDocument();
    expect(screen.getByText(/已连续失败 3 次/)).toBeInTheDocument();
  });

  it("游标摘要三联：从未成功 / 连续失败 N 次 / 最近成功 是三句不同的话", () => {
    mocks.useLogSources.mockReturnValue(
      sourcesResult([
        source({ id: 1, name: "never.log", cursor: null }),
        source({
          id: 2,
          name: "failing.log",
          cursor: { lastSuccessAt: null, consecutiveFailures: 4, lastFailureKind: "NO_CREDENTIAL" },
        }),
        source({
          id: 3,
          name: "ok.log",
          cursor: {
            lastSuccessAt: "2026-10-30T02:00:00.000Z",
            consecutiveFailures: 0,
            lastFailureKind: null,
          },
        }),
      ]),
    );

    renderPage([LOG_PERMISSIONS.VIEW]);

    // ⚠️ 合成一句会让「源还没启动过」与「源坏了」看起来一样 —— 这是本页存在的意义之一
    expect(screen.getByText("从未成功采集")).toBeInTheDocument();
    expect(screen.getByText(/尚未成功过 · 已连续失败 4 次（未配置凭据）/)).toBeInTheDocument();
    expect(screen.getByText(/^最近成功 \d{4}-\d\d-\d\d \d\d:\d\d$/)).toBeInTheDocument();
  });

  it("「立即采集」按结果给「然后做什么」：成功一句、七种失败各一句", async () => {
    const kinds = [
      "UNREACHABLE",
      "TIMEOUT",
      "NO_CREDENTIAL",
      "BLOCKED",
      "STORAGE_DOWN",
      "SERVER_GONE",
      "READ_FAILED",
    ];
    const results: CollectResult[] = [
      { success: true, linesRead: 12, linesPushed: 12, failureKind: null, detail: null },
      ...kinds.map((kind) => ({
        success: false,
        linesRead: 0,
        linesPushed: 0,
        failureKind: kind,
        detail: null,
      })),
    ];
    const mutateAsync = vi.fn();
    for (const result of results) {
      mutateAsync.mockResolvedValueOnce(result);
    }
    mocks.useCollectLogSource.mockReturnValue({ isPending: false, error: null, mutateAsync });

    renderPage([LOG_PERMISSIONS.VIEW, LOG_PERMISSIONS.SOURCE_MANAGE]);

    // ⚠️ 只说「失败了」用户不知道去 M10 配凭据还是查 Loki —— 每种都要有「然后做什么」
    const fragments = [
      "采集成功：读到 12 行，推送 12 行",
      "到「服务器」页检查它是否在线",
      "服务器无响应或负载过高",
      "配置 SSH 凭据",
      "被安全策略拦下",
      "请运维检查 Loki 服务",
      "停用这个源",
      "到目标机上确认",
    ];

    for (const fragment of fragments) {
      fireEvent.click(screen.getByRole("button", { name: "立即采集" }));
      await waitFor(() => expect(screen.getByRole("alert").textContent).toContain(fragment));
    }

    expect(mutateAsync).toHaveBeenCalledTimes(fragments.length);
    // ⚠️ 采集是「动作」不是「高危配置」—— 不该弹二次确认
    expect(screen.queryByText("确认创建日志源？")).not.toBeInTheDocument();
  });

  it("编辑源时类型与服务器禁用", () => {
    mocks.useServers.mockReturnValue({
      data: { records: [{ id: 3, name: "web-01", onlineStatus: "ONLINE" }] },
      isError: false,
      error: null,
    });

    renderPage([LOG_PERMISSIONS.VIEW, LOG_PERMISSIONS.SOURCE_MANAGE]);
    fireEvent.click(screen.getByRole("button", { name: "编辑" }));

    // ⚠️ 禁用而不是不渲染：用户看得见「它现在是什么」，但改不了
    expect(screen.getByLabelText("类型")).toBeDisabled();
    expect(screen.getByLabelText("类型")).toHaveValue("FILE");

    // 服务器同理（游标与历史日志都绑在原服务器上）
    expect(screen.getByLabelText("服务器")).toBeDisabled();
  });

  it("表单按类型恰好显示一个配置字段，不显示另两个", () => {
    renderPage([LOG_PERMISSIONS.VIEW, LOG_PERMISSIONS.SOURCE_MANAGE]);
    fireEvent.click(screen.getByRole("button", { name: "新建源" }));

    // 默认 FILE
    expect(screen.getByLabelText("日志文件绝对路径")).toBeInTheDocument();
    expect(screen.queryByLabelText("系统单元名")).not.toBeInTheDocument();
    expect(screen.queryByLabelText("容器名")).not.toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("类型"), { target: { value: "SYSTEMD" } });
    expect(screen.getByLabelText("系统单元名")).toBeInTheDocument();
    expect(screen.queryByLabelText("日志文件绝对路径")).not.toBeInTheDocument();
    expect(screen.queryByLabelText("容器名")).not.toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("类型"), { target: { value: "DOCKER" } });
    expect(screen.getByLabelText("容器名")).toBeInTheDocument();
    expect(screen.queryByLabelText("系统单元名")).not.toBeInTheDocument();
    expect(screen.queryByLabelText("日志文件绝对路径")).not.toBeInTheDocument();
  });

  it("创建时走二次确认，提交体带 confirmed: true 且只填当前类型的那个字段", async () => {
    const mutateAsync = vi.fn().mockResolvedValue({});
    mocks.useCreateLogSource.mockReturnValue({ isPending: false, error: null, mutateAsync });
    mocks.useServers.mockReturnValue({
      data: { records: [{ id: 3, name: "web-01", onlineStatus: "ONLINE" }] },
      isError: false,
      error: null,
    });

    renderPage([LOG_PERMISSIONS.VIEW, LOG_PERMISSIONS.SOURCE_MANAGE]);
    fireEvent.click(screen.getByRole("button", { name: "新建源" }));
    fireEvent.change(screen.getByLabelText("名称（同一服务器内唯一）"), {
      target: { value: "nginx" },
    });
    fireEvent.change(screen.getByLabelText("服务器"), { target: { value: "3" } });
    fireEvent.change(screen.getByLabelText("日志文件绝对路径"), {
      target: { value: "/var/log/nginx/access.log" },
    });

    fireEvent.click(screen.getByRole("button", { name: "创建" }));
    // ⚠️ 高危操作：前端确认 + `confirmed: true`（后端 `requireConfirmed` 兜底）
    fireEvent.click(screen.getByRole("button", { name: "确认创建" }));

    await waitFor(() => expect(mutateAsync).toHaveBeenCalled());
    expect(mutateAsync).toHaveBeenCalledWith({
      serverId: 3,
      name: "nginx",
      kind: "FILE",
      unitName: null,
      logPath: "/var/log/nginx/access.log",
      containerName: null,
      intervalSeconds: 60,
      enabled: true,
      confirmed: true,
    });
  });

  it("后端返回 428 时确认框显示平台错误码（缺 confirmed 属客户端缺陷）", () => {
    mocks.useCreateLogSource.mockReturnValue({
      isPending: false,
      error: new ApiError(
        "CONFIRMATION_REQUIRED",
        "新建日志源属高危操作，需二次确认",
        "trace-428",
        428,
      ),
      mutateAsync: vi.fn(),
    });

    renderPage([LOG_PERMISSIONS.VIEW, LOG_PERMISSIONS.SOURCE_MANAGE]);
    fireEvent.click(screen.getByRole("button", { name: "新建源" }));
    fireEvent.click(screen.getByRole("button", { name: "创建" }));

    expect(toastSpies.error).toHaveBeenCalledWith(
      "新建日志源属高危操作，需二次确认（CONFIRMATION_REQUIRED）",
      expect.anything(),
    );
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

function source(overrides: Partial<LogSource> = {}): LogSource {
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
    ...overrides,
  };
}

function sourcesResult(records: LogSource[] = [source()]) {
  return {
    data: { records, page: 1, pageSize: 20, total: records.length },
    isLoading: false,
    isError: false,
    error: null,
    refetch: vi.fn(),
  };
}

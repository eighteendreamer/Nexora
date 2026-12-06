import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";
import type { ApiEnvelope, Degradation, PageResult } from "@/lib/api-client";

import { PipelinesPage } from "./PipelinesPage";

/**
 * 流水线列表页的降级接线（M14 `07-ui-pages.md` §三）。
 *
 * ## 为什么必须有页面级用例
 *
 * `ci-error-messages.test.ts` 只证明「给定 impact 能产出文案」。
 * 页面少写一行 `{runnerNameDegradation}`、或者 `cicdApi.pipelines` 从 `getEnvelope`
 * 退回 `api.get`（信封被丢、`.data.data` 读成 undefined），它都仍然全绿 ——
 * M09 / M08 / M06 / M07 各实测过一次这个形态。
 *
 * ## 这一页的「空」有四种，不能混
 *
 * | 状态 | 界面 |
 * |---|---|
 * | 列表空 + 仓库也空 | 「还没有仓库 —— 流水线要挂在仓库下。」 |
 * | 列表空 + 有仓库 | 「还没有流水线。」 |
 * | 有数据 | 正常渲染 |
 * | **M10 不可用** | 列表照常返回（200），每行执行器名称是 `#id（名称不可用）` + 顶部一条原因提示 |
 *
 * 第四种如果只靠行内后缀，用户会以为「这台机器本来就没名字」。
 *
 * ## 子组件全部 mock 掉
 *
 * 本用例验证的是**页面自己的那几行接线**。`DataTable` 桩只渲染行数，
 * 这样「信封有没有被正确解包」可以单独断言。
 */
const mocks = vi.hoisted(() => ({
  usePipelines: vi.fn(),
  useRepositoryOptions: vi.fn(),
  useRunners: vi.fn(),
  useCreatePipeline: vi.fn(),
  useUpdatePipeline: vi.fn(),
  useDeletePipeline: vi.fn(),
}));

vi.mock("../hooks/use-cicd", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../hooks/use-cicd")>();
  return { ...actual, ...mocks };
});

vi.mock("@/app/permissions/Can", () => ({
  Can: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}));

// ⚠️ `DataTable` 桩把行数渲染出来：页面若没解包信封（读成 `undefined`），这里就是 0 行。
vi.mock("@/components/data-table", () => ({
  DataTable: ({ rows }: { rows: unknown[] }) => <div>表格行数 {rows.length}</div>,
}));
vi.mock("@/components/dialog/confirm-dialog", () => ({ ConfirmDialog: () => null }));
vi.mock("@/components/code-editor/code-editor", () => ({ CodeEditor: () => null }));
vi.mock("../components/TriggersForm", () => ({ TriggersForm: () => null }));
vi.mock("../components/TriggerRunDialog", () => ({ TriggerRunDialog: () => null }));

const mutationStub = () => ({
  error: null,
  isPending: false,
  mutate: vi.fn(),
  mutateAsync: vi.fn(),
  reset: vi.fn(),
});

const envelope = (
  degradations: Degradation[],
  records: unknown[] = [],
): ApiEnvelope<PageResult<unknown>> => ({
  data: { records, page: 1, pageSize: 20, total: records.length } as PageResult<unknown>,
  degradations,
  traceId: "trace-test",
});

const degradation = (impact: string): Degradation => ({
  dependency: "server",
  impact,
  hint: "服务器模块当前不可用——执行器名称未取得（不影响流水线本身）",
});

function renderPage(): void {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <PermissionProvider permissions={[]}>
        <MemoryRouter>
          <PipelinesPage />
        </MemoryRouter>
      </PermissionProvider>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  vi.clearAllMocks();
  mocks.useRepositoryOptions.mockReturnValue({
    data: { records: [], page: 1, pageSize: 20, total: 0 },
    isLoading: false,
    isError: false,
    error: null,
    refetch: vi.fn(),
  });
  mocks.useRunners.mockReturnValue({
    data: { data: [], degradations: [], traceId: "t" },
    isLoading: false,
    isError: false,
    error: null,
    refetch: vi.fn(),
  });
  mocks.useCreatePipeline.mockReturnValue(mutationStub());
  mocks.useUpdatePipeline.mockReturnValue(mutationStub());
  mocks.useDeletePipeline.mockReturnValue(mutationStub());
});

describe("PipelinesPage 降级接线", () => {
  it("信封带 CI_RUNNER_NAME_UNAVAILABLE 时渲染原因提示（且列表照常显示）", () => {
    mocks.usePipelines.mockReturnValue({
      data: envelope([degradation("CI_RUNNER_NAME_UNAVAILABLE")], [{ id: 1 }, { id: 2 }]),
      isLoading: false,
      isError: false,
      error: null,
      refetch: vi.fn(),
    });

    renderPage();

    const notice = screen.getByRole("status");
    expect(notice.textContent).toContain("执行器名称");
    // 降级不等于「列表为空」：行必须还在。
    expect(screen.getByText("表格行数 2")).toBeTruthy();
  });

  it("没有降级时不渲染提示条（不能「有列表就提示」）", () => {
    mocks.usePipelines.mockReturnValue({
      data: envelope([], [{ id: 1 }]),
      isLoading: false,
      isError: false,
      error: null,
      refetch: vi.fn(),
    });

    renderPage();

    expect(screen.queryByRole("status")).toBeNull();
    expect(screen.getByText("表格行数 1")).toBeTruthy();
  });

  it("只认本页的 impact：别的降级（如 CI_RUNNERS_UNAVAILABLE）不在这条提示里", () => {
    mocks.usePipelines.mockReturnValue({
      data: envelope([degradation("CI_RUNNERS_UNAVAILABLE")], [{ id: 1 }]),
      isLoading: false,
      isError: false,
      error: null,
      refetch: vi.fn(),
    });

    renderPage();

    expect(screen.queryByRole("status")).toBeNull();
  });

  it("列表数据从信封的 data 解包（退回 api.get 时这里会变成 0 行）", () => {
    mocks.usePipelines.mockReturnValue({
      data: envelope([], [{ id: 1 }, { id: 2 }, { id: 3 }]),
      isLoading: false,
      isError: false,
      error: null,
      refetch: vi.fn(),
    });

    renderPage();

    expect(screen.getByText("表格行数 3")).toBeTruthy();
  });
});

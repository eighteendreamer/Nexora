import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";
import type { ApiEnvelope, Degradation, PageResult } from "@/lib/api-client";

import { TargetsPage } from "./TargetsPage";

/**
 * 部署目标页的降级接线（M15 `07-ui-pages.md` §五）。
 *
 * ## 为什么必须有页面级用例
 *
 * `deploy-error-messages.test.ts` 只证明「给定 impact 能产出文案」。
 * 页面少写一行 `{degraded}`、或者 `deployApi.targets` 从 `getEnvelope` 退回 `api.get`
 * （信封被丢、`.data.data` 读成 `undefined`），那份单测**仍然全绿** ——
 * M09 / M08 / M06 / M07 / M14 各实测过一次这个形态。
 *
 * ## 这一页的「空」有三种，不能混
 *
 * | 状态 | 界面 |
 * |---|---|
 * | 没有部署目标 | 列表空（真实为 0 条） |
 * | 有目标、M10 不可用 | 列表照常返回（200），每行 `#id（名称不可用）` + 顶部一条原因提示 |
 * | 有目标、M10 正常 | 正常渲染服务器名 |
 *
 * 第二种如果只靠行内后缀，用户会以为「这台机器本来就没名字」，
 * 进而去删目标或重建服务器 —— 顶部提示存在的意义就是拦住这个动作。
 */
const mocks = vi.hoisted(() => ({
  useTargets: vi.fn(),
  useEnvironments: vi.fn(),
  useCreateTarget: vi.fn(),
  useUpdateTarget: vi.fn(),
  useDeleteTarget: vi.fn(),
}));

vi.mock("../hooks/use-deployment", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../hooks/use-deployment")>();
  return { ...actual, ...mocks };
});

vi.mock("@/modules/server/hooks/use-servers", () => ({
  useServers: () => ({ data: { records: [] }, isLoading: false, error: null }),
}));

vi.mock("@/app/permissions/Can", () => ({
  Can: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}));

// ⚠️ `DataTable` 桩把行数渲染出来：页面若没解包信封（读成 `undefined`），这里就是 0 行。
vi.mock("@/components/data-table", () => ({
  DataTable: ({ rows }: { rows: unknown[] }) => <div>表格行数 {rows.length}</div>,
}));
vi.mock("@/components/dialog/confirm-dialog", () => ({ ConfirmDialog: () => null }));
vi.mock("@/components/form/form-dialog", () => ({ FormDialog: () => null }));
vi.mock("@/components/code-editor/code-editor", () => ({ CodeEditor: () => null }));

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

const degradation = (impact: string, hint: string | null = null): Degradation => ({
  dependency: "server",
  impact,
  hint,
});

const queryStub = (data: unknown) => ({
  data,
  isLoading: false,
  isError: false,
  error: null,
  refetch: vi.fn(),
});

function renderPage(): void {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  render(
    <QueryClientProvider client={client}>
      <PermissionProvider permissions={[]}>
        <MemoryRouter>
          <TargetsPage />
        </MemoryRouter>
      </PermissionProvider>
    </QueryClientProvider>,
  );
}

beforeEach(() => {
  vi.clearAllMocks();
  mocks.useEnvironments.mockReturnValue(queryStub([]));
  mocks.useCreateTarget.mockReturnValue(mutationStub());
  mocks.useUpdateTarget.mockReturnValue(mutationStub());
  mocks.useDeleteTarget.mockReturnValue(mutationStub());
});

describe("TargetsPage 降级接线", () => {
  it("信封带 DEPLOY_SERVER_NAME_UNAVAILABLE 时渲染原因提示（且列表照常显示）", () => {
    mocks.useTargets.mockReturnValue(
      queryStub(
        envelope(
          [degradation("DEPLOY_SERVER_NAME_UNAVAILABLE", "服务器模块当前不可用")],
          [{ id: 1 }, { id: 2 }],
        ),
      ),
    );

    renderPage();

    // `Alert` 自带 `role="alert"`；查询失败 / 写操作失败的红条已改为全局消息提示
    // （不再占页面），所以页面上只剩这一条降级提示。
    const notice = screen.getByRole("alert");
    expect(notice.textContent).toContain("服务器模块当前不可用");
    // 降级不等于「没有目标」：行必须还在。
    expect(screen.getByText("表格行数 2")).toBeTruthy();
  });

  it("没有降级时不渲染提示条（不能「有列表就提示」）", () => {
    mocks.useTargets.mockReturnValue(queryStub(envelope([], [{ id: 1 }])));

    renderPage();

    expect(screen.queryByRole("alert")).toBeNull();
    expect(screen.getByText("表格行数 1")).toBeTruthy();
  });

  it("只认本页的 impact：别的降级（如 DEPENDENCY_UNAVAILABLE）不在这条提示里", () => {
    mocks.useTargets.mockReturnValue(
      queryStub(envelope([degradation("DEPENDENCY_UNAVAILABLE", "企业模块不可用")], [{ id: 1 }])),
    );

    renderPage();

    expect(screen.queryByRole("alert")).toBeNull();
  });

  it("列表数据从信封的 data 解包（退回 api.get 时这里会变成 0 行）", () => {
    mocks.useTargets.mockReturnValue(queryStub(envelope([], [{ id: 1 }, { id: 2 }, { id: 3 }])));

    renderPage();

    expect(screen.getByText("表格行数 3")).toBeTruthy();
  });
});

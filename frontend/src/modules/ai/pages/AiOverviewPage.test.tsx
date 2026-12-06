import { render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { AiOverviewPage } from "./AiOverviewPage";

/**
 * AI 概览页的<b>平台级只读态</b>（M22 `07` §二 + `OPEN-DECISIONS.md` O-58）。
 *
 * ## 为什么这条必须在页面层测
 *
 * `TenantRolePlatformScopeTest`（后端）只证明「租户角色<b>不持有</b> `ai:platform:manage`」。
 * 它<b>证不了</b>前端把这件事说清楚了：页面完全可以把按钮藏掉、什么都不说 ——
 * 那正是本仓库反复记过的形态「不给会 403 的按钮」的**过度执行**：
 * 用户看到的是一个没有「建模型配置」的页面，会以为**这个功能不存在**，
 * 而事实是「它存在，只是由平台管理员维护」。
 *
 * ## 三种状态，别混
 *
 * | 身份 | 「建模型配置」按钮 | 说明文案 |
 * |---|---|---|
 * | 平台管理员（有 `ai:platform:manage`） | 渲染 | **不**渲染 |
 * | 租户（只有 `ai:view`） | **不**渲染 | 渲染「由平台管理员维护，此处只读」 |
 * | 任何人 | 列表照常渲染（保留查看） | — |
 */
const mocks = vi.hoisted(() => ({
  useProviders: vi.fn(),
  useAiUsage: vi.fn(),
  useAiLimits: vi.fn(),
  useInvocations: vi.fn(),
  useCreateProvider: vi.fn(),
  useUpdateProvider: vi.fn(),
  can: vi.fn(),
}));

vi.mock("../hooks/use-ai", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../hooks/use-ai")>();
  return { ...actual, ...mocks };
});

// ⚠️ 用**真实的** `Can`（不桩它）：本用例要验的正是「Can 的 fallback 有没有写」。
//    只把权限上下文换成一个可控的 can()。
vi.mock("@/app/permissions/permission-context", () => ({
  usePermission: () => ({
    permissions: new Set<string>(),
    mode: "strict" as const,
    can: mocks.can,
  }),
  PermissionContext: { Provider: ({ children }: { children: React.ReactNode }) => children },
}));

// ⚠️ `DataTable` 桩把行数渲染出来：证明「只读」不等于「什么都看不到」
vi.mock("@/components/data-table", () => ({
  DataTable: ({ rows }: { rows: unknown[] }) => <div>表格行数 {rows.length}</div>,
}));
vi.mock("@/components/form/form-dialog", () => ({ FormDialog: () => null }));

const PROVIDER = {
  id: 7,
  code: "openai-prod",
  model: "gpt-4o-mini",
  baseUrl: "https://api.example.com/v1",
  hasApiKey: true,
  enabled: true,
  timeoutSeconds: 30,
  maxOutputTokens: 1024,
  supportsJsonSchema: true,
};

beforeEach(() => {
  vi.clearAllMocks();
  mocks.useProviders.mockReturnValue({
    data: [PROVIDER],
    error: null,
    isLoading: false,
    isError: false,
  });
  mocks.useAiUsage.mockReturnValue({
    data: { todayCalls: 3, dailyCallLimit: 100, todayFailed: 0 },
    error: null,
    isLoading: false,
    isError: false,
  });
  mocks.useAiLimits.mockReturnValue({
    data: { maxContextChars: 20000 },
    error: null,
    isLoading: false,
    isError: false,
  });
  mocks.useInvocations.mockReturnValue({
    data: { records: [], total: 0, page: 1, pageSize: 20 },
    error: null,
    isLoading: false,
    isError: false,
  });
  mocks.useCreateProvider.mockReturnValue({
    error: null,
    isPending: false,
    mutate: vi.fn(),
    mutateAsync: vi.fn(),
    reset: vi.fn(),
  });
  mocks.useUpdateProvider.mockReturnValue({
    error: null,
    isPending: false,
    mutate: vi.fn(),
    mutateAsync: vi.fn(),
    reset: vi.fn(),
  });
});

function renderPage(): void {
  render(<AiOverviewPage />);
}

describe("AI 概览页的平台级只读态（O-58）", () => {
  it("平台管理员：渲染「建模型配置」，且不渲染只读说明", () => {
    mocks.can.mockImplementation((code: string) => code === "ai:platform:manage");
    renderPage();
    expect(screen.getByRole("button", { name: /建模型配置/ })).toBeTruthy();
    expect(screen.queryByText(/由平台管理员维护/)).toBeNull();
  });

  it("⚠️ 租户（只有 ai:view）：不渲染按钮，但**说清为什么**", () => {
    mocks.can.mockImplementation((code: string) => code === "ai:view");
    renderPage();
    expect(screen.queryByRole("button", { name: /建模型配置/ })).toBeNull();
    expect(screen.getByText(/由平台管理员维护，此处只读/)).toBeTruthy();
  });

  it("⚠️ 租户仍然能看到模型配置列表（只读 ≠ 空白页）", () => {
    mocks.can.mockImplementation((code: string) => code === "ai:view");
    renderPage();
    // ⚠️ 桩只渲染行数（单元格内容由真实 DataTable 负责，不是本用例的被测对象）：
    //    「行数 1」证明 providers.data 真的传到了表格 —— 只读态下列表照常可见。
    //    若哪天有人把整块 `<DataTable>` 一起塞进 `Can` 里，这里会变成「行数 0」。
    expect(screen.getByText("表格行数 1")).toBeTruthy();
    // 调用记录为空 ⇒ 第二个表格是 0 行（两个表格都在）
    expect(screen.getByText("表格行数 0")).toBeTruthy();
  });
});

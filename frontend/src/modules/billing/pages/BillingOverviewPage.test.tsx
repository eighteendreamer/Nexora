import { cleanup, render, screen } from "@testing-library/react";
import type { ReactNode } from "react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { describeNoSubscription } from "../lib/billing-display";
import { describeBillingError } from "../lib/billing-error-messages";
import { BillingOverviewPage } from "./BillingOverviewPage";

/**
 * 计费概览的**三态互斥**守卫。
 *
 * <h2>⚠️ 守的是什么</h2>
 * 「没有订阅」曾经用 `data === undefined` 判定 —— 而它在**加载中**和**加载失败**时同样成立。
 * 2026-12-17 实测：接口报错时页面**同时**渲染「加载失败」红条与「还没有订阅」空态，
 * 一句话里既说错了又说没错。现在判据收敛为 `isSuccess && data === null`，
 * 三个状态（加载中 / 失败 / 无订阅）必须**互斥**。
 *
 * 失败提示本身走全局 toast（2026-12-17 口径），因此断言点也从 DOM 挪到了 toast。
 */
const mocks = vi.hoisted(() => ({ current: vi.fn() }));
const toastSpies = vi.hoisted(() => ({ error: vi.fn(), dismiss: vi.fn() }));
vi.mock("sonner", () => ({ toast: toastSpies }));

vi.mock("../hooks/use-billing", () => ({
  useCurrentSubscription: mocks.current,
  useSubscriptionHistory: () => ({ data: { records: [] } }),
  usePlans: () => ({ data: [] }),
  useInvoices: () => ({ data: { records: [] } }),
  useUsage: () => ({ data: [] }),
  useUpdateSubscription: () => ({ mutate: vi.fn(), isPending: false }),
  useIssueInvoice: () => ({ mutate: vi.fn(), isPending: false, isSuccess: false, isError: false }),
}));

// `Can` 依赖权限上下文；本用例只关心状态分支，不需要真实权限判定
vi.mock("@/app/permissions/Can", () => ({
  Can: ({ children }: { children: ReactNode }) => children,
}));

const EMPTY_LABEL = describeNoSubscription(null).label;

beforeEach(() => mocks.current.mockReset());
afterEach(cleanup);

function renderPage() {
  return render(
    <MemoryRouter>
      <BillingOverviewPage />
    </MemoryRouter>,
  );
}

describe("计费概览的三态互斥", () => {
  it("加载失败：只报错，不得同时显示「还没有订阅」", () => {
    const failure = new Error("BOOM");
    mocks.current.mockReturnValue({
      data: undefined,
      isLoading: false,
      isSuccess: false,
      isError: true,
      error: failure,
    });
    renderPage();

    expect(screen.queryByText(EMPTY_LABEL)).not.toBeInTheDocument();
    // 失败提示只在 toast 上，不再有页面内的红条
    expect(toastSpies.error).toHaveBeenCalledWith(
      describeBillingError(failure),
      expect.objectContaining({ duration: Infinity }),
    );
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("加载中：既不报错也不显示空态", () => {
    mocks.current.mockReturnValue({
      data: undefined,
      isLoading: true,
      isSuccess: false,
      isError: false,
      error: null,
    });
    renderPage();

    expect(screen.queryByText(EMPTY_LABEL)).not.toBeInTheDocument();
    expect(toastSpies.error).not.toHaveBeenCalled();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("加载成功且没有订阅：只显示空态，不报错", () => {
    mocks.current.mockReturnValue({
      data: null,
      isLoading: false,
      isSuccess: true,
      isError: false,
      error: null,
    });
    renderPage();

    expect(screen.getByText(EMPTY_LABEL)).toBeInTheDocument();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });
});

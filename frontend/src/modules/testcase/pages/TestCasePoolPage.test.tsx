import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { TestCasePoolPage } from "./TestCasePoolPage";

/**
 * 池页的降级接线（`07-ui-pages.md` §6.3）。
 *
 * ## 为什么组件测试不够
 *
 * `TestCaseDegradationNotice.test.tsx` 只证明「给它降级，它画得出来」。
 * 但真正会丢的是**接线**：`api.get` 换成 `api.getEnvelope` 之后，
 * 页面必须从 `query.data.degradations` 取值并渲染 —— 少写一行，
 * 组件测试仍然全绿，而用户看到的降级条永远是空的。
 *
 * 因此这里 mock 掉 hook、**直接给一个带 degradations 的信封**，断言页面上真的出现提示条；
 * 同时断言「没有降级时不渲染」，避免把提示条写成常驻噪音。
 */
const mocks = vi.hoisted(() => ({
  usePoolTestCases: vi.fn(),
}));

vi.mock("../hooks/use-test-cases", () => ({
  usePoolTestCases: mocks.usePoolTestCases,
}));

vi.mock("@/app/permissions/permission-context", () => ({
  usePermission: () => ({ can: () => false }),
}));

function queryResult(envelope: unknown) {
  return { data: envelope, isPending: false, isError: false, error: null };
}

function pageEnvelope(degradations?: unknown[]) {
  return {
    data: { records: [], page: 1, pageSize: 20, total: 0 },
    degradations: degradations ?? [],
    traceId: "t",
  };
}

function renderPage() {
  return render(
    <MemoryRouter>
      <TestCasePoolPage />
    </MemoryRouter>,
  );
}

describe("TestCasePoolPage 的降级提示", () => {
  beforeEach(() => {
    mocks.usePoolTestCases.mockReturnValue(queryResult(pageEnvelope()));
  });

  it("没有降级时既显示空态、也不显示提示条", () => {
    renderPage();

    expect(screen.getByText(/没有符合条件的用例/)).toBeDefined();
    expect(screen.queryAllByRole("alert")).toHaveLength(0);
  });

  it("可见范围不可用时，空列表旁边必须有错误级提示（不能只说「没有用例」）", () => {
    mocks.usePoolTestCases.mockReturnValue(
      queryResult(
        pageEnvelope([{ dependency: "project", impact: "VISIBLE_SCOPE_UNAVAILABLE", hint: null }]),
      ),
    );

    renderPage();

    const alerts = screen.getAllByRole("alert");
    expect(alerts).toHaveLength(1);
    expect(alerts[0].textContent).toContain("可能不完整");
    // 空态仍在：降级与空态是**并列**关系，不是二选一
    expect(screen.getByText(/没有符合条件的用例/)).toBeDefined();
  });

  it("优先级标签解析失败时给中性提示，并说明显示的是原始编码", () => {
    mocks.usePoolTestCases.mockReturnValue(
      queryResult(
        pageEnvelope([{ dependency: "system", impact: "PRIORITY_LABEL_READ_FAILED", hint: null }]),
      ),
    );

    renderPage();

    const alert = screen.getByRole("alert");
    expect(alert.textContent).toContain("部分信息暂时不可用");
    expect(alert.textContent).toContain("优先级");
  });

  /**
   * 「可见项目过多」的接线（2026-10-31 补）。
   *
   * 后端在 M06 返回 `truncated = true` 时发一条 `VISIBLE_SCOPE_TRUNCATED`；
   * 这条链路此前**两端都断**：后端 `truncatedDegradation()` 零调用方、
   * 前端连常量都没有。所以这里断言的是**用户能不能看出列表被收窄了** ——
   * 页面必须说「只覆盖其中一部分项目」并指出下一步，而不是让空/短列表
   * 长得像「系统里就这些用例」。
   */
  it("可见项目被截断时，中性提示必须说清「只覆盖一部分」并给出筛选引导", () => {
    mocks.usePoolTestCases.mockReturnValue(
      queryResult(
        pageEnvelope([{ dependency: "project", impact: "VISIBLE_SCOPE_TRUNCATED", hint: null }]),
      ),
    );

    renderPage();

    const alert = screen.getByRole("alert");
    expect(alert.textContent).toContain("只覆盖其中一部分项目");
    expect(alert.textContent).toContain("「项目」筛选器");
    // 不得复述后端 hint 里那句与本模块行为不符的「与我相关」
    expect(alert.textContent).not.toContain("与我相关");
  });
});

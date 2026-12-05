import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { useAuthStore } from "@/modules/iam/auth/auth-store";

import { ProjectListPage } from "./ProjectListPage";

/**
 * 项目列表页的降级接线（`07-ui-pages.md` §5.4）。
 *
 * ## 为什么必须有页面级用例
 *
 * `api.test.ts` 只证明「`projectApi.list` 读到了 `degradations`」。
 * 页面少写一行 `<DegradationNotice />` 时它仍然全绿 —— M09 / M08 各实测过一次。
 *
 * ## 降级态与空态是**并列**关系
 *
 * M02 不可用时后端返回**空列表 + `degradations`**（不是 503）。
 * 若界面只看到空列表就渲染「还没有项目」，用户会以为**数据丢了**。
 * 因此降级提示必须**渲染在空态之上**，而不是与空态二选一 ——
 * 最后一条用例把这一点钉住。
 *
 * ## 子组件全部 mock 掉
 *
 * 本用例验证的是**页面自己的那一行接线**，不是表格 / 筛选器。
 * mock 成空壳后，失败只可能来自本页的逻辑。
 */
const mocks = vi.hoisted(() => ({
  useProjectList: vi.fn(),
  useMyProjects: vi.fn(),
}));

vi.mock("../hooks/use-projects", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../hooks/use-projects")>();
  return {
    ...actual,
    useProjectList: mocks.useProjectList,
    useMyProjects: mocks.useMyProjects,
  };
});

vi.mock("@/app/permissions/permission-context", () => ({
  usePermission: () => ({ can: () => false }),
}));
vi.mock("@/app/permissions/Can", () => ({
  Can: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}));

// 子组件空壳：表格 / 筛选器 / 空态 / 创建对话框各有自己的关注点。
// ⚠️ `DegradationNotice` **不能** mock —— 它就是被测对象。
vi.mock("../components/ProjectFilters", () => ({ ProjectFilters: () => null }));
vi.mock("../components/ProjectFormDialog", () => ({ ProjectFormDialog: () => null }));
vi.mock("../components/ProjectTable", () => ({
  // `emptyAction` 由页面作为 prop 传入（里面是 `ProjectEmptyState`），
  // 桩必须把它渲染出来，否则「降级与空态并列」这条无从断言。
  ProjectTable: ({ emptyAction }: { emptyAction?: React.ReactNode }) => (
    <div>表格占位{emptyAction}</div>
  ),
}));
vi.mock("../components/ProjectEmptyState", () => ({
  ProjectEmptyState: () => <div>空态占位</div>,
}));

function queryResult(data: unknown) {
  return {
    data,
    isLoading: false,
    isFetching: false,
    error: null,
    refetch: () => undefined,
  };
}

function pageEnvelope(degradations: unknown[] = []) {
  return { data: { records: [], page: 1, pageSize: 20, total: 0 }, degradations, traceId: "t" };
}

function renderPage(search = "") {
  return render(
    <MemoryRouter initialEntries={[`/projects${search}`]}>
      <ProjectListPage />
    </MemoryRouter>,
  );
}

describe("ProjectListPage 的降级提示", () => {
  beforeEach(() => {
    useAuthStore.setState({ tenantId: 1 });
    mocks.useProjectList.mockReturnValue(queryResult(pageEnvelope()));
    mocks.useMyProjects.mockReturnValue(queryResult({ data: [], degradations: [], traceId: "t" }));
  });

  it("平台上下文说明租户要求且不显示创建按钮", () => {
    useAuthStore.setState({ tenantId: 0 });
    renderPage();
    expect(screen.queryByRole("button", { name: "创建项目" })).not.toBeInTheDocument();
    expect(screen.getByText(/平台上下文可以查看项目，但不能创建租户项目/)).toBeInTheDocument();
  });

  it("没有降级时不渲染提示条", () => {
    renderPage();

    expect(screen.queryAllByRole("alert")).toHaveLength(0);
  });

  it("列表接口报降级时渲染提示条", () => {
    mocks.useProjectList.mockReturnValue(
      queryResult(
        pageEnvelope([
          { dependency: "organization", impact: "ORGANIZATION_NAME_UNAVAILABLE", hint: null },
        ]),
      ),
    );

    renderPage();

    const alerts = screen.getAllByRole("alert");
    expect(alerts).toHaveLength(1);
    expect(alerts[0].textContent).toContain("组织模块当前不可用");
  });

  it("★ 「我的项目」视图读的是自己的信封，不能拿列表的降级冒充", () => {
    // 列表有降级、「我的项目」没有：切到 my 视图后提示条必须消失
    mocks.useProjectList.mockReturnValue(
      queryResult(
        pageEnvelope([
          { dependency: "organization", impact: "ORGANIZATION_NAME_UNAVAILABLE", hint: null },
        ]),
      ),
    );
    mocks.useMyProjects.mockReturnValue(queryResult({ data: [], degradations: [], traceId: "t" }));

    renderPage("?scope=my");

    expect(screen.queryAllByRole("alert")).toHaveLength(0);
  });

  it("降级时提示条与空态**同时**出现（不是二选一）", () => {
    mocks.useProjectList.mockReturnValue(
      queryResult(
        pageEnvelope([
          { dependency: "organization", impact: "ORGANIZATION_READ_FAILED", hint: null },
        ]),
      ),
    );

    renderPage();

    expect(screen.getAllByRole("alert")).toHaveLength(1);
    // 空态仍然在：降级解释的是「为什么列表是空的」
    expect(screen.getByText(/空态占位/)).toBeDefined();
  });
});

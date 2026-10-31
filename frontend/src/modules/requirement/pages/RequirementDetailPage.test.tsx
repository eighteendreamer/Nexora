import { render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { RequirementDetail } from "../types";
import { RequirementDetailPage } from "./RequirementDetailPage";

/**
 * 需求详情页的降级接线（`07-ui-pages.md` §6.2）。
 *
 * ## 为什么必须有页面级用例
 *
 * `api.test.ts` 只能证明「`requirementApi.detail` 读到了 `degradations`」；
 * 页面少写一行 `<RequirementDegradationNotice />` 时它仍然全绿，
 * 用户看到的降级条永远是空的。M09 / M08 / M06 各实测过一次
 * （删掉页面接线后 api 与组件测试都不红）。
 *
 * 本模块的详情页**已经有**这一行（2026-10-31 之前就有），但**从来没有用例**——
 * 「有接线」与「接线被测住」是两件事：前者靠读代码，后者靠删一行看红。
 *
 * ## 为什么把子组件都 mock 掉
 *
 * 本用例要验证的是**页面自己的那一行接线**，不是子面板。
 * 子面板各自有 hook（评论 / 附件 / 变更记录 / 子需求），把它们一起挂起来会让
 * 这个用例依赖十几个无关模块。
 *
 * ⚠️ `RequirementDegradationNotice` **不能** mock —— 它就是被测对象。
 */
const mocks = vi.hoisted(() => ({
  useRequirementDetail: vi.fn(),
  useRequirementComments: vi.fn(),
  useRequirementAttachments: vi.fn(),
  useRequirementChangeLogs: vi.fn(),
  useRequirementTree: vi.fn(),
}));

vi.mock("../hooks/use-requirement", () => ({ useRequirementDetail: mocks.useRequirementDetail }));
vi.mock("../hooks/use-requirement-comments", () => ({
  useRequirementComments: mocks.useRequirementComments,
}));
vi.mock("../hooks/use-requirement-attachments", () => ({
  useRequirementAttachments: mocks.useRequirementAttachments,
}));
vi.mock("../hooks/use-requirement-change-logs", () => ({
  useRequirementChangeLogs: mocks.useRequirementChangeLogs,
}));
vi.mock("../hooks/use-requirement-tree", () => ({ useRequirementTree: mocks.useRequirementTree }));

vi.mock("@/app/permissions/permission-context", () => ({
  // ⚠️ 不能写成 `can: () => false`：详情页在缺权限时会额外渲染
  //    「你没有查看需求的权限」的 Alert，于是所有条数断言都会 off-by-one
  //    （M08 第一百五十轮踩过）。
  usePermission: () => ({ can: (permission: string) => permission === "requirement:view" }),
}));
vi.mock("@/app/permissions/Can", () => ({
  Can: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}));

// 子面板与对话框：全部空壳（理由见文件头）
vi.mock("../components/RequirementActionBar", () => ({ RequirementActionBar: () => null }));
vi.mock("../components/RequirementAttachmentList", () => ({
  RequirementAttachmentList: () => null,
}));
vi.mock("../components/RequirementChangeLogList", () => ({ RequirementChangeLogList: () => null }));
vi.mock("../components/RequirementChildrenPanel", () => ({ RequirementChildrenPanel: () => null }));
vi.mock("../components/RequirementCommentList", () => ({ RequirementCommentList: () => null }));
vi.mock("../components/RequirementCustomFieldPanel", () => ({
  RequirementCustomFieldPanel: () => null,
}));
vi.mock("../components/RequirementFormDialog", () => ({ RequirementFormDialog: () => null }));
vi.mock("../components/RequirementMoveDialog", () => ({ RequirementMoveDialog: () => null }));
vi.mock("@/components/ui/tabs", () => ({
  Tabs: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
  TabsList: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
  TabsTrigger: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
  TabsContent: () => null,
}));

/** 详情响应的最小完整形状（字段与 `RequirementDetail` 一一对应）。 */
function requirementDetail(overrides: Partial<RequirementDetail> = {}): RequirementDetail {
  return {
    id: 12,
    code: "REQ-12",
    title: "支持多因素认证",
    description: null,
    status: "DRAFT",
    requirementType: "FEATURE",
    priority: "P1",
    priorityLabel: "高",
    projectId: 7,
    projectName: "Nexora",
    parentId: null,
    path: null,
    depth: 0,
    ownerEmployeeId: 88,
    ownerName: "张三",
    dueDate: null,
    createdBy: "u-1",
    createdByEmployeeId: 88,
    createdByName: "张三",
    submittedAt: null,
    approvedAt: null,
    rejectReason: null,
    completedAt: null,
    cancelledAt: null,
    cancelledReason: null,
    customFields: {},
    customFieldDefinitions: [],
    allowedActions: [],
    myRole: "MEMBER",
    asGovernor: false,
    canReview: false,
    version: 1,
    createdAt: "2026-10-01T00:00:00Z",
    updatedAt: "2026-10-01T00:00:00Z",
    ...overrides,
  };
}

function queryResult(data: unknown) {
  return {
    data,
    isPending: false,
    isError: false,
    error: null,
    refetch: () => undefined,
  };
}

function envelope(degradations: unknown[] = [], overrides: Partial<RequirementDetail> = {}) {
  return { data: requirementDetail(overrides), degradations, traceId: "t" };
}

/** 子资源 hook 的空壳返回值（页面只读 `.data?.total` 之类的计数）。 */
function emptyList() {
  return queryResult({ data: { records: [], page: 1, pageSize: 20, total: 0 }, degradations: [] });
}

function renderPage() {
  return render(
    <MemoryRouter initialEntries={["/requirements/12"]}>
      <Routes>
        <Route path="/requirements/:id" element={<RequirementDetailPage />} />
      </Routes>
    </MemoryRouter>,
  );
}

describe("RequirementDetailPage 的降级提示", () => {
  beforeEach(() => {
    mocks.useRequirementDetail.mockReturnValue(queryResult(envelope()));
    mocks.useRequirementComments.mockReturnValue(emptyList());
    mocks.useRequirementAttachments.mockReturnValue(queryResult({ data: [], degradations: [] }));
    mocks.useRequirementChangeLogs.mockReturnValue(emptyList());
    mocks.useRequirementTree.mockReturnValue(
      queryResult({ data: { items: [] }, degradations: [] }),
    );
  });

  it("没有降级时不渲染提示条", () => {
    renderPage();

    expect(screen.getByText("支持多因素认证")).toBeDefined();
    expect(screen.queryAllByRole("alert")).toHaveLength(0);
  });

  it("可见范围不可用时给出错误级提示（不是「没有需求」）", () => {
    mocks.useRequirementDetail.mockReturnValue(
      queryResult(
        envelope([{ dependency: "project", impact: "VISIBLE_SCOPE_UNAVAILABLE", hint: null }]),
      ),
    );

    renderPage();

    const alerts = screen.getAllByRole("alert");
    expect(alerts).toHaveLength(1);
    expect(alerts[0].textContent).toContain("可能不完整");
    // 降级不是错误：详情本身仍然渲染
    expect(screen.getByText("支持多因素认证")).toBeDefined();
  });

  it("字段退化走中性提示，并点明是哪一列退了", () => {
    mocks.useRequirementDetail.mockReturnValue(
      queryResult(
        envelope([{ dependency: "organization", impact: "EMPLOYEE_READ_FAILED", hint: null }]),
      ),
    );

    renderPage();

    const alert = screen.getByRole("alert");
    expect(alert.textContent).toContain("部分信息暂时不可用");
    expect(alert.textContent).toContain("姓名无法解析");
  });
});

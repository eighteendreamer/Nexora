import { render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { TaskDetail } from "../types";
import { TaskDetailPage } from "./TaskDetailPage";

/**
 * 详情页的降级接线（`07-ui-pages.md` §6.3）。
 *
 * ## 为什么必须有页面级用例
 *
 * `api.test.ts` 只能证明「`taskApi.detail` 读到了 `degradations`」，
 * 而真正会丢的是**接线**：页面少写一行 `<TaskDegradationNotice />`，
 * api 测试仍然全绿，用户看到的降级条永远是空的。
 * 这与 M09 第一百四十九轮踩的是同一个坑（组件/api 各自绿、合起来是断的）。
 *
 * ## 为什么把子组件都 mock 掉
 *
 * 本用例要验证的是**页面自己的那一行接线**，不是子面板。
 * 子面板各自有 hook（评论 / 附件 / 工时 / 历史…），把它们一起挂起来会让
 * 这个用例依赖十几个无关模块；mock 成空壳后，失败只可能来自本页的逻辑。
 *
 * ⚠️ `TaskDegradationNotice` **不能** mock —— 它就是被测对象。
 */
const mocks = vi.hoisted(() => ({
  useTaskDetail: vi.fn(),
  useTaskPriorities: vi.fn(),
  useCurrentEmployeeId: vi.fn(),
  useProjectDetail: vi.fn(),
  useCycleList: vi.fn(),
}));

vi.mock("../hooks/use-task", () => ({ useTaskDetail: mocks.useTaskDetail }));
vi.mock("../hooks/use-task-priorities", () => ({
  useTaskPriorities: mocks.useTaskPriorities,
}));
vi.mock("../hooks/use-current-employee", () => ({
  useCurrentEmployeeId: mocks.useCurrentEmployeeId,
}));
vi.mock("@/modules/project/hooks/use-project", () => ({
  useProjectDetail: mocks.useProjectDetail,
}));
vi.mock("@/modules/project/hooks/use-project-cycles", () => ({
  useCycleList: mocks.useCycleList,
}));
/**
 * ⚠️ `can` 必须对 `task:view` 返回 `true`。
 *
 * 详情页在**无查看权限**时会渲染一条 `variant="destructive"` 的
 * 「你没有查看任务的权限」`<Alert>`（`TaskDetailPage.tsx` 末尾）。
 * 若这里写成 `can: () => false`，那条提示会恒定存在，于是本文件所有
 * `getAllByRole("alert")` 的条数断言全部 off-by-one（本轮实测：
 * 三条用例齐红，而报错信息指向的是 `length` 而不是缺接线，很容易误判成
 * 「降级条没接上」）。无权限态由页面自己的用例覆盖，不该混进这里。
 */
vi.mock("@/app/permissions/permission-context", () => ({
  usePermission: () => ({ can: (permission: string) => permission === "task:view" }),
}));
vi.mock("@/app/permissions/Can", () => ({
  Can: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}));

// 子面板与对话框：全部空壳（理由见文件头）
vi.mock("../components/TaskActionButtons", () => ({ TaskActionButtons: () => null }));
vi.mock("../components/TaskAssignDialog", () => ({ TaskAssignDialog: () => null }));
vi.mock("../components/TaskAttachmentList", () => ({ TaskAttachmentList: () => null }));
vi.mock("../components/TaskChangeLogList", () => ({ TaskChangeLogList: () => null }));
vi.mock("../components/TaskChildrenPanel", () => ({ TaskChildrenPanel: () => null }));
vi.mock("../components/TaskCommentList", () => ({ TaskCommentList: () => null }));
vi.mock("../components/TaskCustomFieldPanel", () => ({ TaskCustomFieldPanel: () => null }));
vi.mock("../components/TaskFormDialog", () => ({ TaskFormDialog: () => null }));
vi.mock("../components/TaskLinkPanel", () => ({ TaskLinkPanel: () => null }));
vi.mock("../components/TaskMoveDialog", () => ({ TaskMoveDialog: () => null }));
vi.mock("../components/TaskTypeChangeDialog", () => ({ TaskTypeChangeDialog: () => null }));
vi.mock("../components/TaskWorkLogPanel", () => ({ TaskWorkLogPanel: () => null }));
vi.mock("@/components/ui/tabs", () => ({
  Tabs: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
  TabsList: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
  TabsTrigger: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
  TabsContent: () => null,
}));

/** 详情响应的最小完整形状（字段与 `TaskDetail` 一一对应）。 */
function taskDetail(overrides: Partial<TaskDetail> = {}): TaskDetail {
  return {
    id: 5,
    tenantId: 1,
    projectId: 7,
    code: "T-5",
    title: "登录失败",
    description: null,
    taskType: "TASK",
    status: "TODO",
    priority: "P1",
    parentId: null,
    path: null,
    depth: 0,
    assigneeEmployeeId: null,
    reporterEmployeeId: null,
    cycleId: null,
    dueDate: null,
    estimatedHours: null,
    actualHours: null,
    completedAt: null,
    cancelledAt: null,
    cancelledReason: null,
    reopenedAt: null,
    reopenReason: null,
    verifiedAt: null,
    verifiedByEmployeeId: null,
    version: 1,
    createdAt: "2026-10-01T00:00:00Z",
    createdBy: "alice",
    updatedAt: "2026-10-01T00:00:00Z",
    updatedBy: "alice",
    allowedActions: [],
    governor: false,
    myRole: null,
    projectWritable: true,
    assigneeActive: true,
    labels: [],
    requirements: [],
    childCount: 0,
    commentCount: 0,
    attachmentCount: 0,
    ...overrides,
  };
}

function queryResult(envelope: unknown) {
  return {
    data: envelope,
    isPending: false,
    isError: false,
    error: null,
    refetch: () => undefined,
  };
}

function envelope(degradations: unknown[] = [], overrides: Partial<TaskDetail> = {}) {
  return { data: taskDetail(overrides), degradations, traceId: "t" };
}

function renderPage() {
  return render(
    <MemoryRouter initialEntries={["/tasks/5"]}>
      <Routes>
        <Route path="/tasks/:taskId" element={<TaskDetailPage />} />
      </Routes>
    </MemoryRouter>,
  );
}

describe("TaskDetailPage 的降级提示", () => {
  beforeEach(() => {
    mocks.useTaskPriorities.mockReturnValue({
      labelOf: (code: string) => code,
      unavailable: false,
    });
    mocks.useCurrentEmployeeId.mockReturnValue({ data: null });
    mocks.useProjectDetail.mockReturnValue({ data: undefined });
    mocks.useCycleList.mockReturnValue({ data: undefined });
    mocks.useTaskDetail.mockReturnValue(queryResult(envelope()));
  });

  it("没有降级时不渲染提示条", () => {
    renderPage();

    expect(screen.getByText("登录失败")).toBeDefined();
    expect(screen.queryAllByRole("alert")).toHaveLength(0);
  });

  it("项目读取失败时提示「项目服务暂时不可用」并说明列表可能不完整", () => {
    mocks.useTaskDetail.mockReturnValue(
      queryResult(
        envelope([{ dependency: "project", impact: "DEPENDENCY_UNAVAILABLE", hint: null }]),
      ),
    );

    renderPage();

    const alerts = screen.getAllByRole("alert");
    expect(alerts).toHaveLength(1);
    expect(alerts[0].textContent).toContain("项目服务暂时不可用");
    // 详情本身仍然渲染：降级不是错误，页面不该整块消失
    expect(screen.getByText("登录失败")).toBeDefined();
  });

  it("组织模块不可用时给中性提示（姓名退回标识）", () => {
    mocks.useTaskDetail.mockReturnValue(
      queryResult(
        envelope([{ dependency: "organization", impact: "EMPLOYEE_READ_FAILED", hint: null }]),
      ),
    );

    renderPage();

    const alert = screen.getByRole("alert");
    expect(alert.textContent).toContain("部分信息暂时不可用");
    expect(alert.textContent).toContain("姓名");
  });

  it("解析项目名称与成员姓名后优先展示真实名称", () => {
    mocks.useTaskDetail.mockReturnValue(
      queryResult(
        envelope([], {
          projectId: 7,
          assigneeEmployeeId: 101,
          reporterEmployeeId: 102,
        }),
      ),
    );
    mocks.useProjectDetail.mockReturnValue({
      data: {
        data: {
          id: 7,
          code: "NX-CORE",
          name: "核心研发平台",
          members: [
            { employeeId: 101, employeeName: "张三" },
            { employeeId: 102, employeeName: "李四" },
          ],
        },
        degradations: [],
        traceId: "t",
      },
    });

    renderPage();

    expect(screen.getByText("NX-CORE · 核心研发平台")).toBeDefined();
    expect(screen.getByText(/负责人：张三/)).toBeDefined();
    expect(screen.getByText(/报告人：李四/)).toBeDefined();
  });
});

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, render, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";
import { REQUIREMENT_PERMISSIONS } from "@/modules/requirement/permissions";
import { taskApi } from "@/modules/task/api";
import { TASK_PERMISSIONS } from "@/modules/task/permissions";

import { ProjectOverviewPage } from "./ProjectOverviewPage";

vi.mock("../project-context", () => ({
  useProjectContext: () => ({
    project: {
      id: 7,
      code: "PRJ",
      name: "核心平台",
      description: null,
      organizationId: 3,
      organizationName: "企业",
      leadEmployeeId: null,
      leadEmployeeName: null,
      startDate: null,
      targetDate: null,
      archivedAt: null,
      createdAt: "2026-12-01T00:00:00Z",
      updatedAt: "2026-12-01T00:00:00Z",
      members: [],
      customFields: [],
      docLinks: [],
    },
    myRole: "OWNER",
    governor: false,
    archived: false,
  }),
}));
vi.mock("../hooks/use-project-statistics", () => ({
  useProjectStatistics: () => ({ isLoading: true, error: null }),
}));
vi.mock("../components/ProjectDocLinkList", () => ({ ProjectDocLinkList: () => null }));
vi.mock("@/modules/requirement/api", () => ({
  requirementApi: { list: async () => ({ data: { total: 17 } }) },
}));
vi.mock("@/modules/task/api", () => ({
  taskApi: {
    projectOverview: vi.fn(),
    projectIssues: vi.fn().mockResolvedValue({ total: 2 }),
  },
}));

function page(client: QueryClient, taskAccess: boolean) {
  const permissions: string[] = [REQUIREMENT_PERMISSIONS.VIEW];
  if (taskAccess) permissions.push(TASK_PERMISSIONS.VIEW);
  return (
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <PermissionProvider permissions={permissions}>
          <ProjectOverviewPage />
        </PermissionProvider>
      </MemoryRouter>
    </QueryClientProvider>
  );
}

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

describe("项目概览任务统计", () => {
  it("仅有需求权限时不请求任务概览和缺陷", async () => {
    render(page(new QueryClient(), false));
    expect(await screen.findByText("17")).toBeInTheDocument();
    expect(taskApi.projectOverview).not.toHaveBeenCalled();
    expect(taskApi.projectIssues).not.toHaveBeenCalled();
    expect(screen.queryByText("任务总数")).not.toBeInTheDocument();
  });

  it("展示服务端完成率、逾期与负责人分组，撤权立即隐藏缓存", async () => {
    vi.mocked(taskApi.projectOverview).mockResolvedValue({
      total: 120,
      completed: 30,
      completionRate: 0.25,
      overdue: 3,
      assignees: [
        { employeeId: 8, name: "张三", total: 110, completed: 29, overdue: 2 },
        { employeeId: null, name: "未分配", total: 10, completed: 1, overdue: 1 },
      ],
    });
    const client = new QueryClient();
    const view = render(page(client, true));
    expect(await screen.findByText(/完成率：25% · 逾期任务：3/)).toBeInTheDocument();
    expect(taskApi.projectOverview).toHaveBeenCalledWith(7);
    const card = screen.getByRole("link", { name: /任务总数/ });
    expect(card).toHaveTextContent("120");
    expect(card).toHaveTextContent("已完成 30");
    const row = screen.getByRole("row", { name: /张三/ });
    expect(
      within(row)
        .getAllByRole("cell")
        .map((cell) => cell.textContent),
    ).toEqual(["张三", "110", "29", "2"]);
    expect(screen.getByText("未分配")).toBeInTheDocument();
    view.rerender(page(client, false));
    expect(screen.queryByText("张三")).not.toBeInTheDocument();
    expect(screen.queryByText(/逾期任务/)).not.toBeInTheDocument();
    expect(taskApi.projectOverview).toHaveBeenCalledTimes(1);
  });
});

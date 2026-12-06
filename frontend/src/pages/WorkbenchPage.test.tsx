import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";
import { auditApi } from "@/modules/audit/api";
import { monitorApi } from "@/modules/monitor/api";
import { organizationApi } from "@/modules/organization/api";
import { projectApi } from "@/modules/project/api";
import { requirementApi } from "@/modules/requirement/api";
import { serverApi } from "@/modules/server/api";
import { taskApi } from "@/modules/task/api";

import { WorkbenchPage } from "./WorkbenchPage";

vi.mock("@/modules/project/api", () => ({ projectApi: { list: vi.fn() } }));
vi.mock("@/modules/requirement/api", () => ({ requirementApi: { list: vi.fn() } }));
vi.mock("@/modules/task/api", () => ({ taskApi: { list: vi.fn() } }));
vi.mock("@/modules/server/api", () => ({ serverApi: { list: vi.fn() } }));
vi.mock("@/modules/monitor/api", () => ({ monitorApi: { overview: vi.fn() } }));
vi.mock("@/modules/audit/api", () => ({ auditApi: { logs: vi.fn() } }));
vi.mock("@/modules/organization/api", () => ({ organizationApi: { myEmployee: vi.fn() } }));

function renderWorkbench(permissions: string[]) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={qc}>
      <PermissionProvider permissions={permissions}>
        <MemoryRouter>
          <WorkbenchPage />
        </MemoryRouter>
      </PermissionProvider>
    </QueryClientProvider>,
  );
}

describe("WorkbenchPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("按权限聚合渲染我的待办、活跃项目、告警与最近动态", async () => {
    vi.mocked(organizationApi.myEmployee).mockResolvedValue({ id: 7 } as never);
    vi.mocked(projectApi.list).mockResolvedValue({
      data: {
        records: [{ id: 1, code: "PRJ-1", name: "核心平台", organizationName: "研发中心" }],
        total: 1,
        page: 1,
        pageSize: 5,
      },
      degradations: [],
    } as never);
    vi.mocked(requirementApi.list).mockResolvedValue({
      data: { records: [], total: 0, page: 1, pageSize: 5 },
      degradations: [],
    } as never);
    vi.mocked(taskApi.list).mockResolvedValue({
      data: {
        records: [{ id: 11, code: "TSK-01", title: "修复登录态", status: "IN_PROGRESS" }],
        total: 1,
        page: 1,
        pageSize: 6,
      },
      degradations: [],
    } as never);
    vi.mocked(serverApi.list).mockResolvedValue({
      records: [],
      total: 3,
      page: 1,
      pageSize: 1,
    } as never);
    vi.mocked(monitorApi.overview).mockResolvedValue({
      servers: [],
      alertCounts: { OK: 2, PENDING: 0, FIRING: 2, RESOLVED: 0 },
    } as never);
    vi.mocked(auditApi.logs).mockResolvedValue({
      records: [
        {
          id: 99,
          action: "project.create",
          resourceType: "project",
          resourceId: "1",
          result: "SUCCEEDED",
        },
      ],
      total: 1,
      page: 1,
      pageSize: 6,
    } as never);

    renderWorkbench([
      "project:view",
      "requirement:view",
      "task:view",
      "server:view",
      "monitor:view",
      "audit:log:view",
    ]);

    expect(await screen.findByText("我的待办")).toBeTruthy();
    expect(await screen.findByText("修复登录态")).toBeTruthy();
    expect(await screen.findByText("核心平台")).toBeTruthy();
    expect(await screen.findByText("project.create")).toBeTruthy();
    expect(taskApi.list).toHaveBeenCalledWith(expect.objectContaining({ assigneeEmployeeId: 7 }));
  });

  it("无权限时不触发对应模块查询", () => {
    renderWorkbench([]);
    expect(projectApi.list).not.toHaveBeenCalled();
    expect(taskApi.list).not.toHaveBeenCalled();
    expect(monitorApi.overview).not.toHaveBeenCalled();
    expect(auditApi.logs).not.toHaveBeenCalled();
  });
});

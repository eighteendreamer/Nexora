import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";
import { taskApi } from "@/modules/task/api";

import { testCaseApi } from "../api";
import { TestRunDetailPage } from "./TestRunDetailPage";

vi.mock("../api", () => ({
  testCaseApi: {
    getTestRun: vi.fn(),
    recordTestRunItem: vi.fn(),
    completeTestRun: vi.fn(),
  },
}));

vi.mock("@/modules/task/api", () => ({
  taskApi: {
    create: vi.fn(),
  },
}));

function renderPage(permissions: string[]) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={qc}>
      <PermissionProvider permissions={permissions}>
        <MemoryRouter initialEntries={["/test-runs/50"]}>
          <Routes>
            <Route path="/test-runs/:runId" element={<TestRunDetailPage />} />
          </Routes>
        </MemoryRouter>
      </PermissionProvider>
    </QueryClientProvider>,
  );
}

describe("TestRunDetailPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("失败用例支持一键提 Bug 并自动回写关联缺陷 ID", async () => {
    vi.mocked(testCaseApi.getTestRun).mockResolvedValue({
      id: 50,
      projectId: 10,
      testProjectId: 20,
      name: "v1.0 回归测试",
      status: "IN_PROGRESS",
      environment: "STAGING",
      totalCount: 1,
      passedCount: 0,
      failedCount: 1,
      blockedCount: 0,
      skippedCount: 0,
      pendingCount: 0,
      createdBy: "1",
      createdAt: "2026-12-06T10:00:00Z",
      completedAt: null,
      version: 0,
      items: [
        {
          id: 501,
          testRunId: 50,
          testCaseId: 100,
          caseCode: "TC000001",
          caseTitle: "登录异常校验",
          result: "FAILED",
          actualResult: "接口返回 500",
          defectTaskId: null,
          executedBy: "1",
          executedAt: "2026-12-06T10:05:00Z",
          updatedAt: "2026-12-06T10:05:00Z",
        },
      ],
    });
    vi.mocked(taskApi.create).mockResolvedValue({ id: 888 } as never);
    vi.mocked(testCaseApi.recordTestRunItem).mockResolvedValue({
      id: 501,
      testRunId: 50,
      testCaseId: 100,
      caseCode: "TC000001",
      caseTitle: "登录异常校验",
      result: "FAILED",
      actualResult: "接口返回 500",
      defectTaskId: 888,
      executedBy: "1",
      executedAt: "2026-12-06T10:05:00Z",
      updatedAt: "2026-12-06T10:06:00Z",
    });

    renderPage(["testcase:view", "testcase:status:change", "task:create"]);

    const button = await screen.findByRole("button", { name: "一键提 Bug" });
    fireEvent.click(button);

    await waitFor(() => {
      expect(taskApi.create).toHaveBeenCalledWith(
        expect.objectContaining({
          projectId: 10,
          taskType: "BUG",
          title: "[测试失败] TC000001 登录异常校验",
          environment: "STAGING",
          severity: "MAJOR",
        }),
      );
      expect(testCaseApi.recordTestRunItem).toHaveBeenCalledWith(50, 501, { defectTaskId: 888 });
    });
  });
});

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import type { ReactNode } from "react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";
import { PROJECT_PERMISSIONS } from "../permissions";
import type { ProjectCycle } from "../types";

import { ProjectCyclePage } from "./ProjectCyclePage";

const mocks = vi.hoisted(() => ({
  cycles: vi.fn(),
  closeMutateAsync: vi.fn(),
  projectTasks: vi.fn(),
  taskDetail: vi.fn(),
  taskUpdate: vi.fn(),
}));

/**
 * 关闭迭代的结果提示已统一走 toast（2026-12-17 口径），
 * 断言点因此从「页面上的提示条」挪到 `toast.success`。
 */
const toastSpies = vi.hoisted(() => ({ error: vi.fn(), success: vi.fn(), dismiss: vi.fn() }));
vi.mock("sonner", () => ({ toast: toastSpies }));

vi.mock("../project-context", () => ({
  useProjectContext: () => ({
    project: { id: 10, code: "PRJ01", name: "核心平台", status: "ACTIVE" },
    myRole: "OWNER",
    governor: false,
    archived: false,
  }),
}));

vi.mock("../hooks/use-project-cycles", () => ({
  useCycleList: mocks.cycles,
  useCreateCycle: () => ({ isPending: false, error: null, mutate: vi.fn(), reset: vi.fn() }),
  useUpdateCycle: () => ({ isPending: false, error: null, mutate: vi.fn(), reset: vi.fn() }),
  useActivateCycle: () => ({ isPending: false, error: null, mutate: vi.fn() }),
  useCloseCycle: () => ({
    isPending: false,
    error: null,
    reset: vi.fn(),
    mutateAsync: mocks.closeMutateAsync,
  }),
  useDeleteCycle: () => ({ isPending: false, error: null, mutate: vi.fn() }),
}));

vi.mock("@/modules/task/api", () => ({
  taskApi: {
    projectTasks: mocks.projectTasks,
    detail: mocks.taskDetail,
    update: mocks.taskUpdate,
  },
}));

vi.mock("@/components/ui/select", async () => {
  const React = await vi.importActual<typeof import("react")>("react");
  type SelectCtx = { value: string; onValueChange: (value: string) => void };
  const Ctx = React.createContext<SelectCtx | null>(null);
  return {
    Select: ({
      children,
      value,
      onValueChange,
    }: {
      children: ReactNode;
      value: string;
      onValueChange: (value: string) => void;
    }) => <Ctx.Provider value={{ value, onValueChange }}>{children}</Ctx.Provider>,
    SelectTrigger: ({ id }: { id?: string }) => {
      const ctx = React.useContext(Ctx)!;
      return (
        <select
          id={id}
          aria-label="未完成任务处置方式"
          value={ctx.value}
          onChange={(e) => ctx.onValueChange(e.target.value)}
        >
          <option value="keep">保留在当前迭代（不移动）</option>
          <option value="backlog">移回待办池（清空所属迭代）</option>
          <option value="cycle:2">顺延至计划迭代：Sprint 2</option>
        </select>
      );
    },
    SelectContent: () => null,
    SelectItem: () => null,
    SelectValue: () => null,
  };
});

const activeCycle: ProjectCycle = {
  id: 1,
  projectId: 10,
  name: "Sprint 1",
  goal: "完成主流程",
  startDate: "2026-12-01",
  endDate: "2026-12-14",
  status: "ACTIVE",
  closedAt: null,
  createdAt: "2026-12-01T00:00:00Z",
  updatedAt: "2026-12-01T00:00:00Z",
};

const plannedCycle: ProjectCycle = {
  ...activeCycle,
  id: 2,
  name: "Sprint 2",
  status: "PLANNED",
  startDate: "2026-12-15",
  endDate: "2026-12-28",
};

describe("ProjectCyclePage 关闭迭代顺延未完成任务", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.cycles.mockReturnValue({
      data: [activeCycle, plannedCycle],
      isLoading: false,
      error: null,
      refetch: vi.fn(),
    });
    mocks.projectTasks.mockResolvedValue({
      records: [
        { id: 101, code: "TASK000101", title: "未完成任务A", status: "IN_PROGRESS" },
        { id: 102, code: "TASK000102", title: "已完成任务B", status: "DONE" },
      ],
      total: 2,
    });
    mocks.taskDetail.mockResolvedValue({ data: { id: 101, version: 3 } });
    mocks.taskUpdate.mockResolvedValue({});
    mocks.closeMutateAsync.mockResolvedValue({ unfinishedHint: null });
  });

  afterEach(cleanup);

  it("关闭迭代前检测到未完成任务并支持顺延至计划迭代", async () => {
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(
      <QueryClientProvider client={queryClient}>
        <PermissionProvider
          permissions={[PROJECT_PERMISSIONS.CYCLE_MANAGE, "task:view", "task:update"]}
        >
          <ProjectCyclePage />
        </PermissionProvider>
      </QueryClientProvider>,
    );

    fireEvent.click(screen.getByRole("button", { name: "关闭" }));

    await waitFor(() => expect(screen.getByText(/检测到 1 个未完成任务/)).toBeInTheDocument());
    expect(screen.getByText(/TASK000101/)).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText("未完成任务处置方式"), {
      target: { value: "cycle:2" },
    });
    fireEvent.click(screen.getByRole("button", { name: "确认关闭" }));

    await waitFor(() => expect(mocks.closeMutateAsync).toHaveBeenCalledWith(1));
    expect(mocks.taskDetail).toHaveBeenCalledWith(101);
    expect(mocks.taskUpdate).toHaveBeenCalledWith(101, { version: 3, cycleId: 2 });
    // 「关闭后把几个任务挪到哪儿」必须在提示里说清（原来在页面上的那条信息条）
    await waitFor(() =>
      expect(toastSpies.success).toHaveBeenCalledWith(
        expect.stringContaining("并将 1 个未完成任务移至「Sprint 2」"),
      ),
    );
  });
});

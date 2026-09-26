import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import type { ProjectListItem } from "@/modules/project/types";

import { useVisibleProjects } from "../hooks/use-visible-projects";

import { RequirementFormDialog } from "./RequirementFormDialog";

/**
 * `RequirementFormDialog` 的「角色不足」提示**不得对治理者误报**
 * （缺陷 O-25 遗留，2026-09-26 修复）。
 *
 * ## 缺陷形状
 *
 * 该对话框用**可见项目列表**的 `ProjectListItem.myRole` 判断
 * 「选中的项目里我是不是成员」，不是成员时显示红字「后端会拒绝创建」。
 * 但数据范围为 `ALL` 的**治理者**（决策 D78）在后端等同 `OWNER`、**会被放行**，
 * 而它在列表项里的 `myRole` 仍是 `null` → **提示误报**。
 *
 * 它不是门禁（只提示、不禁用提交按钮），但会**劝退一个本可成功的操作**。
 *
 * ## 为什么这条守门要打在「渲染结果」上，而不是 helper 上
 *
 * `roleAtLeastOrGovernor` 本身早已有测试（`project/api.test.ts`，含逐项比对防放宽）。
 * 缺陷不在于 helper 算错，而在于**这里曾经根本没调它** —— 传的是 `roleAtLeast`。
 * 因此断言必须落在**用户能看到的那行红字上**：helper 再正确，
 * 只要调用点漏了 `governor`，本用例就会红。
 */

const 项目一 = {
  id: 501,
  code: "PRJA",
  name: "治理者可见的项目",
  description: null,
  organizationId: 7,
  organizationName: "演示企业",
  status: "ACTIVE",
  leadEmployeeId: null,
  leadEmployeeName: null,
  startDate: null,
  targetDate: null,
  memberCount: 0,
  cycleCount: 0,
  milestoneCount: 0,
  archivedAt: null,
  createdAt: "2026-09-01T00:00:00Z",
  updatedAt: "2026-09-01T00:00:00Z",
  // 治理者**不是**成员：真实成员角色为 null
  myRole: null,
  governor: true,
} satisfies ProjectListItem;

/** 非治理者、也不是成员（对照：这种情形**应该**提示）。 */
const 项目二 = {
  ...项目一,
  id: 502,
  code: "PRJB",
  name: "非成员的普通项目",
  myRole: null,
  governor: false,
} satisfies ProjectListItem;

vi.mock("../hooks/use-visible-projects", () => ({
  VISIBLE_PROJECT_LIMIT: 100,
  useVisibleProjects: vi.fn(),
}));

function stubVisibleProjects(projects: ProjectListItem[]) {
  vi.mocked(useVisibleProjects).mockReturnValue({
    projects,
    isLoading: false,
    error: null,
    possiblyTruncated: false,
  });
}

/** 对话框内部用了 mutation hooks，需要 QueryClient 上下文。 */
function renderDialog(projectId: number) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <RequirementFormDialog open onOpenChange={() => {}} defaults={{ projectId }} />
    </QueryClientProvider>,
  );
}

/** 提示文案里那句「后端会拒绝创建」的出现次数。 */
function 误报次数() {
  return screen.queryAllByText(/后端会拒绝创建/).length;
}

describe("RequirementFormDialog 不误报治理者（O-25 遗留）", () => {
  it("治理者（governor=true、myRole=null）选中项目后**不出现**「后端会拒绝创建」", () => {
    stubVisibleProjects([项目一]);

    renderDialog(项目一.id);

    // 关键断言：治理者不是成员，但后端会放行，因此不得出现劝退提示
    expect(误报次数()).toBe(0);
  });

  it("反向对照：非治理者且不是成员时**仍要**提示（不是把提示整体删掉）", () => {
    stubVisibleProjects([项目二]);

    renderDialog(项目二.id);

    expect(误报次数()).toBe(1);
  });
});

import { render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { ProjectDetail } from "../types";
import { ProjectLayout } from "./ProjectLayout";

/**
 * 项目外壳的降级接线（`07-ui-pages.md` §5.4 / §6.4）。
 *
 * ## 为什么必须有页面级用例
 *
 * `api.test.ts` 只能证明「`projectApi.detail` 读到了 `degradations`」；
 * 页面少写一行 `<DegradationNotice />` 时 api 测试仍然全绿，
 * 而用户看到的降级条永远是空的。M09 第一百四十九轮与 M08 第一百五十轮
 * 各实测过一次：删掉接线后 api 测试与组件测试都不红。
 *
 * ## 本文件同时钉住「不再由 `null` 反推降级」
 *
 * 此前提示文案由 `describeNameDegradation({ organization: name === null, ... })`
 * 生成 —— 名称为 `null` **就**提示「可能是组织服务暂时不可用」。
 * 现在数据源是真实的 `degradations`，因此**名称为 `null` 但没有降级记录时，
 * 页面不该出现任何降级提示**（那只是「本来就没填名字」）。
 * 第二条用例专门钉这个方向，否则「顺手把反推加回来」不会有人发现。
 */
const mocks = vi.hoisted(() => ({
  useProjectDetail: vi.fn(),
  useProjectTabs: vi.fn(),
  useUnarchiveProject: vi.fn(),
}));

vi.mock("../hooks/use-project", () => ({ useProjectDetail: mocks.useProjectDetail }));
vi.mock("../hooks/use-project-tabs", () => ({ useProjectTabs: mocks.useProjectTabs }));
vi.mock("../hooks/use-projects", () => ({ useUnarchiveProject: mocks.useUnarchiveProject }));
vi.mock("@/app/permissions/permission-context", () => ({
  usePermission: () => ({ can: () => false }),
}));
vi.mock("@/app/permissions/Can", () => ({
  Can: ({ children }: { children: React.ReactNode }) => <>{children}</>,
}));

/** 详情响应的最小完整形状（字段与 `ProjectDetail` 一一对应）。 */
function projectDetail(overrides: Partial<ProjectDetail> = {}): ProjectDetail {
  return {
    id: 7,
    code: "NEX",
    name: "Nexora",
    description: null,
    organizationId: 3,
    organizationName: "示例企业",
    status: "ACTIVE",
    leadEmployeeId: 88,
    leadEmployeeName: "张三",
    startDate: null,
    targetDate: null,
    memberCount: 1,
    cycleCount: 0,
    milestoneCount: 0,
    archivedAt: null,
    createdAt: "2026-10-01T00:00:00Z",
    updatedAt: "2026-10-01T00:00:00Z",
    myRole: "OWNER",
    governor: false,
    customFields: [],
    members: [],
    docLinks: [],
    version: 1,
    ...overrides,
  };
}

function queryResult(data: unknown) {
  return {
    data,
    isLoading: false,
    isFetching: false,
    error: null,
    refetch: () => undefined,
  };
}

function envelope(degradations: unknown[] = [], overrides: Partial<ProjectDetail> = {}) {
  return { data: projectDetail(overrides), degradations, traceId: "t" };
}

function renderLayout() {
  return render(
    <MemoryRouter initialEntries={["/projects/7/overview"]}>
      <Routes>
        <Route path="/projects/:id/*" element={<ProjectLayout />} />
      </Routes>
    </MemoryRouter>,
  );
}

describe("ProjectLayout 的降级提示", () => {
  beforeEach(() => {
    mocks.useProjectTabs.mockReturnValue({ tabs: [] });
    mocks.useUnarchiveProject.mockReturnValue({ isPending: false, mutate: () => undefined });
    mocks.useProjectDetail.mockReturnValue(queryResult(envelope()));
  });

  it("没有降级时不渲染提示条", () => {
    renderLayout();

    expect(screen.getByText("Nexora")).toBeDefined();
    expect(screen.queryAllByRole("alert")).toHaveLength(0);
  });

  it("★ 名称是 null 但没有降级记录时不提示（不再由 null 反推降级）", () => {
    mocks.useProjectDetail.mockReturnValue(
      queryResult(
        envelope([], {
          organizationName: null,
          leadEmployeeName: null,
          members: [
            {
              id: 1,
              employeeId: 88,
              employeeName: null,
              userId: null,
              role: "OWNER",
              departmentId: 5,
              departmentName: null,
              status: "ACTIVE",
              joinedAt: "2026-10-01T00:00:00Z",
              leftAt: null,
              leftReason: null,
            },
          ],
        }),
      ),
    );

    renderLayout();

    // 页面正常渲染（否则「没有 alert」可能只是因为什么都没渲染）
    expect(screen.getByText("Nexora")).toBeDefined();
    // 但**不该**出现任何「组织服务可能不可用」的猜测：
    // 名称为 null 只是「本来就没填名字」，与降级是两件事。
    // 下一条用例用**同一份数据 + 一条降级记录**对照，证明差异只来自 degradations。
    expect(screen.queryAllByRole("alert")).toHaveLength(0);
  });

  it("组织模块整体不可用时给出降级提示，且页面其余部分仍然渲染", () => {
    mocks.useProjectDetail.mockReturnValue(
      queryResult(
        envelope(
          [{ dependency: "organization", impact: "ORGANIZATION_NAME_UNAVAILABLE", hint: null }],
          { organizationName: null, leadEmployeeName: null },
        ),
      ),
    );

    renderLayout();

    const alerts = screen.getAllByRole("alert");
    expect(alerts).toHaveLength(1);
    expect(alerts[0].textContent).toContain("部分信息暂时不可用");
    expect(alerts[0].textContent).toContain("组织模块当前不可用");
    // 降级不是错误：项目名与外壳照常渲染
    expect(screen.getByText("Nexora")).toBeDefined();
  });

  it("运行期读失败与模块不可用给出**不同**的提示（用户要能区分）", () => {
    mocks.useProjectDetail.mockReturnValue(
      queryResult(
        envelope([{ dependency: "organization", impact: "ORGANIZATION_READ_FAILED", hint: null }]),
      ),
    );

    renderLayout();

    const alert = screen.getByRole("alert");
    expect(alert.textContent).toContain("这次读取失败");
    expect(alert.textContent).not.toContain("组织模块当前不可用");
  });
});

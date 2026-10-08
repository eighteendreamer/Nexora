import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";

import type { ApplicationView } from "../types";
import { RESOURCE_PERMISSIONS } from "../permissions";
import { ApplicationTable } from "./ApplicationTable";

/**
 * 「所属项目」列的**三种状态**（`09-test-plan.md` 用例 215–222）。
 *
 * ## ⚠️⚠️ 本组是本模块最要紧的前端用例
 *
 * `07-ui-pages.md` §2.5：三种状态是
 *
 * | 状态 | 判据 | 显示 |
 * |---|---|---|
 * | **已确认** | `projectId` 非空 | 项目名 + 「已确认」徽章 |
 * | **有建议** | `projectId` 为空 且 `suggestion` 非空 | 「建议：X」+ `reason` 悬浮提示 |
 * | **未关联** | 两者都空 | 「未关联」+「选择项目」 |
 *
 * ⚠️ **区分错了不会有任何报错** ——
 * 只表现为「用户以为已经定好了，而它其实还会变」（建议是**读时现算**的，
 * 每次刷新都可能不同）。因此这三条断言是这一页唯一的守门。
 *
 * ## ⚠️ `reason` 必须**能看见**
 *
 * 「为什么它觉得这是项目 A 的容器」是用户能否**信任**这条建议的唯一依据
 * （`00-scope` D3 硬规则 3）。这里断言它在 `title` 上。
 */
describe("ApplicationTable：三种「所属项目」状态", () => {
  const renderTable = (
    applications: ApplicationView[],
    permissions = [RESOURCE_PERMISSIONS.LINK],
  ) =>
    render(
      <PermissionProvider permissions={permissions}>
        <ApplicationTable applications={applications} />
      </PermissionProvider>,
    );

  it("⚠️ ① 已确认：显示项目名 + 「已确认」徽章，**不显示「建议」**", () => {
    renderTable([
      application({
        projectId: 7,
        projectName: "Dify 平台",
        confirmedAt: "2026-10-02T08:00:00Z",
        suggestion: null,
      }),
    ]);

    expect(screen.getByText("Dify 平台")).toBeDefined();
    expect(screen.getByText("已确认")).toBeDefined();
    // ⚠️ 已确认的应用**不该再显示建议** —— 那会让用户以为「平台想改我的选择」
    expect(screen.queryByText(/建议/)).toBeNull();
    expect(screen.queryByRole("button", { name: "确认" })).toBeNull();
  });

  it("⚠️⚠️ ② 有建议：「建议：X」+ `reason` 在 title 上 + 「确认」按钮", () => {
    const reason = "容器名与项目编码 redis-cache 完全相同";
    renderTable([
      application({
        projectId: null,
        projectName: null,
        suggestion: { projectId: 9, projectName: "缓存服务", reason, confidence: "HIGH" },
      }),
    ]);

    expect(screen.getByText("缓存服务")).toBeDefined();
    expect(screen.getByText(/建议/)).toBeDefined();
    // ⚠️ reason 必须能看见 —— 它是用户能否信任这条建议的唯一依据
    expect(screen.getByTitle(reason)).toBeDefined();
    expect(screen.getByRole("button", { name: "确认" })).toBeDefined();
  });

  it("⚠️ ③ 未关联：「未关联」+「选择项目」", () => {
    renderTable([application({ projectId: null, projectName: null, suggestion: null })]);

    expect(screen.getByText("未关联")).toBeDefined();
    expect(screen.getByRole("button", { name: "选择项目" })).toBeDefined();
    expect(screen.queryByText(/建议/)).toBeNull();
  });

  it("⚠️⚠️ 「建议：X」与「X」**必须看起来不同**（否则用户分不清平台推的与我确认的）", () => {
    // 同一行数据、两种状态，渲染结果必须可区分
    const { unmount } = renderTable([
      application({ projectId: 7, projectName: "Dify 平台", suggestion: null }),
    ]);
    const confirmed = screen.getByText("Dify 平台").parentElement?.textContent ?? "";
    unmount();

    renderTable([
      application({
        projectId: null,
        projectName: null,
        suggestion: {
          projectId: 7,
          projectName: "Dify 平台",
          reason: "同码",
          confidence: "MEDIUM",
        },
      }),
    ]);
    const suggested = screen.getByText("Dify 平台").parentElement?.textContent ?? "";

    expect(suggested).toContain("建议");
    expect(confirmed).not.toContain("建议");
    expect(suggested).not.toBe(confirmed);
  });

  it("⚠️ 已确认但项目名取不到（项目已删）→ 明说「（项目已不存在）」，不留空白", () => {
    renderTable([application({ projectId: 7, projectName: null, suggestion: null })]);

    expect(screen.getByText("（项目已不存在）")).toBeDefined();
  });

  it("⚠️ 无 `resource:link` 权限 → **按钮不渲染**，但状态文字仍然显示", () => {
    renderTable(
      [
        application({ projectId: null, projectName: null, suggestion: null }),
        application({
          id: 6,
          appKey: "container:redis",
          displayName: "redis",
          projectId: 7,
          projectName: "缓存服务",
          suggestion: null,
        }),
      ],
      [], // 没有任何权限
    );

    // ⚠️ 状态仍然要看得见（只读用户也要知道「这个应用归哪个项目」）
    expect(screen.getByText("未关联")).toBeDefined();
    expect(screen.getByText("缓存服务")).toBeDefined();
    // 但按钮一个都没有
    expect(screen.queryByRole("button", { name: "选择项目" })).toBeNull();
    expect(screen.queryByRole("button", { name: "更改" })).toBeNull();
  });

  it("`showServer=false` → 不渲染「来源」列（项目详情页里它天然都属于那个项目）", () => {
    render(
      <PermissionProvider permissions={[]}>
        <ApplicationTable
          applications={[application({ projectId: null, projectName: null, suggestion: null })]}
          showServer={false}
        />
      </PermissionProvider>,
    );

    expect(screen.queryByText("来源")).toBeNull();
    expect(screen.queryByText("prod-web-01")).toBeNull();
  });

  it("默认显示「来源」列（跨服务器页要看得出应用跑在哪台机器上）", () => {
    renderTable([application({ projectId: null, projectName: null, suggestion: null })]);

    expect(screen.getByText("来源")).toBeDefined();
    expect(screen.getByText("prod-web-01")).toBeDefined();
  });
});

/**
 * 造一个应用视图。
 *
 * @param overrides 要覆盖的字段
 * @returns 应用视图
 */
function application(overrides: Partial<ApplicationView>): ApplicationView {
  return {
    id: 5,
    appKey: "compose:dify",
    displayName: "dify",
    serverId: 12,
    serverName: "prod-web-01",
    projectId: null,
    projectName: null,
    confirmedAt: null,
    suggestion: null,
    containerCount: 9,
    version: 4,
    ...overrides,
  };
}

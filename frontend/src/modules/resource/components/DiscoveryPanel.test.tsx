import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";
import { ApiError } from "@/lib/api-client";

import { RESOURCE_PERMISSIONS } from "../permissions";
import type { DiscoveryRunView } from "../types";
import { DiscoveryPanel } from "./DiscoveryPanel";

/**
 * 发现面板（`09-test-plan.md` 用例 229–233）。
 *
 * ## ⚠️⚠️ 本组最要紧的一条：**409 不是错误**
 *
 * 后端在 409 的 `data` 里带 `runId` —— 前端应当**直接开始跟踪那一次**，
 * 而不是弹「请稍后再试」让用户干等。
 * <p>**判据：一个「已经在做了」的响应，应当能让人接着往下走，而不是只能重试。**
 *
 * ## ⚠️ 另外两条
 *
 * - **`PARTIAL` 必须给到「哪一条失败、为什么」** —— 只给一个「部分成功」
 *   会让用户**无从下手**（「部分成功是什么意思？」）；
 * - 发现是**异步**的：点完按钮显示「正在发现…」而**不是** loading 遮罩
 *   （遮罩会让用户以为页面卡住了）。
 *
 * ## ⚠️ 打桩方式
 *
 * 只打桩 `../api`（模块唯一的出网入口）—— 因此断言的是
 * 「本组件请求了什么、拿到什么之后渲染成什么样」。
 */
const spies = vi.hoisted(() => ({
  triggerDiscovery: vi.fn(),
  runDetail: vi.fn(),
}));

vi.mock("../api", () => ({ resourceApi: spies }));

/** 触发失败的提示已统一走 toast，断言点在 toast 而不是 DOM 文本上。 */
const toastSpies = vi.hoisted(() => ({ error: vi.fn(), success: vi.fn(), dismiss: vi.fn() }));
vi.mock("sonner", () => ({ toast: toastSpies }));

describe("DiscoveryPanel", () => {
  const renderPanel = (permissions: readonly string[] = [RESOURCE_PERMISSIONS.DISCOVER]) =>
    render(
      <QueryClientProvider
        client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
      >
        <PermissionProvider permissions={permissions}>
          <DiscoveryPanel serverId={12} />
        </PermissionProvider>
      </QueryClientProvider>,
    );

  it("有 `resource:discover` → 「立即发现」在；无 → 不渲染", () => {
    const { unmount } = renderPanel();
    expect(screen.getByRole("button", { name: "立即发现" })).toBeDefined();
    unmount();

    renderPanel([]);
    expect(screen.queryByRole("button", { name: "立即发现" })).toBeNull();
  });

  it("⚠️ 点「立即发现」→ 立刻显示「正在发现…（轮次 N）」，**不是 loading 遮罩**", async () => {
    spies.triggerDiscovery.mockResolvedValue({
      runId: 991,
      status: "RUNNING",
      startedAt: "2026-10-05T04:00:00Z",
    });
    spies.runDetail.mockResolvedValue(runView("RUNNING"));

    renderPanel();
    fireEvent.click(screen.getByRole("button", { name: "立即发现" }));

    await waitFor(() => expect(spies.triggerDiscovery).toHaveBeenCalledWith(12));
    // ⚠️ 用户应当能继续用页面的其它部分 —— 发现最多 120 秒
    expect(await screen.findByText(/正在发现…（轮次 991）/)).toBeDefined();
  });

  it("⚠️⚠️ 409「已有发现在跑」**不弹错误** —— 直接跟踪那一次（用 data 里的 runId）", async () => {
    spies.triggerDiscovery.mockRejectedValue(
      new ApiError(
        "RESOURCE_DISCOVERY_IN_PROGRESS",
        "这台服务器上已有一次发现在进行中（轮次 991）",
        "trace-1",
        409,
        { runId: 991, startedAt: "2026-10-05T04:00:00Z" },
      ),
    );
    spies.runDetail.mockResolvedValue(runView("PARTIAL"));

    renderPanel();
    fireEvent.click(screen.getByRole("button", { name: "立即发现" }));

    // ⚠️ 提示语是「正在跟踪那一次」，而**不是**「请稍后再试」
    expect(await screen.findByText(/已有一次发现在进行中，正在跟踪那一次/)).toBeDefined();
    // ⚠️ 而且**真的开始轮询那一次**了
    await waitFor(() => expect(spies.runDetail).toHaveBeenCalledWith(991));
    // ⚠️ 不把它当成失败提示（没有 destructive 告警文案）
    expect(screen.queryByText(/触发发现失败/)).toBeNull();
  });

  it("⚠️ `PARTIAL` → 明说「有命令失败」，并**逐条**给出失败原因", async () => {
    spies.triggerDiscovery.mockResolvedValue({
      runId: 991,
      status: "RUNNING",
      startedAt: "2026-10-05T04:00:00Z",
    });
    spies.runDetail.mockResolvedValue(runView("PARTIAL"));

    renderPanel();
    fireEvent.click(screen.getByRole("button", { name: "立即发现" }));

    // ⚠️ 只给「部分成功」会让用户无从下手 —— 必须说清「哪一条失败、为什么」
    expect(await screen.findByText("部分成功")).toBeDefined();
    expect(screen.getByText(/有命令失败/)).toBeDefined();
    // 逐条命令表：失败那条给出分类文案（127 → 命令不存在）
    expect(screen.getByText(/命令不存在（这台机器上没装）/)).toBeDefined();
    // ⚠️ 而「未执行」与「失败」是两件事，文案必须不同
    expect(screen.getByText("未执行")).toBeDefined();
    expect(screen.getByText("失败")).toBeDefined();
  });

  it("⚠️ 差异区：`ADDED` / `REMOVED` / `CHANGED` 三类分别展示（CHANGED 带字段变化）", async () => {
    spies.triggerDiscovery.mockResolvedValue({
      runId: 991,
      status: "RUNNING",
      startedAt: "2026-10-05T04:00:00Z",
    });
    spies.runDetail.mockResolvedValue(runView("SUCCEEDED"));

    renderPanel();
    fireEvent.click(screen.getByRole("button", { name: "立即发现" }));

    // ⚠️ 用 `getAllByText`：同一个文案在页面上可能出现多处，
    //    而本用例只断言「三类徽章都渲染出来了」——**不断言出现几次**
    //    （那是实现细节，会让测试变脆）。
    expect(await screen.findAllByText("新增")).not.toHaveLength(0);
    expect(screen.getAllByText("消失")).not.toHaveLength(0);
    expect(screen.getAllByText("变化")).not.toHaveLength(0);
    // ⚠️ CHANGED 要给出 from → to，否则用户只知道「变了」而不知道变成了什么 ——
    //    这一条是**唯一值**，因此用 `getByText`
    expect(screen.getByText(/state: exited → running/)).toBeDefined();
  });

  it("⚠️ 触发失败（非 409）→ 弹出错误提示（**不静默**）", async () => {
    spies.triggerDiscovery.mockRejectedValue(new Error("网络不可达"));

    renderPanel();
    fireEvent.click(screen.getByRole("button", { name: "立即发现" }));

    // ⚠️ 提示从内联信息条搬到消息组件，信息本身一个字都没少
    await waitFor(() =>
      expect(toastSpies.error).toHaveBeenCalledWith("网络不可达", expect.anything()),
    );
    expect(screen.queryByText("网络不可达")).toBeNull();
  });
});

/**
 * 造一轮发现的结果。
 *
 * @param status 轮次状态
 * @returns 轮次详情
 */
function runView(status: DiscoveryRunView["status"]): DiscoveryRunView {
  return {
    id: 991,
    serverId: 12,
    status,
    startedAt: "2026-10-05T04:00:00Z",
    finishedAt: status === "RUNNING" ? null : "2026-10-05T04:00:03Z",
    triggerSource: "MANUAL",
    triggeredBy: "zhangsan",
    counts: { containers: 3, images: 12 },
    commands: [
      {
        key: "CONTAINERS",
        status: "OK",
        exitCode: 0,
        failureKind: null,
        itemCount: 3,
        stderrExcerpt: null,
      },
      {
        key: "NGINX_SITES",
        status: "FAILED",
        exitCode: 127,
        failureKind: "NOT_INSTALLED",
        itemCount: 0,
        stderrExcerpt: "nginx: command not found",
      },
      {
        key: "PROCESSES",
        status: "SKIPPED",
        exitCode: null,
        failureKind: null,
        itemCount: 0,
        stderrExcerpt: null,
      },
    ],
    changes: [
      {
        resourceType: "CONTAINER",
        changeType: "ADDED",
        naturalKey: "a1b2",
        displayName: "web-1",
        changedFields: null,
      },
      {
        resourceType: "CONTAINER",
        changeType: "REMOVED",
        naturalKey: "c3d4",
        displayName: "web-0",
        changedFields: null,
      },
      {
        resourceType: "CONTAINER",
        changeType: "CHANGED",
        naturalKey: "e5f6",
        displayName: "web-1",
        changedFields: { state: { from: "exited", to: "running" } },
      },
    ],
  };
}

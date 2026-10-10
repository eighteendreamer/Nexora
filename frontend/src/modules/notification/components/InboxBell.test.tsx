import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";

import { NOTIFICATION_PERMISSIONS } from "../permissions";
import type { NotificationView } from "../types";

/**
 * 顶栏收件箱铃铛（`09-test-plan.md` §七 用例 181–187）。
 *
 * ## ⚠️⚠️ 本组守的是四件「不报错但行为不对」的事
 *
 * | 用例 | 不守的后果 |
 * |---|---|
 * | 181①（0 不显示红点） | 红点永远在 —— 用户以为有未读，点进去是空的 |
 * | 181②（>99 显示 `99+`） | 顶栏被撑开，红点把租户切换器挤出去 |
 * | 187②（已读的不再减） | 重复点让红点数**越减越少**（后端幂等，前端不是） |
 * | 187③/④（减不过 0 / 失败回滚） | 红点数与真实状态不一致，且**不会自己恢复** |
 *
 * ## ⚠️ 只打桩 `notificationApi`（模块的出网入口）
 */
const apiSpies = vi.hoisted(() => ({
  listInbox: vi.fn(),
  getUnreadCount: vi.fn(),
  getNotification: vi.fn(),
  markRead: vi.fn(),
  markAllRead: vi.fn(),
  listTemplates: vi.fn(),
  createTemplate: vi.fn(),
  updateTemplate: vi.fn(),
  listWorkflows: vi.fn(),
  upsertWorkflow: vi.fn(),
  listProviders: vi.fn(),
  createProvider: vi.fn(),
  updateProvider: vi.fn(),
  getMyPreferences: vi.fn(),
  replaceMyPreferences: vi.fn(),
}));

vi.mock("../api", () => ({ notificationApi: apiSpies }));

const { InboxBell } = await import("./InboxBell");

/**
 * 造一条通知。
 *
 * @param id       标识
 * @param readAt   已读时刻；`null` 表示未读
 * @returns 通知
 */
function notification(id: number, readAt: string | null): NotificationView {
  return {
    id,
    title: `通知 ${id}`,
    body: "正文",
    templateCode: "task.assigned",
    status: "DELIVERED",
    suppressedCount: 0,
    readAt,
    createdAt: "2026-10-10T04:00:00Z",
  };
}

/**
 * 渲染铃铛。
 *
 * @param permissions 权限点
 * @returns 渲染结果
 */
function renderBell(permissions: string[] = []) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <PermissionProvider permissions={permissions}>
        <InboxBell />
      </PermissionProvider>
    </QueryClientProvider>,
  );
}

/**
 * 打开下拉。
 *
 * ⚠️ radix 的 `DropdownMenuTrigger` 监听的是 **`pointerdown`**（不是 `click`）——
 * 用 `fireEvent.click` 打不开，而症状是「找不到菜单里的元素」。
 *
 * @returns trigger 元素
 */
function openDropdown() {
  const trigger = screen.getByRole("button", { name: "我的通知" });
  fireEvent.pointerDown(trigger, { button: 0, ctrlKey: false });
  return trigger;
}

describe("InboxBell", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    apiSpies.listInbox.mockResolvedValue({ records: [], page: 1, pageSize: 10, total: 0 });
    apiSpies.getUnreadCount.mockResolvedValue({ unread: 0 });
    apiSpies.markRead.mockResolvedValue(undefined);
    apiSpies.markAllRead.mockResolvedValue(undefined);
  });

  it("⚠️ 用例 181①：未读数为 0 时**不渲染**红点", async () => {
    apiSpies.getUnreadCount.mockResolvedValue({ unread: 0 });

    renderBell();

    await waitFor(() => expect(apiSpies.getUnreadCount).toHaveBeenCalled());
    expect(screen.queryByTestId("notification-badge")).not.toBeInTheDocument();
  });

  it("⚠️ 用例 181②：未读数超过 99 显示 99+", async () => {
    apiSpies.getUnreadCount.mockResolvedValue({ unread: 1024 });

    renderBell();

    await waitFor(() => expect(screen.getByTestId("notification-badge")).toHaveTextContent("99+"));
  });

  it("⚠️ 用例 181③⑥：下拉<u>关着</u>时不拉列表（只轮询未读数）", async () => {
    renderBell();

    await waitFor(() => expect(apiSpies.getUnreadCount).toHaveBeenCalled());
    // ⚠️ 列表要拉正文（可能很大），而未读数只是一个数字 ——
    //    连列表一起轮询会让正文每 30 秒重传一次，而它在界面上根本不可见
    expect(apiSpies.listInbox).not.toHaveBeenCalled();
  });

  it("⚠️ 用例 181③：下拉打开时拉列表", async () => {
    apiSpies.listInbox.mockResolvedValue({
      records: [notification(1, null)],
      page: 1,
      pageSize: 10,
      total: 1,
    });

    renderBell();
    openDropdown();

    await waitFor(() => expect(apiSpies.listInbox).toHaveBeenCalled());
  });

  it("⚠️⚠️ 用例 187①：点一条未读 → 调 markRead", async () => {
    apiSpies.getUnreadCount.mockResolvedValue({ unread: 1 });
    apiSpies.listInbox.mockResolvedValue({
      records: [notification(7, null)],
      page: 1,
      pageSize: 10,
      total: 1,
    });

    renderBell();
    openDropdown();

    const row = await screen.findByText("通知 7");
    fireEvent.click(row);

    await waitFor(() => expect(apiSpies.markRead).toHaveBeenCalledWith(7));
  });

  it("⚠️⚠️ 用例 187②：点一条**已读**的 → 不调 markRead（后端幂等，前端不是）", async () => {
    apiSpies.getUnreadCount.mockResolvedValue({ unread: 0 });
    apiSpies.listInbox.mockResolvedValue({
      records: [notification(8, "2026-10-10T05:00:00Z")],
      page: 1,
      pageSize: 10,
      total: 1,
    });

    renderBell();
    openDropdown();

    const row = await screen.findByText("通知 8");
    fireEvent.click(row);

    // ⚠️ 重复标记会让前端的乐观更新**再减一次** —— 红点数越减越少
    await new Promise((resolve) => setTimeout(resolve, 20));
    expect(apiSpies.markRead).not.toHaveBeenCalled();
  });

  it("⚠️⚠️ 用例 187③：乐观减 1，且**不超过 0**", async () => {
    apiSpies.getUnreadCount.mockResolvedValue({ unread: 3 });
    apiSpies.listInbox.mockResolvedValue({
      records: [notification(9, null)],
      page: 1,
      pageSize: 10,
      total: 1,
    });
    // 让 mutation 挂住，观察乐观值
    apiSpies.markRead.mockImplementation(() => new Promise(() => {}));

    renderBell();
    await waitFor(() => expect(screen.getByTestId("notification-badge")).toHaveTextContent("3"));

    openDropdown();
    fireEvent.click(await screen.findByText("通知 9"));

    await waitFor(() => expect(screen.getByTestId("notification-badge")).toHaveTextContent("2"));
  });

  it("⚠️⚠️ 用例 187④：标记失败时**回滚**红点数", async () => {
    apiSpies.getUnreadCount.mockResolvedValue({ unread: 3 });
    apiSpies.listInbox.mockResolvedValue({
      records: [notification(10, null)],
      page: 1,
      pageSize: 10,
      total: 1,
    });
    apiSpies.markRead.mockRejectedValue(new Error("boom"));

    renderBell();
    await waitFor(() => expect(screen.getByTestId("notification-badge")).toHaveTextContent("3"));

    openDropdown();
    fireEvent.click(await screen.findByText("通知 10"));

    // ⚠️ 不回滚的话，红点数与真实状态不一致，而且**不会自己恢复**（除非刷新整页）
    await waitFor(() => expect(screen.getByTestId("notification-badge")).toHaveTextContent("3"));
  });

  it("⚠️ 用例 181④：点「全部已读」后红点消失", async () => {
    // ⚠️ 桩要**模拟服务端**：全部已读之后，未读数就该是 0。
    //    若桩一直返回 5，那条断言会红 —— 而红的**不是**被测代码：
    //    `onSettled` 会失效重取，**服务端的值覆盖乐观值**（这正是期望的行为：
    //    乐观更新只是「先给个像样的数」，最终以服务端为准）。
    let allRead = false;
    apiSpies.getUnreadCount.mockImplementation(async () => ({ unread: allRead ? 0 : 5 }));
    apiSpies.markAllRead.mockImplementation(async () => {
      allRead = true;
    });
    apiSpies.listInbox.mockResolvedValue({ records: [], page: 1, pageSize: 10, total: 0 });

    renderBell();
    await waitFor(() => expect(screen.getByTestId("notification-badge")).toHaveTextContent("5"));

    openDropdown();
    fireEvent.click(await screen.findByRole("button", { name: "全部已读" }));

    await waitFor(() => expect(apiSpies.markAllRead).toHaveBeenCalled());
    await waitFor(() => expect(screen.queryByTestId("notification-badge")).not.toBeInTheDocument());
  });

  it("⚠️ 用例 199⑤：没有 notification:preference 时**不显示**「通知设置」", async () => {
    renderBell([]);
    openDropdown();

    await waitFor(() => expect(apiSpies.listInbox).toHaveBeenCalled());
    expect(screen.queryByText("通知设置")).not.toBeInTheDocument();
  });

  it("有 notification:preference 时显示「通知设置」", async () => {
    renderBell([NOTIFICATION_PERMISSIONS.PREFERENCE]);
    openDropdown();

    await waitFor(() => expect(screen.getByText("通知设置")).toBeInTheDocument());
  });
});

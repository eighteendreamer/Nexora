import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

/**
 * 通知偏好对话框（`09-test-plan.md` §七 用例 199–203）。
 *
 * ## ⚠️⚠️ 本组守的核心是「整体替换」语义（用例 199②③）
 *
 * 接口的语义是「这份清单**就是**全部」—— 不在清单里的组合 = **默认开启**。
 * 因此：
 *
 * | 若只发「改动的」 | 后果 |
 * |---|---|
 * | 一条**先前显式关闭**的组合这次没发 | 它被**删除** → 退回默认值 → **悄悄变成开启**，而界面上用户什么都没动 |
 * | 「取消勾选」不发 `false` | 与「没设置过」**无法区分** → 取消勾选**静默失效** |
 *
 * ⚠️ 这两条都**不报错**，只表现为「我明明关掉了，怎么还在发」。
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

const { PreferencesDialog } = await import("./PreferencesDialog");

/**
 * 渲染对话框。
 *
 * @param onOpenChange 打开状态回调
 * @returns 渲染结果
 */
function renderDialog(onOpenChange = vi.fn()) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  render(
    <QueryClientProvider client={queryClient}>
      <PreferencesDialog open onOpenChange={onOpenChange} />
    </QueryClientProvider>,
  );
  return { onOpenChange };
}

describe("PreferencesDialog", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    apiSpies.getMyPreferences.mockResolvedValue({
      items: [{ channel: "EMAIL", category: "task", enabled: true }],
      defaultEnabled: true,
    });
    apiSpies.listTemplates.mockResolvedValue({
      records: [
        {
          id: 1,
          code: "task.assigned",
          title: "任务已分配",
          body: "正文",
          variables: [],
          enabled: true,
          version: 0,
          createdAt: "2026-10-10T04:00:00Z",
          updatedAt: "2026-10-10T04:00:00Z",
        },
      ],
      page: 1,
      pageSize: 100,
      total: 1,
    });
    apiSpies.replaceMyPreferences.mockResolvedValue(undefined);
  });

  it("⚠️ 用例 199①：打开时拉自己的偏好与模板（分类来自模板码首段）", async () => {
    renderDialog();

    await waitFor(() => expect(apiSpies.getMyPreferences).toHaveBeenCalled());
    expect(apiSpies.listTemplates).toHaveBeenCalled();
    // 分类 `task` 来自 `task.assigned` 的首段
    await waitFor(() => expect(screen.getByText("task")).toBeInTheDocument());
  });

  it("⚠️⚠️ 用例 199③：**取消勾选**必须显式发出 enabled=false", async () => {
    renderDialog();

    const emailSwitch = await screen.findByRole("switch", { name: "task 的 邮件" });
    fireEvent.click(emailSwitch);
    fireEvent.click(screen.getByTestId("preferences-save"));

    await waitFor(() => expect(apiSpies.replaceMyPreferences).toHaveBeenCalled());

    const body = apiSpies.replaceMyPreferences.mock.calls[0]?.[0] as {
      items: { channel: string; category: string; enabled: boolean }[];
    };
    const emailItem = body.items.find((item) => item.channel === "EMAIL");
    // ⚠️ 必须是**显式**的 false —— 「不传」与「传 false」在服务端是**两件事**
    //    （前者 = 恢复默认 = 开启）
    expect(emailItem).toEqual({ channel: "EMAIL", category: "task", enabled: false });
  });

  it("⚠️⚠️ 用例 199②：提交的是**完整矩阵**（不是只发改动的）", async () => {
    renderDialog();

    await screen.findByRole("switch", { name: "task 的 邮件" });
    fireEvent.click(screen.getByTestId("preferences-save"));

    await waitFor(() => expect(apiSpies.replaceMyPreferences).toHaveBeenCalled());

    const body = apiSpies.replaceMyPreferences.mock.calls[0]?.[0] as {
      items: { channel: string }[];
    };
    // ⚠️ 只发「改动的」会让**先前显式关闭**的组合被删除 → 退回默认 → 悄悄变成开启
    expect(body.items.map((item) => item.channel).sort()).toEqual(["EMAIL", "SMS", "WEBHOOK"]);
  });

  it("⚠️ 用例 199④：保存成功后**关闭**对话框", async () => {
    const { onOpenChange } = renderDialog();

    await screen.findByRole("switch", { name: "task 的 邮件" });
    fireEvent.click(screen.getByTestId("preferences-save"));

    await waitFor(() => expect(onOpenChange).toHaveBeenCalledWith(false));
  });

  it("⚠️ 界面必须说清「未显式设置的组合默认开启」（否则用户以为「没勾 = 关闭」）", async () => {
    renderDialog();

    await waitFor(() => expect(screen.getByText(/默认开启/)).toBeInTheDocument());
  });

  it("⚠️ 没有模板时给出可操作的提示（而不是一张空表）", async () => {
    apiSpies.listTemplates.mockResolvedValue({ records: [], page: 1, pageSize: 100, total: 0 });
    apiSpies.getMyPreferences.mockResolvedValue({ items: [], defaultEnabled: true });

    renderDialog();

    await waitFor(() => expect(screen.getByText(/还没有任何模板分类/)).toBeInTheDocument());
  });
});

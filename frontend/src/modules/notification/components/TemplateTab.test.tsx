import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";

import { NOTIFICATION_PERMISSIONS } from "../permissions";

/**
 * 模板 Tab 的**停用 / 启用**（`OPEN-DECISIONS` **O-51** 的落点）。
 *
 * ## ⚠️⚠️ 本组守的是「PATCH 必须带全量字段」
 *
 * `PATCH` 是**全量替换**（不是部分更新）——
 * 只发 `{ enabled: false }` 会让 `title` / `body` 被写成**空值**，
 * 而界面看起来「只是停用了一下」。
 */
const apiSpies = vi.hoisted(() => ({
  listTemplates: vi.fn(),
  createTemplate: vi.fn(),
  updateTemplate: vi.fn(),
}));

vi.mock("../api", () => ({ notificationApi: apiSpies }));

const { TemplateTab } = await import("./TemplateTab");

/**
 * 渲染模板 Tab。
 *
 * @param permissions 权限点
 * @returns 渲染结果
 */
function renderTab(permissions: string[] = [NOTIFICATION_PERMISSIONS.TEMPLATE_MANAGE]) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  render(
    <QueryClientProvider client={queryClient}>
      <PermissionProvider permissions={permissions}>
        <TemplateTab />
      </PermissionProvider>
    </QueryClientProvider>,
  );
}

describe("TemplateTab（O-51 的「停用」入口）", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    apiSpies.listTemplates.mockResolvedValue({
      records: [
        {
          id: 7,
          code: "task.assigned",
          title: "任务已分配",
          body: "「${taskName}」已分配给你",
          variables: ["taskName"],
          enabled: true,
          version: 3,
          createdAt: "2026-10-10T04:00:00Z",
          updatedAt: "2026-10-10T04:00:00Z",
        },
      ],
      page: 1,
      pageSize: 20,
      total: 1,
    });
    apiSpies.updateTemplate.mockResolvedValue({});
  });

  it("⚠️⚠️ 停用时必须把 title / body **一起带上**（PATCH 是全量替换）", async () => {
    renderTab();

    fireEvent.click(await screen.findByRole("button", { name: "停用" }));

    await waitFor(() => expect(apiSpies.updateTemplate).toHaveBeenCalled());
    const [id, body] = apiSpies.updateTemplate.mock.calls[0] as [
      number,
      { title: string; body: string; enabled: boolean; version: number },
    ];

    expect(id).toBe(7);
    // ⚠️ 只发 `enabled` 会把标题与正文写成空值 —— 而界面看起来「只是停用了一下」
    expect(body.title).toBe("任务已分配");
    expect(body.body).toBe("「${taskName}」已分配给你");
    expect(body.enabled).toBe(false);
    // ⚠️ 乐观锁版本必须带上（否则 400 而不是 409）
    expect(body.version).toBe(3);
  });

  it("⚠️ 没有 template:manage 时不渲染「停用」按钮", async () => {
    renderTab([]);

    await waitFor(() => expect(apiSpies.listTemplates).toHaveBeenCalled());
    expect(screen.queryByRole("button", { name: "停用" })).not.toBeInTheDocument();
    expect(screen.queryByTestId("template-create")).not.toBeInTheDocument();
  });
});

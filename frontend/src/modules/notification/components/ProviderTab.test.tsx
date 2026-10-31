import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";

import { NOTIFICATION_PERMISSIONS } from "../permissions";

/**
 * Provider Tab 的**凭据输入**（`OPEN-DECISIONS` **O-49** 的落点）。
 *
 * ## ⚠️⚠️ 本组守的是「写后不回显」与「留空 ≠ 清空」
 *
 * 1. 编辑时口令框必须是 `type="password"` 且**为空** —— 回填（哪怕是掩码）
 *    会让「留空 = 不改」这条语义无法表达，而且用户会把掩码当值提交，
 *    把真口令覆盖成一串星号；
 * 2. **留空提交时请求体里不能有 `secret`** —— 后端把「省略」当「不改」，
 *    把「空串」当「清空」。前端若一律发 `secret: ""`，改一次端口就静默清掉凭据；
 * 3. 填了口令才带 `secret`。
 */
const apiSpies = vi.hoisted(() => ({
  listProviders: vi.fn(),
  createProvider: vi.fn(),
  updateProvider: vi.fn(),
}));

vi.mock("../api", () => ({ notificationApi: apiSpies }));

const { ProviderTab } = await import("./ProviderTab");

const PROVIDER = {
  id: 7,
  channel: "EMAIL" as const,
  code: "smtp-1",
  config: { host: "smtp.example.com", port: "587", from: "noreply@example.com" },
  hasSecret: true,
  hasCredentialRef: false,
  enabled: true,
  version: 3,
  createdAt: "2026-10-10T04:00:00Z",
  updatedAt: "2026-10-10T04:00:00Z",
};

/**
 * 渲染 Provider Tab。
 *
 * @returns 渲染结果
 */
function renderTab() {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  render(
    <QueryClientProvider client={queryClient}>
      <PermissionProvider permissions={[NOTIFICATION_PERMISSIONS.PROVIDER_MANAGE]}>
        <ProviderTab />
      </PermissionProvider>
    </QueryClientProvider>,
  );
}

/**
 * 打开编辑对话框并走到「二次确认」那一步。
 *
 * @returns 提交请求体的 Promise
 */
async function 打开编辑并确认(): Promise<Record<string, unknown>> {
  fireEvent.click(await screen.findByRole("button", { name: "编辑 smtp-1" }));
  fireEvent.click(await screen.findByTestId("provider-submit"));
  fireEvent.click(await screen.findByRole("button", { name: "确认保存" }));

  await waitFor(() => expect(apiSpies.updateProvider).toHaveBeenCalled());
  return apiSpies.updateProvider.mock.calls[0][1] as Record<string, unknown>;
}

describe("ProviderTab（O-49 的凭据输入）", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    apiSpies.listProviders.mockResolvedValue({
      records: [PROVIDER],
      page: 1,
      pageSize: 20,
      total: 1,
    });
    apiSpies.updateProvider.mockResolvedValue({});
  });

  it("⚠️⚠️ 编辑时口令框是 password 且**为空**（绝不回填掩码）", async () => {
    renderTab();

    // 列表只显示「有没有」
    expect(await screen.findByText("已配置")).toBeInTheDocument();

    fireEvent.click(await screen.findByRole("button", { name: "编辑 smtp-1" }));

    const input = (await screen.findByTestId("provider-secret")) as HTMLInputElement;
    expect(input.type).toBe("password");
    // ⚠️ 回填（哪怕掩码）会让「留空 = 不改」无法表达
    expect(input.value).toBe("");
    expect(input.placeholder).toBe("留空 = 不修改");
  });

  it("⚠️⚠️ 留空提交 → 请求体里**没有** secret（省略 = 不改，不是清空）", async () => {
    renderTab();
    const body = await 打开编辑并确认();

    // ⚠️ 发 `secret: ""` 会被后端当成「清空凭据」——
    //    改一次端口就静默清掉凭据，投递开始失败而没人动过凭据
    expect("secret" in body).toBe(false);
    // 旧字段也不该再发（后端只留痕，不再参与判定）
    expect("credentialRef" in body).toBe(false);
    expect(body.version).toBe(3);
    expect(body.confirmed).toBe(true);
  });

  it("填了口令 → 请求体带上 secret", async () => {
    renderTab();
    fireEvent.click(await screen.findByRole("button", { name: "编辑 smtp-1" }));

    fireEvent.change(await screen.findByTestId("provider-secret"), {
      target: { value: "s3cret" },
    });
    fireEvent.click(screen.getByTestId("provider-submit"));
    fireEvent.click(await screen.findByRole("button", { name: "确认保存" }));

    await waitFor(() => expect(apiSpies.updateProvider).toHaveBeenCalled());
    expect(apiSpies.updateProvider.mock.calls[0][1]).toMatchObject({ secret: "s3cret" });
  });
});

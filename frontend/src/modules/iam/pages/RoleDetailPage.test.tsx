import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";

import type { RoleDetail } from "../types";

import { RoleDetailPage } from "./RoleDetailPage";

const apiSpies = vi.hoisted(() => ({ menuTree: vi.fn() }));
const toastSpies = vi.hoisted(() => ({ error: vi.fn(), success: vi.fn(), dismiss: vi.fn() }));

vi.mock("sonner", () => ({ toast: toastSpies }));
vi.mock("../api", () => ({ iamApi: { menuTree: apiSpies.menuTree } }));

vi.mock("../hooks/use-roles", async (importOriginal) => {
  const actual = await importOriginal<typeof import("../hooks/use-roles")>();
  const mutation = { mutate: vi.fn(), isPending: false, reset: vi.fn(), error: null };

  return {
    ...actual,
    useAddInheritance: () => mutation,
    useDeleteRole: () => mutation,
    usePermissions: () => ({ data: [], isLoading: false, error: null }),
    useRemoveInheritance: () => mutation,
    useReplaceRoleMenus: () => mutation,
    useReplaceRolePermissions: () => mutation,
    useRoleDetail: () => ({ data: 角色详情, isLoading: false, error: null, refetch: vi.fn() }),
    useRoleList: () => ({ data: [], isLoading: false, error: null }),
    useUpdateRole: () => mutation,
  };
});

const 角色详情: RoleDetail = {
  role: {
    id: 8,
    tenantId: 4,
    code: "ORG_OWNER",
    name: "企业所有者",
    scope: "ORGANIZATION",
    description: null,
    builtIn: true,
    status: "ACTIVE",
    createdAt: "2026-10-01T00:00:00Z",
    updatedAt: "2026-10-01T00:00:00Z",
  },
  permissions: ["iam:role:view"],
  menuCodes: [],
  parentRoles: [],
};

function renderPage(permissions: string[]) {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });

  return render(
    <QueryClientProvider client={queryClient}>
      <PermissionProvider permissions={permissions}>
        <MemoryRouter initialEntries={["/system/iam/roles/8"]}>
          <Routes>
            <Route path="/system/iam/roles/:roleId" element={<RoleDetailPage />} />
          </Routes>
        </MemoryRouter>
      </PermissionProvider>
    </QueryClientProvider>,
  );
}

describe("RoleDetailPage 菜单权限区块", () => {
  beforeEach(() => {
    apiSpies.menuTree.mockReset();
    toastSpies.error.mockReset();
  });

  it("没有角色管理权限时隐藏菜单 Tab 且不请求 M04 菜单树", async () => {
    apiSpies.menuTree.mockResolvedValue([]);

    renderPage(["iam:role:view", "system:menu:view"]);

    expect(await screen.findByRole("heading", { name: "企业所有者" })).toBeInTheDocument();
    expect(screen.queryByRole("tab", { name: "菜单权限" })).not.toBeInTheDocument();
    await waitFor(() => expect(apiSpies.menuTree).not.toHaveBeenCalled());
  });

  it("有角色管理和菜单查看权限时显示菜单 Tab 并请求 M04 菜单树", async () => {
    apiSpies.menuTree.mockResolvedValue([]);

    renderPage(["iam:role:view", "iam:role:manage", "system:menu:view"]);

    expect(await screen.findByRole("tab", { name: "菜单权限" })).toBeInTheDocument();
    await waitFor(() => expect(apiSpies.menuTree).toHaveBeenCalledOnce());
  });

  it("有角色管理权限但没有菜单查看权限时不显示 Tab 且不请求 M04", async () => {
    apiSpies.menuTree.mockResolvedValue([]);

    renderPage(["iam:role:view", "iam:role:manage"]);

    expect(await screen.findByRole("heading", { name: "企业所有者" })).toBeInTheDocument();
    expect(screen.queryByRole("tab", { name: "菜单权限" })).not.toBeInTheDocument();
    await waitFor(() => expect(apiSpies.menuTree).not.toHaveBeenCalled());
  });

  it("菜单树加载失败时通过全局提示报错，不把错误画进页面", async () => {
    apiSpies.menuTree.mockRejectedValue(new Error("BOOM"));

    renderPage(["iam:role:view", "iam:role:manage", "system:menu:view"]);

    expect(await screen.findByRole("heading", { name: "企业所有者" })).toBeInTheDocument();
    await waitFor(() =>
      expect(toastSpies.error).toHaveBeenCalledWith(
        `菜单目录加载失败：${String(new Error("BOOM"))}`,
        expect.anything(),
      ),
    );
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });
});

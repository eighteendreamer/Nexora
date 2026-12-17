import { render } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";

import { UserDetailPage } from "./UserDetailPage";
import type { Role, UserRole } from "../types";

const 角色列表: Role[] = [
  {
    id: 1,
    tenantId: 0,
    code: "PLATFORM_ADMIN",
    name: "平台管理员",
    scope: "PLATFORM",
    description: null,
    builtIn: true,
    status: "ACTIVE",
    createdAt: "2026-09-01T00:00:00Z",
    updatedAt: "2026-09-01T00:00:00Z",
  },
  {
    id: 2,
    tenantId: 4,
    code: "TENANT_OWNER",
    name: "租户所有者",
    scope: "TENANT",
    description: null,
    builtIn: true,
    status: "ACTIVE",
    createdAt: "2026-09-01T00:00:00Z",
    updatedAt: "2026-09-01T00:00:00Z",
  },
];

const 角色分配: UserRole[] = [
  {
    id: 2,
    userId: 3,
    roleId: 2,
    scopeType: "TENANT",
    scopeId: 4,
    dataScopeType: "ALL",
    dataScopeValue: null,
    grantedAt: "2026-09-23T00:00:00Z",
    grantedBy: "admin",
  },
];

vi.mock("../hooks/use-users", () => ({
  useUser: () => ({
    data: {
      id: 3,
      username: "gammaowner2",
      displayName: "Gamma 所有者2",
      email: null,
      phone: null,
      status: "ACTIVE",
      failedAttempts: 0,
      lockedUntil: null,
      lastLoginAt: null,
      createdAt: "2026-09-23T00:00:00Z",
      updatedAt: "2026-09-23T00:00:00Z",
    },
    isLoading: false,
    error: null,
    refetch: () => undefined,
  }),
  useUserRoles: () => ({
    data: 角色分配,
    isLoading: false,
    error: null,
    refetch: () => undefined,
  }),
  useUpdateUser: () => ({ mutate: () => undefined, isPending: false, reset: () => undefined }),
  useDisableUser: () => ({ mutate: () => undefined, isPending: false, reset: () => undefined }),
  useEnableUser: () => ({ mutate: () => undefined, isPending: false, reset: () => undefined }),
  useUnlockUser: () => ({ mutate: () => undefined, isPending: false, reset: () => undefined }),
  useResetPassword: () => ({ mutate: () => undefined, isPending: false, reset: () => undefined }),
  useAssignRole: () => ({ mutate: () => undefined, isPending: false, reset: () => undefined }),
  useRevokeRole: () => ({ mutate: () => undefined, isPending: false, reset: () => undefined }),
}));

vi.mock("../hooks/use-roles", () => ({
  useRoleList: () => ({ data: 角色列表, isLoading: false, error: null }),
  useGrantableRoles: () => ({ data: 角色列表, isLoading: false, error: null }),
}));

vi.mock("@/modules/organization/hooks/use-organizations", () => ({
  useOrganizationList: () => ({ data: { records: [] }, isLoading: false, error: null }),
}));

vi.mock("@/modules/organization/hooks/use-departments", () => ({
  useDepartmentList: () => ({ data: [], isLoading: false, error: null }),
}));

describe("UserDetailPage 的列表 key", () => {
  let errorSpy: ReturnType<typeof vi.spyOn>;

  beforeEach(() => {
    errorSpy = vi.spyOn(console, "error").mockImplementation(() => undefined);
  });

  afterEach(() => {
    errorSpy.mockRestore();
  });

  it("渲染用户详情不产生 React 重复 key 警告", () => {
    render(
      <PermissionProvider permissions={["iam:user:view", "iam:role:assign"]}>
        <MemoryRouter initialEntries={["/system/iam/users/3"]}>
          <Routes>
            <Route path="/system/iam/users/:userId" element={<UserDetailPage />} />
          </Routes>
        </MemoryRouter>
      </PermissionProvider>,
    );

    const 重复key警告 = errorSpy.mock.calls.filter((args: unknown[]) =>
      String(args[0] ?? "").includes("same key"),
    );
    expect(重复key警告).toHaveLength(0);
  });
});

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, render, screen } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { afterEach, describe, expect, it, vi } from "vitest";

import { PermissionProvider } from "@/app/permissions/PermissionProvider";
import { useAuthStore } from "@/modules/iam/auth/auth-store";

import { ConnectionsPage } from "./ConnectionsPage";

const spies = vi.hoisted(() => ({ servers: vi.fn(() => ({ data: { records: [] } })) }));
vi.mock("@/modules/server/hooks/use-servers", () => ({ useServers: spies.servers }));
vi.mock("../hooks/use-database", () => ({
  DATABASE_PAGE_SIZE: 20,
  useDatabaseConnections: () => ({
    data: { records: [], total: 0 },
    isLoading: false,
    error: null,
  }),
  useCreateConnection: () => ({}),
  useUpdateConnection: () => ({}),
  useDeleteConnection: () => ({}),
  useTestConnection: () => ({}),
}));

afterEach(cleanup);

function renderPage(tenantId: number) {
  useAuthStore.setState({ tenantId });
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  });
  return render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <PermissionProvider permissions={["database:connection:manage"]}>
          <ConnectionsPage />
        </PermissionProvider>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

describe("数据库连接的租户入口", () => {
  it("平台即使有管理权限也提示业务租户，页头和空态都不显示创建按钮", () => {
    renderPage(0);
    expect(screen.getByText("数据库连接归属业务租户")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "新建连接" })).not.toBeInTheDocument();
    expect(spies.servers).toHaveBeenLastCalledWith({ pageNumber: 1, pageSize: 100 }, false);
  });

  it("业务租户仍能从页头和空态创建连接", () => {
    renderPage(7);
    expect(screen.getAllByRole("button", { name: "新建连接" })).toHaveLength(2);
    expect(screen.queryByText("数据库连接归属业务租户")).not.toBeInTheDocument();
    expect(spies.servers).toHaveBeenLastCalledWith({ pageNumber: 1, pageSize: 100 }, true);
  });
});

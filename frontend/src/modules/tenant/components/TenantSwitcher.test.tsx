import { cleanup, render, screen } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import { useAuthStore } from "@/modules/iam/auth/auth-store";

import { TenantSwitcher } from "./TenantSwitcher";

const spies = vi.hoisted(() => ({ current: vi.fn() }));
vi.mock("../hooks/use-tenants", () => ({ useCurrentTenant: spies.current }));

beforeEach(() => {
  spies.current.mockReturnValue({ data: { id: 1, name: "Acme 演示租户" } });
});
afterEach(cleanup);

describe("租户上下文显示", () => {
  it("平台租户不会被业务租户数据伪装为 Acme", () => {
    useAuthStore.setState({ tenantId: 0 });
    render(<TenantSwitcher />);
    expect(screen.getByText("平台管理")).toBeInTheDocument();
    expect(screen.queryByText("Acme 演示租户")).not.toBeInTheDocument();
    expect(screen.queryByRole("button")).not.toBeInTheDocument();
  });

  it("缺少服务端租户时不猜测当前项", () => {
    useAuthStore.setState({ tenantId: null });
    render(<TenantSwitcher />);
    expect(screen.getByText("当前租户未知")).toBeInTheDocument();
    expect(screen.queryByText("Acme 演示租户")).not.toBeInTheDocument();
  });

  it("服务端当前租户匹配时展示业务租户名且没有跨租户切换入口", () => {
    useAuthStore.setState({ tenantId: 1 });
    render(<TenantSwitcher />);
    expect(screen.getByText("Acme 演示租户")).toBeInTheDocument();
    expect(spies.current).toHaveBeenCalledWith(1);
    expect(screen.queryByRole("button")).not.toBeInTheDocument();
  });

  it("名称响应归属不匹配时不沿用旧租户名称", () => {
    useAuthStore.setState({ tenantId: 2 });
    render(<TenantSwitcher />);
    expect(screen.getByText("当前租户未知")).toBeInTheDocument();
  });

  it("平台没有租户信息或查询失败时仍显示平台管理", () => {
    useAuthStore.setState({ tenantId: 0 });
    spies.current.mockReturnValue({ data: undefined, error: new Error("失败") });
    render(<TenantSwitcher />);
    expect(screen.getByText("平台管理")).toBeInTheDocument();
  });
});

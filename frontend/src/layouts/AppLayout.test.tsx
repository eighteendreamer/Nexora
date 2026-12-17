import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { Circle } from "lucide-react";
import { MemoryRouter, useLocation } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import type { ModuleNavItem } from "@/app/module-registry";
import { REGISTERED_MODULES } from "@/app/module-registry";
import { useAuthStore } from "@/modules/iam/auth/auth-store";

import { AppLayout } from "./AppLayout";

const mocks = vi.hoisted(() => ({ useModules: vi.fn() }));
vi.mock("@/app/use-modules", () => ({ useModules: mocks.useModules }));
vi.mock("@/modules/notification", () => ({ InboxBell: () => null }));
vi.mock("@/modules/tenant/components/TenantSwitcher", () => ({ TenantSwitcher: () => null }));

const navItems: ModuleNavItem[] = [
  { to: "/system/iam/users", label: "用户账号", icon: Circle },
  { to: "/system/iam/roles", label: "角色权限", icon: Circle },
  { to: "/organizations", label: "企业管理", icon: Circle },
  { to: "/projects", label: "项目", icon: Circle },
];

beforeEach(() => {
  localStorage.clear();
  // 默认按「已登录的业务租户」渲染：平台上下文的提示条只在 tenantId = 0 时出现
  useAuthStore.setState({ status: "anonymous", tenantId: null, permissions: [], menus: [] });
  mocks.useModules.mockReturnValue({ navItems, isLoading: false });
});
afterEach(cleanup);

function RouteProbe() {
  const location = useLocation();
  return <output data-testid="pathname">{location.pathname}</output>;
}

function renderAt(path: string) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <AppLayout />
      <RouteProbe />
    </MemoryRouter>,
  );
  return screen.getByRole("navigation", { name: "当前位置" });
}

describe("顶栏 shadcn Breadcrumb", () => {
  it("用有序列表保留分类与页面两级，并标记最后一级为当前页", () => {
    const breadcrumb = renderAt("/system/iam/users");
    expect(breadcrumb).toHaveAttribute("data-slot", "breadcrumb");
    const list = within(breadcrumb).getByRole("list");
    expect(
      within(list)
        .getAllByRole("listitem")
        .map((item) => item.textContent),
    ).toEqual(["权限与租户", "用户账号"]);
    const page = within(breadcrumb).getByText("用户账号");
    expect(page).toHaveAttribute("aria-current", "page");
    expect(page).toHaveAttribute("aria-disabled", "true");
    expect(page).not.toHaveAttribute("href");
    expect(breadcrumb.querySelectorAll("[data-slot=breadcrumb-separator]")).toHaveLength(1);
    for (const separator of breadcrumb.querySelectorAll("[data-slot=breadcrumb-separator]")) {
      expect(separator).toHaveAttribute("aria-hidden", "true");
    }
    expect(breadcrumb.querySelectorAll("a")).toHaveLength(0);
  });

  it("无独立页面的分组只显示文字，不提供下拉菜单或虚构链接", () => {
    const breadcrumb = renderAt("/system/iam/roles");
    for (const label of ["权限与租户"]) {
      const group = within(breadcrumb).getByText(label);
      expect(group.tagName).toBe("SPAN");
      expect(group).not.toHaveAttribute("aria-current");
      fireEvent.click(group);
    }
    expect(within(breadcrumb).queryByRole("button")).not.toBeInTheDocument();
    expect(breadcrumb.querySelector("[aria-haspopup]")).not.toBeInTheDocument();
    expect(screen.queryByRole("menu")).not.toBeInTheDocument();
    expect(breadcrumb.querySelector("a")).not.toBeInTheDocument();
    expect(screen.getByTestId("pathname")).toHaveTextContent("/system/iam/roles");
  });

  it("详情页只将对应页面渲染为普通链接，点击返回列表", () => {
    const breadcrumb = renderAt("/system/iam/users/1");
    const link = within(breadcrumb).getByRole("link", { name: "用户账号" });
    expect(link).toHaveAttribute("href", "/system/iam/users");
    expect(within(breadcrumb).getAllByRole("link")).toHaveLength(1);
    expect(within(breadcrumb).queryByRole("button")).not.toBeInTheDocument();
    fireEvent.click(link);
    expect(screen.getByTestId("pathname")).toHaveTextContent("/system/iam/users");
    expect(within(breadcrumb).getByText("用户账号")).toHaveAttribute("aria-current", "page");
  });

  it("两级菜单只显示一个分隔符", () => {
    const breadcrumb = renderAt("/projects/7");
    expect(
      within(breadcrumb)
        .getAllByRole("listitem")
        .map((item) => item.textContent),
    ).toEqual(["项目管理", "项目"]);
    expect(breadcrumb.querySelectorAll("[data-slot=breadcrumb-separator]")).toHaveLength(1);
    const link = within(breadcrumb).getByRole("link", { name: "项目" });
    expect(link).toHaveAttribute("href", "/projects");
    fireEvent.click(link);
    expect(screen.getByTestId("pathname")).toHaveTextContent("/projects");
    expect(within(breadcrumb).getByText("项目")).toHaveAttribute("aria-current", "page");
  });

  it("没有匹配菜单时显示工作台，不产生多余分隔符", () => {
    const breadcrumb = renderAt("/");
    expect(within(breadcrumb).getByText("工作台")).toHaveAttribute("aria-current", "page");
    expect(breadcrumb.querySelectorAll("[data-slot=breadcrumb-separator]")).toHaveLength(0);
  });
});

describe("侧栏工作台入口", () => {
  /** 侧栏导航（与顶栏面包屑的 `navigation` 同名，必须按 aria-label 区分）。 */
  function sidebar() {
    return screen.getByRole("navigation", { name: "主导航" });
  }

  it("⚠️ 首页入口必须存在于侧栏并指向 `/`（缺了它，业务页无法回到工作台）", () => {
    renderAt("/");
    expect(within(sidebar()).getByRole("link", { name: "工作台" })).toHaveAttribute("href", "/");
  });

  it("停留在首页时标记为当前页", () => {
    renderAt("/");
    expect(within(sidebar()).getByRole("link", { name: "工作台" })).toHaveAttribute(
      "aria-current",
      "page",
    );
  });

  it("离开首页后不再标记为当前页", () => {
    renderAt("/projects");
    expect(within(sidebar()).getByRole("link", { name: "工作台" })).not.toHaveAttribute(
      "aria-current",
    );
  });
});

describe("平台上下文的业务页提示条", () => {
  it("⚠️ 兜底链接必须指向真实登记的路由（曾写成 `/tenants`，点进去 404）", () => {
    // 现场：平台管理员（tenantId = 0）在业务页，提示条给了一条「去开通业务租户」的捷径。
    // 它的落点一度被写成 `/tenants`，而租户模块真实路由是 `/system/tenants` ——
    // 点一下就是整页 404，且**没有任何测试会红**（链接文案是对的，只是路径不存在）。
    useAuthStore.setState({ status: "authenticated", tenantId: 0 });
    renderAt("/projects");

    const link = screen.getByRole("link", { name: "前往租户管理开通业务租户" });
    expect(link).toHaveAttribute("href", "/system/tenants");

    // 反向钉住：这个路径必须是某个模块真实登记的侧栏入口，
    // 否则「改了个不存在的别名」会再次静默通过。
    const registered = REGISTERED_MODULES.flatMap((module) =>
      module.navItems.map((item) => item.to),
    );
    expect(registered).toContain("/system/tenants");
  });

  it("业务租户账号看不到该提示条", () => {
    useAuthStore.setState({ status: "authenticated", tenantId: 7 });
    renderAt("/projects");
    expect(
      screen.queryByRole("link", { name: "前往租户管理开通业务租户" }),
    ).not.toBeInTheDocument();
  });
});

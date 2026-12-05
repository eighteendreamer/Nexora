import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { Circle } from "lucide-react";
import { MemoryRouter, useLocation } from "react-router-dom";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import type { ModuleNavItem } from "@/app/module-registry";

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
  it("用有序列表保留三级菜单，并标记最后一级为当前页", () => {
    const breadcrumb = renderAt("/system/iam/users");
    expect(breadcrumb).toHaveAttribute("data-slot", "breadcrumb");
    const list = within(breadcrumb).getByRole("list");
    expect(
      within(list)
        .getAllByRole("listitem")
        .map((item) => item.textContent),
    ).toEqual(["平台管理", "身份与权限", "用户账号"]);
    const page = within(breadcrumb).getByText("用户账号");
    expect(page).toHaveAttribute("aria-current", "page");
    expect(page).toHaveAttribute("aria-disabled", "true");
    expect(page).not.toHaveAttribute("href");
    expect(breadcrumb.querySelectorAll("[data-slot=breadcrumb-separator]")).toHaveLength(2);
    for (const separator of breadcrumb.querySelectorAll("[data-slot=breadcrumb-separator]")) {
      expect(separator).toHaveAttribute("aria-hidden", "true");
    }
    expect(breadcrumb.querySelectorAll("a")).toHaveLength(0);
  });

  it("无独立页面的分组只显示文字，不提供下拉菜单或虚构链接", () => {
    const breadcrumb = renderAt("/system/iam/roles");
    for (const label of ["平台管理", "身份与权限"]) {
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
    ).toEqual(["我的工作", "项目"]);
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

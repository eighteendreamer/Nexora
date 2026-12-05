import { cleanup, render, screen, within } from "@testing-library/react";
import { Circle } from "lucide-react";
import { MemoryRouter } from "react-router-dom";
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
  { to: "/projects", label: "项目", icon: Circle },
];

beforeEach(() => {
  localStorage.clear();
  mocks.useModules.mockReturnValue({ navItems, isLoading: false });
});
afterEach(cleanup);

function renderAt(path: string) {
  render(
    <MemoryRouter initialEntries={[path]}>
      <AppLayout />
    </MemoryRouter>,
  );
  return screen.getByRole("navigation", { name: "当前位置" });
}

describe("顶栏 shadcn Breadcrumb", () => {
  it("用有序列表保留三级菜单，并标记最后一级为当前页", () => {
    const breadcrumb = renderAt("/system/iam/users/1");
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
    // 分组没有路由，不能为了样式生成无效链接。
    expect(breadcrumb.querySelectorAll("a")).toHaveLength(0);
  });

  it("两级菜单只显示一个分隔符", () => {
    const breadcrumb = renderAt("/projects/7");
    expect(
      within(breadcrumb)
        .getAllByRole("listitem")
        .map((item) => item.textContent),
    ).toEqual(["我的工作", "项目"]);
    expect(breadcrumb.querySelectorAll("[data-slot=breadcrumb-separator]")).toHaveLength(1);
    expect(within(breadcrumb).getByText("项目")).toHaveAttribute("aria-current", "page");
  });

  it("没有匹配菜单时显示工作台，不产生多余分隔符", () => {
    const breadcrumb = renderAt("/");
    expect(within(breadcrumb).getByText("工作台")).toHaveAttribute("aria-current", "page");
    expect(breadcrumb.querySelectorAll("[data-slot=breadcrumb-separator]")).toHaveLength(0);
  });
});

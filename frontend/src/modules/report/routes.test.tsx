import type { ReactElement } from "react";

import { createRoutesFromElements, matchRoutes } from "react-router-dom";
import { describe, expect, it } from "vitest";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { reportModule } from "./module";
import { reportRoutes } from "./routes";

/** M18 路由装配（3 页 + 每条带权限守卫 + 菜单不指向 404）。 */
describe("M18 路由装配", () => {
  const routes = createRoutesFromElements(reportRoutes);
  const PAGES = ["/reports", "/reports/datasets", "/reports/dashboards"];

  it("3 个页面都能解析到", () => {
    for (const path of PAGES) {
      expect(matchRoutes(routes, path), `${path} 解析不到`).not.toBeNull();
    }
  });

  it("⚠️ 每条路由都包着 RequirePermission", () => {
    for (const path of PAGES) {
      const element = matchRoutes(routes, path)?.at(-1)?.route.element;
      expect((element as ReactElement | undefined)?.type, `${path} 缺少权限守卫`).toBe(
        RequirePermission,
      );
    }
  });

  it("⚠️ 每个 navItem 都指向一条真实路由", () => {
    for (const item of reportModule.navItems) {
      expect(
        matchRoutes(routes, item.to),
        `${item.label} 指向的 ${item.to} 解析不到`,
      ).not.toBeNull();
    }
  });

  it("未注册的路径解析不到", () => {
    expect(matchRoutes(routes, "/reports/no-such")).toBeNull();
    expect(matchRoutes(routes, "/artifacts")).toBeNull();
  });
});

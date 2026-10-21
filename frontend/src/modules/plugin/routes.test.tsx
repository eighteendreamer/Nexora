import type { ReactElement } from "react";

import { createRoutesFromElements, matchRoutes } from "react-router-dom";
import { describe, expect, it } from "vitest";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { pluginModule } from "./module";
import { PLUGIN_PERMISSIONS } from "./permissions";
import { pluginRoutes } from "./routes";

/** M23 路由装配（2 页 + 每条带权限守卫 + 菜单不指向 404）。 */
describe("M23 路由装配", () => {
  const routes = createRoutesFromElements(pluginRoutes);
  const PAGES = ["/plugins", "/plugins/extension-points"];

  it("2 个页面都能解析到", () => {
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

  it("⚠️ 守卫用的权限点是 plugin:view", () => {
    expect(PLUGIN_PERMISSIONS.VIEW).toBe("plugin:view");
    for (const path of PAGES) {
      const element = matchRoutes(routes, path)?.at(-1)?.route.element as ReactElement<{
        permission: string;
      }>;
      expect(element.props.permission, `${path} 的权限点不对`).toBe(PLUGIN_PERMISSIONS.VIEW);
    }
  });

  it("⚠️ 每个 navItem 都指向一条真实存在的路由", () => {
    for (const item of pluginModule.navItems) {
      expect(matchRoutes(routes, item.to), `菜单 ${item.to} 指向 404`).not.toBeNull();
    }
  });

  it("权限点与后端逐字一致（2 个）", () => {
    expect(Object.values(PLUGIN_PERMISSIONS)).toEqual(["plugin:view", "plugin:manage"]);
  });
});

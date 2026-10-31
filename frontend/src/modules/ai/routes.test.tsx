import type { ReactElement } from "react";

import { createRoutesFromElements, matchRoutes } from "react-router-dom";
import { describe, expect, it } from "vitest";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { aiModule } from "./module";
import { AI_PERMISSIONS } from "./permissions";
import { aiRoutes } from "./routes";

/** M22 路由装配（3 页 + 每条带权限守卫 + 菜单不指向 404）。 */
describe("M22 路由装配", () => {
  const routes = createRoutesFromElements(aiRoutes);
  const PAGES = ["/ai", "/ai/ops", "/ai/sql"];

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

  it("⚠️ 守卫用的权限点是 ai:view（与 navItems 的映射一致）", () => {
    expect(AI_PERMISSIONS.VIEW).toBe("ai:view");
    for (const path of PAGES) {
      const element = matchRoutes(routes, path)?.at(-1)?.route.element as ReactElement<{
        permission: string;
      }>;
      expect(element.props.permission, `${path} 的权限点不对`).toBe(AI_PERMISSIONS.VIEW);
    }
  });

  it("⚠️ 每个 navItem 都指向一条真实存在的路由（菜单不能指向 404）", () => {
    for (const item of aiModule.navItems) {
      expect(matchRoutes(routes, item.to), `菜单 ${item.to} 指向 404`).not.toBeNull();
    }
  });

  it("权限点与后端 @RequiresPermission 逐字一致（4 个）", () => {
    expect(Object.values(AI_PERMISSIONS)).toEqual([
      "ai:view",
      // ⚠️ 平台级（O-58）：改名后租户角色不再持有它 ⇒ 「新建/编辑模型配置」按钮对租户隐藏
      "ai:platform:manage",
      "ai:invoke",
      "ai:sql:execute",
    ]);
  });
});

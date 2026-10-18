import type { ReactElement } from "react";

import { createRoutesFromElements, matchRoutes } from "react-router-dom";
import { describe, expect, it } from "vitest";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { deploymentModule } from "./module";
import { deploymentRoutes } from "./routes";

/**
 * M15 路由装配的单测（**不渲染页面**，只验证路由可被解析）。
 *
 * ## 它守的是什么
 *
 * 1. **4 个页面都真的挂上去了**（漏一条 = 该页 404）；
 * 2. **每条都带 `RequirePermission`**（漏一条 = 无权限者能打开页面 —— 前端唯一的门）；
 * 3. ⚠️ **每个 `navItem` 都指向一条真实存在的路由** ——
 *    这一条比「菜单有 3 项」更硬：M12 的教训是「交付了但没有任何界面入口」，
 *    而它的孪生缺陷是「菜单指向一个 404」。两者都只能靠守卫发现。
 */
describe("M15 路由装配", () => {
  const routes = createRoutesFromElements(deploymentRoutes);

  /** 4 个页面（⚠️ 与 `07-ui-pages.md` §二 的清单逐条对应）。 */
  const PAGES = ["/deploy", "/deploy/releases/42", "/deploy/targets", "/deploy/environments"];

  it("4 个页面都能解析到（漏一条 = 该页 404）", () => {
    for (const path of PAGES) {
      expect(matchRoutes(routes, path), `${path} 解析不到`).not.toBeNull();
    }
  });

  it("⚠️ 每条路由都包着 RequirePermission（前端唯一的门）", () => {
    for (const path of PAGES) {
      const element = matchRoutes(routes, path)?.at(-1)?.route.element;
      expect((element as ReactElement | undefined)?.type, `${path} 缺少权限守卫`).toBe(
        RequirePermission,
      );
    }
  });

  it("⚠️ 每个 navItem 都指向一条真实路由（防「菜单点了 404」）", () => {
    for (const item of deploymentModule.navItems) {
      expect(
        matchRoutes(routes, item.to),
        `菜单「${item.label}」指向的 ${item.to} 解析不到`,
      ).not.toBeNull();
    }
  });

  it("未注册的路径解析不到（与上面几条形成对照）", () => {
    expect(matchRoutes(routes, "/deploy/no-such-page")).toBeNull();
    // ⚠️ 也不能误吞别的模块的命名空间
    expect(matchRoutes(routes, "/ci")).toBeNull();
    // ⚠️ 「发布」与「发布详情」是两个页面：`/deploy/releases` 本身**没有**列表页
    expect(matchRoutes(routes, "/deploy/releases")).toBeNull();
  });

  it("⚠️ 4 个页面 / 3 个菜单项的对应关系是「下钻」而不是「缺入口」", () => {
    // 发布详情（releases/:id）**不进侧栏** —— 它从列表点进去（发起成功后也会跳转）；
    // 其余 3 个必须都在侧栏里（否则用户只能手敲 URL）。
    const navPaths = new Set(deploymentModule.navItems.map((item) => item.to));
    const listPages = PAGES.filter((path) => !path.includes("/42"));
    expect(listPages).toHaveLength(3);
    for (const path of listPages) {
      expect(navPaths.has(path), `${path} 没有侧栏入口`).toBe(true);
    }
  });
});

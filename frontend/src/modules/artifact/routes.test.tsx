import type { ReactElement } from "react";

import { createRoutesFromElements, matchRoutes } from "react-router-dom";
import { describe, expect, it } from "vitest";

import { RequirePermission } from "@/app/permissions/RequirePermission";

import { artifactModule } from "./module";
import { artifactRoutes } from "./routes";

/**
 * M16 路由装配的单测（**不渲染页面**，只验证路由可被解析）。
 *
 * ## 它守的是什么
 *
 * 1. **3 个页面都真的挂上去了**（漏一条 = 该页 404）；
 * 2. **每条都带 `RequirePermission`**（漏一条 = 无权限者能打开页面 —— 前端唯一的门）；
 * 3. ⚠️ **每个 `navItem` 都指向一条真实存在的路由** ——
 *    「交付了但没有任何界面入口」与「菜单指向一个 404」是同一族缺陷，都只能靠守卫发现；
 * 4. ⚠️⚠️ **`/artifacts/repositories` 必须命中仓库页，而不是被 `:id` 吃掉** ——
 *    这是本模块唯一有「静态段 vs 动态段」竞争的地方。
 */
describe("M16 路由装配", () => {
  const routes = createRoutesFromElements(artifactRoutes);

  /** 3 个页面（⚠️ 与 `07-ui-pages.md` §二 的清单逐条对应）。 */
  const PAGES = ["/artifacts", "/artifacts/42", "/artifacts/repositories"];

  it("3 个页面都能解析到（漏一条 = 该页 404）", () => {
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
    for (const item of artifactModule.navItems) {
      expect(
        matchRoutes(routes, item.to),
        `菜单「${item.label}」指向的 ${item.to} 解析不到`,
      ).not.toBeNull();
    }
  });

  it("⚠️⚠️ /artifacts/repositories 命中静态段（不能被 :id 吃掉）", () => {
    const matched = matchRoutes(routes, "/artifacts/repositories");
    expect(matched, "/artifacts/repositories 解析不到").not.toBeNull();
    const params = matched?.at(-1)?.params ?? {};
    // ⚠️ 若被 `:id` 吃掉，这里会是 { id: "repositories" } → 页面显示「制品不存在」
    expect(params.id, "静态段被动态段抢走了").toBeUndefined();
  });

  it("未注册的路径解析不到（与上面几条形成对照）", () => {
    expect(matchRoutes(routes, "/artifacts/no-such-page/extra")).toBeNull();
    // ⚠️ 也不能误吞别的模块的命名空间
    expect(matchRoutes(routes, "/deploy")).toBeNull();
    expect(matchRoutes(routes, "/ci")).toBeNull();
  });

  it("⚠️ 3 个页面 / 2 个菜单项的对应关系是「下钻」而不是「缺入口」", () => {
    const navPaths = new Set(artifactModule.navItems.map((item) => item.to));
    expect(navPaths.size).toBe(2);
    expect(navPaths.has("/artifacts")).toBe(true);
    expect(navPaths.has("/artifacts/repositories")).toBe(true);
    // 详情页是下钻 —— 它不在菜单里，但路由必须存在
    expect(navPaths.has("/artifacts/:id")).toBe(false);
    expect(matchRoutes(routes, "/artifacts/1")).not.toBeNull();
  });
});

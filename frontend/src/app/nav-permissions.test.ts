import { describe, expect, it } from "vitest";

import {
  filterNavItemsByPermission,
  NAV_PERMISSIONS,
  REGISTERED_MODULES,
  resolveNavItems,
  type ModuleNavItem,
} from "./module-registry";

/**
 * O-52：侧栏**按权限过滤**（2026-10-20 实现）。
 *
 * ## 它守的是什么
 *
 * 1. ⚠️ **每个 navItem 都有权限映射** —— 漏一个就「那个菜单永远显示」，
 *    而这**不报错、也没有现象**（`MEMORY.md` 1.8④：形状保证比自觉可靠）；
 * 2. 过滤语义：有映射且没权限 → **不显示**；无映射 → **显示**（`/profile` 等）；
 * 3. 空权限集 → 只剩无映射的入口（不会「一个都没有」到让人以为坏了）。
 */
describe("O-52 侧栏按权限过滤", () => {
  /** ⚠️ 刻意**不映射**的入口（谁都能看 / 权限点未核实）—— 白名单，改动要有理由。 */
  const UNMAPPED_BY_DESIGN = new Set([
    "/profile",
    "/system/feature-flags",
    "/system/custom-fields",
    "/system/themes",
  ]);

  it("⚠️ 每个 navItem 都有权限映射，或在刻意不映射的白名单里", () => {
    const missing = REGISTERED_MODULES.flatMap((module) => module.navItems)
      .map((item) => item.to)
      .filter((to) => NAV_PERMISSIONS[to] === undefined && !UNMAPPED_BY_DESIGN.has(to));
    expect(missing, `以下入口没有权限映射（会永远显示）：${missing.join("、")}`).toEqual([]);
  });

  it("映射里的路由都真的存在（防拼写错误导致映射失效）", () => {
    const known = new Set(REGISTERED_MODULES.flatMap((module) => module.navItems).map((i) => i.to));
    const orphans = Object.keys(NAV_PERMISSIONS).filter((to) => !known.has(to));
    expect(orphans, `以下映射指向不存在的入口：${orphans.join("、")}`).toEqual([]);
  });

  it("有映射且没权限 → 不显示", () => {
    const items: ModuleNavItem[] = [
      { to: "/reports", label: "报表", icon: () => null },
      { to: "/profile", label: "我的资料", icon: () => null },
    ];
    const visible = filterNavItemsByPermission(items, new Set(["report:view"]));
    expect(visible.map((item) => item.to)).toEqual(["/reports", "/profile"]);
  });

  it("⚠️ 无映射 → 始终显示（`/profile`）", () => {
    const items: ModuleNavItem[] = [{ to: "/profile", label: "我的资料", icon: () => null }];
    expect(filterNavItemsByPermission(items, new Set()).map((item) => item.to)).toEqual([
      "/profile",
    ]);
  });

  it("空权限集 → 只剩无映射的入口", () => {
    const all = resolveNavItems(undefined);
    const visible = filterNavItemsByPermission(all, new Set());
    expect(visible.every((item) => NAV_PERMISSIONS[item.to] === undefined)).toBe(true);
    expect(visible.length).toBeGreaterThan(0);
  });

  it("全权限集 → 与不过滤完全一致（防「过滤把该显示的也藏了」）", () => {
    const all = resolveNavItems(undefined);
    const allPermissions = new Set(Object.values(NAV_PERMISSIONS));
    expect(filterNavItemsByPermission(all, allPermissions)).toEqual(all);
  });
});

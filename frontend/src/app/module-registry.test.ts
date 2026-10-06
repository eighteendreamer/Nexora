import { createElement } from "react";
import { describe, expect, it } from "vitest";

import type { FrontendModule } from "@/app/module-registry";
import {
  REGISTERED_MODULES,
  resolveProjectSubRoutes,
  resolveProjectTabs,
} from "@/app/module-registry";

/**
 * 「项目详情页子路由」贡献机制的纯函数单测。
 *
 * 它守的是决策 D103 修复的核心：**别的模块能往项目详情页挂子路由**，
 * 而不必改 M06 的文件。若这条机制断了，M07 的需求 Tab 点击会 404。
 *
 * 这里注入一个「尚未交付」的模块来验证机制本身——不依赖 M07 的真实代码。
 */
const 需求模块: FrontendModule = {
  name: "requirement",
  artifact: "Nexora_Requirement",
  displayName: "需求",
  order: 65,
  navItems: [{ to: "/requirements", label: "需求", icon: () => null }],
  projectRoutes: [{ path: "requirements", element: createElement("div", null, "需求页") }],
};

describe("项目详情页子路由贡献机制", () => {
  it("M06 自己的页面也通过同一机制注册（只有一条装配路径）", () => {
    // 默认注册表里除 M06 的 6 条外，还有 M07 贡献的 2 条
    // （`requirements` / `requirements/tree`）、M08 贡献的 3 条
    // （`board` / `issues` / `tasks/tree`）、M09 贡献的 1 条
    // （`testcases`）与 M11 贡献的 1 条（`applications`）——
    // 它们正是「Tab 能贡献、路由不能」那个缺口在真实交付里的落点。
    //
    // ⚠️ 这是一条**精确清单**断言：新增模块贡献子路由时**必须**改这里。
    //    那是刻意的 —— 它让「多了一条子路由」成为一次**显式的**改动，
    //    而不是一个悄悄出现在别人项目页里的路由。
    expect(resolveProjectSubRoutes().map((route) => route.path)).toEqual([
      "overview",
      "cycles",
      "milestones",
      "members",
      "views",
      "settings",
      "requirements",
      "requirements/tree",
      "board",
      "issues",
      "tasks/tree",
      "testcases",
      "applications",
    ]);
  });

  it("注册一个新模块后，它的子路由能被解析到", () => {
    const paths = resolveProjectSubRoutes([...REGISTERED_MODULES, 需求模块]).map(
      (route) => route.path,
    );
    expect(paths).toContain("requirements");
    // 原有页面不受影响
    expect(paths).toContain("overview");
  });

  it("未贡献子路由的模块不引入空项", () => {
    const 无路由模块: FrontendModule = { ...需求模块, name: "task", projectRoutes: undefined };
    const routes = resolveProjectSubRoutes([...REGISTERED_MODULES, 无路由模块]);
    // 6（M06）+ 2（M07）+ 3（M08）+ 1（M09）+ 1（M11）
    // ——注入的模块没有 projectRoutes，因此不增加条数
    expect(routes).toHaveLength(13);
    expect(routes.every((route) => route.path.length > 0)).toBe(true);
  });

  it("⚠️ 项目 Tab 的 order **不得重复**（重复会让顺序由声明顺序决定）", () => {
    // ⚠️ 这条守卫是 2026-10-03 补的，起因是一个**真实存在的撞号**：
    //    M06 的「设置」与 M09 的「测试用例」都用了 `order: 90`。
    //    而 `resolveProjectTabs` 用的是稳定排序 → 同号时按 REGISTERED_MODULES 的声明顺序排
    //    → M06 在前 → 实际是「设置 → 测试用例」，即**「设置」跑到了中间**。
    //
    //    **它不报错**：两个 Tab 都在，只是顺序与直觉相反。
    //    而 M09 的文件注释当时写着「90 排在最后」—— 那个意图**没有实现**。
    const orders = resolveProjectTabs(undefined).map((tab) => tab.order);
    const duplicated = orders.filter((order, index) => orders.indexOf(order) !== index);
    expect(duplicated).toEqual([]);
  });

  it("⚠️ 「设置」必须是项目详情页的**最后一个** Tab", () => {
    // 补上面那条守卫的「语义」一半：不重复还不够，顺序也要对。
    // 「设置」是 M06 自己的 Tab，它的 order 应当**大于所有其它 Tab**。
    const tabs = resolveProjectTabs(undefined);
    const settings = tabs.find((tab) => tab.path === "settings");
    expect(settings).toBeDefined();
    const others = tabs.filter((tab) => tab.path !== "settings");
    for (const tab of others) {
      expect(settings!.order).toBeGreaterThan(tab.order);
    }
  });
});

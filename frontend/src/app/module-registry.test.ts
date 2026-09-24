import { createElement } from "react";
import { describe, expect, it } from "vitest";

import type { FrontendModule } from "@/app/module-registry";
import { REGISTERED_MODULES, resolveProjectSubRoutes } from "@/app/module-registry";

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
    // （`requirements` / `requirements/tree`）与 M08 贡献的 3 条
    // （`board` / `issues` / `tasks/tree`）——它们正是「Tab 能贡献、路由不能」
    // 那个缺口在真实交付里的落点。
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
    // 6（M06）+ 2（M07）+ 3（M08）——注入的模块没有 projectRoutes，因此不增加条数
    expect(routes).toHaveLength(11);
    expect(routes.every((route) => route.path.length > 0)).toBe(true);
  });
});

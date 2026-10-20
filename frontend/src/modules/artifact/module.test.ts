import { describe, expect, it } from "vitest";

import { REGISTERED_MODULES } from "@/app/module-registry";

import { artifactModule } from "./module";

/**
 * M16 模块描述符与「三处必须与后端一致」的守门（+ 侧栏入口）。
 *
 * ## 为什么值得为它写一个测试
 *
 * `name` / `artifact` / `order` 与后端不一致时**都不报错**：
 * | 字段 | 不一致的后果 |
 * |---|---|
 * | `name` | 后端禁用本模块时菜单**不消失**（`resolveNavItems` 按 `name` 过滤） |
 * | `artifact` | 模块管理页的展示名对不上 |
 * | `order` | 侧栏顺序与「模块管理页的顺序」不同，用户会认为其中一个是 Bug |
 *
 * ## ⚠️ 另一条守卫：**每个列表页都要有侧栏入口**
 *
 * 本模块有 **3 个页面**，但只有 **2 个 `navItems`** —— 制品详情是**下钻**
 * （`/artifacts/:id`，从列表点进去）。「恰好 2 项」把这个纪律固定下来：
 * **加列表页必须回来改这里**。
 */
describe("artifactModule 描述符与后端一致", () => {
  it("name / artifact / displayName / order 与后端 application.yml 逐字一致", () => {
    // backend/Nexora_App/src/main/resources/application.yml:
    //   artifact: { artifact: Nexora_Artifact, display-name: 制品, order: 170 }
    expect(artifactModule.name).toBe("artifact");
    expect(artifactModule.artifact).toBe("Nexora_Artifact");
    expect(artifactModule.displayName).toBe("制品");
    expect(artifactModule.order).toBe(170);
  });

  it("⚠️ navItems 恰好 2 项 —— 制品详情是下钻，不进侧栏（加列表页必须回来改这里）", () => {
    expect(artifactModule.navItems.map((item) => item.to)).toEqual([
      "/artifacts",
      "/artifacts/repositories",
    ]);
    expect(artifactModule.navItems.map((item) => item.label)).toEqual(["制品", "制品仓库"]);
  });

  it("⚠️ navItems 全部在本模块命名空间下且无重复", () => {
    const navPaths = new Set(artifactModule.navItems.map((item) => item.to));
    expect(navPaths.size, "navItems 不应有重复路径").toBe(artifactModule.navItems.length);
    for (const path of navPaths) {
      expect(path.startsWith("/artifacts"), `${path} 必须在本模块命名空间下`).toBe(true);
    }
  });

  it("⚠️ order 落在 M15（160）与 M17（180）之间 —— 侧栏顺序是有意的", () => {
    expect(artifactModule.order).toBeGreaterThan(160);
    expect(artifactModule.order).toBeLessThan(180);
  });

  it("已登记进 REGISTERED_MODULES", () => {
    expect(REGISTERED_MODULES.map((module) => module.name)).toContain("artifact");
  });

  it("模块短名不与其它模块重复", () => {
    const names = REGISTERED_MODULES.map((module) => module.name);
    expect(names.filter((name) => name === "artifact")).toHaveLength(1);
  });
});

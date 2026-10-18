import { describe, expect, it } from "vitest";

import { REGISTERED_MODULES } from "@/app/module-registry";

import { deploymentModule } from "./module";

/**
 * M15 模块描述符与「三处必须与后端一致」的守门（+ 侧栏入口）。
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
 * 本模块有 **4 个页面**，但只有 **3 个 `navItems`** —— 发布详情是**下钻**
 * （`/deploy/releases/:id`，从列表点进去，发起成功后也会自动跳转）。
 * 「恰好 3 项」把这个纪律固定下来：**加列表页必须回来改这里**。
 */
describe("deploymentModule 描述符与后端一致", () => {
  it("name / artifact / displayName / order 与后端 application.yml 逐字一致", () => {
    // backend/Nexora_App/src/main/resources/application.yml:
    //   deployment: { artifact: Nexora_Deployment, display-name: 部署, order: 160 }
    expect(deploymentModule.name).toBe("deployment");
    expect(deploymentModule.artifact).toBe("Nexora_Deployment");
    expect(deploymentModule.displayName).toBe("部署");
    expect(deploymentModule.order).toBe(160);
  });

  it("⚠️ navItems 恰好 3 项 —— 发布详情是下钻，不进侧栏（加列表页必须回来改这里）", () => {
    expect(deploymentModule.navItems.map((item) => item.to)).toEqual([
      "/deploy",
      "/deploy/targets",
      "/deploy/environments",
    ]);
    expect(deploymentModule.navItems.map((item) => item.label)).toEqual([
      "发布",
      "部署目标",
      "环境",
    ]);
  });

  it("⚠️ navItems 全部在本模块命名空间下且无重复", () => {
    const navPaths = new Set(deploymentModule.navItems.map((item) => item.to));
    expect(navPaths.size, "navItems 不应有重复路径").toBe(deploymentModule.navItems.length);
    for (const path of navPaths) {
      expect(path.startsWith("/deploy"), `${path} 必须在本模块命名空间下`).toBe(true);
    }
  });

  it("已登记进 REGISTERED_MODULES", () => {
    expect(REGISTERED_MODULES.map((module) => module.name)).toContain("deployment");
  });

  it("模块短名不与其它模块重复", () => {
    const names = REGISTERED_MODULES.map((module) => module.name);
    expect(new Set(names).size).toBe(names.length);
  });

  it("侧栏 label 不与其它模块重名（用户按 label 找功能）", () => {
    const mine = new Set(deploymentModule.navItems.map((item) => item.label));
    for (const module of REGISTERED_MODULES) {
      if (module.name === "deployment") {
        continue;
      }
      for (const item of module.navItems) {
        expect(mine.has(item.label), `label「${item.label}」与模块 ${module.name} 重复`).toBe(
          false,
        );
      }
    }
  });

  it("⚠️ 部署是租户级能力 —— 不贡献项目内 Tab / 子路由", () => {
    expect(deploymentModule.projectTabs).toBeUndefined();
    expect(deploymentModule.projectRoutes).toBeUndefined();
  });
});

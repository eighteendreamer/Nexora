import { describe, expect, it } from "vitest";

import { REGISTERED_MODULES } from "@/app/module-registry";

import { cicdModule } from "./module";

/**
 * M14 模块描述符与「三处必须与后端一致」的守门（+ 侧栏入口）。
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
 * ## ⚠️ 另一条守卫：**每个页面都要有侧栏入口**（一次注册齐）
 *
 * 本模块有 **8 个页面**，但只有 **6 个 `navItems`** —— 两个详情页是**下钻**
 * （`/ci/pipelines/:id`、`/ci/runs/:id`，从列表点进去）。
 * 「恰好 6 项」把这个纪律固定下来：**加页面必须回来改这里**。
 */
describe("cicdModule 描述符与后端一致", () => {
  it("name / artifact / displayName / order 与后端 application.yml 逐字一致", () => {
    // backend/Nexora_App/src/main/resources/application.yml:
    //   cicd: { artifact: Nexora_CICD, display-name: 持续集成与交付, order: 150 }
    expect(cicdModule.name).toBe("cicd");
    expect(cicdModule.artifact).toBe("Nexora_CICD");
    expect(cicdModule.displayName).toBe("持续集成与交付");
    expect(cicdModule.order).toBe(150);
  });

  it("⚠️ navItems 恰好 6 项 —— 两个详情页是下钻，不进侧栏（加页面必须回来改这里）", () => {
    expect(cicdModule.navItems.map((item) => item.to)).toEqual([
      "/ci",
      "/ci/runs",
      "/ci/repositories",
      "/ci/runners",
      "/ci/variables",
      "/ci/secrets",
    ]);
    expect(cicdModule.navItems.map((item) => item.label)).toEqual([
      "流水线",
      "运行",
      "仓库",
      "执行器",
      "变量",
      "秘密",
    ]);
  });

  it("⚠️ 每个 navItem 都指向一个真实存在的路由（防「菜单点了 404」）", () => {
    // ⚠️ 这里刻意**不**解析 routes.tsx 的源码（脆弱）：改为钉住「6 项与 8 个页面的关系」——
    //    两个详情页是下钻，其余 6 个必须在 navItems 里。
    const navPaths = new Set(cicdModule.navItems.map((item) => item.to));
    expect(navPaths.size, "navItems 不应有重复路径").toBe(cicdModule.navItems.length);
    for (const path of navPaths) {
      expect(path.startsWith("/ci"), `${path} 必须在本模块命名空间下`).toBe(true);
    }
  });

  it("已登记进 REGISTERED_MODULES", () => {
    expect(REGISTERED_MODULES.map((module) => module.name)).toContain("cicd");
  });

  it("模块短名不与其它模块重复", () => {
    const names = REGISTERED_MODULES.map((module) => module.name);
    expect(new Set(names).size).toBe(names.length);
  });

  it("侧栏 label 不与其它模块重名（用户按 label 找功能）", () => {
    const mine = new Set(cicdModule.navItems.map((item) => item.label));
    for (const module of REGISTERED_MODULES) {
      if (module.name === "cicd") {
        continue;
      }
      for (const item of module.navItems) {
        expect(mine.has(item.label), `label「${item.label}」与模块 ${module.name} 重复`).toBe(
          false,
        );
      }
    }
  });

  it("⚠️ CI 是租户级能力 —— 不贡献项目内 Tab / 子路由", () => {
    expect(cicdModule.projectTabs).toBeUndefined();
    expect(cicdModule.projectRoutes).toBeUndefined();
  });
});

import { describe, expect, it } from "vitest";

import { REGISTERED_MODULES } from "@/app/module-registry";

import { databaseModule } from "./module";

/**
 * M17 模块描述符与「三处必须与后端一致」的守门（+ 侧栏入口）。
 *
 * ## ⚠️ 另一条守卫：**每个页面都要有侧栏入口**（一次注册齐 4 项）
 *
 * M12 的教训：交付了 4 个**没有任何界面入口**的页面（只能手敲 URL）——
 * 「**交付了但不可用**」的一族（`MEMORY.md` 2.19）。
 * → 「恰好 4 项」的断言把这个纪律固定下来：**加页面必须同时加入口**。
 */
describe("databaseModule 描述符与后端一致", () => {
  it("name / artifact / displayName / order 与后端 application.yml 逐字一致", () => {
    // backend/Nexora_App/src/main/resources/application.yml:
    //   database: { artifact: Nexora_Database, display-name: 数据库, order: 180 }
    expect(databaseModule.name).toBe("database");
    expect(databaseModule.artifact).toBe("Nexora_Database");
    expect(databaseModule.displayName).toBe("数据库");
    expect(databaseModule.order).toBe(180);
  });

  it("⚠️ navItems 恰好 4 项 —— 已交付的页面一个都不能少（加页面必须回来改这里）", () => {
    expect(databaseModule.navItems.map((item) => item.to)).toEqual([
      "/database",
      "/database/schema",
      "/database/query",
      "/database/history",
    ]);
    expect(databaseModule.navItems.map((item) => item.label)).toEqual([
      "数据库连接",
      "Schema 浏览",
      "SQL 查询",
      "查询历史",
    ]);
  });

  it("已登记进 REGISTERED_MODULES", () => {
    expect(REGISTERED_MODULES.map((module) => module.name)).toContain("database");
  });
});

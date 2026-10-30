import { describe, expect, it } from "vitest";

import {
  filterNavItemsByPermission,
  NAV_PERMISSIONS,
  REGISTERED_MODULES,
} from "@/app/module-registry";

import { logModule } from "./module";
import { LOG_PERMISSIONS } from "./permissions";

/**
 * M13 模块描述符与「三处必须与后端一致」的守门（+ 侧栏入口）。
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
 * M12 的教训：交付了 4 个**没有任何界面入口**的页面（只能手敲 URL）——
 * 「**交付了但不可用**」的一族（`MEMORY.md` 2.19）。
 * → 「恰好 3 项」的断言把这个纪律固定下来：**加页面必须同时加入口**。
 */
describe("logModule 描述符与后端一致", () => {
  it("name / artifact / displayName / order 与后端 application.yml 逐字一致", () => {
    // backend/Nexora_App/src/main/resources/application.yml:
    //   log: { artifact: Nexora_Log, display-name: 日志, order: 140 }
    expect(logModule.name).toBe("log");
    expect(logModule.artifact).toBe("Nexora_Log");
    expect(logModule.displayName).toBe("日志");
    expect(logModule.order).toBe(140);
  });

  it("⚠️ navItems 恰好 3 项 —— 已交付的页面一个都不能少（加页面必须回来改这里）", () => {
    expect(logModule.navItems.map((item) => item.to)).toEqual([
      "/logs",
      "/logs/sources",
      "/logs/rules",
    ]);
    expect(logModule.navItems.map((item) => item.label)).toEqual([
      "日志检索",
      "日志源",
      "日志规则",
    ]);
  });

  it("⚠️ 三个入口都要求 log:view：没有它时侧栏一个都不显示", () => {
    // ⚠️ 猜错权限点会把本该显示的菜单藏起来（比「显示后 403」更糟）—— 逐项钉住映射。
    expect(logModule.navItems.map((item) => NAV_PERMISSIONS[item.to])).toEqual(
      logModule.navItems.map(() => LOG_PERMISSIONS.VIEW),
    );

    const withoutView = filterNavItemsByPermission(logModule.navItems, new Set(["task:view"]));
    expect(withoutView).toEqual([]);

    const withView = filterNavItemsByPermission(
      logModule.navItems,
      new Set([LOG_PERMISSIONS.VIEW]),
    );
    expect(withView.map((item) => item.to)).toEqual(logModule.navItems.map((item) => item.to));
  });

  it("已登记进 REGISTERED_MODULES", () => {
    expect(REGISTERED_MODULES.map((module) => module.name)).toContain("log");
  });

  it("模块短名不与其它模块重复", () => {
    const names = REGISTERED_MODULES.map((module) => module.name);
    expect(new Set(names).size).toBe(names.length);
  });

  it("侧栏 label 不与其它模块重名（用户按 label 找功能）", () => {
    const mine = new Set(logModule.navItems.map((item) => item.label));
    for (const module of REGISTERED_MODULES) {
      if (module.name === "log") {
        continue;
      }
      for (const item of module.navItems) {
        expect(mine.has(item.label), `label「${item.label}」与模块 ${module.name} 重复`).toBe(
          false,
        );
      }
    }
  });
});

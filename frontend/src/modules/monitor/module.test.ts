import { describe, expect, it } from "vitest";

import {
  filterNavItemsByPermission,
  NAV_PERMISSIONS,
  REGISTERED_MODULES,
} from "@/app/module-registry";

import { monitorModule } from "./module";
import { MONITOR_PERMISSIONS } from "./permissions";

/**
 * M12 模块描述符与「三处必须与后端一致」的守门（+ 侧栏入口）。
 *
 * ## 为什么值得为它写一个测试
 *
 * `name` / `artifact` / `order` 与后端不一致时**都不报错**：
 *
 * | 字段 | 不一致的后果 |
 * |---|---|---|
 * | `name` | 后端禁用本模块时菜单**不消失**（`resolveNavItems` 按 `name` 过滤） |
 * | `artifact` | 模块管理页的展示名对不上 |
 * | `order` | 侧栏顺序与「模块管理页的顺序」不同，用户会认为其中一个是 Bug |
 *
 * ## ⚠️ 另一条守卫：**每个页面都要有侧栏入口**（2026-10-12 补）
 *
 * 此前本模块只注册了 `/monitor` **一项**，而 `/monitor/applications`、
 * `/monitor/alerts`、`/monitor/rules`、`/monitor/containers` **没有任何界面入口**
 * —— 只能手敲 URL。⚠️ 这是「**交付了但不可用**」的一族（`MEMORY.md` 2.19）：
 * 页面都在、e2e 也全绿（它用**直接跳转 URL** 掩盖了缺口），而真实用户找不到。
 * → 下面的「恰好 5 项」断言把这个修复固定下来：**加页面必须同时加入口**。
 */
describe("monitorModule 描述符与后端一致", () => {
  it("name / artifact / displayName / order 与后端 application.yml 逐字一致", () => {
    // backend/Nexora_App/src/main/resources/application.yml:
    //   monitor: { artifact: Nexora_Monitor, display-name: 监控, order: 130 }
    expect(monitorModule.name).toBe("monitor");
    expect(monitorModule.artifact).toBe("Nexora_Monitor");
    expect(monitorModule.displayName).toBe("监控");
    expect(monitorModule.order).toBe(130);
  });

  it("⚠️ navItems 恰好 5 项 —— 已交付的页面一个都不能少（加页面必须回来改这里）", () => {
    expect(monitorModule.navItems.map((item) => item.to)).toEqual([
      "/monitor",
      "/monitor/containers",
      "/monitor/applications",
      "/monitor/alerts",
      "/monitor/rules",
    ]);
    expect(monitorModule.navItems.map((item) => item.label)).toEqual([
      "监控",
      "容器监控",
      "应用探测",
      "监控告警",
      "告警规则",
    ]);
  });

  it("⚠️ 五个入口都要求 monitor:view：没有它时侧栏一个都不显示", () => {
    // ⚠️ 猜错权限点会把本该显示的菜单藏起来（比「显示后 403」更糟）—— 逐项钉住映射。
    expect(monitorModule.navItems.map((item) => NAV_PERMISSIONS[item.to])).toEqual(
      monitorModule.navItems.map(() => MONITOR_PERMISSIONS.VIEW),
    );

    const withoutView = filterNavItemsByPermission(monitorModule.navItems, new Set(["task:view"]));
    expect(withoutView).toEqual([]);

    const withView = filterNavItemsByPermission(
      monitorModule.navItems,
      new Set([MONITOR_PERMISSIONS.VIEW]),
    );
    expect(withView.map((item) => item.to)).toEqual(monitorModule.navItems.map((item) => item.to));
  });

  it("已登记进 REGISTERED_MODULES", () => {
    expect(REGISTERED_MODULES.map((module) => module.name)).toContain("monitor");
  });

  it("模块短名不与其它模块重复", () => {
    const names = REGISTERED_MODULES.map((module) => module.name);
    expect(new Set(names).size).toBe(names.length);
  });

  it("侧栏 order 不与其它模块重复（重复会让顺序不确定）", () => {
    const orders = REGISTERED_MODULES.map((module) => module.order);
    expect(new Set(orders).size).toBe(orders.length);
  });

  it("侧栏 label 不与其它模块的入口重名（用户按名字找页面）", () => {
    const mine = new Set(monitorModule.navItems.map((item) => item.label));
    const others = REGISTERED_MODULES.filter((module) => module.name !== "monitor").flatMap(
      (module) => module.navItems.map((item) => item.label),
    );
    const collisions = others.filter((label) => mine.has(label));
    expect(collisions).toEqual([]);
  });
});

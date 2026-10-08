import { describe, expect, it } from "vitest";

import {
  REGISTERED_MODULES,
  resolveProjectSubRoutes,
  resolveProjectTabs,
} from "@/app/module-registry";

import { RESOURCE_PATHS, serverDetailPath, serverTerminalPath } from "./lib/resource-paths";
import { resourceModule } from "./module";
import { RESOURCE_PERMISSIONS } from "./permissions";

/**
 * M11 模块描述符与「三处必须与后端一致」的守门。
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
 * ⚠️ **M09 交付时 `order` 推错过**（按「M08 是 80，那 +10 就是 90」推的，
 * 而后端实际是 100）。**M11 是先读 `application.yml` 得到的 120**，
 * 这条断言把这个「先读后写」的结论固定下来。
 *
 * ## 另外守三件容易漂移的事
 *
 * 1. **`REGISTERED_MODULES` 里真的有 `resource`**：登记是本模块**唯一**的
 *    跨模块改动，漏掉它不会报错 —— 只是菜单里没有入口；
 * 2. **`projectTabs` / `projectRoutes` 必须成对存在**：只贡献 Tab 不贡献路由，
 *    用户点 Tab 会 **404**；
 * 3. **Tab 的 `order` 不与其它模块撞序** —— 撞序**不报错**，
 *    只表现为「两个 Tab 的顺序不确定」。
 */
describe("resourceModule 描述符与后端一致", () => {
  it("name / artifact / displayName / order 与后端 application.yml 逐字一致", () => {
    // backend/Nexora_App/src/main/resources/application.yml:
    //   resource: { artifact: Nexora_Resource, display-name: 资源发现, order: 120 }
    expect(resourceModule.name).toBe("resource");
    expect(resourceModule.artifact).toBe("Nexora_Resource");
    expect(resourceModule.displayName).toBe("资源发现");
    expect(resourceModule.order).toBe(120);
  });

  it("navItems 有两个入口：资源发现 + 应用", () => {
    // ⚠️ 两个入口是刻意的：机器视角 vs 业务视角（07-ui-pages §五）
    expect(resourceModule.navItems).toHaveLength(2);
    expect(resourceModule.navItems.map((item) => item.to)).toEqual([
      "/resources",
      "/resources/applications",
    ]);
  });

  it("已登记进 REGISTERED_MODULES", () => {
    expect(REGISTERED_MODULES.map((module) => module.name)).toContain("resource");
  });

  it("模块短名不与其它模块重复", () => {
    const names = REGISTERED_MODULES.map((module) => module.name);
    expect(new Set(names).size).toBe(names.length);
  });

  it("侧栏 order 不与其它模块重复（重复会让顺序不确定）", () => {
    const orders = REGISTERED_MODULES.map((module) => module.order);
    expect(new Set(orders).size).toBe(orders.length);
  });
});

describe("应用归属于项目（与 M10 不同：本模块有 projectTabs）", () => {
  it("有 projectTabs，且指向 applications", () => {
    expect(resourceModule.projectTabs).toHaveLength(1);
    expect(resourceModule.projectTabs?.[0]?.path).toBe("applications");
    expect(resourceModule.projectTabs?.[0]?.permission).toBe(RESOURCE_PERMISSIONS.VIEW);
  });

  it("⚠️⚠️ Tab 与路由必须成对 —— 只贡献 Tab 会让用户点出 404", () => {
    expect(resourceModule.projectRoutes).toHaveLength(1);
    expect(resourceModule.projectRoutes?.[0]?.path).toBe("applications");
  });

  it("Tab 被 resolveProjectTabs 收集到", () => {
    const tabs = resolveProjectTabs(undefined);
    expect(tabs.filter((tab) => tab.path === "applications")).toHaveLength(1);
  });

  it("子路由被 resolveProjectSubRoutes 收集到", () => {
    const routes = resolveProjectSubRoutes();
    expect(routes.filter((route) => route.path === "applications")).toHaveLength(1);
  });

  it("⚠️⚠️ Tab 的 order 不与其它模块撞序（撞序不报错，只表现为顺序不确定）", () => {
    const orders = resolveProjectTabs(undefined).map((tab) => tab.order);
    expect(new Set(orders).size).toBe(orders.length);
  });
});

describe("路径常量", () => {
  it("五个页面的路径与契约一致", () => {
    expect(RESOURCE_PATHS.resources).toBe("/resources");
    expect(RESOURCE_PATHS.docker).toBe("/resources/docker");
    expect(RESOURCE_PATHS.nginx).toBe("/resources/nginx");
    expect(RESOURCE_PATHS.processes).toBe("/resources/processes");
    expect(RESOURCE_PATHS.applications).toBe("/resources/applications");
  });

  it("⚠️ 终端与服务器详情**跳到 M10 的页面**（不新造路径）", () => {
    expect(serverTerminalPath(12)).toBe("/servers/12/terminal");
    expect(serverDetailPath(12)).toBe("/servers/12");
  });
});

describe("权限点常量", () => {
  it("恰好 11 个（与 05-permission-matrix.md §三 一致）", () => {
    expect(Object.values(RESOURCE_PERMISSIONS)).toHaveLength(11);
  });

  it("⚠️ 全部权限点都以 resource: 开头", () => {
    for (const permission of Object.values(RESOURCE_PERMISSIONS)) {
      expect(permission.startsWith("resource:")).toBe(true);
    }
  });

  it("⚠️ 全部权限点都是 2–3 段（四段无法注册，且报错发生在启动时）", () => {
    for (const permission of Object.values(RESOURCE_PERMISSIONS)) {
      const segments = permission.split(":").length;
      expect(segments).toBeGreaterThanOrEqual(2);
      expect(segments).toBeLessThanOrEqual(3);
    }
  });

  it("没有重复的权限点值", () => {
    const values = Object.values(RESOURCE_PERMISSIONS);
    expect(new Set(values).size).toBe(values.length);
  });

  it("⚠️⚠️ 没有 resource:container:terminal —— 终端复用 M10 的 server:terminal", () => {
    // 新造一个会让「打开同一个终端」有两个权限点，
    // 而用户配了一个、另一个没配时表现为「M10 的终端页能开、从容器页跳过去却是 403」，且不报错
    const values = Object.values(RESOURCE_PERMISSIONS);
    expect(values).not.toContain("resource:container:terminal");
    expect(values.some((value) => value.includes("terminal"))).toBe(false);
  });

  it("⚠️ 日志与详情是**独立**权限点（它们从被管的机器上取原始数据）", () => {
    expect(RESOURCE_PERMISSIONS.CONTAINER_LOGS).toBe("resource:container:logs");
    expect(RESOURCE_PERMISSIONS.CONTAINER_INSPECT).toBe("resource:container:inspect");
  });
});

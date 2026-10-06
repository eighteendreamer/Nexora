import { describe, expect, it } from "vitest";

import { REGISTERED_MODULES, resolveProjectTabs } from "@/app/module-registry";

import { SERVER_PATHS } from "./lib/server-paths";
import { serverModule } from "./module";
import { SERVER_PERMISSIONS } from "./permissions";

/**
 * M10 模块描述符与「三处必须与后端一致」的守门。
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
 * 而后端实际是 100）。**M10 是先读 `application.yml` 得到的 110**，
 * 这条断言把这个「先读后写」的结论固定下来。
 *
 * ## 另外守两件容易漂移的事
 *
 * 1. **`REGISTERED_MODULES` 里真的有 `server`**：登记是本模块**唯一**的
 *    跨模块改动，漏掉它不会报错 —— 只是菜单里没有「服务器」入口。
 * 2. **没有 `projectTabs`**：服务器不属于任何项目（`00-scope.md` §1.2 明确「不纳入」）。
 *    挂一个 Tab 会暗示「这个项目有服务器」，而那是**错的** ——
 *    而它同样**不报错**，只表现为「项目详情页多了一个永远为空的 Tab」。
 */
describe("serverModule 描述符与后端一致", () => {
  it("name / artifact / displayName / order 与后端 application.yml 逐字一致", () => {
    // backend/Nexora_App/src/main/resources/application.yml:
    //   server: { artifact: Nexora_Server, display-name: 服务器, order: 110 }
    expect(serverModule.name).toBe("server");
    expect(serverModule.artifact).toBe("Nexora_Server");
    expect(serverModule.displayName).toBe("服务器");
    expect(serverModule.order).toBe(110);
  });

  it("navItems 只有一个入口，指向 /servers", () => {
    expect(serverModule.navItems).toHaveLength(1);
    expect(serverModule.navItems[0]?.to).toBe(SERVER_PATHS.list);
    expect(serverModule.navItems[0]?.to).toBe("/servers");
  });

  it("已登记进 REGISTERED_MODULES", () => {
    expect(REGISTERED_MODULES.map((module) => module.name)).toContain("server");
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

describe("服务器不属于任何项目", () => {
  it("没有 projectTabs", () => {
    // 挂一个「服务器」Tab 会暗示「这个项目有服务器」——
    // 而 §20 无此关联，00-scope.md §1.2 明确「不纳入」
    expect(serverModule.projectTabs).toBeUndefined();
  });

  it("没有 projectRoutes", () => {
    expect(serverModule.projectRoutes).toBeUndefined();
  });

  it("项目详情页的 Tab 里没有 server 模块贡献的项", () => {
    const tabs = resolveProjectTabs(undefined);
    expect(tabs.filter((tab) => tab.requiresModule === "server")).toHaveLength(0);
  });
});

describe("路径常量", () => {
  it("四个页面的路径与契约一致", () => {
    expect(SERVER_PATHS.list).toBe("/servers");
    expect(SERVER_PATHS.detail(12)).toBe("/servers/12");
    expect(SERVER_PATHS.terminal(12)).toBe("/servers/12/terminal");
    expect(SERVER_PATHS.files(12)).toBe("/servers/12/files");
  });

  it("WebSocket 前缀不是 /api/v1（两套前缀）", async () => {
    const { SERVER_WS_BASE } = await import("./lib/server-paths");
    // REST 的 /api/v1 由 api-client 统一加；WS 自己带 /ws
    expect(SERVER_WS_BASE).toBe("/ws");
  });
});

describe("权限点常量", () => {
  it("恰好 23 个（与 05-permission-matrix.md §三 一致）", () => {
    expect(Object.values(SERVER_PERMISSIONS)).toHaveLength(23);
  });

  it("§13 明列的三个**不能改名**，且 terminal / restart 是两段", () => {
    expect(SERVER_PERMISSIONS.VIEW).toBe("server:view");
    expect(SERVER_PERMISSIONS.TERMINAL).toBe("server:terminal");
    expect(SERVER_PERMISSIONS.RESTART).toBe("server:restart");
  });

  it("全部权限点都是 2–3 段（四段无法注册，且报错发生在启动时）", () => {
    for (const permission of Object.values(SERVER_PERMISSIONS)) {
      expect(permission.split(":").length).toBeGreaterThanOrEqual(2);
      expect(permission.split(":").length).toBeLessThanOrEqual(3);
    }
  });

  it("全部权限点都以 server: 开头", () => {
    for (const permission of Object.values(SERVER_PERMISSIONS)) {
      expect(permission.startsWith("server:")).toBe(true);
    }
  });

  it("没有重复的权限点值", () => {
    const values = Object.values(SERVER_PERMISSIONS);
    expect(new Set(values).size).toBe(values.length);
  });
});

import { describe, expect, it } from "vitest";

import { NAV_PERMISSIONS, REGISTERED_MODULES } from "@/app/module-registry";

import { aiModule } from "./module";

/**
 * M22 模块描述符与「三处必须与后端一致」的守门。
 *
 * ⚠️ 侧栏**恰好 3 项**（`07` §1.1）—— AI Report **没有独立页面**。
 */
describe("aiModule 描述符与后端一致", () => {
  it("name / artifact / displayName / order 与 application.yml 逐字一致", () => {
    expect(aiModule.name).toBe("ai");
    expect(aiModule.artifact).toBe("Nexora_AI");
    expect(aiModule.displayName).toBe("人工智能");
    expect(aiModule.order).toBe(230);
  });

  it("⚠️ navItems 恰好 3 项（AI Report 是 M18 表单上的按钮，不是页面）", () => {
    expect(aiModule.navItems.map((item) => item.to)).toEqual(["/ai", "/ai/ops", "/ai/sql"]);
    expect(aiModule.navItems.map((item) => item.label)).toEqual([
      "人工智能",
      "智能分析",
      "智能 SQL",
    ]);
  });

  it("⚠️ navItems 全在 /ai 命名空间下且无重复", () => {
    const paths = new Set(aiModule.navItems.map((item) => item.to));
    expect(paths.size).toBe(aiModule.navItems.length);
    for (const path of paths) {
      expect(path.startsWith("/ai")).toBe(true);
    }
  });

  it("⚠️ 三个入口都映射到 ai:view（否则成员看不到「平台配了什么、花了多少」）", () => {
    for (const item of aiModule.navItems) {
      expect(NAV_PERMISSIONS[item.to], `${item.to} 没有权限映射`).toBe("ai:view");
    }
  });

  it("已登记进 REGISTERED_MODULES", () => {
    expect(REGISTERED_MODULES.map((module) => module.name)).toContain("ai");
  });
});

import { describe, expect, it } from "vitest";

import { NAV_PERMISSIONS, REGISTERED_MODULES } from "@/app/module-registry";

import { pluginModule } from "./module";

/**
 * M23 模块描述符与「三处必须与后端一致」的守门。
 *
 * ⚠️ `artifact` 是 **`Nexora_Plugin_API`**（不是 `Nexora_Plugin`）——
 * 骨架目录在 `backend/plugins/`，名字带 `_API`。
 */
describe("pluginModule 描述符与后端一致", () => {
  it("name / artifact / displayName / order 与 application.yml 逐字一致", () => {
    expect(pluginModule.name).toBe("plugin");
    expect(pluginModule.artifact).toBe("Nexora_Plugin_API");
    expect(pluginModule.displayName).toBe("插件");
    expect(pluginModule.order).toBe(240);
  });

  it("⚠️ navItems 恰好 2 项", () => {
    expect(pluginModule.navItems.map((item) => item.to)).toEqual([
      "/plugins",
      "/plugins/extension-points",
    ]);
    expect(pluginModule.navItems.map((item) => item.label)).toEqual(["插件", "扩展点"]);
  });

  it("⚠️ navItems 全在 /plugins 命名空间下且无重复", () => {
    const paths = new Set(pluginModule.navItems.map((item) => item.to));
    expect(paths.size).toBe(pluginModule.navItems.length);
    for (const path of paths) {
      expect(path.startsWith("/plugins")).toBe(true);
    }
  });

  it("⚠️ 两个入口都映射到 plugin:view", () => {
    for (const item of pluginModule.navItems) {
      expect(NAV_PERMISSIONS[item.to], `${item.to} 没有权限映射`).toBe("plugin:view");
    }
  });

  it("已登记进 REGISTERED_MODULES", () => {
    expect(REGISTERED_MODULES.map((module) => module.name)).toContain("plugin");
  });
});

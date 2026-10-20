import { describe, expect, it } from "vitest";

import { REGISTERED_MODULES } from "@/app/module-registry";

import { reportModule } from "./module";

/**
 * M18 模块描述符与「三处必须与后端一致」的守门。
 *
 * ⚠️ 侧栏**恰好 3 项**（§34 的 `## 数据` 段：Dataset / Report / Dashboard）。
 */
describe("reportModule 描述符与后端一致", () => {
  it("name / artifact / displayName / order 与 application.yml 逐字一致", () => {
    expect(reportModule.name).toBe("report");
    expect(reportModule.artifact).toBe("Nexora_Report");
    expect(reportModule.displayName).toBe("报表");
    expect(reportModule.order).toBe(190);
  });

  it("⚠️ navItems 恰好 3 项（§34 给了三项，都是列表页）", () => {
    expect(reportModule.navItems.map((item) => item.to)).toEqual([
      "/reports",
      "/reports/datasets",
      "/reports/dashboards",
    ]);
    expect(reportModule.navItems.map((item) => item.label)).toEqual(["报表", "数据集", "看板"]);
  });

  it("⚠️ navItems 全在 /reports 命名空间下且无重复", () => {
    const paths = new Set(reportModule.navItems.map((item) => item.to));
    expect(paths.size).toBe(reportModule.navItems.length);
    for (const path of paths) {
      expect(path.startsWith("/reports")).toBe(true);
    }
  });

  it("已登记进 REGISTERED_MODULES", () => {
    expect(REGISTERED_MODULES.map((module) => module.name)).toContain("report");
  });
});

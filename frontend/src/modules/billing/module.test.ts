import { describe, expect, it } from "vitest";

import { NAV_PERMISSIONS, REGISTERED_MODULES } from "@/app/module-registry";

import { billingModule } from "./module";

/**
 * M21 模块描述符与「三处必须与后端一致」的守门。
 *
 * ⚠️ 侧栏**恰好 3 项**（`07` §1.1）。
 */
describe("billingModule 描述符与后端一致", () => {
  it("name / artifact / displayName / order 与 application.yml 逐字一致", () => {
    expect(billingModule.name).toBe("billing");
    expect(billingModule.artifact).toBe("Nexora_Billing");
    expect(billingModule.displayName).toBe("计费");
    // ⚠️ 220 是 application.yml 的实测值（07 初稿写 210，已回写更正）
    expect(billingModule.order).toBe(220);
  });

  it("⚠️ navItems 恰好 3 项（07 §1.1）", () => {
    expect(billingModule.navItems.map((item) => item.to)).toEqual([
      "/billing",
      "/billing/catalog",
      "/billing/invoices",
    ]);
    expect(billingModule.navItems.map((item) => item.label)).toEqual([
      "计费",
      "商品与套餐",
      "账单",
    ]);
  });

  it("⚠️ navItems 全在 /billing 命名空间下且无重复", () => {
    const paths = new Set(billingModule.navItems.map((item) => item.to));
    expect(paths.size).toBe(billingModule.navItems.length);
    for (const path of paths) {
      expect(path.startsWith("/billing")).toBe(true);
    }
  });

  it("⚠️ 三个入口都映射到 billing:view（否则成员看不到「我们欠多少钱」）", () => {
    for (const item of billingModule.navItems) {
      expect(NAV_PERMISSIONS[item.to], `${item.to} 没有权限映射`).toBe("billing:view");
    }
  });

  it("已登记进 REGISTERED_MODULES", () => {
    expect(REGISTERED_MODULES.map((module) => module.name)).toContain("billing");
  });
});

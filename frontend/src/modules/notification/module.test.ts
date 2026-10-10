import { describe, expect, it } from "vitest";

import { REGISTERED_MODULES } from "@/app/module-registry";

import { notificationModule } from "./module";
import { NOTIFICATION_PERMISSIONS } from "./permissions";

/**
 * M20 模块描述符与「三处必须与后端一致」的守门。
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
 * ⚠️ **M09 交付时 `order` 推错过**（按「M08 是 80，那 +10 就是 90」推，而后端实际是 100）。
 * **M20 的 `order: 210` 是先读 `application.yml` 得到的**，这条断言把那个结论固定下来。
 */
describe("notificationModule 描述符与后端一致", () => {
  it("name / artifact / displayName / order 与后端 application.yml 逐字一致", () => {
    // backend/Nexora_App/src/main/resources/application.yml:
    //   notification: { artifact: Nexora_Notification, display-name: 通知, order: 210 }
    expect(notificationModule.name).toBe("notification");
    expect(notificationModule.artifact).toBe("Nexora_Notification");
    expect(notificationModule.displayName).toBe("通知");
    expect(notificationModule.order).toBe(210);
  });

  it("⚠️ 菜单只有一项，且路径是 /system/notifications（§34 的「系统」段落）", () => {
    // ⚠️ §34 只给了「Notifications」**一个词** —— 拆成多个入口 = 擅自扩清单。
    // ⚠️ 也不能挂在「工作台 → Alerts」下：那是 M12 监控的告警，**同名但不同归属**。
    expect(notificationModule.navItems).toHaveLength(1);
    expect(notificationModule.navItems[0]?.to).toBe("/system/notifications");
    expect(notificationModule.navItems[0]?.label).toBe("通知");
  });

  it("⚠️ 已登记进 REGISTERED_MODULES（漏掉不报错，只是菜单里没有入口）", () => {
    expect(REGISTERED_MODULES.map((module) => module.name)).toContain("notification");
  });

  it("⚠️ 收件箱**不在** navItems 里（它是顶栏组件，不是页面）", () => {
    const paths = notificationModule.navItems.map((item) => item.to);
    expect(paths.some((path) => path.includes("inbox"))).toBe(false);
  });

  it("⚠️ 权限点恰好 5 个，且与后端逐字一致", () => {
    expect(Object.values(NOTIFICATION_PERMISSIONS).sort()).toEqual(
      [
        "notification:preference",
        "notification:provider:manage",
        "notification:send",
        "notification:template:manage",
        "notification:view",
      ].sort(),
    );
  });

  it("⚠️⚠️ 没有「收件箱」的权限点（它是登录用户的固有能力）", () => {
    // 加一个 `notification:inbox` 会让**每个新用户**都要被授予它，
    // 而「看自己的收件箱」本来就不该是一件需要授权的事（05 §一）
    expect(Object.values(NOTIFICATION_PERMISSIONS).some((code) => code.includes("inbox"))).toBe(
      false,
    );
  });
});

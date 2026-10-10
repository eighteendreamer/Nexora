import { BellRing } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

/**
 * Nexora_Notification 前端模块描述符。
 *
 * ## ⚠️ 三处必须与后端一致（**不一致都不报错，只是行为悄悄不对**）
 *
 * | 字段 | 值 | 不一致的后果 |
 * |---|---|---|
 * | `name` | `"notification"` | `resolveNavItems` 用 `name` 做启用过滤 → 后端禁用本模块时**菜单不消失** |
 * | `artifact` | `"Nexora_Notification"` | 模块管理页（M04）的展示名对不上 |
 * | `order` | `210` | 侧栏顺序与模块管理页的顺序不同，而用户会认为其中一个是 Bug |
 *
 * ⚠️ **`order: 210` 是「先读后写」而不是推断的** —— 来自
 * `backend/Nexora_App/src/main/resources/application.yml` 的
 * `nexora.modules.notification.order: 210`（**实测读出**）。
 * M09 在这一处推错过（按「M08 是 80，那 +10 就是 90」推，而实际是 100）——
 * 而它**不报错**，只表现为侧栏顺序不同。`module.test.ts` 守住这个结论。
 *
 * ## ⚠️ 菜单路径是 `/system/notifications`
 *
 * 与 `07-ui-pages.md` §一 的归位一致：本模块在 §34 的**「系统」**段落
 * （不是「工作台」的 `Alerts` —— 那是 M12 监控的告警，**同名但不同归属**）。
 * 也与 M03/M04 的 `/system/*` 前缀同形。
 *
 * ## ⚠️ 收件箱**不在** `navItems` 里
 *
 * 它是顶栏组件（`07` §三），由 `AppLayout` import —— 不占页面、不进菜单。
 */
export const notificationModule: FrontendModule = {
  name: "notification",
  artifact: "Nexora_Notification",
  displayName: "通知",
  order: 210,
  navItems: [{ to: "/system/notifications", label: "通知", icon: BellRing }],
};

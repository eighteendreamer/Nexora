import { Activity, Container, Radar, Siren, SlidersHorizontal } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

/**
 * Nexora_Monitor 前端模块描述符。
 *
 * ## ⚠️ 三处必须与后端一致（**不一致都不报错，只是行为悄悄不对**）
 *
 * | 字段 | 值 | 不一致的后果 |
 * |---|---|---|
 * | `name` | `"monitor"` | `resolveNavItems` 用 `name` 做启用过滤 → 后端禁用本模块时**菜单不消失** |
 * | `artifact` | `"Nexora_Monitor"` | 模块管理页（M04）的展示名对不上 |
 * | `order` | `130` | 侧栏顺序与「模块管理页的顺序」不同，而用户会认为其中一个是 Bug |
 *
 * ⚠️ **取值是「先读后写」而不是推断的**：`order: 130` 来自
 * `backend/Nexora_App/src/main/resources/application.yml` 的
 * `nexora.modules.monitor.order: 130`（**实测读出**）。
 * ⚠️ M09 在这一处**推错过**（按「M08 是 80，那 +10 就是 90」推，而实际是 100）——
 * 而它**不报错**，只表现为侧栏顺序与模块管理页不同。
 *
 * ## ⚠️ 菜单归属：侧栏的「运维」段落
 *
 * 与 M10 的 `/servers`、M11 的 `/resources` **同段**
 * （`07-ui-pages` §二 逐字：`order: 130`）。
 *
 * ## ⚠️⚠️ 侧栏注册 <u>5</u> 项（2026-10-12 修复了一个真实缺口）
 *
 * 此前本模块只注册了 `/monitor` **一项**，而 `/monitor/applications`、
 * `/monitor/alerts`、`/monitor/rules`（以及新做的 `/monitor/containers`）
 * **没有任何界面入口** —— 只能手敲 URL。
 * ⚠️ 这是「**交付了但不可用**」的一族（`MEMORY.md` 2.19）：页面都在、测试也全绿
 * （e2e 用**直接跳转 URL** 掩盖了它），而真实用户找不到。
 * → 按 M05/M04/M11 的既有机制（`navItems` 可以有多项）**逐页注册**。
 *
 * ## ⚠️ 本模块**没有** `projectTabs`
 *
 * **服务器与监控数据不属于任何项目** —— 挂「监控」Tab 到项目详情页是错的
 * （与 M10 的服务器同一取舍，与 M11 的资源**刻意不同**：
 * 资源（应用）可以归属于项目）。
 */
export const monitorModule: FrontendModule = {
  name: "monitor",
  artifact: "Nexora_Monitor",
  displayName: "监控",
  order: 130,
  navItems: [
    { to: "/monitor", label: "监控", icon: Activity },
    { to: "/monitor/containers", label: "容器监控", icon: Container },
    { to: "/monitor/applications", label: "应用探测", icon: Radar },
    { to: "/monitor/alerts", label: "监控告警", icon: Siren },
    { to: "/monitor/rules", label: "告警规则", icon: SlidersHorizontal },
  ],
};

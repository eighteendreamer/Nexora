import { Server } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

/**
 * Nexora_Server 前端模块描述符。
 *
 * ## ⚠️ 三处必须与后端一致（**不一致都不报错，只是行为悄悄不对**）
 *
 * | 字段 | 值 | 不一致的后果 |
 * |---|---|---|
 * | `name` | `"server"` | `resolveNavItems` 用 `name` 做启用过滤 → 后端禁用本模块时**菜单不消失** |
 * | `artifact` | `"Nexora_Server"` | 模块管理页（M04）的展示名对不上 |
 * | `order` | `110` | 侧栏顺序与「模块管理页的顺序」不同，而用户会认为其中一个是 Bug |
 *
 * `order: 110` 与后端 `application.yml` 的
 * `nexora.modules.server.order: 110` **同值**。
 *
 * ⚠️ **取值是「先读后写」而不是推断的**：
 * M09 交付时我按「M08 是 80，那 +10 就是 90」推出 `order: 90`，
 * 而后端的实际取值是 100 —— 我是在写 `module.test.ts` 时才去读
 * `application.yml` 发现的。**`order` 不一致不报错**，
 * 只表现为「侧栏顺序与模块管理页的顺序不同」。
 * 因此本模块**先读了 `application.yml`**（得到 110），
 * 并由 `module.test.ts` 守住它。
 *
 * ## 只有一个入口
 *
 * | 入口 | 路由 | 为什么 |
 * |---|---|---|
 * | `navItems`：「服务器」 | `/servers` | 服务器是**运维域**的独立对象，不从属于任何项目 |
 *
 * ⚠️ **没有 `projectTabs` / `projectRoutes`** ——
 * 服务器不属于任何项目（`00-scope.md` §1.2 明确「不纳入」）。
 * 挂一个「服务器」Tab 会暗示「这个项目有服务器」，而那是**错的**。
 *
 * ## ⚠️ 凭据管理**不在 navItems 里**
 *
 * 它是服务器列表页头部的一个**对话框**（`ServerCredentialDialog`），
 * 不是独立页面 —— 页面清单的权威来源是 §34 的 4 个页面。
 * 理由见 `lib/server-paths.ts` 的说明。
 */
export const serverModule: FrontendModule = {
  name: "server",
  artifact: "Nexora_Server",
  displayName: "服务器",
  order: 110,
  navItems: [{ to: "/servers", label: "服务器", icon: Server }],
};

import { Database, FolderTree, History, TerminalSquare } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

/**
 * Nexora_Database 前端模块描述符。
 *
 * ## ⚠️ 三处必须与后端一致（**不一致都不报错，只是行为悄悄不对**）
 *
 * | 字段 | 值 | 不一致的后果 |
 * |---|---|---|
 * | `name` | `"database"` | `resolveNavItems` 用 `name` 做启用过滤 → 后端禁用本模块时**菜单不消失** |
 * | `artifact` | `"Nexora_Database"` | 模块管理页（M04）的展示名对不上 |
 * | `order` | `180` | 侧栏顺序与「模块管理页的顺序」不同，而用户会认为其中一个是 Bug |
 *
 * ⚠️ **取值是「先读后写」**：`order: 180` 来自
 * `backend/Nexora_App/src/main/resources/application.yml` 的
 * `nexora.modules.database.order: 180`（**实测读出**）。
 *
 * ## ⚠️⚠️ 侧栏注册 <u>4</u> 项（**一次注册齐，不走 M12 的老路**）
 *
 * M12 交付时只注册了 1 项 —— 其余页面**没有任何界面入口**（只能手敲 URL），
 * 而 e2e 用直接跳转 URL 掩盖了它（「交付了但不可用」的一族，`MEMORY.md` 2.19）。
 * → 本模块从第一天就 4 项全注册，且 `module.test.ts` 用「**恰好 4 项**」钉住。
 *
 * ## ⚠️ 普通成员看不到这些入口（设计内 —— `05` §2.1 的「全不给」）
 *
 * `resolveNavItems` 会按权限过滤：`TENANT_MEMBER` 一个 `database:*` 都没有 →
 * 侧栏**不出现数据库入口**（租户要放开 = 自定义角色）。
 */
export const databaseModule: FrontendModule = {
  name: "database",
  artifact: "Nexora_Database",
  displayName: "数据库",
  order: 180,
  navItems: [
    { to: "/database", label: "数据库连接", icon: Database },
    { to: "/database/schema", label: "Schema 浏览", icon: FolderTree },
    { to: "/database/query", label: "SQL 查询", icon: TerminalSquare },
    { to: "/database/history", label: "查询历史", icon: History },
  ],
};

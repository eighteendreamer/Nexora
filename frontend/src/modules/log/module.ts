import { BellRing, Files, ScrollText } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

/**
 * Nexora_Log 前端模块描述符。
 *
 * ## ⚠️ 三处必须与后端一致（**不一致都不报错，只是行为悄悄不对**）
 *
 * | 字段 | 值 | 不一致的后果 |
 * |---|---|---|
 * | `name` | `"log"` | `resolveNavItems` 用 `name` 做启用过滤 → 后端禁用本模块时**菜单不消失** |
 * | `artifact` | `"Nexora_Log"` | 模块管理页（M04）的展示名对不上 |
 * | `order` | `140` | 侧栏顺序与「模块管理页的顺序」不同，而用户会认为其中一个是 Bug |
 *
 * ⚠️ **取值是「先读后写」而不是推断的**：`order: 140` 来自
 * `backend/Nexora_App/src/main/resources/application.yml` 的
 * `nexora.modules.log.order: 140`（**实测读出**——M09 曾按「上一个 +10」推错过）。
 *
 * ## ⚠️⚠️ 侧栏注册 <u>3</u> 项（**一次注册齐，不走 M12 的老路**）
 *
 * M12 交付时只注册了 `/monitor` 一项 —— 其余页面**没有任何界面入口**（只能手敲 URL），
 * 而 e2e 用**直接跳转 URL** 掩盖了它（「交付了但不可用」的一族，`MEMORY.md` 2.19）。
 * → 本模块从第一天就 3 项全注册，且 `module.test.ts` 用「**恰好 3 项**」钉住。
 */
export const logModule: FrontendModule = {
  name: "log",
  artifact: "Nexora_Log",
  displayName: "日志",
  order: 140,
  navItems: [
    { to: "/logs", label: "日志检索", icon: ScrollText },
    { to: "/logs/sources", label: "日志源", icon: Files },
    { to: "/logs/rules", label: "日志规则", icon: BellRing },
  ],
};

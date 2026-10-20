/**
 * Nexora_Artifact 前端模块描述符。
 *
 * ## ⚠️ 三处必须与后端一致（**不一致都不报错，只是行为悄悄不对**）
 *
 * | 字段 | 值 | 不一致的后果 |
 * |---|---|---|
 * | `name` | `"artifact"` | `resolveNavItems` 用 `name` 做启用过滤 → 后端禁用本模块时**菜单不消失** |
 * | `artifact` | `"Nexora_Artifact"` | 模块管理页（M04）的展示名对不上 |
 * | `order` | `170` | 侧栏顺序与「模块管理页的顺序」不同，而用户会认为其中一个是 Bug |
 *
 * ⚠️ **取值是「先读后写」而不是推断的**：来自
 * `backend/Nexora_App/src/main/resources/application.yml` 的
 * `nexora.modules.artifact`（`artifact: Nexora_Artifact` / `display-name: 制品` /
 * `order: 170` —— **实测读出**，2026-10-20）。
 *
 * ## ⚠️ 侧栏注册 <u>2</u> 项（3 页里的 2 个列表页）
 *
 * `/artifacts/:id` 是**下钻页**（从列表点进去）—— 不进侧栏，
 * 否则会出现「点进去是一条不存在的制品」的死链。
 * `module.test.ts` 用「**恰好 2 项**」钉住（加列表页必须回来改这里）。
 *
 * ## ⚠️ 本模块**没有** `projectTabs` / `projectRoutes`
 *
 * 制品是**租户级**能力（不在项目下）—— 与 M13/M14/M15 同款判据。
 */
import { Boxes, Package } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

export const artifactModule: FrontendModule = {
  name: "artifact",
  artifact: "Nexora_Artifact",
  displayName: "制品",
  order: 170,
  navItems: [
    { to: "/artifacts", label: "制品", icon: Package },
    { to: "/artifacts/repositories", label: "制品仓库", icon: Boxes },
  ],
};

/**
 * Nexora_Deployment 前端模块描述符。
 *
 * ## ⚠️ 三处必须与后端一致（**不一致都不报错，只是行为悄悄不对**）
 *
 * | 字段 | 值 | 不一致的后果 |
 * |---|---|---|
 * | `name` | `"deployment"` | `resolveNavItems` 用 `name` 做启用过滤 → 后端禁用本模块时**菜单不消失** |
 * | `artifact` | `"Nexora_Deployment"` | 模块管理页（M04）的展示名对不上 |
 * | `order` | `160` | 侧栏顺序与「模块管理页的顺序」不同，而用户会认为其中一个是 Bug |
 *
 * ⚠️ **取值是「先读后写」而不是推断的**：来自
 * `backend/Nexora_App/src/main/resources/application.yml` 的
 * `nexora.modules.deployment`（`artifact: Nexora_Deployment` / `display-name: 部署` /
 * `order: 160` —— **实测读出**，2026-10-18）。
 *
 * ## ⚠️ 侧栏注册 <u>3</u> 项（4 页里的 3 个列表页）
 *
 * `/deploy/releases/:id` 是**下钻页**（从列表点进去；发起成功后自动跳转）——
 * 它不进侧栏，否则会出现「点进去是一条不存在的发布」的死链。
 * `module.test.ts` 用「**恰好 3 项**」钉住（加列表页必须回来改这里）。
 *
 * ## ⚠️ 本模块**没有** `projectTabs` / `projectRoutes`
 *
 * 部署是**租户级**能力（不在项目下）—— 与 M13/M14 同款判据。
 */
import { Layers, Rocket, Target } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

export const deploymentModule: FrontendModule = {
  name: "deployment",
  artifact: "Nexora_Deployment",
  displayName: "部署",
  order: 160,
  navItems: [
    { to: "/deploy", label: "发布", icon: Rocket },
    { to: "/deploy/targets", label: "部署目标", icon: Target },
    { to: "/deploy/environments", label: "环境", icon: Layers },
  ],
};

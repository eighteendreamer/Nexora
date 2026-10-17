import { CirclePlay, GitBranch, LockKeyhole, ServerCog, Variable, Workflow } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

/**
 * Nexora_CICD 前端模块描述符。
 *
 * ## ⚠️ 三处必须与后端一致（**不一致都不报错，只是行为悄悄不对**）
 *
 * | 字段 | 值 | 不一致的后果 |
 * |---|---|---|
 * | `name` | `"cicd"` | `resolveNavItems` 用 `name` 做启用过滤 → 后端禁用本模块时**菜单不消失** |
 * | `artifact` | `"Nexora_CICD"` | 模块管理页（M04）的展示名对不上 |
 * | `order` | `150` | 侧栏顺序与「模块管理页的顺序」不同，而用户会认为其中一个是 Bug |
 *
 * ⚠️ **取值是「先读后写」而不是推断的**：来自
 * `backend/Nexora_App/src/main/resources/application.yml` 的
 * `nexora.modules.cicd`（`artifact: Nexora_CICD` / `display-name: 持续集成与交付` /
 * `order: 150` —— **实测读出**）。
 *
 * ## ⚠️⚠️ 侧栏注册 <u>6</u> 项（**一次注册齐，不走 M12 的老路**）
 *
 * 本模块有 **8 个页面**，但只有 **6 个 `navItems`**：`/ci/pipelines/:id` 与 `/ci/runs/:id`
 * 是**下钻页**（从列表点进去，运行详情还有第二条入口 = 触发成功后的自动跳转）。
 * 列表页 = 6 项；`module.test.ts` 用「**恰好 6 项**」钉住（加页面必须回来改这里）。
 *
 * ## ⚠️ 本模块**没有** `projectTabs` / `projectRoutes`
 *
 * CI 是**租户级**能力（不在项目下）—— 与 M13 同款判据（`07-ui-pages.md` §12.1）。
 */
export const cicdModule: FrontendModule = {
  name: "cicd",
  artifact: "Nexora_CICD",
  displayName: "持续集成与交付",
  order: 150,
  navItems: [
    { to: "/ci", label: "流水线", icon: Workflow },
    { to: "/ci/runs", label: "运行", icon: CirclePlay },
    { to: "/ci/repositories", label: "仓库", icon: GitBranch },
    { to: "/ci/runners", label: "执行器", icon: ServerCog },
    { to: "/ci/variables", label: "变量", icon: Variable },
    { to: "/ci/secrets", label: "秘密", icon: LockKeyhole },
  ],
};

import { Boxes, Layers } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

import { RESOURCE_PROJECT_ROUTES } from "./resource-project-routes";
import { RESOURCE_TABS } from "./resource-tabs";

/**
 * Nexora_Resource 前端模块描述符。
 *
 * ## ⚠️ 三处必须与后端一致（**不一致都不报错，只是行为悄悄不对**）
 *
 * | 字段 | 值 | 不一致的后果 |
 * |---|---|---|
 * | `name` | `"resource"` | `resolveNavItems` 用 `name` 做启用过滤 → 后端禁用本模块时**菜单不消失** |
 * | `artifact` | `"Nexora_Resource"` | 模块管理页（M04）的展示名对不上 |
 * | `order` | `120` | 侧栏顺序与「模块管理页的顺序」不同，而用户会认为其中一个是 Bug |
 *
 * ⚠️ **取值是「先读后写」而不是推断的**：`order: 120` 来自
 * `backend/Nexora_App/src/main/resources/application.yml` 的
 * `nexora.modules.resource.order: 120`（**实测读出**）。
 * M09 在这一处**推错过**（按「M08 是 80，那 +10 就是 90」推，而实际是 100）——
 * 而它**不报错**，只表现为侧栏顺序与模块管理页不同。
 * `module.test.ts` 守住这个结论。
 *
 * ## ⚠️ 两个入口而不是一个
 *
 * | 入口 | 路由 | 视角 |
 * |---|---|---|
 * | 「资源发现」 | `/resources` | **机器视角**（「这台机器上有什么」） |
 * | 「应用」 | `/resources/applications` | **业务视角**（「我的应用跑在哪」+ 关联项目） |
 *
 * 它们是**两种不同的找东西的方式**，合成一个会让其中一个变成「藏在 Tab 里」。
 *
 * ## ⚠️⚠️ 本模块**有** `projectTabs`（与 M10 不同）
 *
 * **资源（应用）可以归属于项目**，而**服务器不属于任何项目** ——
 * 因此项目详情页挂「应用」Tab 是对的，挂「服务器」Tab 是错的。
 * 详见 {@link RESOURCE_TABS}。
 *
 * ## ⚠️ Tab 与路由分别在两个文件里
 *
 * 因为路由是 **JSX**，而本文件是 `.ts`（写 JSX 会直接编译失败）。
 * 与 M07 的 `requirement-tabs.ts` + `requirement-routes.tsx` 同一处理。
 */
export const resourceModule: FrontendModule = {
  name: "resource",
  artifact: "Nexora_Resource",
  displayName: "资源发现",
  order: 120,
  navItems: [
    { to: "/resources", label: "资源发现", icon: Boxes },
    { to: "/resources/applications", label: "应用", icon: Layers },
  ],
  projectTabs: RESOURCE_TABS,
  projectRoutes: RESOURCE_PROJECT_ROUTES,
};

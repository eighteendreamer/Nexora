import { FileText } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

import { REQUIREMENT_PROJECT_ROUTES } from "./requirement-routes";
import { REQUIREMENT_TABS } from "./requirement-tabs";

/**
 * Nexora_Requirement 前端模块描述符。
 *
 * `name` 必须与后端 `ModuleRegistry` 中注册的短名一致，否则后端禁用该模块时
 * 前端菜单不会消失。
 *
 * **`order: 70` 必须与后端 `nexora.modules.requirement.order` 一致**
 * （排在 M06 的 60 之后）：两者不一致会让「侧栏顺序」与「模块管理页的顺序」不同，
 * 而用户会认为其中一个是 Bug。
 *
 * **两个入口**（`07-ui-pages.md` §2.4），它们回答的是两个不同的问题：
 *
 * | 入口 | 路由 | 为什么需要它 |
 * |---|---|---|
 * | `navItems`：「需求池」 | `/requirements` | **提需求时可能还不知道属于哪个项目**（草稿允许没有项目） |
 * | `projectTabs` + `projectRoutes`：项目详情页的「需求」Tab | `/projects/:id/requirements` | 看「某个项目里的需求」——可见性判定路径与需求池相反，且列表**不受可见项目上限影响** |
 *
 * **项目内的两条路由走 M06 的路由贡献机制**（决策 D103）：Tab 由
 * {@link REQUIREMENT_TABS} 贡献、落点由 {@link REQUIREMENT_PROJECT_ROUTES} 贡献，
 * **不需要改 M06 的任何文件**。只贡献 Tab 不贡献路由，用户点 Tab 会 404。
 *
 * **模板管理挂在模块自己的路由下**（`/requirements/templates`）：它是租户级配置，
 * 不属于任何具体项目，因此不进 `projectTabs`。
 */
export const requirementModule: FrontendModule = {
  name: "requirement",
  artifact: "Nexora_Requirement",
  displayName: "需求",
  order: 70,
  navItems: [{ to: "/requirements", label: "需求池", icon: FileText }],
  projectTabs: REQUIREMENT_TABS,
  projectRoutes: REQUIREMENT_PROJECT_ROUTES,
};

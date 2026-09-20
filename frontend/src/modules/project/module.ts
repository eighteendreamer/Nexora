import { FolderKanban } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

import { PROJECT_SUB_ROUTES } from "./project-routes";
import { PROJECT_TABS } from "./project-tabs";

/**
 * Nexora_Project 前端模块描述符。
 *
 * `name` 必须与后端 `ModuleRegistry` 中注册的短名一致，否则后端禁用该模块时
 * 前端菜单不会消失。
 *
 * **`order: 60` 必须与后端 `nexora.modules.project.order` 一致**
 * （决策 D119，排在 M05 的 50 之后）：两者不一致会让「侧栏顺序」与
 * 「模块管理页的顺序」不同，而用户会认为其中一个是 Bug。
 *
 * **`navItems` 只有一个入口**（`07-ui-pages.md` §2.2）：
 * §34 的「项目」分组列了 10 项，但其中 7 项是「某个项目内部」的页面，
 * 它们没有独立的侧栏入口——进入某个项目后才以二级 Tab 出现（见 {@link PROJECT_TABS}）。
 * 「我的项目」也不占侧栏项，而是列表页顶部的一个预设筛选（决策 D108）。
 */
export const projectModule: FrontendModule = {
  name: "project",
  artifact: "Nexora_Project",
  displayName: "项目",
  order: 60,
  navItems: [{ to: "/projects", label: "项目", icon: FolderKanban }],
  projectTabs: PROJECT_TABS,
  projectRoutes: PROJECT_SUB_ROUTES,
};

import { ClipboardCheck } from "lucide-react";

import type { FrontendModule } from "@/app/module-registry";

import { TESTCASE_PROJECT_ROUTES } from "./testcase-routes";
import { TESTCASE_TABS } from "./testcase-tabs";

/**
 * Nexora_TestCase 前端模块描述符。
 *
 * ## 三处必须与后端一致（**不一致都不报错，只是行为悄悄不对**）
 *
 * | 字段 | 值 | 不一致的后果 |
 * |---|---|---|
 * | `name` | `"testcase"` | `resolveNavItems` 用 `name` 做启用过滤 → 后端禁用本模块时**菜单不消失** |
 * | `artifact` | `"Nexora_TestCase"` | 模块管理页（M04）的展示名对不上 |
 * | `order` | `100` | 侧栏顺序与「模块管理页的顺序」不同，而用户会认为其中一个是 Bug |
 *
 * `order: 100` 排在 M08 的 `80` 之后，与后端 `application.yml` 的
 * `nexora.modules.testcase.order: 100` **同值**。
 *
 * ⚠️ 本值**曾经写错成 90**（我按「M08 是 80，那 +10 就是 90」推的，
 * 没有去读后端的实际取值）。而 `order` 不一致**不报错**——
 * 只表现为「侧栏顺序与模块管理页的顺序不同」，用户会认为其中一个是 Bug。
 * `module.test.ts` 现在会守住它。
 *
 * ## 两个入口
 *
 * | 入口 | 路由 | 为什么需要它 |
 * |---|---|---|
 * | `navItems`：「测试用例」 | `/testcases` | **跨项目的用例池**——「我今天要验哪些用例」通常不先选项目 |
 * | `projectTabs` + `projectRoutes`：项目详情页的「测试用例」 | `/projects/:id/testcases` | 看「某个项目里的用例」——可见性由路径决定，不受「可见项目过多」影响 |
 *
 * **项目内那条路由走 M06 的路由贡献机制**（决策 D103）：Tab 由
 * {@link TESTCASE_TABS} 贡献、落点由 {@link TESTCASE_PROJECT_ROUTES} 贡献，
 * **不需要改 M06 的任何文件**。只贡献 Tab 不贡献路由，用户点 Tab 会 404。
 *
 * ## 为什么**没有**独立的「测试套件」入口
 *
 * 套件树是**某个测试项目内**的结构（套件必然属于一个测试项目），
 * 跨项目的「套件树」没有意义——它要么巨大、要么需要先按测试项目收窄，
 * 那本质上是同一个操作绕一圈。
 * 因此套件树只在「测试项目内用例列表」页的侧栏出现，不进 `navItems`。
 */
export const testcaseModule: FrontendModule = {
  name: "testcase",
  artifact: "Nexora_TestCase",
  displayName: "测试用例",
  order: 100,
  navItems: [{ to: "/testcases", label: "测试用例", icon: ClipboardCheck }],
  projectTabs: TESTCASE_TABS,
  projectRoutes: TESTCASE_PROJECT_ROUTES,
};

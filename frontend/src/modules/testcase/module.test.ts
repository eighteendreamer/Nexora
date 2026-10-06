import { describe, expect, it } from "vitest";

import {
  REGISTERED_MODULES,
  resolveProjectSubRoutes,
  resolveProjectTabs,
} from "@/app/module-registry";

import { TESTCASE_PATHS } from "./lib/testcase-paths";
import { testcaseModule } from "./module";
import { TESTCASE_PERMISSIONS } from "./permissions";

/**
 * M09 模块描述符与「三处必须与后端一致」的守门。
 *
 * ## 为什么值得为它写一个测试
 *
 * `name` / `artifact` / `order` 与后端不一致时**都不报错**：
 *
 * | 字段 | 不一致的后果 |
 * |---|---|---|
 * | `name` | 后端禁用本模块时菜单**不消失**（`resolveNavItems` 按 `name` 过滤） |
 * | `artifact` | 模块管理页的展示名对不上 |
 * | `order` | 侧栏顺序与「模块管理页的顺序」不同，用户会认为其中一个是 Bug |
 *
 * ⚠️ **`order` 这一条不是假想的**：本次交付时我按「M08 是 80，
 * 那 +10 就是 90」推出 `order: 90`，而**后端的实际取值是 100**。
 * 我是在准备写这条测试时才去读 `application.yml` 发现的。
 * 若没有这条测试，它会一直是一个「看起来正常但顺序不对」的界面。
 *
 * ## 另外守两件容易漂移的事
 *
 * 1. **Tab / 子路由 / 路径助手三者同源**：`TESTCASE_TABS` 的 `path`、
 *    `TESTCASE_PROJECT_ROUTES` 的 `path` 与 `lib/testcase-paths.ts` 必须
 *    指向同一批 URL。任何一处改了名字而另两处没跟，都会变成
 *    「Tab 能点、点了 404」或「页面能开、但链接指向不存在的路由」。
 * 2. **`REGISTERED_MODULES` 里真的有 `testcase`**：登记是本模块**唯一**的
 *    跨模块改动，漏掉它不会报错——只是菜单里没有「测试用例」入口。
 */
describe("testcaseModule 描述符与后端一致", () => {
  it("name / artifact / order 与后端 application.yml 逐字一致", () => {
    // backend/Nexora_App/src/main/resources/application.yml:
    //   testcase: { artifact: Nexora_TestCase, display-name: 测试用例, order: 100 }
    expect(testcaseModule.name).toBe("testcase");
    expect(testcaseModule.artifact).toBe("Nexora_TestCase");
    expect(testcaseModule.displayName).toBe("测试用例");
    expect(testcaseModule.order).toBe(100);
  });

  it("navItems 只有一个入口，指向池视图", () => {
    // 「测试用例」入口是跨项目的池视图——「我今天要验哪些用例」通常不先选项目
    expect(testcaseModule.navItems).toHaveLength(1);
    expect(testcaseModule.navItems[0]?.to).toBe(TESTCASE_PATHS.pool);
    expect(testcaseModule.navItems[0]?.to).toBe("/testcases");
  });

  it("已登记进 REGISTERED_MODULES", () => {
    const names = REGISTERED_MODULES.map((module) => module.name);
    expect(names).toContain("testcase");
  });

  it("模块短名不与其它模块重复", () => {
    const names = REGISTERED_MODULES.map((module) => module.name);
    expect(new Set(names).size).toBe(names.length);
  });

  it("侧栏 order 不与其它模块重复（重复会让顺序不确定）", () => {
    const orders = REGISTERED_MODULES.map((module) => module.order);
    expect(new Set(orders).size).toBe(orders.length);
  });
});

describe("项目详情页的 Tab 与子路由同源", () => {
  /**
   * 取本模块贡献的 Tab。
   *
   * ⚠️ `resolveProjectTabs` 的入参是**后端返回的模块列表**（用于启用过滤），
   * **不是**前端注册表 `REGISTERED_MODULES`。传错会让 `enabledNames`
   * 变成一个空集合，于是所有带 `requiresModule` 的 Tab 被**静默过滤掉**——
   * 表现为「测试用例 Tab 不见了」，而不会报错。
   *
   * 传 `undefined` 表示「尚未拿到后端模块列表」，此时降级为「全部启用」。
   */
  const myTabs = () =>
    resolveProjectTabs(undefined).filter((tab) => tab.requiresModule === "testcase");

  it("贡献了恰好 1 个 Tab，且路径与子路由一致", () => {
    const tabs = myTabs();
    expect(tabs).toHaveLength(1);
    expect(tabs[0]?.path).toBe("testcases");

    const routes = resolveProjectSubRoutes(REGISTERED_MODULES);
    const mine = routes.filter((route) => route.path === "testcases");
    // ⚠️ 只贡献 Tab 不贡献路由 → 用户点 Tab 会 404。
    //    这条断言守的就是「两半必须同时存在」
    expect(mine.length).toBeGreaterThanOrEqual(1);
  });

  it("Tab 需要 testcase:view 权限点", () => {
    expect(myTabs()[0]?.permission).toBe(TESTCASE_PERMISSIONS.VIEW);
  });

  it("后端未启用 testcase 模块时，Tab 被过滤掉", () => {
    // 这条守的是「模块被禁用时菜单/Tab 一并消失」——
    // `requiresModule` 写错（如写成 "testCases"）会让过滤**永远不生效**，
    // 表现为「后端禁用了模块，Tab 还在，点进去一片空白」且不报错
    const tabs = resolveProjectTabs([
      {
        name: "project",
        artifact: "Nexora_Project",
        displayName: "项目",
        order: 40,
        enabled: true,
      },
    ]).filter((tab) => tab.requiresModule === "testcase");
    expect(tabs).toHaveLength(0);
  });
});

describe("路径常量与契约的命名风格", () => {
  it("池视图没有连字符、详情有连字符（契约的既成事实，不能「统一」）", () => {
    // 后端的 RouteRegistrationTest 把两种写法都断言了。
    // 前端若把它们「统一」，其中一条必然 404。
    expect(TESTCASE_PATHS.pool).toBe("/testcases");
    expect(TESTCASE_PATHS.caseDetail(42)).toBe("/test-cases/42");
    expect(TESTCASE_PATHS.projectCases(7)).toBe("/projects/7/testcases");
    expect(TESTCASE_PATHS.testProjectCases(3)).toBe("/test-projects/3/test-cases");
  });

  it("项目内用例列表的路径与 Tab 的落点一致", () => {
    const tabs = resolveProjectTabs(undefined).filter(
      (tab) => tab.requiresModule === "testcase",
    );
    // Tab 的 path 是相对段（`testcases`），落点是 `/projects/:id/testcases`——
    // 两者必须指向同一个 URL，否则点 Tab 会走到别处
    expect(TESTCASE_PATHS.projectCases(1)).toBe(`/projects/1/${tabs[0]?.path}`);
  });
});

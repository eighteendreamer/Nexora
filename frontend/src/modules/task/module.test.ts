import { describe, expect, it } from "vitest";

import {
  REGISTERED_MODULES,
  resolveProjectSubRoutes,
  resolveProjectTabs,
} from "@/app/module-registry";

import {
  projectIssueListPath,
  projectTaskBoardPath,
  projectTaskTreePath,
  TASK_POOL_PATH,
  taskDetailPath,
} from "./lib/task-paths";
import { taskModule } from "./module";

/**
 * M08 模块描述符与「三处必须与后端一致」的守门。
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
 * 三个都是「静默失效」——只有断言能发现。
 *
 * ## 另外守两件容易漂移的事
 *
 * 1. **Tab / 子路由 / 路径助手三者同源**：`TASK_TABS` 的 `path`、`TASK_PROJECT_ROUTES`
 *    的 `path` 与 `lib/task-paths.ts` 的三个助手必须指向同一批 URL。
 *    任何一处改了名字而另两处没跟，都会变成「Tab 能点、点了 404」或
 *    「页面能开、但链接指向一个不存在的路由」。
 * 2. **`REGISTERED_MODULES` 里真的有 `task`**：登记是 M08 唯一的跨模块改动，
 *    漏掉它不会报错——只是菜单里没有「任务」入口。
 */
describe("taskModule 描述符与后端一致", () => {
  it("name / artifact / order 与后端 application.yml 逐字一致", () => {
    // backend/Nexora_App/src/main/resources/application.yml:
    //   task: { artifact: Nexora_Task, display-name: 任务, order: 80 }
    expect(taskModule.name).toBe("task");
    expect(taskModule.artifact).toBe("Nexora_Task");
    expect(taskModule.displayName).toBe("任务");
    expect(taskModule.order).toBe(80);
  });

  it("侧栏只有一个入口，指向任务池", () => {
    expect(taskModule.navItems.map((item) => item.to)).toEqual([TASK_POOL_PATH]);
  });

  it("已登记进 REGISTERED_MODULES（否则菜单里不会有「任务」）", () => {
    expect(REGISTERED_MODULES.some((module) => module.name === "task")).toBe(true);
  });

  it("没有 issueModule：缺陷是 task_type，不是独立模块", () => {
    expect(REGISTERED_MODULES.some((module) => module.name === "issue")).toBe(false);
    expect(taskModule.navItems.some((item) => item.label.includes("缺陷"))).toBe(false);
  });
});

describe("M08 贡献的项目内 Tab 与子路由", () => {
  it("Tab 用 M06 预留的 order（board=5 / issues=25），且都只要 task:view", () => {
    expect(taskModule.projectTabs?.map((tab) => [tab.path, tab.order])).toEqual([
      ["board", 5],
      ["issues", 25],
    ]);
    for (const tab of taskModule.projectTabs ?? []) {
      expect(tab.permission).toBe("task:view");
    }
  });

  it("贡献 3 条子路由（board / issues / tasks/tree）——含任务树的落点", () => {
    // 设计稿 §2.4 只列了 2 条，但 §3 的页面清单把任务树列为第 5 个页面。
    // 只贡献 2 条会让「树视图」按钮点了 404，因此按能跑通的一侧落地。
    expect(taskModule.projectRoutes?.map((route) => route.path)).toEqual([
      "board",
      "issues",
      "tasks/tree",
    ]);
  });

  it("Tab 与子路由一一对应（只贡献 Tab 不贡献路由 = 点了 404）", () => {
    const tabPaths = (taskModule.projectTabs ?? []).map((tab) => tab.path);
    const routePaths = (taskModule.projectRoutes ?? []).map((route) => route.path);

    for (const tab of tabPaths) {
      expect(routePaths).toContain(tab);
    }
  });

  it("子路由真的能被 M06 的解析函数收集到", () => {
    const paths = resolveProjectSubRoutes().map((route) => route.path);
    expect(paths).toContain("board");
    expect(paths).toContain("issues");
    expect(paths).toContain("tasks/tree");
  });

  it("Tab 真的能被 M06 的解析函数收集到，且按 order 排序", () => {
    const tabs = resolveProjectTabs(undefined).map((tab) => tab.path);
    // board(5) 排在 issues(25) 之前
    expect(tabs.indexOf("board")).toBeLessThan(tabs.indexOf("issues"));
  });
});

describe("路径助手与贡献的路由同源", () => {
  it("三个项目内路径助手与子路由的 path 后缀一致", () => {
    expect(projectTaskBoardPath(7)).toBe("/projects/7/board");
    expect(projectIssueListPath(7)).toBe("/projects/7/issues");
    expect(projectTaskTreePath(7)).toBe("/projects/7/tasks/tree");

    const routePaths = (taskModule.projectRoutes ?? []).map((route) => route.path);
    expect(projectTaskBoardPath(7).endsWith(`/${routePaths[0]}`)).toBe(true);
    expect(projectIssueListPath(7).endsWith(`/${routePaths[1]}`)).toBe(true);
    expect(projectTaskTreePath(7).endsWith(`/${routePaths[2]}`)).toBe(true);
  });

  it("任务详情的路径参数名与契约一致（:taskId）", () => {
    expect(TASK_POOL_PATH).toBe("/tasks");
    expect(taskDetailPath(5)).toBe("/tasks/5");
  });
});

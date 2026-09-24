import type { ReactElement } from "react";

import { createRoutesFromElements, matchRoutes, Route } from "react-router-dom";
import { describe, expect, it } from "vitest";

import type { FrontendModule } from "@/app/module-registry";
import { REGISTERED_MODULES } from "@/app/module-registry";
import { RequirePermission } from "@/app/permissions/RequirePermission";

import { projectDetailRoutes, projectRoutes } from "./routes";

/**
 * 项目详情页路由装配的单测（不渲染页面，只验证路由可被解析）。
 *
 * 它守住两件事：
 *
 * 1. **现有 7 个页面不回归**：`/projects/:id` 下的 6 个 Tab 与默认 index 仍能解析；
 * 2. **贡献的子路由真的挂上去了**：注入一个新模块后，`/projects/:id/requirements`
 *    能被解析到——这正是修复前会 404 的场景（Tab 能贡献、路由不能）。
 *
 * 另有一组断言确认 `RequirePermission` 守卫仍留在 `members` / `settings` 上。
 */
const 需求模块: FrontendModule = {
  name: "requirement",
  artifact: "Nexora_Requirement",
  displayName: "需求",
  order: 65,
  navItems: [],
  projectRoutes: [{ path: "requirements", element: <div>需求页</div> }],
};

/** 用注入的模块清单装配一棵 `/projects/:id` 子树。 */
function 装配注入模块的路由() {
  return createRoutesFromElements(
    <Route path="projects/:id" element={<div />}>
      {projectDetailRoutes([...REGISTERED_MODULES, 需求模块])}
    </Route>,
  );
}

describe("项目详情页路由装配", () => {
  it("现有 7 个页面的路由仍可解析（列表 + 6 个 Tab + 默认 index）", () => {
    const routes = createRoutesFromElements(projectRoutes);
    expect(matchRoutes(routes, "/projects")?.at(-1)?.route.path).toBe("projects");
    for (const path of ["overview", "cycles", "milestones", "members", "views", "settings"]) {
      expect(matchRoutes(routes, `/projects/42/${path}`)?.at(-1)?.route.path).toBe(path);
    }
    expect(matchRoutes(routes, "/projects/42")?.at(-1)?.route.index).toBe(true);
  });

  it("新注册的项目内子路由能被解析到（修复前会 404）", () => {
    const matches = matchRoutes(装配注入模块的路由(), "/projects/42/requirements");
    expect(matches?.at(-1)?.route.path).toBe("requirements");
  });

  it("未注册的路径解析不到（与上一条形成对照）", () => {
    // 对照路径必须是一个**没有任何模块贡献**的路径。
    // 原先用的是 `board`，但 M08 交付后 `board` / `issues` / `tasks/tree`
    // 已由 `taskModule` 贡献，因此对照路径改为一个真正不存在的子路径
    // ——断言强度不变（仍是「解析不到」），只是换了一个仍然成立的样本。
    expect(matchRoutes(装配注入模块的路由(), "/projects/42/no-such-tab")).toBeNull();
  });

  it("成员与设置路由保留各自的权限守卫", () => {
    const routes = createRoutesFromElements(projectRoutes);
    for (const path of ["members", "settings"]) {
      const element = matchRoutes(routes, `/projects/42/${path}`)?.at(-1)?.route.element;
      expect((element as ReactElement | undefined)?.type).toBe(RequirePermission);
    }
    // 其余页面不需要额外守卫：父级 Layout 已保证 project:view
    const overview = matchRoutes(routes, "/projects/42/overview")?.at(-1)?.route.element;
    expect((overview as ReactElement | undefined)?.type).not.toBe(RequirePermission);
  });
});

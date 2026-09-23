import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { ProjectRoleGuard } from "./ProjectRoleGuard";

/**
 * `ProjectRoleGuard` 的治理者放行（缺陷 O-25 的回归守门）。
 *
 * 与 `RequirementRoleGuard` 同一件事：后端按治理者规则（决策 D78）放行写操作，
 * 界面若只看 `myRole` 就会把按钮禁用——「界面挡住后端允许的操作」，且没有任何错误信息。
 * 项目页是 O-25 影响面最大的一处（成员管理、归档、转移负责人、迭代 / 里程碑 / 视图全在门上）。
 *
 * 两类不足的处理方式不同（决策 D122），因此断言也分两种：
 *
 * | 要求 | 不足时 | 断言 |
 * |---|---|---|
 * | `≥ OWNER` | 渲染禁用 | 按钮存在且 `toBeDisabled()` |
 * | `≥ MEMBER` | **不渲染** | `queryByRole` 为 `null` |
 *
 * 禁用同样由 `fieldset[disabled]` 强制，因此按可访问性语义判定
 * （`button.disabled` 读不出来，见 `RequirementRoleGuard.test.tsx` 的说明）。
 */
describe("ProjectRoleGuard 的治理者放行", () => {
  it("asGovernor=true：不是成员也能拿到可点的按钮（≥ MEMBER 不再不渲染）", () => {
    render(
      <ProjectRoleGuard atLeast="MEMBER" role={null} asGovernor>
        {() => <button type="button">创建迭代</button>}
      </ProjectRoleGuard>,
    );

    expect(screen.getByRole("button", { name: "创建迭代" })).toBeEnabled();
  });

  it("asGovernor=true：要求 ≥ OWNER 的按钮可点（归档 / 成员管理 / 转移负责人）", () => {
    render(
      <ProjectRoleGuard atLeast="OWNER" role={null} asGovernor>
        {() => <button type="button">归档项目</button>}
      </ProjectRoleGuard>,
    );

    expect(screen.getByRole("button", { name: "归档项目" })).toBeEnabled();
  });

  it("asGovernor 省略（默认 false）：≥ MEMBER 不足时不渲染，行为不变", () => {
    render(
      <ProjectRoleGuard atLeast="MEMBER" role={null}>
        {() => <button type="button">创建迭代</button>}
      </ProjectRoleGuard>,
    );

    expect(screen.queryByRole("button", { name: "创建迭代" })).toBeNull();
  });

  it("asGovernor 省略（默认 false）：≥ OWNER 不足时渲染但禁用，行为不变", () => {
    render(
      <ProjectRoleGuard atLeast="OWNER" role="MEMBER">
        {() => <button type="button">归档项目</button>}
      </ProjectRoleGuard>,
    );

    expect(screen.getByRole("button", { name: "归档项目" })).toBeDisabled();
  });

  it("真实角色达标时放行（与 asGovernor 无关）", () => {
    render(
      <ProjectRoleGuard atLeast="OWNER" role="OWNER">
        {() => <button type="button">归档项目</button>}
      </ProjectRoleGuard>,
    );

    expect(screen.getByRole("button", { name: "归档项目" })).toBeEnabled();
  });
});

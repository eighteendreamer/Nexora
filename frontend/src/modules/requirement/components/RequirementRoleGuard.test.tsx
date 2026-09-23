import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { RequirementRoleGuard } from "./RequirementRoleGuard";

/**
 * `RequirementRoleGuard` 的治理者放行（缺陷 O-25 的回归守门）。
 *
 * O-25 的形状是「**后端允许、界面挡住**」：后端按治理者规则（决策 D78）放行写操作，
 * 而界面按 `myRole` 把按钮禁用——用户点不动任何按钮，且**没有任何错误信息**。
 * 因此本文件的重点是 **`asGovernor = true` 时按钮可点**，同时钉死
 * 「不带 `asGovernor` 时行为完全不变」，避免修好一处、别处悄悄放开。
 *
 * ## 为什么用 `toBeEnabled` / `toBeDisabled` 而不是读 `button.disabled`
 *
 * 本组件用 `fieldset[disabled]` 包住 children。此时 **`button.disabled` 仍读作
 * `false`**（`disabled` 属性只反映自身的属性）——这正是 O-25 里写明的
 * 「连自动化探针都不容易发现」。只有按可访问性语义判定（jest-dom 会向上查找
 * 被禁用的 `fieldset` 祖先）才看得见这个禁用。
 */
describe("RequirementRoleGuard 的治理者放行", () => {
  it("asGovernor=true：不是成员也能拿到可点的按钮（O-25 的核心回归）", () => {
    render(
      <RequirementRoleGuard atLeast="MEMBER" role={null} asGovernor>
        {() => <button type="button">新建需求</button>}
      </RequirementRoleGuard>,
    );

    expect(screen.getByRole("button", { name: "新建需求" })).toBeEnabled();
  });

  it("asGovernor=true：要求 ≥ OWNER 时同样放行", () => {
    render(
      <RequirementRoleGuard atLeast="OWNER" role={null} asGovernor>
        {() => <button type="button">批准</button>}
      </RequirementRoleGuard>,
    );

    expect(screen.getByRole("button", { name: "批准" })).toBeEnabled();
  });

  it("asGovernor 省略（默认 false）：不是成员时渲染但禁用，行为不变", () => {
    render(
      <RequirementRoleGuard atLeast="MEMBER" role={null}>
        {() => <button type="button">新建需求</button>}
      </RequirementRoleGuard>,
    );

    expect(screen.getByRole("button", { name: "新建需求" })).toBeDisabled();
  });

  it("asGovernor 省略（默认 false）：观察者角色不足以创建，渲染但禁用", () => {
    render(
      <RequirementRoleGuard atLeast="MEMBER" role="VIEWER">
        {() => <button type="button">新建需求</button>}
      </RequirementRoleGuard>,
    );

    expect(screen.getByRole("button", { name: "新建需求" })).toBeDisabled();
  });

  it("真实角色达标时放行（与 asGovernor 无关）", () => {
    render(
      <RequirementRoleGuard atLeast="MEMBER" role="MEMBER">
        {() => <button type="button">新建需求</button>}
      </RequirementRoleGuard>,
    );

    expect(screen.getByRole("button", { name: "新建需求" })).toBeEnabled();
  });

  it("渲染函数的 allowed 参数与按钮可用性一致", () => {
    const allowedValues: boolean[] = [];
    render(
      <RequirementRoleGuard atLeast="MEMBER" role={null} asGovernor>
        {(allowed) => {
          allowedValues.push(allowed);
          return <button type="button">新建需求</button>;
        }}
      </RequirementRoleGuard>,
    );

    expect(allowedValues).toEqual([true]);
  });
});

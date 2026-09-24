import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { TaskRoleGuard } from "./TaskRoleGuard";

/**
 * `TaskRoleGuard` 的治理者放行（缺陷 O-25 的回归守门）。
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
 *
 * ## 为什么 M08 也需要它（M07 已有一份）
 *
 * 任务详情的 `myRole` / `governor` 来自**任务详情响应**
 * （`TaskDetailResponse.myRole` / `.governor`），而详情页挂在 `/tasks/:taskId` 下、
 * **不在 M06 的 `ProjectLayout` 内**，拿不到 `ProjectContext`。
 * 项目内页面（看板 / 缺陷 / 树）则从 `ProjectContext` 取值——两处的判定都收在
 * M06 的 `roleAtLeastOrGovernor` 里（同一规则只有一个可信实现）。
 */
describe("TaskRoleGuard 的治理者放行", () => {
  it("asGovernor=true：不是成员也能拿到可点的按钮（O-25 的核心回归）", () => {
    render(
      <TaskRoleGuard atLeast="MEMBER" role={null} asGovernor>
        {() => <button type="button">新建任务</button>}
      </TaskRoleGuard>,
    );

    expect(screen.getByRole("button", { name: "新建任务" })).toBeEnabled();
  });

  it("asGovernor=true：要求 ≥ OWNER 时同样放行", () => {
    render(
      <TaskRoleGuard atLeast="OWNER" role={null} asGovernor>
        {() => <button type="button">变更类型</button>}
      </TaskRoleGuard>,
    );

    expect(screen.getByRole("button", { name: "变更类型" })).toBeEnabled();
  });

  it("asGovernor 省略（默认 false）：不是成员时渲染但禁用，行为不变", () => {
    render(
      <TaskRoleGuard atLeast="MEMBER" role={null}>
        {() => <button type="button">新建任务</button>}
      </TaskRoleGuard>,
    );

    expect(screen.getByRole("button", { name: "新建任务" })).toBeDisabled();
  });

  it("asGovernor 省略（默认 false）：观察者角色不足以创建，渲染但禁用", () => {
    render(
      <TaskRoleGuard atLeast="MEMBER" role="VIEWER">
        {() => <button type="button">新建任务</button>}
      </TaskRoleGuard>,
    );

    expect(screen.getByRole("button", { name: "新建任务" })).toBeDisabled();
  });

  it("真实角色达标时放行（与 asGovernor 无关）", () => {
    render(
      <TaskRoleGuard atLeast="MEMBER" role="MEMBER">
        {() => <button type="button">新建任务</button>}
      </TaskRoleGuard>,
    );

    expect(screen.getByRole("button", { name: "新建任务" })).toBeEnabled();
  });

  it("渲染函数的 allowed 参数与按钮可用性一致", () => {
    const allowedValues: boolean[] = [];
    render(
      <TaskRoleGuard atLeast="MEMBER" role={null} asGovernor>
        {(allowed) => {
          allowedValues.push(allowed);
          return <button type="button">新建任务</button>;
        }}
      </TaskRoleGuard>,
    );

    expect(allowedValues).toEqual([true]);
  });

  it("角色不足时 fieldset 带原生 title 说明（用户能看到「为什么点不动」）", () => {
    const { container } = render(
      <TaskRoleGuard atLeast="MEMBER" role={null}>
        {() => <button type="button">新建任务</button>}
      </TaskRoleGuard>,
    );

    const fieldset = container.querySelector("fieldset");
    expect(fieldset?.title).toContain("项目成员");
  });
});

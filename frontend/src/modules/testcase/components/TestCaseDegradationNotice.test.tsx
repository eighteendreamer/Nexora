import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";

import { TestCaseDegradationNotice } from "./TestCaseDegradationNotice";

/**
 * 降级提示条（`07-ui-pages.md` §6.3）。
 *
 * ## 为什么要单独一个组件，而不是直接复用 M06 的 `DegradationNotice`
 *
 * M06 的组件签名是 `({ text }: { text: string | null })`，**只有一个中性变体**。
 * 而 §6.3 第 1 条要求「可见项目范围不可用」时给**黄色/错误级**提示
 * （「列表可能不完整」），与「姓名显示成数字」这种中性降级**严重程度不同**：
 * 前者意味着**你看到的不只是少一列，而是少了一批用例**。
 * 用中性提示会让用户以为「只是显示问题」，从而漏测。
 *
 * ## 判据
 *
 * | 输入 | 期望 |
 * |---|---|
 * | 无降级 | 一个 `role="alert"` 都不渲染 |
 * | 仅中性降级 | 1 条，标题「部分信息暂时不可用」 |
 * | 仅可见范围降级 | 1 条，**错误级**，文案含「可能不完整」，且**不是**中性标题 |
 * | 两类同时 | 2 条，错误级在前 |
 * | 重复的同一条 | 合并成 1 条 |
 */
describe("TestCaseDegradationNotice", () => {
  const degradation = (dependency: string, impact: string, hint: string | null = null) => ({
    dependency,
    impact,
    hint,
  });

  it("无降级时不渲染任何提示", () => {
    const { container } = render(<TestCaseDegradationNotice degradations={undefined} />);
    expect(screen.queryAllByRole("alert")).toHaveLength(0);

    const empty = render(<TestCaseDegradationNotice degradations={[]} />);
    expect(empty.container.querySelectorAll("[role='alert']")).toHaveLength(0);
    expect(container.querySelectorAll("[role='alert']")).toHaveLength(0);
  });

  it("中性降级（任务标题解析失败）只给中性提示", () => {
    render(
      <TestCaseDegradationNotice
        degradations={[degradation("task", "TASK_READ_FAILED", "任务模块当前不可用")]}
      />,
    );

    expect(screen.getAllByRole("alert")).toHaveLength(1);
    expect(screen.getByText("部分信息暂时不可用")).toBeDefined();
    expect(screen.getByRole("alert").textContent).toContain("任务");
  });

  it("可见范围不可用时给错误级提示，且不能说成「部分信息暂时不可用」", () => {
    render(
      <TestCaseDegradationNotice
        degradations={[degradation("project", "VISIBLE_SCOPE_UNAVAILABLE")]}
      />,
    );

    expect(screen.getAllByRole("alert")).toHaveLength(1);
    expect(screen.queryByText("部分信息暂时不可用")).toBeNull();
    expect(screen.getByRole("alert").textContent).toContain("可能不完整");
  });

  it("两类同时出现时渲染两条，错误级在前", () => {
    render(
      <TestCaseDegradationNotice
        degradations={[
          degradation("system", "PRIORITY_LABEL_READ_FAILED"),
          degradation("project", "VISIBLE_SCOPE_UNAVAILABLE"),
        ]}
      />,
    );

    const alerts = screen.getAllByRole("alert");
    expect(alerts).toHaveLength(2);
    expect(alerts[0].textContent).toContain("可能不完整");
    expect(alerts[1].textContent).toContain("优先级");
  });

  it("只有项目角色降级时不渲染任何提示（§6.3 第 2 条）", () => {
    render(
      <TestCaseDegradationNotice
        degradations={[degradation("project", "PROJECT_ROLE_READ_FAILED")]}
      />,
    );

    expect(screen.queryAllByRole("alert")).toHaveLength(0);
  });

  it("重复的同一条降级只渲染一条", () => {
    render(
      <TestCaseDegradationNotice
        degradations={[
          degradation("task", "TASK_READ_FAILED"),
          degradation("task", "TASK_READ_FAILED"),
        ]}
      />,
    );

    expect(screen.getAllByRole("alert")).toHaveLength(1);
  });
});

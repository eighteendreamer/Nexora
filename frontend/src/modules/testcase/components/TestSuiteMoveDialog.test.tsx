import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import type { TestSuiteTreeNode } from "../types";
import { TestSuiteMoveDialog } from "./TestSuiteMoveDialog";

/**
 * 移动对话框的**候选过滤**（`09-test-plan` 用例 43 的前端那一半）。
 *
 * ## 为什么前端也要守
 *
 * 后端对「移动到当前父」是**拒绝**（`TEST_SUITE_MOVE_NO_CHANGE`）。
 * 如果前端把「当前父」当成正常选项摆出来，用户选中 → 提交 → 收到一个
 * 他无法理解的错误。**让用户选中一个必然失败的值，是最没必要的一次往返。**
 *
 * ⚠️ 这只是体验优化：真正的判定在后端（本组件不知道树深上限与同级重名）。
 */

const treeSpies = vi.hoisted(() => ({ useSuiteTree: vi.fn() }));

vi.mock("../hooks/use-test-projects", () => ({ useSuiteTree: treeSpies.useSuiteTree }));

/** 一棵最小树：R1 → A → A1，另有一个兄弟 R2。 */
function tree(): TestSuiteTreeNode[] {
  return [
    node(1, null, "R1", 0, [node(2, 1, "A", 1, [node(3, 2, "A1", 2, [])])]),
    node(4, null, "R2", 0, []),
  ];
}

function node(
  id: number,
  parentId: number | null,
  name: string,
  depth: number,
  children: TestSuiteTreeNode[],
): TestSuiteTreeNode {
  return { id, parentId, name, sortOrder: 10, depth, caseCount: 0, version: 1, children };
}

function renderDialog(suite: TestSuiteTreeNode) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <TestSuiteMoveDialog testProjectId={12} suite={suite} open onOpenChange={() => undefined} />
    </QueryClientProvider>,
  );
}

/** 下拉里的全部选项文本（不含 disabled 判断）。 */
function optionLabels(): string[] {
  const select = screen.getByLabelText("移动到") as HTMLSelectElement;
  return [...select.options].map((option) => option.textContent ?? "");
}

describe("TestSuiteMoveDialog 的候选过滤", () => {
  beforeEach(() => {
    treeSpies.useSuiteTree.mockReturnValue({ data: { items: tree() } });
  });

  it("⚠️ 候选里**不含**当前父（用例 43：选中它必然被后端拒绝）", () => {
    // 把 A（parentId=1，当前父是 R1）拿去移动
    const a = tree()[0].children[0];
    renderDialog(a);

    const labels = optionLabels();
    expect(labels.some((text) => text.includes("R1"))).toBe(false);
    // 成对锚点：R2 不是当前父，必须**还在**候选里（否则就是「全过滤掉了」的假绿）
    expect(labels.some((text) => text.includes("R2"))).toBe(true);
  });

  it("⚠️ 候选里不含自己与自己的后代（环，既有的那条）", () => {
    const a = tree()[0].children[0];
    renderDialog(a);

    const labels = optionLabels();
    expect(labels.some((text) => text.includes("A1"))).toBe(false);
  });

  it("⚠️ 已经是根套件时，「提升为根」禁用（那等于没移动）", () => {
    const r2 = tree()[1];
    renderDialog(r2);

    const select = screen.getByLabelText("移动到") as HTMLSelectElement;
    const rootOption = [...select.options].find((option) => option.value === "");
    expect(rootOption?.disabled, "根套件的「提升为根」必须禁用").toBe(true);
    expect(rootOption?.textContent).toContain("已经是根套件");
  });

  it("⚠️ 已经是根套件时，提交按钮初始就是禁用的（默认选中＝无变化）", () => {
    const r2 = tree()[1];
    renderDialog(r2);

    expect(screen.getByRole("button", { name: "确认移动" })).toBeDisabled();
  });

  it("非根套件：默认选中「提升为根」是**合法**的，按钮可用", () => {
    const a = tree()[0].children[0];
    renderDialog(a);

    expect(screen.getByRole("button", { name: "确认移动" })).toBeEnabled();
  });
});

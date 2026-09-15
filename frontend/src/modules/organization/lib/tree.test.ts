import { describe, expect, it } from "vitest";

import {
  buildDepartmentTree,
  collectDescendantIds,
  findTreeNode,
  flattenTree,
  movableParents,
} from "@/modules/organization/lib/tree";
import type { Department } from "@/modules/organization/types";

function dept(
  id: number,
  parentId: number | null,
  overrides: Partial<Department> = {},
): Department {
  return {
    id,
    code: `d-${id}`,
    name: `部门${id}`,
    parentId,
    path: "/",
    level: parentId === null ? 1 : 2,
    leaderEmployeeId: null,
    sortOrder: 0,
    status: "ACTIVE",
    ...overrides,
  };
}

describe("buildDepartmentTree", () => {
  it("由扁平列表组装成嵌套树", () => {
    const tree = buildDepartmentTree([dept(1, null), dept(2, 1), dept(3, 1), dept(4, 2)]);

    expect(tree).toHaveLength(1);
    expect(tree[0].id).toBe(1);
    expect(tree[0].children.map((n) => n.id)).toEqual([2, 3]);
    expect(tree[0].children[0].children.map((n) => n.id)).toEqual([4]);
  });

  it("同级按 sortOrder 升序，相同则按名称", () => {
    const tree = buildDepartmentTree([
      dept(1, null, { sortOrder: 2, name: "乙" }),
      dept(2, null, { sortOrder: 1, name: "甲" }),
      dept(3, null, { sortOrder: 2, name: "甲" }),
    ]);

    expect(tree.map((n) => n.id)).toEqual([2, 3, 1]);
  });

  it("父节点不存在时视为根节点，不静默丢弃", () => {
    const tree = buildDepartmentTree([dept(1, null), dept(2, 999)]);

    expect(tree.map((n) => n.id).sort()).toEqual([1, 2]);
  });
});

describe("树导航", () => {
  const tree = buildDepartmentTree([dept(1, null), dept(2, 1), dept(3, 2), dept(4, 1)]);

  it("flattenTree 深度优先且父先于子", () => {
    expect(flattenTree(tree).map((n) => n.id)).toEqual([1, 2, 3, 4]);
  });

  it("findTreeNode 命中与未命中", () => {
    expect(findTreeNode(tree, 3)?.id).toBe(3);
    expect(findTreeNode(tree, 999)).toBeNull();
  });

  it("collectDescendantIds 只含后代，不含自身", () => {
    expect(collectDescendantIds(tree, 1).sort()).toEqual([2, 3, 4]);
    expect(collectDescendantIds(tree, 3)).toEqual([]);
    expect(collectDescendantIds(tree, 999)).toEqual([]);
  });

  it("movableParents 排除自身与自身后代（防成环）", () => {
    const candidates = movableParents(tree, 2).map((n) => n.id);

    expect(candidates).toContain(1);
    expect(candidates).toContain(4);
    expect(candidates).not.toContain(2);
    expect(candidates).not.toContain(3);
  });
});

import type { Department, DepartmentTreeNode } from "../types";

/**
 * 部门树纯函数工具。
 *
 * 后端 `GET /departments/tree` 已返回嵌套结构，但「扁平列表 → 树」与「树导航」
 * 是两处高频且容易写错的逻辑（排序、孤儿节点、后代集合），单独抽成纯函数便于测试。
 */

/**
 * 由扁平部门列表组装成树。
 *
 * 规则：
 * - 同级按 `sortOrder` 升序，相同则按 `name` 本地化比较；
 * - `parentId` 为空或指向不存在的节点时，该节点作为根节点（避免孤儿数据静默丢失）；
 * - 不修改入参。
 *
 * @param flat 扁平部门列表
 * @returns 根节点数组
 */
export function buildDepartmentTree(flat: Department[]): DepartmentTreeNode[] {
  const nodes = new Map<number, DepartmentTreeNode>();
  for (const item of flat) {
    nodes.set(item.id, {
      id: item.id,
      code: item.code,
      name: item.name,
      level: item.level,
      parentId: item.parentId,
      leader: null,
      sortOrder: item.sortOrder,
      status: item.status,
      children: [],
    });
  }

  const roots: DepartmentTreeNode[] = [];
  for (const node of nodes.values()) {
    const parent = node.parentId === null ? undefined : nodes.get(node.parentId);
    if (parent) {
      parent.children.push(node);
    } else {
      roots.push(node);
    }
  }

  sortRecursively(roots);
  return roots;
}

function sortRecursively(nodes: DepartmentTreeNode[]): void {
  nodes.sort((a, b) => a.sortOrder - b.sortOrder || a.name.localeCompare(b.name, "zh-CN"));
  for (const node of nodes) {
    sortRecursively(node.children);
  }
}

/**
 * 深度优先展平树。
 *
 * @param nodes 根节点数组
 * @returns 展平后的节点数组（父节点先于子节点）
 */
export function flattenTree(nodes: DepartmentTreeNode[]): DepartmentTreeNode[] {
  const result: DepartmentTreeNode[] = [];
  const walk = (list: DepartmentTreeNode[]) => {
    for (const node of list) {
      result.push(node);
      walk(node.children);
    }
  };
  walk(nodes);
  return result;
}

/**
 * 按 id 查找树节点。
 *
 * @param nodes 根节点数组
 * @param id    部门标识
 * @returns 命中的节点，未找到返回 null
 */
export function findTreeNode(nodes: DepartmentTreeNode[], id: number): DepartmentTreeNode | null {
  for (const node of nodes) {
    if (node.id === id) {
      return node;
    }
    const hit = findTreeNode(node.children, id);
    if (hit) {
      return hit;
    }
  }
  return null;
}

/**
 * 收集某节点的全部后代 id（不含自身）。
 *
 * 用途：移动部门时，候选父节点必须排除自身与自身后代——否则部门树成环，
 * 查子树会静默返回错误结果甚至死循环。后端也会拒绝，前端提前过滤是体验优化。
 *
 * @param nodes 根节点数组
 * @param id    目标部门标识
 * @returns 后代 id 列表；目标不存在时返回空数组
 */
export function collectDescendantIds(nodes: DepartmentTreeNode[], id: number): number[] {
  const target = findTreeNode(nodes, id);
  if (!target) {
    return [];
  }
  return flattenTree(target.children).map((node) => node.id);
}

/**
 * 计算移动部门时可选的父节点（排除自身与自身后代）。
 *
 * @param nodes 根节点数组
 * @param id    待移动的部门标识
 * @returns 可选父节点（含「作为根部门」由调用方额外提供）
 */
export function movableParents(nodes: DepartmentTreeNode[], id: number): DepartmentTreeNode[] {
  const excluded = new Set<number>([id, ...collectDescendantIds(nodes, id)]);
  return flattenTree(nodes).filter((node) => !excluded.has(node.id));
}

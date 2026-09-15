/**
 * 部门树（左树）。
 *
 * 只负责展示与交互，不持有数据请求——树数据由页面注入，便于测试与复用。
 *
 * 设计取舍（07-ui-pages.md §4.3）：
 * - 支持展开/折叠与选中；
 * - 节点操作走显式菜单（新建下级 / 改名 / 移动 / 停用），**不做拖拽**——
 *   移动部门会重建整棵子树路径，拖拽容易误操作。
 *
 * 说明：后端 `DepartmentTreeResponse` 未提供员工数，故节点不显示员工数徽标
 * （设计稿有此期望，属后端契约暂缺，已在交付说明中标注）。
 */
import { ChevronDown, ChevronRight, MoreHorizontal } from "lucide-react";
import { useState } from "react";

import { Button } from "@/components/ui/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { cn } from "@/lib/utils";

import type { DepartmentTreeNode } from "../types";

export interface DepartmentTreeProps {
  nodes: DepartmentTreeNode[];
  selectedId: number | null;
  onSelect: (node: DepartmentTreeNode) => void;
  onCreateChild: (node: DepartmentTreeNode) => void;
  onRename: (node: DepartmentTreeNode) => void;
  onMove: (node: DepartmentTreeNode) => void;
  onDisable: (node: DepartmentTreeNode) => void;
}

export function DepartmentTree({
  nodes,
  selectedId,
  onSelect,
  onCreateChild,
  onRename,
  onMove,
  onDisable,
}: DepartmentTreeProps) {
  const [expanded, setExpanded] = useState<Set<number>>(() => new Set(nodes.map((n) => n.id)));

  const toggle = (id: number) => {
    setExpanded((prev) => {
      const next = new Set(prev);
      if (next.has(id)) {
        next.delete(id);
      } else {
        next.add(id);
      }
      return next;
    });
  };

  return (
    <ul className="space-y-0.5" role="tree">
      {nodes.map((node) => (
        <TreeNode
          key={node.id}
          node={node}
          depth={0}
          expanded={expanded}
          selectedId={selectedId}
          onToggle={toggle}
          onSelect={onSelect}
          onCreateChild={onCreateChild}
          onRename={onRename}
          onMove={onMove}
          onDisable={onDisable}
        />
      ))}
    </ul>
  );
}

interface TreeNodeProps extends Omit<DepartmentTreeProps, "nodes"> {
  node: DepartmentTreeNode;
  depth: number;
  expanded: Set<number>;
  onToggle: (id: number) => void;
}

function TreeNode({
  node,
  depth,
  expanded,
  selectedId,
  onToggle,
  onSelect,
  onCreateChild,
  onRename,
  onMove,
  onDisable,
}: TreeNodeProps) {
  const hasChildren = node.children.length > 0;
  const isExpanded = expanded.has(node.id);
  const isSelected = selectedId === node.id;

  return (
    <li role="treeitem" aria-expanded={hasChildren ? isExpanded : undefined}>
      <div
        className={cn(
          "group flex items-center gap-1 rounded-md pr-1 text-sm",
          isSelected ? "bg-accent text-accent-foreground" : "hover:bg-accent/50",
        )}
        style={{ paddingLeft: `${depth * 16}px` }}
      >
        {hasChildren ? (
          <button
            type="button"
            aria-label={isExpanded ? "折叠" : "展开"}
            className="flex size-6 shrink-0 items-center justify-center text-muted-foreground"
            onClick={() => onToggle(node.id)}
          >
            {isExpanded ? (
              <ChevronDown className="size-3.5" />
            ) : (
              <ChevronRight className="size-3.5" />
            )}
          </button>
        ) : (
          <span className="size-6 shrink-0" />
        )}

        <button
          type="button"
          className="flex min-w-0 flex-1 items-center gap-2 py-1.5 text-left"
          onClick={() => onSelect(node)}
        >
          <span className="truncate">{node.name}</span>
          <span className="font-mono text-xs text-muted-foreground">{node.code}</span>
          {node.status === "DISABLED" ? (
            <span className="text-xs text-muted-foreground">（已停用）</span>
          ) : null}
        </button>

        <DropdownMenu>
          <DropdownMenuTrigger asChild>
            <Button
              variant="ghost"
              size="sm"
              className="size-6 shrink-0 p-0 opacity-0 group-hover:opacity-100 data-[state=open]:opacity-100"
              aria-label="部门操作"
            >
              <MoreHorizontal className="size-3.5" />
            </Button>
          </DropdownMenuTrigger>
          <DropdownMenuContent align="end">
            <DropdownMenuItem onSelect={() => onCreateChild(node)}>新建下级部门</DropdownMenuItem>
            <DropdownMenuItem onSelect={() => onRename(node)}>修改部门</DropdownMenuItem>
            <DropdownMenuItem onSelect={() => onMove(node)}>移动到…</DropdownMenuItem>
            <DropdownMenuItem onSelect={() => onDisable(node)}>停用部门</DropdownMenuItem>
          </DropdownMenuContent>
        </DropdownMenu>
      </div>

      {hasChildren && isExpanded ? (
        <ul role="group">
          {node.children.map((child) => (
            <TreeNode
              key={child.id}
              node={child}
              depth={depth + 1}
              expanded={expanded}
              selectedId={selectedId}
              onToggle={onToggle}
              onSelect={onSelect}
              onCreateChild={onCreateChild}
              onRename={onRename}
              onMove={onMove}
              onDisable={onDisable}
            />
          ))}
        </ul>
      ) : null}
    </li>
  );
}

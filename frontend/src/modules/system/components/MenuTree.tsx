/**
 * 菜单树（左树）。
 *
 * 与 M03 的 `DepartmentTree` 同构（后端决策 D39：复用交互形态，降低学习成本）：
 * 支持展开 / 折叠与选中，节点操作走显式菜单，**不做拖拽**。
 *
 * 只负责展示与交互，不持有数据请求——树数据由页面注入。
 *
 * 节点操作里有「上移 / 下移」而没有拖拽：排序值要成对交换才稳定，
 * 拖拽落点的不确定性反而更容易把同级顺序弄乱。
 */
import { ChevronDown, ChevronRight, MoreHorizontal } from "lucide-react";
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@/components/ui/dropdown-menu";
import { cn } from "@/lib/utils";

import { SYSTEM_PERMISSIONS } from "../permissions";
import { MENU_TYPE_LABELS, type MenuTreeNode, type MenuType } from "../types";

const TYPE_VARIANT: Record<MenuType, "default" | "secondary" | "outline"> = {
  DIRECTORY: "secondary",
  MENU: "default",
  BUTTON: "outline",
};

export interface MenuTreeProps {
  nodes: MenuTreeNode[];
  selectedId: number | null;
  onSelect: (node: MenuTreeNode) => void;
  onCreateChild: (node: MenuTreeNode) => void;
  onEdit: (node: MenuTreeNode) => void;
  onDelete: (node: MenuTreeNode) => void;
  /** 同级上移；已是同级第一个时由树禁用。 */
  onMoveUp: (node: MenuTreeNode) => void;
  /** 同级下移；已是同级最后一个时由树禁用。 */
  onMoveDown: (node: MenuTreeNode) => void;
}

export function MenuTree({
  nodes,
  selectedId,
  onSelect,
  onCreateChild,
  onEdit,
  onDelete,
  onMoveUp,
  onMoveDown,
}: MenuTreeProps) {
  const [expanded, setExpanded] = useState<Set<number>>(
    () => new Set(nodes.map((node) => node.id)),
  );

  const toggle = (id: number) => {
    setExpanded((previous) => {
      const next = new Set(previous);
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
      {nodes.map((node, index) => (
        <TreeNode
          key={node.id}
          node={node}
          depth={0}
          index={index}
          siblingCount={nodes.length}
          expanded={expanded}
          selectedId={selectedId}
          onToggle={toggle}
          onSelect={onSelect}
          onCreateChild={onCreateChild}
          onEdit={onEdit}
          onDelete={onDelete}
          onMoveUp={onMoveUp}
          onMoveDown={onMoveDown}
        />
      ))}
    </ul>
  );
}

interface TreeNodeProps extends Omit<MenuTreeProps, "nodes" | "selectedId"> {
  node: MenuTreeNode;
  depth: number;
  /** 在同级中的下标，用于禁用边界上的上移 / 下移。 */
  index: number;
  siblingCount: number;
  expanded: Set<number>;
  selectedId: number | null;
  onToggle: (id: number) => void;
}

function TreeNode({
  node,
  depth,
  index,
  siblingCount,
  expanded,
  selectedId,
  onToggle,
  onSelect,
  onCreateChild,
  onEdit,
  onDelete,
  onMoveUp,
  onMoveDown,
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
          <Badge variant={TYPE_VARIANT[node.type]}>{MENU_TYPE_LABELS[node.type]}</Badge>
          {node.visible ? null : (
            <span className="text-xs text-muted-foreground">（不在侧栏显示）</span>
          )}
        </button>

        <Can permission={SYSTEM_PERMISSIONS.MENU_MANAGE}>
          <DropdownMenu>
            <DropdownMenuTrigger asChild>
              <Button
                variant="ghost"
                size="sm"
                className="size-6 shrink-0 p-0 opacity-0 group-hover:opacity-100 data-[state=open]:opacity-100"
                aria-label="菜单操作"
              >
                <MoreHorizontal className="size-3.5" />
              </Button>
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end">
              <DropdownMenuItem onSelect={() => onCreateChild(node)}>新建下级菜单</DropdownMenuItem>
              <DropdownMenuItem onSelect={() => onEdit(node)}>修改菜单</DropdownMenuItem>
              <DropdownMenuItem disabled={index === 0} onSelect={() => onMoveUp(node)}>
                上移
              </DropdownMenuItem>
              <DropdownMenuItem
                disabled={index === siblingCount - 1}
                onSelect={() => onMoveDown(node)}
              >
                下移
              </DropdownMenuItem>
              <DropdownMenuItem className="text-destructive" onSelect={() => onDelete(node)}>
                删除菜单
              </DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>
        </Can>
      </div>

      {hasChildren && isExpanded ? (
        <ul role="group">
          {node.children.map((child, childIndex) => (
            <TreeNode
              key={child.id}
              node={child}
              depth={depth + 1}
              index={childIndex}
              siblingCount={node.children.length}
              expanded={expanded}
              selectedId={selectedId}
              onToggle={onToggle}
              onSelect={onSelect}
              onCreateChild={onCreateChild}
              onEdit={onEdit}
              onDelete={onDelete}
              onMoveUp={onMoveUp}
              onMoveDown={onMoveDown}
            />
          ))}
        </ul>
      ) : null}
    </li>
  );
}

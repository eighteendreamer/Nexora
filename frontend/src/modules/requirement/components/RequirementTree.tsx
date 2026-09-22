import { ChevronDown, ChevronRight, Plus } from "lucide-react";

import { Button } from "@/components/ui/button";

import { flattenTree } from "../lib/requirement-format";
import { REQUIREMENT_LIMITS, type RequirementTreeNode } from "../types";

import { RequirementCode } from "./RequirementCode";
import { RequirementStatusBadge } from "./RequirementStatusBadge";
import { RequirementTypeBadge } from "./RequirementTypeBadge";

/**
 * 需求树（可折叠）。
 *
 * ## 折叠是**纯前端状态**，不重新请求
 *
 * `07-ui-pages.md` §4.5：整棵树在**一次请求**里返回，因此折叠 / 展开不触发网络往返
 * ——重新请求会让「折叠」这个纯视觉动作变成一次数据刷新，展开后看到的内容可能
 * 与折叠前不同（有人刚好改了状态），而用户会以为是自己看错了。
 * 展开集合因此由调用方（页面）持有，好让「展开全部 / 折叠全部」也能操作它。
 *
 * ## 为什么没有「负责人」列（与文档不一致）
 *
 * `07-ui-pages.md` §4.5 的树行示意里有「负责人」，但
 * `RequirementTreeNodeResponse`（已核对后端 DTO）**没有该字段**：
 * 树是一次性把所有节点拉回来的，带上姓名意味着每个节点都要去 M02 取一次名字，
 * 后端选择不带。因此这里**不显示负责人**，并在界面下方说明「负责人请在列表视图查看」
 * ——比显示一列「—」诚实，也比假装有这一列好。
 *
 * ## 没有拖拽（决策 D100）
 *
 * 拖拽的即时反馈与 `move` 的高危确认在体验上冲突，且拖错父节点会**批量改后代**。
 * 移动的入口在需求详情页（「移动需求」按钮），本组件只提供「添加子需求」。
 */
export interface RequirementTreeProps {
  nodes: RequirementTreeNode[];
  /** 已展开的节点标识集合。 */
  expanded: ReadonlySet<number>;
  onToggle: (nodeId: number) => void;
  /** 「添加子需求」；不传则不显示该按钮。 */
  onAddChild?: (node: RequirementTreeNode) => void;
  /** 「添加子需求」被禁用的原因（如项目已归档、层级已满）。 */
  addChildDisabledReason?: (node: RequirementTreeNode) => string | null;
}

export function RequirementTree({
  nodes,
  expanded,
  onToggle,
  onAddChild,
  addChildDisabledReason,
}: RequirementTreeProps) {
  const rows = flattenTree(nodes, expanded);

  return (
    <ul className="rounded-lg border py-1">
      {rows.map(({ node, level, hasChildren }) => {
        const open = expanded.has(node.id);
        const disabledReason = addChildDisabledReason?.(node) ?? null;
        const depthExhausted = node.depth + 1 > REQUIREMENT_LIMITS.TREE_MAX_DEPTH;

        return (
          <li
            key={node.id}
            className="flex flex-wrap items-center gap-2 px-2 py-1.5 text-sm hover:bg-muted/40"
            style={{ paddingLeft: `${level * 1.25 + 0.5}rem` }}
          >
            {hasChildren ? (
              <button
                type="button"
                className="text-muted-foreground hover:text-foreground"
                aria-expanded={open}
                aria-label={open ? "折叠" : "展开"}
                onClick={() => onToggle(node.id)}
              >
                {open ? <ChevronDown className="size-4" /> : <ChevronRight className="size-4" />}
              </button>
            ) : (
              // 无子节点时占位，让同层的编码对齐
              <span className="inline-block size-4" aria-hidden="true" />
            )}

            <RequirementCode id={node.id} code={node.code} />
            <span className="min-w-0 flex-1 truncate" title={node.title}>
              {node.title}
            </span>
            <RequirementTypeBadge requirementType={node.requirementType} />
            <RequirementStatusBadge status={node.status} />
            <span className="w-24 text-xs text-muted-foreground">
              {node.priority === null ? "—" : node.priority}
            </span>
            <span className="w-20 text-right text-xs text-muted-foreground">
              {node.childCount} 个子
            </span>

            {onAddChild === undefined ? null : (
              <Button
                variant="ghost"
                size="sm"
                className="h-6 px-2"
                disabled={depthExhausted || disabledReason !== null}
                title={
                  depthExhausted
                    ? `已在第 ${node.depth + 1} 层，不能再加子需求（最多 ${
                        REQUIREMENT_LIMITS.TREE_MAX_DEPTH + 1
                      } 层）`
                    : (disabledReason ?? "在这个需求下添加子需求")
                }
                onClick={() => onAddChild(node)}
              >
                <Plus className="size-3.5" />
                添加子需求
              </Button>
            )}
          </li>
        );
      })}
    </ul>
  );
}

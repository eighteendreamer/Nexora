import { ChevronDown, ChevronRight } from "lucide-react";
import { useState } from "react";
import { Link } from "react-router-dom";

import { Button } from "@/components/ui/button";
import { DataState } from "@/components/data-state";

import { collectAllTreeIds, flattenTree } from "../lib/task-format";
import { taskDetailPath } from "../lib/task-paths";
import type { TaskTreeNode } from "../types";

import { TaskStatusBadge } from "./TaskStatusBadge";
import { TaskTypeBadge } from "./TaskTypeBadge";

/**
 * 项目任务树（**嵌套 `items`，递归渲染**）。
 *
 * ## 缩进用递归层级，**不用 `depth` 字段**（决策 D91）
 *
 * `depth` 是后端算的**绝对层级**（根 = 0）。当树是「以某个任务为根的子树」时
 * （`rootTaskId` 非空），`depth` 会从 2 开始，直接拿它当缩进会让整棵子树
 * 凭空右移。`flattenTree` 返回的 `level` 是**相对当前根的层级**，永远正确。
 *
 * ## 折叠是**本地状态，不重新请求**
 *
 * `flattenTree` 接受「已展开的节点集合」；不传表示全部展开。
 * 这里维护**已折叠**的集合，渲染时取补集——「默认全展开」与「折叠了几个」
 * 在语义上更贴合用户直觉，也避免首次渲染要遍历一次树。
 *
 * ## 排序由后端保证
 *
 * 后端按 `path ASC`（**前序**）返回，因此前端**不重新排序**：
 * 重排会让「父在前、子紧随其后」这条隐含约定失效，而树视图完全依赖它。
 *
 * ## 行点击跳详情
 *
 * 每一行有两个链接（编码与标题），与表格一致：**不做整行可点**——
 * 行内没有其它链接，但整行可点会让「想选中文字」变成「跳走了」。
 */
export interface TaskTreeProps {
  nodes: TaskTreeNode[];
  loading: boolean;
  error: unknown;
  onRetry: () => void;
  emptyText: string;
}

export function TaskTree({ nodes, loading, error, onRetry, emptyText }: TaskTreeProps) {
  const [collapsed, setCollapsed] = useState<ReadonlySet<number>>(new Set());

  const allIds = collectAllTreeIds(nodes);
  const expanded = new Set(allIds.filter((id) => !collapsed.has(id)));
  const rows = flattenTree(nodes, expanded);

  const toggle = (id: number) => {
    const next = new Set(collapsed);
    if (next.has(id)) {
      next.delete(id);
    } else {
      next.add(id);
    }
    setCollapsed(next);
  };

  return (
    <DataState
      loading={loading}
      error={error}
      empty={rows.length === 0}
      emptyText={emptyText}
      onRetry={onRetry}
      skeletonRows={6}
    >
      <div className="space-y-2">
        <div className="flex items-center gap-2">
          <Button
            variant="outline"
            size="sm"
            disabled={allIds.length === 0}
            onClick={() => setCollapsed(new Set())}
          >
            展开全部
          </Button>
          <Button
            variant="outline"
            size="sm"
            disabled={allIds.length === 0}
            onClick={() => setCollapsed(new Set(allIds))}
          >
            折叠全部
          </Button>
          <span className="text-xs text-muted-foreground">
            共 {rows.length} 行（折叠的节点不在此计数）
          </span>
        </div>

        <ul className="space-y-1">
          {rows.map((row) => (
            <li
              key={row.node.id}
              className="flex flex-wrap items-center gap-2 rounded-lg border p-2 text-sm"
              // 缩进用递归层级（决策 D91），不用后端的 `depth`
              style={{ marginLeft: `${row.level * 20}px` }}
            >
              {row.hasChildren ? (
                <Button
                  variant="ghost"
                  size="icon-sm"
                  title={collapsed.has(row.node.id) ? "展开子任务" : "折叠子任务"}
                  onClick={() => toggle(row.node.id)}
                >
                  {collapsed.has(row.node.id) ? <ChevronRight /> : <ChevronDown />}
                </Button>
              ) : (
                <span className="w-7" aria-hidden />
              )}

              <Link
                to={taskDetailPath(row.node.id)}
                className="font-mono text-xs hover:underline"
                title={`任务编码：${row.node.code}`}
              >
                {row.node.code}
              </Link>

              <Link
                to={taskDetailPath(row.node.id)}
                className="max-w-[24rem] truncate hover:underline"
                title={row.node.title}
              >
                {row.node.title}
              </Link>

              <TaskTypeBadge taskType={row.node.taskType} />
              <TaskStatusBadge status={row.node.status} />
            </li>
          ))}
        </ul>

        <p className="text-xs text-muted-foreground">
          树的顺序由后端按路径前序给出（父在前、子紧随其后）。缩进用渲染层级而不是 后端的
          <code className="font-mono">depth</code>——以子任务为根时{" "}
          <code className="font-mono">depth</code> 会从中间值开始，直接用它会让整棵子树右移。
        </p>
      </div>
    </DataState>
  );
}

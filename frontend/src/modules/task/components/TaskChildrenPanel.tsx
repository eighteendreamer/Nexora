import { ChevronDown, ChevronRight, Plus } from "lucide-react";
import { useState } from "react";
import { Link } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { Button } from "@/components/ui/button";
import { DataState } from "@/components/data-state";

import { useTaskTree } from "../hooks/use-task-tree";
import { collectAllTreeIds, flattenTree, taskTypeLabel } from "../lib/task-format";
import { taskDetailPath } from "../lib/task-paths";
import { TASK_PERMISSIONS } from "../permissions";
import { TASK_TREE_DEPTH_HINT } from "../types";

import { TaskStatusBadge } from "./TaskStatusBadge";
import { TaskTypeBadge } from "./TaskTypeBadge";

/**
 * 子任务区块（**以当前任务为根的子树**）。
 *
 * ## 数据源就是任务树，只是带了 `rootTaskId`
 *
 * `GET /projects/{projectId}/tasks/tree?rootTaskId={id}` 返回以该任务为根的子树
 * （`TaskTreeResponse` 是**嵌套 `items`**，不是分页结构）。因此这里**不需要**
 * 新接口，也不做「逐层懒加载」——树是一次请求拿全的。
 *
 * ## 缩进用递归层级，**不用 `depth` 字段**（决策 D91）
 *
 * `depth` 是后端算的**绝对层级**（根 = 0）。当树是「以某个任务为根的子树」时，
 * `depth` 会从 1 或 2 开始，直接拿它当缩进会让整棵子树凭空右移。
 * `flattenTree` 返回的 `level` 是**相对当前根的层级**，永远正确。
 *
 * ## 折叠是**本地状态，不重新请求**
 *
 * `flattenTree` 接受「已展开的节点集合」；不传表示全部展开。
 * 这里维护的是**已折叠**的集合，渲染时取补集传进去——「默认全展开」
 * 与「折叠了几个」在语义上更贴合用户的直觉（也避免首次渲染要遍历一次树）。
 *
 * ## 「+ 新建子任务」带默认 `parentId`
 *
 * 点击后由调用方打开 `TaskFormDialog` 并把 `parentId` 预填为当前任务。
 * 按钮的可用性由 `Can`（权限点）与调用方给的 `createDisabledReason`（如项目已归档）
 * 共同决定——这里**不是** `allowedActions` 的领域：新增子任务不是状态流转动作。
 *
 * ## 层级上限只提示不拦截
 *
 * `TASK_LIMITS.TREE_MAX_DEPTH` 是前端兜底值（后端配置可能不同），
 * 因此这里只显示提示，超出时由后端的 `TASK_DEPTH_EXCEEDED` 兜底并给出可读文案。
 */
export interface TaskChildrenPanelProps {
  taskId: number;
  projectId: number;
  /** 是否发请求（只在「子任务」标签激活时为真）。 */
  enabled: boolean;
  /** 打开「新建子任务」对话框（`parentId` 由调用方预填为 `taskId`）。 */
  onCreateChild: () => void;
  /** 新建按钮的禁用原因（如项目已归档）。 */
  createDisabledReason?: string;
}

export function TaskChildrenPanel({
  taskId,
  projectId,
  enabled,
  onCreateChild,
  createDisabledReason,
}: TaskChildrenPanelProps) {
  const [collapsed, setCollapsed] = useState<ReadonlySet<number>>(new Set());

  const query = useTaskTree(projectId, { rootTaskId: taskId }, enabled);
  const nodes = query.data?.data.items ?? [];
  const total = query.data?.data.total ?? 0;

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
    <div className="space-y-3">
      <div className="flex flex-wrap items-center gap-3">
        <p className="text-sm text-muted-foreground">
          以这条任务为根的子树，共 {total} 个节点。{TASK_TREE_DEPTH_HINT}。
        </p>

        <Can permission={TASK_PERMISSIONS.CREATE}>
          <Button
            size="sm"
            className="ml-auto"
            disabled={createDisabledReason !== undefined}
            title={createDisabledReason ?? "新建一条子任务（父任务已预填为当前任务）"}
            onClick={onCreateChild}
          >
            <Plus />
            新建子任务
          </Button>
        </Can>
      </div>

      <DataState
        loading={query.isLoading}
        error={query.error}
        empty={rows.length === 0}
        emptyText="这条任务还没有子任务。用「新建子任务」把工作拆开，便于分别指派与跟踪。"
        onRetry={() => void query.refetch()}
        skeletonRows={3}
      >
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
                className="max-w-[20rem] truncate hover:underline"
                title={row.node.title}
              >
                {row.node.title}
              </Link>

              <TaskTypeBadge taskType={row.node.taskType} />
              <span className="text-xs text-muted-foreground">
                {taskTypeLabel(row.node.taskType)}
              </span>
              <TaskStatusBadge status={row.node.status} />
            </li>
          ))}
        </ul>
      </DataState>
    </div>
  );
}

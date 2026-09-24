import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

import { useTaskTree } from "../hooks/use-task-tree";
import { collectSubtreeIds, flattenTree, taskTypeLabel } from "../lib/task-format";
import { TASK_TREE_DEPTH_HINT } from "../types";

/**
 * 父任务选择器（**只列同项目、且排除自己与自己的子树**）。
 *
 * ## 为什么必须排除子树
 *
 * 后端对「移到自己的子任务下面」返回 409 `TASK_PARENT_CYCLE`，
 * 对「移到自己下面」返回 400 `TASK_PARENT_SELF`。
 * 让用户从下拉里选中一个必然失败的值，是最没必要的一次往返——
 * 而且他会以为「后端有 bug」。
 *
 * 排除依据是**项目任务树**：树是一次请求拿全的（不分页），因此可以本地算出
 * 「自己 + 全部后代」的集合。这比「只排除自己」更完整，也比逐层请求更省。
 *
 * ## 只列同项目
 *
 * 跨项目移动会被后端拒绝（`TASK_PARENT_CROSS_PROJECT`：父子必须同项目）。
 * 因此候选集来自**当前项目的树**，而不是「所有可见项目的任务」
 * ——后者会让用户看到一个必然失败的列表。
 *
 * ## 树深上限的提示
 *
 * 库层有深度约束，即最多 {@link TASK_TREE_DEPTH_HINT} 描述的层数。
 * 这里不按深度过滤候选（那需要算出「选中它之后我的子树最深会到第几层」，
 * 而候选节点的子树深度前端并不完整掌握——树可能只加载了部分层级）。
 * 因此在选择器下方给出提示，超限时由后端的 `TASK_DEPTH_EXCEEDED` 兜底
 * 并给出可读文案。
 */
export interface TaskParentSelectProps {
  /** 项目标识；`null` 表示尚未选定项目（选择器禁用）。 */
  projectId: number | null;
  /** 当前任务标识（排除自己与自己的子树）；创建时为 `null`。 */
  currentTaskId: number | null;
  /** 选中的父任务标识。 */
  value: number | null;
  onChange: (parentId: number | null) => void;
  /** 是否提供「无父任务（顶层）」选项。 */
  allowRoot: boolean;
  /** 「无父任务」的文案（移动时为「提升为顶层」）。 */
  rootLabel?: string;
  disabled?: boolean;
  id?: string;
}

/** 「无父任务」的哨兵值（`SelectItem` 不接受空字符串 value）。 */
const NO_PARENT = "__root__";

export function TaskParentSelect({
  projectId,
  currentTaskId,
  value,
  onChange,
  allowRoot,
  rootLabel = "无父任务（顶层）",
  disabled = false,
  id,
}: TaskParentSelectProps) {
  const enabled = projectId !== null && Number.isFinite(projectId) && projectId > 0;
  const tree = useTaskTree(projectId ?? 0, {}, enabled);

  if (!enabled) {
    return (
      <div className="space-y-2">
        <Select disabled>
          <SelectTrigger id={id} className="w-full">
            <SelectValue placeholder="请先选择项目" />
          </SelectTrigger>
        </Select>
        <p className="text-xs text-muted-foreground">
          父任务必须与任务同属一个项目，因此需要先确定项目。
        </p>
      </div>
    );
  }

  const nodes = tree.data?.data.items ?? [];
  const excluded =
    currentTaskId === null ? new Set<number>() : new Set(collectSubtreeIds(nodes, currentTaskId));
  const rows = flattenTree(nodes).filter((row) => !excluded.has(row.node.id));

  return (
    <div className="space-y-2">
      <Select
        value={value === null ? NO_PARENT : String(value)}
        disabled={disabled || tree.isLoading}
        onValueChange={(next) => onChange(next === NO_PARENT ? null : Number(next))}
      >
        <SelectTrigger id={id} className="w-full">
          <SelectValue placeholder="选择父任务" />
        </SelectTrigger>
        <SelectContent className="max-h-72">
          {allowRoot ? <SelectItem value={NO_PARENT}>{rootLabel}</SelectItem> : null}
          {rows.map((row) => (
            <SelectItem key={row.node.id} value={String(row.node.id)}>
              {/* 缩进用全角空格：`SelectItem` 内部的 padding 由 Radix 控制，
                  插入普通空格会被 HTML 折叠掉 */}
              {"　".repeat(row.level)}
              <span className="font-mono text-xs">{row.node.code}</span>
              <span className="ml-2">{row.node.title}</span>
              <span className="ml-2 text-xs text-muted-foreground">
                {taskTypeLabel(row.node.taskType)}
              </span>
            </SelectItem>
          ))}
          {rows.length === 0 && !tree.isLoading ? (
            <div className="px-2 py-1.5 text-xs text-muted-foreground">
              这个项目里没有可作为父任务的任务
            </div>
          ) : null}
        </SelectContent>
      </Select>

      <p className="text-xs text-muted-foreground">
        {TASK_TREE_DEPTH_HINT}；只能选择同一项目下的任务，且不会列出自己与自己的子任务
        （那会形成环）。
      </p>

      {tree.isError ? (
        <p className="text-xs text-muted-foreground">
          任务树加载失败，暂时无法列出候选父任务。可以先不设置父任务，稍后通过「移动」补上。
        </p>
      ) : null}

      {tree.data !== undefined && (tree.data.data.total ?? 0) > 0 && nodes.length === 0 ? (
        <p className="text-xs text-muted-foreground">
          任务树被收窄为只返回顶层节点（节点数超过阈值），因此候选列表可能不完整。
        </p>
      ) : null}
    </div>
  );
}

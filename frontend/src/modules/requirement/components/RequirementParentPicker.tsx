import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

import { useRequirementTree } from "../hooks/use-requirement-tree";
import { collectSubtreeIds, flattenTree, requirementTypeLabel } from "../lib/requirement-format";
import { REQUIREMENT_TREE_DEPTH_HINT } from "../types";

/**
 * 父需求选择器（**只列同项目、且排除自己与自己的子树**）。
 *
 * ## 为什么必须排除子树
 *
 * 后端对「移到自己的子需求下面」返回 409 `REQUIREMENT_HIERARCHY_CYCLE`，
 * 对「移到自己下面」返回 409 `REQUIREMENT_HIERARCHY_SELF_PARENT`。
 * 让用户从下拉里选中一个必然失败的值，是最没必要的一次往返——
 * 而且他会以为「后端有 bug」。
 *
 * 排除依据是**项目需求树**：树是一次请求拿全的（不分页），因此可以本地算出
 * 「自己 + 全部后代」的集合。这比「只排除自己」更完整，也比逐层请求更省。
 *
 * ## 只列同项目
 *
 * 跨项目移动会被后端拒绝（`REQUIREMENT_HIERARCHY_CROSS_PROJECT`：
 * 子需求必须与父需求同项目）。因此候选集来自**当前项目的树**，
 * 而不是「所有可见项目的需求」——后者会让用户看到一个必然失败的列表。
 *
 * ## 树深上限的提示
 *
 * 库层有 `CHECK (depth BETWEEN 0 AND 2)`，即最多 3 层。这里不按深度过滤候选
 * （那需要算出「选中它之后我的子树最深会到第几层」，而候选节点的子树深度
 * 前端并不完整掌握——树可能只加载了部分层级）。因此在选择器下方给出
 * {@link REQUIREMENT_TREE_DEPTH_HINT} 的提示，超限时由后端的
 * `REQUIREMENT_TREE_DEPTH_EXCEEDED` 兜底并给出可读文案。
 */
export interface RequirementParentPickerProps {
  /** 项目标识；`null` 表示尚未选定项目（选择器禁用）。 */
  projectId: number | null;
  /** 当前需求标识（排除自己与自己的子树）；创建时为 `null`。 */
  currentRequirementId: number | null;
  /** 选中的父需求标识。 */
  value: number | null;
  onChange: (parentId: number | null) => void;
  /** 是否提供「无父需求（顶层）」选项。 */
  allowRoot: boolean;
  /** 「无父需求」的文案（移动时为「提升为顶层」）。 */
  rootLabel?: string;
  disabled?: boolean;
  id?: string;
}

/** 「无父需求」的哨兵值（`SelectItem` 不接受空字符串 value）。 */
const NO_PARENT = "__root__";

export function RequirementParentPicker({
  projectId,
  currentRequirementId,
  value,
  onChange,
  allowRoot,
  rootLabel = "无父需求（顶层）",
  disabled = false,
  id,
}: RequirementParentPickerProps) {
  const enabled = projectId !== null && Number.isFinite(projectId) && projectId > 0;
  const tree = useRequirementTree(projectId ?? 0, {}, enabled);

  if (!enabled) {
    return (
      <div className="space-y-2">
        <Select disabled>
          <SelectTrigger id={id} className="w-full">
            <SelectValue placeholder="请先选择项目" />
          </SelectTrigger>
        </Select>
        <p className="text-xs text-muted-foreground">
          父需求必须与需求同属一个项目，因此需要先确定项目。
        </p>
      </div>
    );
  }

  const nodes = tree.data?.data.items ?? [];
  const excluded =
    currentRequirementId === null
      ? new Set<number>()
      : new Set(collectSubtreeIds(nodes, currentRequirementId));
  const rows = flattenTree(nodes).filter((row) => !excluded.has(row.node.id));

  return (
    <div className="space-y-2">
      <Select
        value={value === null ? NO_PARENT : String(value)}
        disabled={disabled || tree.isLoading}
        onValueChange={(next) => onChange(next === NO_PARENT ? null : Number(next))}
      >
        <SelectTrigger id={id} className="w-full">
          <SelectValue placeholder="选择父需求" />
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
                {requirementTypeLabel(row.node.requirementType)}
              </span>
            </SelectItem>
          ))}
          {rows.length === 0 && !tree.isLoading ? (
            <div className="px-2 py-1.5 text-xs text-muted-foreground">
              这个项目里没有可作为父需求的需求
            </div>
          ) : null}
        </SelectContent>
      </Select>

      <p className="text-xs text-muted-foreground">
        {REQUIREMENT_TREE_DEPTH_HINT}；只能选择同一项目下的需求，且不会列出自己与自己的子需求
        （那会形成环）。
      </p>

      {tree.isError ? (
        <p className="text-xs text-muted-foreground">
          需求树加载失败，暂时无法列出候选父需求。可以先不设置父需求，稍后通过「移动」补上。
        </p>
      ) : null}

      {tree.data !== undefined && (tree.data.data.total ?? 0) > 0 && nodes.length === 0 ? (
        <p className="text-xs text-muted-foreground">
          需求树被收窄为只返回顶层节点（节点数超过阈值），因此候选列表可能不完整。
        </p>
      ) : null}
    </div>
  );
}

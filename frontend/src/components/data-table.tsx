import type { ReactNode } from "react";

import { DataState } from "@/components/data-state";
import { Button } from "@/components/ui/button";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";
import { cn } from "@/lib/utils";

/**
 * 统一数据表格。
 *
 * 内部复用 {@link DataState} 承载 loading / error / empty / success 四态，
 * 不重写四态逻辑——「同一规则只有一个可信实现」。
 *
 * <h2>⚠️ 2026-11-03 的布局改造：为什么新增这些可选 prop 而不是改默认行为</h2>
 *
 * 本组件有 **63 个使用点**。把 `table-fixed` 设成默认会让所有未指定宽度的表格
 * **平均分列**（`table-fixed` 下没有 `colgroup` 的列等宽）—— 那会把现在还算能看的
 * 页面一起弄坏。所以：
 * <ul>
 *   <li>默认仍是 `table-auto`（浏览器按内容分配），<b>现有页面零变化</b>；</li>
 *   <li>传了任意一列的 `width` / `flex` 才切到 `table-fixed`（列宽受控）；</li>
 *   <li>字号从 `text-sm`（14px）降到 13px —— 密集表格里 14px 会让「编码 + 名称 + 企业」
 *       三列就吃掉 700px。</li>
 * </ul>
 */

export interface DataTableColumn<T> {
  /** 列标识，用于 React key。 */
  key: string;
  /** 表头内容。 */
  header: ReactNode;
  /** 单元格渲染函数，足以覆盖行内编辑与操作列。 */
  cell: (row: T) => ReactNode;
  /** 单元格类名。 */
  className?: string;
  /** 表头单元格类名（用于列宽、对齐）。 */
  headClassName?: string;
  /** 固定列宽（px）。与 `flex` 二选一。 */
  width?: number;
  /** 弹性列宽权重（名称/标题这类应占剩余空间的列用它）。 */
  flex?: number;
  /** 对齐方式；数字列应为 `right`。 */
  align?: "left" | "center" | "right";
}

export interface DataTablePagination {
  page: number;
  pageSize: number;
  total: number;
  onPageChange: (page: number) => void;
}

/** 行密度。密集列表用 `compact`，含操作按钮的用 `default`。 */
export type DataTableDensity = "compact" | "default" | "relaxed";

export interface DataTableProps<T> {
  columns: DataTableColumn<T>[];
  rows: T[];
  /** 行 key 提取器。 */
  rowKey: (row: T) => string | number;
  loading?: boolean;
  error?: unknown;
  emptyText?: string;
  emptyAction?: ReactNode;
  onRetry?: () => void;
  /** 传入即启用分页（仅总页数 > 1 时显示分页条）。 */
  pagination?: DataTablePagination;
  /** 行密度，默认 `default`（40px）。 */
  density?: DataTableDensity;
  /**
   * 表头是否吸顶。
   *
   * ⚠️ 需要配 `maxHeight` 才有效 —— 没有滚动容器时 `sticky` 是相对页面滚动的，
   * 而页面滚动时表头会被顶栏盖住，观感反而更差。
   */
  stickyHeader?: boolean;
  /** 表格区域最大高度（如 `"60vh"`）；传了才会产生内部滚动。 */
  maxHeight?: string;
}

const DENSITY_CLASS: Record<DataTableDensity, string> = {
  compact: "h-8",
  default: "h-10",
  relaxed: "h-12",
};

const ALIGN_CLASS = {
  left: "text-left",
  center: "text-center",
  right: "text-right",
} as const;

/** 只要任意一列声明了宽度，就切到受控布局；否则保持浏览器按内容分配。 */
function usesFixedLayout<T>(columns: DataTableColumn<T>[]): boolean {
  return columns.some((column) => column.width !== undefined || column.flex !== undefined);
}

export function DataTable<T>({
  columns,
  rows,
  rowKey,
  loading = false,
  error = null,
  emptyText = "暂无数据",
  emptyAction,
  onRetry,
  pagination,
  density = "default",
  stickyHeader = false,
  maxHeight,
}: DataTableProps<T>) {
  const totalPages = pagination
    ? Math.max(1, Math.ceil(pagination.total / pagination.pageSize))
    : 1;
  const fixed = usesFixedLayout(columns);
  const rowHeight = DENSITY_CLASS[density];

  return (
    <DataState
      loading={loading}
      error={error}
      empty={rows.length === 0}
      emptyText={emptyText}
      emptyAction={emptyAction}
      onRetry={onRetry}
    >
      <div className={cn("overflow-hidden rounded-lg border", maxHeight && "overflow-auto")}
        style={maxHeight ? { maxHeight } : undefined}
      >
        <Table className={cn("text-[13px]", fixed && "table-fixed")}>
          {fixed ? (
            <colgroup>
              {columns.map((column) => (
                <col
                  key={column.key}
                  style={
                    column.width !== undefined
                      ? { width: `${column.width}px` }
                      : undefined
                  }
                />
              ))}
            </colgroup>
          ) : null}
          <TableHeader
            className={cn(stickyHeader && maxHeight && "sticky top-0 z-10 bg-card")}
          >
            <TableRow>
              {columns.map((column) => (
                <TableHead
                  key={column.key}
                  className={cn(
                    "h-9 text-xs text-muted-foreground",
                    ALIGN_CLASS[column.align ?? "left"],
                    column.headClassName,
                  )}
                >
                  {column.header}
                </TableHead>
              ))}
            </TableRow>
          </TableHeader>
          <TableBody>
            {rows.map((row) => (
              <TableRow key={rowKey(row)} className={rowHeight}>
                {columns.map((column) => (
                  <TableCell
                    key={column.key}
                    className={cn(
                      "truncate",
                      ALIGN_CLASS[column.align ?? "left"],
                      column.align === "right" && "tabular-nums",
                      column.className,
                    )}
                  >
                    {column.cell(row)}
                  </TableCell>
                ))}
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </div>

      {pagination && totalPages > 1 ? (
        <div className="flex items-center justify-between pt-2">
          <span className="text-sm text-muted-foreground">
            共 {pagination.total} 条 · 第 {pagination.page} / {totalPages} 页
          </span>
          <div className="flex gap-2">
            <Button
              variant="outline"
              size="sm"
              disabled={pagination.page <= 1}
              onClick={() => pagination.onPageChange(pagination.page - 1)}
            >
              上一页
            </Button>
            <Button
              variant="outline"
              size="sm"
              disabled={pagination.page >= totalPages}
              onClick={() => pagination.onPageChange(pagination.page + 1)}
            >
              下一页
            </Button>
          </div>
        </div>
      ) : null}
    </DataState>
  );
}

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

/**
 * 统一数据表格。
 *
 * 内部复用 {@link DataState} 承载 loading / error / empty / success 四态，
 * 不重写四态逻辑——「同一规则只有一个可信实现」。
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
}

export interface DataTablePagination {
  page: number;
  pageSize: number;
  total: number;
  onPageChange: (page: number) => void;
}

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
}: DataTableProps<T>) {
  const totalPages = pagination
    ? Math.max(1, Math.ceil(pagination.total / pagination.pageSize))
    : 1;

  return (
    <DataState
      loading={loading}
      error={error}
      empty={rows.length === 0}
      emptyText={emptyText}
      emptyAction={emptyAction}
      onRetry={onRetry}
    >
      <div className="rounded-lg border">
        <Table>
          <TableHeader>
            <TableRow>
              {columns.map((column) => (
                <TableHead key={column.key} className={column.headClassName}>
                  {column.header}
                </TableHead>
              ))}
            </TableRow>
          </TableHeader>
          <TableBody>
            {rows.map((row) => (
              <TableRow key={rowKey(row)}>
                {columns.map((column) => (
                  <TableCell key={column.key} className={column.className}>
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

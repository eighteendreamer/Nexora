import type { ReactNode } from "react";
import { Link } from "react-router-dom";

import { DataTable, type DataTableColumn, type DataTablePagination } from "@/components/data-table";

import {
  displayEmployeeName,
  displayOrganizationName,
  formatShortDateTime,
  projectInitial,
} from "../lib/project-format";
import type { ProjectListItem } from "../types";

import { ProjectStatusBadge } from "./ProjectStatusBadge";

/**
 * 项目列表表格。
 *
 * 列的设计要点（`07-ui-pages.md` §4.1.4）：
 *
 * | 列 | 要点 |
 * |---|---|
 * | 编码 | **始终显示**且用等宽字体：编码是项目在团队内的口头标识（「PRJ 那个项目」），等宽字体让 `O`/`0`、`I`/`l` 可区分 |
 * | 名称 | 超长截断 + `title`（原生 Tooltip，不引入新组件） |
 * | 企业 | 降级时显示 `企业 #10` 而不是 `—`：`—` 会让人以为字段是空的 |
 * | 成员数 | 点击跳到成员页 |
 * | 状态 | 中性色圆点，不用红绿灯 |
 * | 更新 | `MM-DD HH:mm`（列表只需要「多久没动」这个粒度） |
 *
 * **不做彩色项目图标**（决策 D115）：用编码首字母 + 中性灰方块。
 * 20+ 项目的列表里，彩色图标是噪音，且「按什么哈希分配颜色」无法解释。
 *
 * 空态由 `DataTable` 的 `emptyText` + 调用方传入的 `emptyAction`（`ProjectEmptyState`）承载。
 */
export interface ProjectTableProps {
  rows: ProjectListItem[];
  loading: boolean;
  error: unknown;
  onRetry: () => void;
  pagination: DataTablePagination;
  /** 空态标题文案（由调用方区分「筛选无结果」与「没有项目」）。 */
  emptyText: string;
  /** 空态的补充内容与主操作。 */
  emptyAction?: ReactNode;
}

export function ProjectTable({
  rows,
  loading,
  error,
  onRetry,
  pagination,
  emptyText,
  emptyAction,
}: ProjectTableProps) {
  const columns: DataTableColumn<ProjectListItem>[] = [
    {
      key: "code",
      header: "编码",
      headClassName: "w-28",
      cell: (row) => (
        <span className="flex items-center gap-2">
          <span
            className="flex size-6 shrink-0 items-center justify-center rounded bg-muted font-mono text-xs text-muted-foreground"
            aria-hidden
          >
            {projectInitial(row.code)}
          </span>
          <Link to={`/projects/${row.id}/overview`} className="font-mono text-xs hover:underline">
            {row.code}
          </Link>
        </span>
      ),
    },
    {
      key: "name",
      header: "名称",
      cell: (row) => (
        <span className="block max-w-[18rem] truncate" title={row.name}>
          {row.name}
        </span>
      ),
    },
    {
      key: "organization",
      header: "企业",
      className: "text-sm",
      cell: (row) => displayOrganizationName(row.organizationId, row.organizationName),
    },
    {
      key: "lead",
      header: "负责人",
      className: "text-sm",
      cell: (row) => displayEmployeeName(row.leadEmployeeId, row.leadEmployeeName),
    },
    {
      key: "memberCount",
      header: "成员",
      headClassName: "w-20",
      cell: (row) => (
        <Link
          to={`/projects/${row.id}/members`}
          className="text-sm hover:underline"
          title="查看项目成员"
        >
          {row.memberCount}
        </Link>
      ),
    },
    {
      key: "status",
      header: "状态",
      headClassName: "w-28",
      cell: (row) => <ProjectStatusBadge status={row.status} />,
    },
    {
      key: "updatedAt",
      header: "更新",
      headClassName: "w-32",
      className: "font-mono text-xs text-muted-foreground",
      cell: (row) => formatShortDateTime(row.updatedAt),
    },
  ];

  return (
    <DataTable
      columns={columns}
      rows={rows}
      rowKey={(row) => row.id}
      loading={loading}
      error={error}
      emptyText={emptyText}
      emptyAction={emptyAction}
      onRetry={onRetry}
      pagination={pagination}
    />
  );
}

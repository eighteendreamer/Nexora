import type { ReactNode } from "react";
import { Link } from "react-router-dom";

import { DataTable, type DataTableColumn, type DataTablePagination } from "@/components/data-table";

import { formatLocalDate, formatShortDateTime } from "../lib/requirement-format";
import type { RequirementSummary } from "../types";

import { RequirementCode } from "./RequirementCode";
import { RequirementOwner } from "./RequirementOwner";
import { RequirementProjectLink } from "./RequirementProjectLink";
import { RequirementStatusBadge } from "./RequirementStatusBadge";
import { RequirementTypeBadge } from "./RequirementTypeBadge";

/**
 * 需求列表表格（**需求池与项目内列表共用**）。
 *
 * `07-ui-pages.md` §4.4 明确「需求池与项目内列表共用同一张表与同一套列」，
 * 差异只有一个：需求池需要「项目」列（它跨项目，不显示项目名就不知道这条需求
 * 属于谁），而项目内列表的项目由路径决定，显示它是冗余的。
 * 因此用一个 `showProject` 开关，而不是两个几乎相同的表格组件。
 *
 * ## 列的取舍
 *
 * | 列 | 要点 |
 * |---|---|
 * | 编码 | 等宽字体 + 跳详情（编码是团队内的口头标识） |
 * | 标题 | 超长截断 + `title`（原生 Tooltip，不引入新组件）；**不重复放链接**——同一行两个可点区域会让用户猜点哪个 |
 * | 项目 | 只列可见项目的需求；降级时显示 `项目 #12` |
 * | 类型 / 状态 | 徽标，颜色映射各只有一处实现 |
 * | 优先级 | 纯文本（不是徽标）：取值集合由租户字典决定，无法为未知 code 分配合理颜色 |
 * | 负责人 | 降级时显示 `员工 #88` |
 * | 截止 | `YYYY-MM-DD` 直接透传（不做时区解析） |
 * | 更新 | `MM-DD HH:mm`：列表只需要「多久没动」这个粒度；**默认排序就是它**（`updated_at DESC`），因此它也是「为什么这条排在这里」的答案 |
 *
 * **不做「按此值筛选」的快捷点击**（§4.1 列为「可选」）：表格单元格里再嵌可点区域，
 * 会让「这一格到底是显示还是按钮」变得不确定；筛选器已经能表达同样的意图。
 */
export interface RequirementTableProps {
  rows: RequirementSummary[];
  loading: boolean;
  error: unknown;
  onRetry: () => void;
  pagination: DataTablePagination;
  /** 空态标题文案（由调用方区分「无数据」与「筛选无结果」）。 */
  emptyText: string;
  /** 空态的补充内容与主操作。 */
  emptyAction?: ReactNode;
  /** 是否显示「项目」列（需求池为真）。 */
  showProject?: boolean;
}

export function RequirementTable({
  rows,
  loading,
  error,
  onRetry,
  pagination,
  emptyText,
  emptyAction,
  showProject = false,
}: RequirementTableProps) {
  const columns: DataTableColumn<RequirementSummary>[] = [
    {
      key: "code",
      header: "编码",
      headClassName: "w-28",
      cell: (row) => <RequirementCode id={row.id} code={row.code} />,
    },
    {
      key: "title",
      header: "标题",
      cell: (row) => (
        <Link
          to={`/requirements/${row.id}`}
          className="block max-w-[22rem] truncate hover:underline"
          title={row.title}
        >
          {row.title}
        </Link>
      ),
    },
  ];

  if (showProject) {
    columns.push({
      key: "project",
      header: "项目",
      cell: (row) => (
        <RequirementProjectLink projectId={row.projectId} projectName={row.projectName} />
      ),
    });
  }

  columns.push(
    {
      key: "type",
      header: "类型",
      headClassName: "w-20",
      cell: (row) => <RequirementTypeBadge requirementType={row.requirementType} />,
    },
    {
      key: "status",
      header: "状态",
      headClassName: "w-24",
      cell: (row) => <RequirementStatusBadge status={row.status} />,
    },
    {
      key: "priority",
      header: "优先级",
      headClassName: "w-20",
      // 列表响应里**没有** `priorityLabel`（只有详情有），因此这里必然显示原始 code。
      // 不为此额外请求 M04：列表有几十行，逐行翻译会放大请求量，
      // 而「优先级」在列表里只是辅助信息，详情页会给中文标签。
      cell: (row) => (
        <span className="font-mono text-xs text-muted-foreground" title="列表接口只返回优先级编码">
          {row.priority ?? "—"}
        </span>
      ),
    },
    {
      key: "owner",
      header: "负责人",
      cell: (row) => <RequirementOwner employeeId={row.ownerEmployeeId} name={row.ownerName} />,
    },
    {
      key: "dueDate",
      header: "截止",
      headClassName: "w-24",
      className: "text-xs text-muted-foreground",
      cell: (row) => formatLocalDate(row.dueDate),
    },
    {
      key: "childCount",
      header: "子需求",
      headClassName: "w-16",
      className: "text-xs text-muted-foreground",
      cell: (row) => row.childCount,
    },
    {
      key: "updatedAt",
      header: "更新",
      headClassName: "w-28",
      className: "font-mono text-xs text-muted-foreground",
      cell: (row) => formatShortDateTime(row.updatedAt),
    },
  );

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

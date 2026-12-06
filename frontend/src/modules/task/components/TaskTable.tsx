import type { ReactNode } from "react";
import { Link } from "react-router-dom";

import { DataTable, type DataTableColumn, type DataTablePagination } from "@/components/data-table";

import { useTaskPriorities } from "../hooks/use-task-priorities";
import { displayEmployeeName, formatShortDateTime } from "../lib/task-format";
import { taskDetailPath } from "../lib/task-paths";
import type { TaskSummary } from "../types";

import { TaskCode } from "./TaskCode";
import { TaskDueDateCell } from "./TaskDueDateCell";
import { TaskPriorityBadge } from "./TaskPriorityBadge";
import { TaskStatusBadge } from "./TaskStatusBadge";
import { TaskTypeBadge } from "./TaskTypeBadge";

/**
 * 任务列表表格（**任务池 / 项目内任务列表 / 缺陷列表三处共用**）。
 *
 * `07-ui-pages.md` §4.4 明确「缺陷列表不是另一个资源，前端**复用** `TaskTable`
 * 组件，只是数据源不同、默认 `taskType` 不同。**不写两套表格**」。
 * 同理任务池与项目内列表也只差一个「项目」列（前者跨项目，不显示项目就不知道
 * 这条任务属于谁；后者的项目由路径决定，显示它是冗余的）。因此用一个
 * `showProject` 开关，而不是三个几乎相同的表格组件。
 *
 * ## 列的取舍
 *
 * | 列 | 要点 |
 * |---|---|
 * | 编码 | 等宽字体 + 跳详情（编码是团队内的口头标识） |
 * | 标题 | 超长截断 + `title`（原生 Tooltip，不引入新组件）；**不重复放链接**——同一行两个可点区域会让用户猜点哪个 |
 * | 项目 | 只列可见项目的任务；**列表响应不带 `projectName`**，因此显示 `项目 #12` |
 * | 类型 / 状态 | 徽标，颜色映射各只有一处实现 |
 * | 优先级 | 徽标；中文名来自 M04 字典（**列表响应只给 code**，字典不可用时显示原始 code） |
 * | 负责人 | **列表响应只给员工标识**（M08 不像 M07 会给姓名），因此显示 `员工 #88` |
 * | 截止 | `YYYY-MM-DD` 直接透传（不做时区解析）；未结束且已过期标红 |
 * | 更新 | `MM-DD HH:mm`：列表只需要「多久没动」这个粒度；**默认排序就是它**（`updated_at DESC`），因此它也是「为什么这条排在这里」的答案 |
 *
 * **不做「按此值筛选」的快捷点击**（§4.1 列为「可选」）：表格单元格里再嵌可点区域，
 * 会让「这一格到底是显示还是按钮」变得不确定；筛选栏已经能表达同样的意图。
 *
 * ## 优先级为什么由本组件解析一次
 *
 * 列表可能有 100 行。每行各调一次 `useTaskPriorities` 会产生 100 组查询观察者
 * （网络请求会被 TanStack Query 去重，但订阅与重渲染不会）。
 * 因此在这里解析一次、逐行传值。
 */
export interface TaskTableProps {
  rows: TaskSummary[];
  loading: boolean;
  error: unknown;
  onRetry: () => void;
  pagination: DataTablePagination;
  /** 空态标题文案（由调用方区分「无数据」与「筛选无结果」）。 */
  emptyText: string;
  /** 空态的补充内容与主操作。 */
  emptyAction?: ReactNode;
  /** 是否显示「项目」列（任务池为真）。 */
  showProject?: boolean;
  /** 项目名称映射（解析 `projectId -> 名称`，缺省时退化为 `项目 #ID`）。 */
  projectNameMap?: ReadonlyMap<number, string>;
  /** 员工名称映射（解析 `assigneeEmployeeId -> 姓名`，缺省时退化为 `员工 #ID`）。 */
  employeeNameMap?: ReadonlyMap<number, string>;
  /** 判定「今天」的基准时刻（测试用；透传给 `TaskDueDateCell`）。 */
  now?: Date;
}

export function TaskTable({
  rows,
  loading,
  error,
  onRetry,
  pagination,
  emptyText,
  emptyAction,
  showProject = false,
  projectNameMap,
  employeeNameMap,
  now,
}: TaskTableProps) {
  const priorities = useTaskPriorities();

  const columns: DataTableColumn<TaskSummary>[] = [
    {
      key: "code",
      header: "编码",
      headClassName: "w-28",
      cell: (row) => <TaskCode id={row.id} code={row.code} />,
    },
    {
      key: "title",
      header: "标题",
      cell: (row) => (
        <Link
          to={taskDetailPath(row.id)}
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
      headClassName: "w-36",
      cell: (row) => {
        const projectName = projectNameMap?.get(row.projectId);
        return projectName ? (
          <span className="block max-w-36 truncate text-sm" title={projectName}>
            {projectName}
          </span>
        ) : (
          <span className="font-mono text-xs text-muted-foreground">项目 #{row.projectId}</span>
        );
      },
    });
  }

  columns.push(
    {
      key: "type",
      header: "类型",
      headClassName: "w-24",
      cell: (row) => <TaskTypeBadge taskType={row.taskType} />,
    },
    {
      key: "status",
      header: "状态",
      headClassName: "w-24",
      cell: (row) => <TaskStatusBadge status={row.status} />,
    },
    {
      key: "priority",
      header: "优先级",
      headClassName: "w-24",
      cell: (row) => (
        <TaskPriorityBadge
          code={row.priority}
          label={priorities.labelOf(row.priority)}
          dictionaryUnavailable={priorities.unavailable}
        />
      ),
    },
    {
      key: "assignee",
      header: "负责人",
      cell: (row) => {
        const resolvedName =
          row.assigneeEmployeeId !== null
            ? (employeeNameMap?.get(row.assigneeEmployeeId) ?? null)
            : null;
        return (
          <span className="text-sm text-muted-foreground">
            {displayEmployeeName(row.assigneeEmployeeId, resolvedName)}
          </span>
        );
      },
    },
    {
      key: "dueDate",
      header: "截止",
      headClassName: "w-32",
      cell: (row) => <TaskDueDateCell dueDate={row.dueDate} status={row.status} now={now} />,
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

/**
 * 运行表格（⚠️ 模块内组件 —— 同一个表格在**两处**出现，抽一次；不涉上提）。
 *
 * | 用在哪 | `showPipelineColumn` |
 * |---|---|
 * | `/ci/runs`（跨 pipeline） | `true`（要看得出是哪条流水线） |
 * | `/ci/pipelines/:id` 的历史区 | `false`（当前页已经限定了 pipeline，重复一列是噪声） |
 *
 * ## ⚠️ 时间列：相对时间 + `title` 全量
 *
 * 相对时间给了**密度**（扫一眼就知道新旧），`title` 给了**精确**（需要时悬停可得）——
 * 两全，而不是二选一（`07-ui-pages.md` §5.3）。
 */
import { Link } from "react-router-dom";

import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";

import {
  describeTriggeredBy,
  formatCiTime,
  formatDuration,
  formatRelativeTime,
  formatRunStatus,
  formatTriggerKind,
} from "../lib/ci-display";
import type { Run } from "../types";

export interface RunsTableProps {
  runs: Run[];
  loading: boolean;
  error: unknown;
  emptyText: string;
  /** 是否显示「流水线」列（跨 pipeline 的列表页为 true）。 */
  showPipelineColumn?: boolean;
  onRetry?: () => void;
  pagination?: {
    page: number;
    pageSize: number;
    total: number;
    onPageChange: (page: number) => void;
  };
}

/**
 * 运行列表表格。
 *
 * @param props 见 {@link RunsTableProps}
 * @returns 表格
 */
export function RunsTable({
  runs,
  loading,
  error,
  emptyText,
  showPipelineColumn = true,
  onRetry,
  pagination,
}: RunsTableProps) {
  const columns: DataTableColumn<Run>[] = [
    ...(showPipelineColumn
      ? [
          {
            key: "pipeline",
            header: "流水线",
            cell: (run: Run) => (
              <Link className="font-medium hover:underline" to={`/ci/pipelines/${run.pipelineId}`}>
                {run.pipelineNameSnapshot}
              </Link>
            ),
          } satisfies DataTableColumn<Run>,
        ]
      : []),
    {
      key: "status",
      header: "状态",
      cell: (run) => (
        <Badge variant={run.status === "FAILED" ? "destructive" : "secondary"}>
          {formatRunStatus(run.status)}
        </Badge>
      ),
    },
    {
      key: "trigger",
      header: "触发",
      cell: (run) => {
        const who = describeTriggeredBy(run.triggerKind, run.triggeredBy);
        return (
          <span className="text-xs">
            {formatTriggerKind(run.triggerKind)}
            {who === null ? "" : ` · ${who}`}
          </span>
        );
      },
    },
    {
      key: "revision",
      header: "分支 / 修订",
      cell: (run) => (
        <div className="flex flex-wrap items-center gap-1.5 text-xs">
          <span>#{run.revisionNo}</span>
          {run.gitBranch ? <Badge variant="outline">{run.gitBranch}</Badge> : null}
          {run.commitSha ? (
            <code className="text-muted-foreground text-[11px]" title={run.commitSha}>
              {run.commitSha.slice(0, 8)}
            </code>
          ) : null}
        </div>
      ),
    },
    {
      key: "duration",
      header: "耗时",
      cell: (run) => (
        <span className="text-xs">{formatDuration(run.startedAt, run.finishedAt)}</span>
      ),
    },
    {
      key: "createdAt",
      header: "创建时间",
      cell: (run) => (
        <span className="text-xs" title={formatCiTime(run.createdAt)}>
          {formatRelativeTime(run.createdAt)}
        </span>
      ),
    },
    {
      key: "actions",
      header: "操作",
      cell: (run) => (
        <Button size="sm" variant="outline" asChild>
          <Link to={`/ci/runs/${run.id}`}>查看</Link>
        </Button>
      ),
    },
  ];

  return (
    <DataTable
      columns={columns}
      rows={runs}
      rowKey={(run) => run.id}
      loading={loading}
      error={error}
      emptyText={emptyText}
      onRetry={onRetry}
      pagination={pagination}
    />
  );
}

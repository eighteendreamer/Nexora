/**
 * 高危操作 `/audit/high-risk-logs`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.3。服务端固定 {@code highRisk = true}，
 * 前端只给时间范围与分页。
 *
 * <p>这一页是「高危操作必须二次确认」这条规则的**核验入口**：
 * 安全人员用它检查「有没有高危动作没走二次确认」。因此两个设计点不能省：
 * 1. **结果列把「被拒绝」与「成功」分开**：「尝试执行但被拒绝」是**最有价值的安全信号**
 *    （有人在尝试高危操作但权限不足），它不是「失败」的一种；
 * 2. **资源列显示可读名称**：`resourceType` 与 `resourceId` 拼接成「server #12」，
 *    只给一个数字没法判断影响面。
 */
import { useState } from "react";

import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";

import { AuditActorCell } from "../components/AuditActorCell";
import { AuditDetailDrawer } from "../components/AuditDetailDrawer";
import { AuditFilterBar } from "../components/AuditFilterBar";
import { AuditImmutabilityNote } from "../components/AuditImmutabilityNote";
import { AuditResultBadge } from "../components/AuditResultBadge";
import { useHighRiskLogList } from "../hooks/use-high-risk-logs";
import {
  DEFAULT_TIME_RANGE_PRESET,
  formatResource,
  formatTimestamp,
  presetRange,
  TIME_RANGE_PRESETS,
  type TimeRangePreset,
} from "../lib/audit-query";
import { AUDIT_PAGE_SIZE, AUDIT_QUERY_MAX_DAYS, type AuditLogRecord } from "../types";

export function HighRiskLogPage() {
  const [preset, setPreset] = useState<TimeRangePreset>(DEFAULT_TIME_RANGE_PRESET);
  const [range, setRange] = useState(() =>
    presetRange(DEFAULT_TIME_RANGE_PRESET, TIME_RANGE_PRESETS),
  );
  const [page, setPage] = useState(1);
  const [selected, setSelected] = useState<AuditLogRecord | null>(null);

  const { data, isLoading, error, refetch } = useHighRiskLogList({
    from: range.from,
    to: range.to,
    page,
    pageSize: AUDIT_PAGE_SIZE,
  });

  const records = data?.records ?? [];

  const columns: DataTableColumn<AuditLogRecord>[] = [
    {
      key: "occurredAt",
      header: "时间",
      headClassName: "w-48",
      cell: (row) => (
        <span className="flex items-center gap-2">
          <span className="h-4 w-0.5 shrink-0 bg-foreground/50" aria-hidden />
          <button
            type="button"
            className="font-mono text-xs hover:underline"
            title="查看详情"
            onClick={() => setSelected(row)}
          >
            {formatTimestamp(row.occurredAt)}
          </button>
        </span>
      ),
    },
    {
      key: "actor",
      header: "操作人",
      cell: (row) => <AuditActorCell actorType={row.actorType} operatorId={row.operatorId} />,
    },
    {
      key: "action",
      header: "动作",
      className: "font-mono text-xs",
      cell: (row) => row.action,
    },
    {
      key: "resource",
      header: "资源",
      className: "text-xs",
      cell: (row) => formatResource(row.resourceType, row.resourceId),
    },
    {
      key: "result",
      header: "结果",
      headClassName: "w-28",
      cell: (row) => (
        <span className="flex items-center gap-1">
          <AuditResultBadge result={row.result} />
          {row.result === "DENIED" ? (
            <span className="text-xs text-muted-foreground">尝试被拒绝</span>
          ) : null}
        </span>
      ),
    },
    {
      key: "detail",
      header: "说明",
      className: "text-xs",
      cell: (row) => <span className="break-all">{row.detail || "—"}</span>,
    },
  ];

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-xl font-semibold tracking-tight">高危操作</h1>
      </div>

      <Alert>
        <AlertTitle>本页列出所有被标记为高危的操作</AlertTitle>
        <AlertDescription>
          高危操作执行前需二次确认；标记为「被拒绝」的记录表示
          <span className="font-medium text-foreground">尝试被系统拒绝</span>
          ——它与「执行成功」是完全不同的安全信号，后者才代表系统状态真的被改变了。
        </AlertDescription>
      </Alert>

      <AuditFilterBar
        preset={preset}
        range={range}
        onRangeChange={({ preset: nextPreset, range: nextRange }) => {
          setPreset(nextPreset);
          setRange(nextRange);
        }}
        maxDays={AUDIT_QUERY_MAX_DAYS}
        variant="time-only"
        onQuery={() => setPage(1)}
        onReset={() => {
          setPage(1);
          setPreset(DEFAULT_TIME_RANGE_PRESET);
          setRange(presetRange(DEFAULT_TIME_RANGE_PRESET, TIME_RANGE_PRESETS));
        }}
      />

      <DataTable
        columns={columns}
        rows={records}
        rowKey={(row) => row.id}
        loading={isLoading}
        error={error}
        emptyText="该时间范围内没有高危操作。这是一个好消息。"
        onRetry={() => void refetch()}
        pagination={{
          page,
          pageSize: data?.pageSize ?? AUDIT_PAGE_SIZE,
          total: data?.total ?? 0,
          onPageChange: setPage,
        }}
      />

      <AuditImmutabilityNote />

      <AuditDetailDrawer
        record={selected}
        onOpenChange={(open) => {
          if (!open) {
            setSelected(null);
          }
        }}
      />
    </div>
  );
}

/**
 * 平台级审计 `/audit/platform`（跨租户，仅平台方）。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.6 与 {@code 04-api-contract.md} §5。
 *
 * <p>**顶部必须醒目提示「每次查询都会产生一条审计记录」**（决策 D94）：
 * 这是**行为约束**而不是提示。平台方在浏览租户行为时知道自己在被记录，
 * 这个认知本身就是审计制度的一部分——没有这条记录，平台方可以随意浏览
 * 所有租户的人员行为而不留任何痕迹。
 *
 * <p>表格比 {@code /audit/logs} 多一列「租户」，这是两者唯一的列差异。
 */
import { useState } from "react";

import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";

import { AuditActorCell } from "../components/AuditActorCell";
import { AuditDetailDrawer } from "../components/AuditDetailDrawer";
import { AuditFilterBar } from "../components/AuditFilterBar";
import { AuditImmutabilityNote } from "../components/AuditImmutabilityNote";
import { AuditResultBadge } from "../components/AuditResultBadge";
import { usePlatformAuditList } from "../hooks/use-platform-audit";
import {
  DEFAULT_TIME_RANGE_PRESET,
  formatResource,
  formatTimestamp,
  presetRange,
  TIME_RANGE_PRESETS,
  type TimeRangePreset,
} from "../lib/audit-query";
import {
  AUDIT_PAGE_SIZE,
  AUDIT_QUERY_MAX_DAYS,
  type AuditFilters,
  type AuditLogRecord,
} from "../types";

export function PlatformAuditPage() {
  const [preset, setPreset] = useState<TimeRangePreset>(DEFAULT_TIME_RANGE_PRESET);
  const [range, setRange] = useState(() =>
    presetRange(DEFAULT_TIME_RANGE_PRESET, TIME_RANGE_PRESETS),
  );
  const [draft, setDraft] = useState<AuditFilters>({});
  const [applied, setApplied] = useState<AuditFilters>({});
  const [page, setPage] = useState(1);
  const [selected, setSelected] = useState<AuditLogRecord | null>(null);

  const { data, isLoading, error, refetch } = usePlatformAuditList({
    from: range.from,
    to: range.to,
    action: applied.action,
    result: applied.result,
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
          {row.highRisk ? (
            <span className="h-4 w-0.5 shrink-0 bg-foreground/50" aria-hidden />
          ) : null}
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
      key: "tenantId",
      header: "租户",
      headClassName: "w-24",
      cell: (row) => (
        <span className="font-mono text-xs">
          #{row.tenantId}
          {row.tenantId === 0 ? <span className="pl-1 text-muted-foreground">平台级</span> : null}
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
      headClassName: "w-24",
      cell: (row) => <AuditResultBadge result={row.result} />,
    },
  ];

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-xl font-semibold tracking-tight">平台级审计</h1>
      </div>

      <Alert>
        <AlertTitle>你正在查看跨租户审计。每次查询都会产生一条审计记录。</AlertTitle>
        <AlertDescription>
          平台级查询自身会以 <span className="font-mono text-xs">highRisk = true</span> 留痕 （动作{" "}
          <span className="font-mono text-xs">audit.platform.query</span>），并可能触发告警
          ——这是设计意图而不是副作用：平台方看谁的审计，这件事本身要被记录。
          <br />
          本页返回所有租户（含平台级）的记录；当前后端接口不接受{" "}
          <span className="font-mono text-xs">tenantId</span> 参数，因此
          <span className="font-medium text-foreground">没有按租户缩小范围的选择器</span>
          ，租户列只用于辨认记录归属。
        </AlertDescription>
      </Alert>

      <AuditFilterBar
        preset={preset}
        range={range}
        onRangeChange={({ preset: nextPreset, range: nextRange }) => {
          setPreset(nextPreset);
          setRange(nextRange);
        }}
        filters={draft}
        onFiltersChange={setDraft}
        maxDays={AUDIT_QUERY_MAX_DAYS}
        variant="platform"
        onQuery={() => {
          setApplied({ action: draft.action, result: draft.result });
          setPage(1);
        }}
        onReset={() => {
          setDraft({});
          setApplied({});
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
        emptyText="该时间范围内没有平台级或跨租户审计记录。"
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

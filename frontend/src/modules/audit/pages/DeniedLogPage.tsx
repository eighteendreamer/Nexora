/**
 * 权限拒绝 `/audit/denied-logs`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.4。服务端固定 {@code result = DENIED}。
 *
 * <p>三个不能省的呈现：
 * 1. **顶部说明条**：连续多条「同一用户对同一权限」的拒绝记录是异常信号，
 *    可能是权限配置错误或越权尝试——这句话必须写出来，否则用户只会看到一堆重复行；
 * 2. **按操作人聚合视图**（决策 D91）：「谁在被拒最多」一眼可见；
 * 3. **不做去重**（与后端一致）：重复拒绝是真实信号，去重会把它抹平。
 *
 * <p>聚合视图**只聚合当前页**并明确标注：后端没有拒绝记录的聚合接口，
 * 用分页数据冒充全量会得出错误的「次数」——那比不提供聚合更糟。
 */
import { useState } from "react";

import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs";

import { AuditActorCell } from "../components/AuditActorCell";
import { AuditDetailDrawer } from "../components/AuditDetailDrawer";
import { AuditFilterBar } from "../components/AuditFilterBar";
import { AuditImmutabilityNote } from "../components/AuditImmutabilityNote";
import { AuditResultBadge } from "../components/AuditResultBadge";
import { useDeniedLogList } from "../hooks/use-denied-logs";
import {
  DEFAULT_TIME_RANGE_PRESET,
  formatTimestamp,
  presetRange,
  TIME_RANGE_PRESETS,
  type TimeRangePreset,
} from "../lib/audit-query";
import { AUDIT_PAGE_SIZE, AUDIT_QUERY_MAX_DAYS, type AuditLogRecord } from "../types";

/** 按操作人聚合的一行。 */
interface DeniedAggregate {
  key: string;
  operatorId: string;
  action: string;
  count: number;
  latestAt: string;
}

/**
 * 把当前页的拒绝记录按「操作人 + 动作（权限）」聚合。
 *
 * 不跨页：分页数据不是全量，跨页聚合只能靠把所有页都拉下来，
 * 而那是另一条查询路径（后端没有对应接口）。标注清楚比假装是全量好。
 */
function aggregateByOperator(records: AuditLogRecord[]): DeniedAggregate[] {
  const buckets = new Map<string, DeniedAggregate>();
  for (const record of records) {
    const operatorId = record.operatorId ?? "—";
    const key = `${operatorId}|${record.action}`;
    const existing = buckets.get(key);
    if (existing) {
      existing.count += 1;
      if (Date.parse(record.occurredAt) > Date.parse(existing.latestAt)) {
        existing.latestAt = record.occurredAt;
      }
    } else {
      buckets.set(key, {
        key,
        operatorId,
        action: record.action,
        count: 1,
        latestAt: record.occurredAt,
      });
    }
  }
  return [...buckets.values()].sort((a, b) => b.count - a.count);
}

export function DeniedLogPage() {
  const [preset, setPreset] = useState<TimeRangePreset>(DEFAULT_TIME_RANGE_PRESET);
  const [range, setRange] = useState(() =>
    presetRange(DEFAULT_TIME_RANGE_PRESET, TIME_RANGE_PRESETS),
  );
  const [page, setPage] = useState(1);
  const [selected, setSelected] = useState<AuditLogRecord | null>(null);

  const { data, isLoading, error, refetch } = useDeniedLogList({
    from: range.from,
    to: range.to,
    page,
    pageSize: AUDIT_PAGE_SIZE,
  });

  const records = data?.records ?? [];
  const aggregates = aggregateByOperator(records);

  const recordColumns: DataTableColumn<AuditLogRecord>[] = [
    {
      key: "occurredAt",
      header: "时间",
      headClassName: "w-48",
      cell: (row) => (
        <button
          type="button"
          className="font-mono text-xs hover:underline"
          title="查看详情"
          onClick={() => setSelected(row)}
        >
          {formatTimestamp(row.occurredAt)}
        </button>
      ),
    },
    {
      key: "actor",
      header: "操作人",
      cell: (row) => <AuditActorCell actorType={row.actorType} operatorId={row.operatorId} />,
    },
    {
      key: "action",
      header: "被拒绝的动作（权限）",
      className: "font-mono text-xs",
      cell: (row) => row.action,
    },
    {
      key: "resource",
      header: "资源",
      className: "text-xs",
      cell: (row) =>
        row.resourceType || row.resourceId
          ? `${row.resourceType ?? "—"} #${row.resourceId ?? "—"}`
          : "—",
    },
    {
      key: "result",
      header: "结果",
      headClassName: "w-24",
      cell: (row) => <AuditResultBadge result={row.result} />,
    },
    {
      key: "detail",
      header: "说明",
      className: "text-xs",
      cell: (row) => <span className="break-all">{row.detail || "—"}</span>,
    },
  ];

  const aggregateColumns: DataTableColumn<DeniedAggregate>[] = [
    {
      key: "operatorId",
      header: "操作人",
      cell: (row) => <span className="font-mono text-xs">{row.operatorId}</span>,
    },
    {
      key: "action",
      header: "被拒绝的动作（权限）",
      className: "font-mono text-xs",
      cell: (row) => row.action,
    },
    {
      key: "count",
      header: "次数",
      headClassName: "w-24",
      className: "text-right",
      cell: (row) => row.count,
    },
    {
      key: "latestAt",
      header: "最近一次",
      headClassName: "w-48",
      className: "font-mono text-xs",
      cell: (row) => formatTimestamp(row.latestAt),
    },
  ];

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-xl font-semibold tracking-tight">权限拒绝</h1>
      </div>

      <Alert>
        <AlertTitle>本页列出被拒绝的权限请求</AlertTitle>
        <AlertDescription>
          连续多条同一用户对同一权限的拒绝记录是异常信号，可能是权限配置错误或越权尝试。 本页
          <span className="font-medium text-foreground">不做去重</span>
          ——重复的拒绝是真实信号。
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

      <Tabs defaultValue="records">
        <TabsList>
          <TabsTrigger value="records">按记录</TabsTrigger>
          <TabsTrigger value="operators">按操作人</TabsTrigger>
        </TabsList>

        <TabsContent value="records">
          <DataTable
            columns={recordColumns}
            rows={records}
            rowKey={(row) => row.id}
            loading={isLoading}
            error={error}
            emptyText="该时间范围内没有权限拒绝记录。"
            onRetry={() => void refetch()}
            pagination={{
              page,
              pageSize: data?.pageSize ?? AUDIT_PAGE_SIZE,
              total: data?.total ?? 0,
              onPageChange: setPage,
            }}
          />
        </TabsContent>

        <TabsContent value="operators">
          <p className="pb-2 text-xs text-muted-foreground">
            聚合只覆盖当前页的 {records.length} 条记录（后端没有拒绝记录的聚合接口，
            用分页数据冒充全量会得出错误的次数）。
          </p>
          <DataTable
            columns={aggregateColumns}
            rows={aggregates}
            rowKey={(row) => row.key}
            loading={isLoading}
            error={error}
            emptyText="该时间范围内没有权限拒绝记录。"
            onRetry={() => void refetch()}
          />
        </TabsContent>
      </Tabs>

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

/**
 * 审计日志 `/audit/logs`（**本模块最核心的页面**）。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.1 与 {@code 04-api-contract.md} §2。
 *
 * <p>四个不能省的呈现：
 * 1. **时间范围必选**（默认最近 7 天）：后端强制要求，且窗口上限 90 天。
 *    前端在提交前就拦住超限（决策 D86），不让用户填完条件后才收到 400；
 * 2. **时间显示到秒 + 默认倒序**：审计的第一场景是「刚才发生了什么」，
 *    只到分钟会让相邻操作无法排序；
 * 3. **结果用文字 + 中性色**（决策 D85）：「被拒绝」是防护生效，不是故障；
 * 4. **不渲染任何编辑 / 删除入口**，并在底部写明「不可修改」——
 *    没有删除按钮时用户会去找它，找不到就会以为功能没做完（决策 D90）。
 *
 * <p>点「时间」单元格打开详情抽屉：表格由共享的 {@code DataTable} 渲染，
 * 它不支持整行点击，因此入口放在第一列而不是加一列操作按钮——
 * 后者的列宽成本比一个可点的单元格高得多。
 */
import { Download } from "lucide-react";
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { useAuthStore } from "@/modules/iam/auth/auth-store";

import { AuditActorCell } from "../components/AuditActorCell";
import { AuditDetailDrawer } from "../components/AuditDetailDrawer";
import { AuditExportDialog } from "../components/AuditExportDialog";
import { AuditFilterBar } from "../components/AuditFilterBar";
import { AuditImmutabilityNote } from "../components/AuditImmutabilityNote";
import { AuditResultBadge } from "../components/AuditResultBadge";
import { useAuditLogList } from "../hooks/use-audit-logs";
import {
  DEFAULT_TIME_RANGE_PRESET,
  formatResource,
  formatTimestamp,
  formatTimestampWithMillis,
  presetRange,
  splitActionFilter,
  TIME_RANGE_PRESETS,
  writeLatencyMs,
  type TimeRangePreset,
} from "../lib/audit-query";
import { AUDIT_PERMISSIONS } from "../permissions";
import {
  AUDIT_PAGE_SIZE,
  AUDIT_QUERY_MAX_DAYS,
  type AuditFilters,
  type AuditLogRecord,
} from "../types";

/** 把草稿条件转成提交条件：动作输入按「以 . 结尾 = 前缀」拆成 action / actionPrefix。 */
function toApplied(draft: AuditFilters): AuditFilters {
  const { action, actionPrefix: _ignored, ...rest } = draft;
  return { ...rest, ...splitActionFilter(action) };
}

export function AuditLogPage() {
  const [preset, setPreset] = useState<TimeRangePreset>(DEFAULT_TIME_RANGE_PRESET);
  const [range, setRange] = useState(() =>
    presetRange(DEFAULT_TIME_RANGE_PRESET, TIME_RANGE_PRESETS),
  );
  const [draft, setDraft] = useState<AuditFilters>({});
  const [applied, setApplied] = useState<AuditFilters>({});
  const [page, setPage] = useState(1);
  const [selected, setSelected] = useState<AuditLogRecord | null>(null);
  const [exportOpen, setExportOpen] = useState(false);

  const currentUserId = useAuthStore((state) => state.user?.id);

  const { data, isLoading, error, refetch } = useAuditLogList({
    from: range.from,
    to: range.to,
    ...applied,
    page,
    pageSize: AUDIT_PAGE_SIZE,
  });

  const records = data?.records ?? [];
  const total = data?.total ?? 0;

  const columns: DataTableColumn<AuditLogRecord>[] = [
    {
      key: "occurredAt",
      header: "时间",
      headClassName: "w-48",
      cell: (row) => {
        const latency = writeLatencyMs(row.occurredAt, row.createdAt);
        return (
          <span className="flex items-center gap-2">
            {/* 高危用左侧竖线标注：不改变行高与列宽，不破坏表格的扫描效率 */}
            {row.highRisk ? (
              <span className="h-4 w-0.5 shrink-0 bg-foreground/50" aria-hidden />
            ) : null}
            <button
              type="button"
              className="font-mono text-xs hover:underline"
              title={`查看详情（落库 ${formatTimestampWithMillis(row.createdAt)}${
                latency === null ? "" : `，写入延迟 ${latency}ms`
              }）`}
              onClick={() => setSelected(row)}
            >
              {formatTimestamp(row.occurredAt)}
            </button>
          </span>
        );
      },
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
    {
      key: "highRisk",
      header: "高危",
      headClassName: "w-20",
      cell: (row) => (row.highRisk ? <Badge variant="outline">高危</Badge> : null),
    },
  ];

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-xl font-semibold tracking-tight">审计日志</h1>
        <p className="text-sm text-muted-foreground">
          审计记录由系统自动产生，无需手动创建；查询必须带时间范围（上限 {AUDIT_QUERY_MAX_DAYS} 天）
        </p>
      </div>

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
        currentOperatorId={currentUserId === undefined ? undefined : String(currentUserId)}
        onQuery={() => {
          setApplied(toApplied(draft));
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

      <div className="flex flex-wrap items-center justify-between gap-2">
        <span className="text-sm text-muted-foreground">
          共 {total.toLocaleString("zh-CN")} 条 · 时间范围 {formatTimestamp(range.from)} ~{" "}
          {formatTimestamp(range.to)}
        </span>
        <Can permission={AUDIT_PERMISSIONS.LOG_EXPORT}>
          <Button
            variant="outline"
            size="sm"
            disabled={total === 0}
            title={total === 0 ? "当前筛选条件下没有记录，无需导出" : undefined}
            onClick={() => setExportOpen(true)}
          >
            <Download />
            导出 CSV
          </Button>
        </Can>
      </div>

      <DataTable
        columns={columns}
        rows={records}
        rowKey={(row) => row.id}
        loading={isLoading}
        error={error}
        emptyText="该时间范围内没有审计记录。审计记录由系统自动产生，无需手动创建。"
        onRetry={() => void refetch()}
        pagination={{
          page,
          pageSize: data?.pageSize ?? AUDIT_PAGE_SIZE,
          total,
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

      <AuditExportDialog
        open={exportOpen}
        onOpenChange={setExportOpen}
        params={{ from: range.from, to: range.to, ...applied }}
        rowCount={data === undefined ? undefined : total}
      />
    </div>
  );
}

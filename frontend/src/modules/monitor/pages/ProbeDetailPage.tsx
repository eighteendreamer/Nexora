/**
 * 探测详情（`/monitor/applications/:id`）—— 探测记录 + 可用率。
 *
 * ## ⚠️ 契约的 15 条路由里**没有单条探测项的 GET**
 *
 * 本页从列表里找它（`pageSize = 100`）—— **不去发明第 16 条路由**。
 * 找不到时照常显示记录（探测项可能刚被删除），只是标题上标注。
 *
 * ## ⚠️ 可用率的**口径写清楚**
 *
 * 后端没有「可用率」端点 —— 本页用**当前页的记录**现算，
 * 并把口径（「当前页 N 次」）写在数字旁边。
 * ⚠️ 把「当前页」说成「全部」会让这个数字**看起来更权威**而实际不是。
 */
import { useState } from "react";
import { Link, useParams } from "react-router-dom";

import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";

import { MONITOR_PAGE_SIZE, useProbeResults, useProbes } from "../hooks/use-monitor";
import { describeMonitorError } from "../lib/monitor-error-messages";
import { formatDateTime, formatLatency, PROBE_KIND_LABELS } from "../lib/monitor-display";
import type { ProbeResult } from "../types";

/** 从列表里找探测项时的页大小（详情页只关心一条，取一页足够）。 */
const LOOKUP_PAGE_SIZE = 100;

/**
 * 探测详情页。
 *
 * @returns 页面
 */
export function ProbeDetailPage() {
  const { id } = useParams();
  const probeId = Number(id);
  const [page, setPage] = useState(1);

  // ⚠️ 只为「标题上显示目标与类型」而取列表 —— 契约里没有单条 GET
  const probes = useProbes(1, LOOKUP_PAGE_SIZE);
  const probe = probes.data?.records.find((item) => item.id === probeId);

  const results = useProbeResults(Number.isFinite(probeId) ? probeId : null, page);

  if (!Number.isFinite(probeId)) {
    return <p className="text-destructive p-6 text-sm">探测项标识非法：{String(id)}</p>;
  }

  const records = results.data?.records ?? [];
  const successCount = records.filter((record) => record.success).length;
  const rate = records.length === 0 ? null : Math.round((successCount / records.length) * 100);

  const columns: DataTableColumn<ProbeResult>[] = [
    {
      key: "probedAt",
      header: "时间",
      className: "font-mono text-xs",
      cell: (record) => formatDateTime(record.probedAt),
    },
    {
      key: "success",
      header: "结果",
      headClassName: "w-20",
      cell: (record) =>
        record.success ? <Badge>成功</Badge> : <Badge variant="destructive">失败</Badge>,
    },
    {
      key: "latency",
      header: "延迟",
      headClassName: "w-24",
      cell: (record) => formatLatency(record.latencyMs),
    },
    {
      key: "statusCode",
      header: "状态码",
      headClassName: "w-20",
      cell: (record) => (record.statusCode === null ? "—" : record.statusCode),
    },
    {
      key: "failureReason",
      header: "失败原因",
      className: "text-xs",
      // ⚠️ 它是「被测的事实」，不是错误码 —— 直接展示，不翻译
      cell: (record) => record.failureReason ?? "—",
    },
  ];

  return (
    <div className="space-y-4">
      <div>
        <Link className="text-muted-foreground text-xs hover:underline" to="/monitor/applications">
          ← 返回探测项
        </Link>
        <div className="mt-1 flex flex-wrap items-baseline gap-3">
          <h1 className="text-xl font-semibold tracking-tight">探测 #{probeId}</h1>
          {probe ? (
            <>
              <Badge variant="outline">{PROBE_KIND_LABELS[probe.kind]}</Badge>
              <span className="font-mono text-xs">{probe.target}</span>
              {probe.enabled ? null : <Badge variant="secondary">已停用</Badge>}
            </>
          ) : probes.isSuccess ? (
            <span className="text-muted-foreground text-xs">
              未找到该探测项（可能已被删除）—— 记录仍可查看
            </span>
          ) : null}
        </div>
      </div>

      <div className="flex items-center gap-3">
        {rate === null ? (
          <span className="text-muted-foreground text-sm">还没有探测记录。</span>
        ) : (
          <span className="text-sm">
            可用率 <span className="font-medium tabular-nums">{rate}%</span>
            <span className="text-muted-foreground">
              （当前页 {records.length} 次中成功 {successCount} 次）
            </span>
          </span>
        )}
      </div>

      <DataTable
        columns={columns}
        rows={records}
        rowKey={(record) => `${record.probedAt}-${record.latencyMs ?? "x"}`}
        loading={results.isLoading}
        error={results.isError ? { message: describeMonitorError(results.error) } : null}
        emptyText="还没有探测记录 —— 定时探测到点后会写，或在列表页点「立即探测」。"
        onRetry={() => void results.refetch()}
        pagination={{
          page,
          pageSize: results.data?.pageSize ?? MONITOR_PAGE_SIZE,
          total: results.data?.total ?? 0,
          onPageChange: setPage,
        }}
      />

      {results.isSuccess && records.length > 0 ? (
        <div className="flex justify-end">
          <Button size="sm" variant="outline" onClick={() => void results.refetch()}>
            刷新记录
          </Button>
        </div>
      ) : null}
    </div>
  );
}

/**
 * 查询历史页（`/database/history`）—— `07-ui-pages.md` §六。
 *
 * ## ⚠️ 时间范围**复用共享组件**（TD-14）
 *
 * `TimeRangePicker` 与 `presetRange` 一律从 `@/components/time-range/` import ——
 * 本模块只定义**数据**（{@link DATABASE_TIME_PRESETS}）与自己的 maxDays
 * （从 `/database/limits` 的 `historyRetentionDays` 读，**不硬编码**）。
 * `guard/time-range-single-home.test.ts` 会扫全仓的「重定义」。
 *
 * ## ⚠️ 两处「刻意分开」
 *
 * 1. **TRUNCATED 的黄色与错误红分开**（独立状态在 UI 的落点）；
 * 2. **REJECTED 行带规则号解释** —— 「被拒」不是「失败」，用户要知道改哪条规则。
 *
 * ## ⚠️ 「回填到查询页」= 一次**新执行**
 *
 * 回填只带 SQL 与连接；到查询页后仍要走检查器与限额（`00` D9 的口径在文案里注明）。
 */
import { CornerUpRight, History } from "lucide-react";
import { useMemo, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";

import { DataState } from "@/components/data-state";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { presetRange, type TimeRange } from "@/components/time-range/time-range";
import { TimeRangePicker } from "@/components/time-range/time-range-picker";

import { useConnectionOptions, useDatabaseLimits, useQueryHistory } from "../hooks/use-database";
import {
  DATABASE_TIME_PRESETS,
  describeHistoryStatus,
  formatElapsed,
  formatRowCount,
  summarizeSql,
} from "../lib/database-display";
import { DATABASE_RULE_MESSAGES } from "../lib/database-error-messages";
import type { HistoryRecord, HistoryStatus } from "../types";

const PAGE_SIZE = 20;
const DEFAULT_PRESET = "7d";

/** 状态筛选（含全部）。 */
const STATUS_OPTIONS: { value: string; label: string }[] = [
  { value: "all", label: "全部状态" },
  { value: "SUCCEEDED", label: "成功" },
  { value: "TRUNCATED", label: "已截断" },
  { value: "TIMEOUT", label: "超时" },
  { value: "REJECTED", label: "被拒" },
  { value: "FAILED", label: "失败" },
];

export function HistoryPage() {
  const [searchParams] = useSearchParams();
  const [connectionId, setConnectionId] = useState<number | null>(() => {
    const raw = searchParams.get("connectionId");
    return raw === null ? null : Number(raw);
  });
  const [status, setStatus] = useState<string>("all");
  const [keyword, setKeyword] = useState("");
  const [preset, setPreset] = useState(DEFAULT_PRESET);
  const [range, setRange] = useState<TimeRange>(() =>
    presetRange(DEFAULT_PRESET, DATABASE_TIME_PRESETS),
  );
  const [page, setPage] = useState(1);
  const [expanded, setExpanded] = useState<number | null>(null);

  const highlightId = useMemo(() => {
    const raw = searchParams.get("highlight");
    return raw === null ? null : Number(raw);
  }, [searchParams]);

  // ⚠️ 2026-11-02 修：下拉不该复用列表页查询（只取 20 条）——
  //    列表按 id 升序 ⇒ 新建的连接在最后一页，下拉里看不到。
  const connections = useConnectionOptions();
  const records = connections.data?.records ?? [];
  const limits = useDatabaseLimits();
  // ⚠️ 保留期上限从服务端读（不硬编码）——未就绪时给 30 天的安全兜底（与代码缺省一致）
  const maxDays = limits.data?.historyRetentionDays ?? 30;

  const history = useQueryHistory({
    connectionId,
    status: status === "all" ? null : (status as HistoryStatus),
    from: range.from,
    to: range.to,
    page,
    pageSize: PAGE_SIZE,
  });

  const rows = (history.data?.records ?? []).filter((record) =>
    keyword === "" ? true : record.sqlText.toLowerCase().includes(keyword.toLowerCase()),
  );
  const total = history.data?.total ?? 0;

  const columns: DataTableColumn<HistoryRecord>[] = [
    {
      key: "createdAt",
      header: "时间",
      cell: (record) => (
        <span className="text-xs">{new Date(record.createdAt).toLocaleString("zh-CN")}</span>
      ),
    },
    {
      key: "connection",
      header: "连接",
      cell: (record) => (
        <div>
          <div className="text-sm">{record.connectionName}</div>
          <div className="text-muted-foreground text-xs">
            {record.databaseName ?? "默认库"} · @{record.username}
          </div>
        </div>
      ),
    },
    {
      key: "status",
      header: "状态",
      cell: (record) => {
        const described = describeHistoryStatus(record.status);
        const variant =
          described.tone === "ok"
            ? "default"
            : described.tone === "danger"
              ? "destructive"
              : "secondary";
        return <Badge variant={variant}>{described.label}</Badge>;
      },
    },
    {
      key: "stats",
      header: "行数 / 耗时",
      cell: (record) => (
        <span className="text-xs">
          {formatRowCount(record.rowCount)} · {formatElapsed(record.elapsedMillis)}
        </span>
      ),
    },
    {
      key: "sql",
      header: "SQL",
      cell: (record) => (
        <code className="text-xs">
          {record.violationRule ? `[${record.violationRule}] ` : ""}
          {summarizeSql(record.sqlText)}
        </code>
      ),
    },
    {
      key: "actions",
      header: "",
      cell: (record) => (
        <Button
          size="sm"
          variant="outline"
          onClick={() => setExpanded(expanded === record.id ? null : record.id)}
        >
          {expanded === record.id ? "收起" : "详情"}
        </Button>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-xl font-semibold tracking-tight">查询历史</h1>
        <p className="text-muted-foreground text-sm">
          每次执行（含被拒与超时）都会留痕；SQL 原文完整保留，按保留期滚动清理。
        </p>
      </div>

      <div className="grid gap-3 md:grid-cols-2 lg:grid-cols-4">
        <div className="space-y-1">
          <Label className="text-xs text-muted-foreground">连接</Label>
          <Select
            value={connectionId === null ? "all" : String(connectionId)}
            onValueChange={(value) => {
              setConnectionId(value === "all" ? null : Number(value));
              setPage(1);
            }}
          >
            <SelectTrigger>
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="all">全部连接</SelectItem>
              {records.map((connection) => (
                <SelectItem key={connection.id} value={String(connection.id)}>
                  {connection.name}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="space-y-1">
          <Label className="text-xs text-muted-foreground">状态</Label>
          <Select
            value={status}
            onValueChange={(value) => {
              setStatus(value);
              setPage(1);
            }}
          >
            <SelectTrigger>
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {STATUS_OPTIONS.map((option) => (
                <SelectItem key={option.value} value={option.value}>
                  {option.label}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="space-y-1">
          <Label className="text-xs text-muted-foreground">SQL 关键词（本地过滤当前页）</Label>
          <Input
            placeholder="例如 SELECT / demo_user"
            value={keyword}
            onChange={(event) => setKeyword(event.target.value)}
          />
        </div>
        <TimeRangePicker
          preset={preset}
          range={range}
          presets={DATABASE_TIME_PRESETS}
          maxDays={maxDays}
          label="时间范围"
          id="database-range-preset"
          onChange={(next) => {
            setPreset(next.preset);
            setRange(next.range);
            setPage(1);
          }}
        />
      </div>

      <DataState
        loading={history.isLoading}
        error={history.error}
        empty={rows.length === 0}
        emptyText={
          keyword === "" ? "这个范围里还没有查询记录" : "当前页没有包含该关键词的记录（换个词试试）"
        }
        onRetry={() => void history.refetch()}
      >
        <>
          <DataTable
            columns={columns}
            rows={rows}
            rowKey={(record) => record.id}
            emptyText="没有记录"
          />
          {rows
            .filter((record) => record.id === expanded || record.id === highlightId)
            .map((record) => (
              <RecordDetail
                key={record.id}
                record={record}
                highlighted={record.id === highlightId}
              />
            ))}
        </>
      </DataState>

      <div className="flex items-center justify-between text-sm">
        <span className="text-muted-foreground">
          共 {total} 条 · 第 {page} 页
        </span>
        <div className="flex gap-2">
          <Button
            size="sm"
            variant="outline"
            disabled={page <= 1}
            onClick={() => setPage((current) => current - 1)}
          >
            上一页
          </Button>
          <Button
            size="sm"
            variant="outline"
            disabled={page * PAGE_SIZE >= total}
            onClick={() => setPage((current) => current + 1)}
          >
            下一页
          </Button>
        </div>
      </div>
    </div>
  );
}

/** 历史行详情（SQL 全文 + 规则号解释 + 回填入口）。 */
function RecordDetail({ record, highlighted }: { record: HistoryRecord; highlighted: boolean }) {
  return (
    <div
      className={`mt-2 space-y-2 rounded-md border p-3 ${highlighted ? "ring-primary ring-2" : ""}`}
      data-testid={`history-detail-${record.id}`}
    >
      <div className="flex items-center gap-2">
        <History className="size-3.5" />
        <span className="text-sm font-medium">#{record.id}</span>
        <span className="text-muted-foreground text-xs">
          {new Date(record.createdAt).toLocaleString("zh-CN")} · {record.connectionName}
        </span>
      </div>
      {record.violationRule ? (
        <p className="text-destructive text-xs">{DATABASE_RULE_MESSAGES[record.violationRule]}</p>
      ) : null}
      <pre className="bg-muted overflow-x-auto rounded p-2 font-mono text-xs whitespace-pre-wrap">
        {record.sqlText}
      </pre>
      <div className="flex items-center gap-2">
        <Button asChild size="sm" variant="outline">
          <Link
            to={`/database/query?connectionId=${record.connectionId}&sql=${encodeURIComponent(
              record.sqlText,
            )}`}
          >
            <CornerUpRight className="mr-1 size-3.5" />
            回填到查询页
          </Link>
        </Button>
        <span className="text-muted-foreground text-xs">
          回填后会重新检查与执行（算一次<strong>新执行</strong>，会再落一条历史）。
        </span>
      </div>
    </div>
  );
}

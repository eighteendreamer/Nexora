/**
 * 日志检索页（`/logs`）—— M13 的主页面（`07-ui-pages.md` §三）。
 *
 * ## ⚠️⚠️ 页面级的三条硬要求（本页存在的意义）
 *
 * 1. **「两种空」分得开**：`degradations` 含 `LOG_STORAGE_UNAVAILABLE` →
 *    **降级提示条** + 「未取得日志（见上方说明）」；无降级且空 →
 *    「这个范围内没有匹配的日志」。**两句不同的话** —— 合成一句会让
 *    「Loki 挂了」被读成「这台机器什么都没发生」；
 * 2. **跟随 = 开关 + 轮询**（不是默认行为）：打开后 `direction=FORWARD`，
 *    `from` = 上一批最后一行的时间戳（`|k` 原样回传），每 3 秒拉一次并追加；
 *    关闭 / 卸载 / 点「加载更多」时**必须停掉定时器**；
 * 3. **翻页用游标**：`nextFrom` 原样回传（`|k` 是平台内部格式，前端**不解析**）——
 *    `BACKWARD` 时作为下一轮的 `to`。
 *
 * ## ⚠️ 上下文展开是「时间窗」不是「相邻 N 行」
 *
 * 用同一个端点再查一次（`sourceId` + ±5 分钟）—— 中间若有未采集/丢弃的时段，
 * 窗口里就没有那些行。展开区**必须写这句话**（否则「空了 3 行」会被当成日志系统丢数据）。
 */
import { Loader2, Pause, Play, Search } from "lucide-react";
import { useEffect, useMemo, useRef, useState } from "react";

import { presetRange, validateTimeRange } from "@/components/time-range/time-range";
import { TimeRangePicker } from "@/components/time-range/time-range-picker";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { DataState } from "@/components/data-state";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { useQuery } from "@tanstack/react-query";

import { logApi } from "../api";
import { LOG_PAGE_SIZE, useLogLimits, useLogSearch } from "../hooks/use-log";
import { logKeys } from "../lib/log-keys";
import { describeStorageDegradation } from "../lib/log-error-messages";
import { formatLogTime, formatSourceKind } from "../lib/log-display";
import type { LogLine, SearchParams } from "../types";

/** ⚠️ 跟随的轮询间隔（前端常量 —— 平台不引入 SSE，`04` §一）。 */
const FOLLOW_INTERVAL_MS = 3000;

/** 搜索页的时间预设（⚠️ 与 audit **不同**：日志量级更大，默认窗口更短 —— 1 小时）。 */
const LOG_TIME_PRESETS = [
  { value: "15m", label: "最近 15 分钟", hours: 0.25 },
  { value: "1h", label: "最近 1 小时", hours: 1 },
  { value: "6h", label: "最近 6 小时", hours: 6 },
  { value: "24h", label: "最近 24 小时", hours: 24 },
  { value: "7d", label: "最近 7 天", hours: 24 * 7 },
  { value: "custom", label: "自定义" },
];

/** 默认档（1 小时）。 */
const DEFAULT_PRESET = "1h";

/** 上次查询的「定格」参数（点检索 / 切档 / 翻页时重算）。 */
interface AppliedQuery {
  serverId: number | null;
  sourceId: number | null;
  keyword: string;
  regex: boolean;
  caseSensitive: boolean;
  from: string;
  to: string;
}

export function SearchPage() {
  const limits = useLogLimits();
  const maxDays = limits.data ? Math.max(1, Math.ceil(limits.data.maxSpanHours / 24)) : 7;

  // ── 筛选控件（草稿态）────────────────────────────────────
  const [preset, setPreset] = useState(DEFAULT_PRESET);
  const [range, setRange] = useState(() => presetRange(DEFAULT_PRESET, LOG_TIME_PRESETS));
  const [serverFilter, setServerFilter] = useState<number | null>(null);
  const [sourceFilter, setSourceFilter] = useState<number | null>(null);
  const [keyword, setKeyword] = useState("");
  const [regex, setRegex] = useState(false);
  const [caseSensitive, setCaseSensitive] = useState(false);

  /**
   * 时间范围非法（含**超过 `maxSpanHours`**）时**拦住不发请求**。
   *
   * ⚠️ 与 audit 的 D86 同一手法：让用户填完条件后才收到 400 是糟糕的体验，
   * 且会让人误以为系统坏了（`07-ui-pages` §3.2「检索按钮」）。
   * 文案由共享选择器给出（含**当前跨度**与**上限**，用户才知道缩到多小）；
   * 这里只负责**不让请求发出去** —— 按钮禁用 + 提交函数再守一次（回车键也走它）。
   */
  const rangeInvalid = validateTimeRange(range, maxDays) !== null;

  // ── 定格参数 + 翻页 / 跟随的累积态 ────────────────────────
  const [applied, setApplied] = useState<AppliedQuery | null>(null);
  const [extraLines, setExtraLines] = useState<LogLine[]>([]);
  const [nextFrom, setNextFrom] = useState<string | null>(null);
  const [hasMore, setHasMore] = useState(false);
  const [loadingMore, setLoadingMore] = useState(false);
  const [expanded, setExpanded] = useState<{
    line: LogLine;
    rows: LogLine[];
    busy: boolean;
  } | null>(null);
  const [following, setFollowing] = useState(false);
  const [followLines, setFollowLines] = useState<LogLine[]>([]);
  const followCursor = useRef<string | null>(null);

  // 源下拉（⚠️ 只列出「有日志源的服务器」—— 没有源就没有日志可查）。
  const sources = useQuery({
    queryKey: logKeys.sources(null, 1, 100),
    queryFn: () => logApi.sources(null, { page: 1, pageSize: 100 }),
    staleTime: 60_000,
  });
  /**
   * ⚠️ 源列表拉不动时**只降级两个下拉**（`07` §3.8）。
   *
   * 时间范围与关键字**不依赖**源列表 —— 不能因为「下拉没数据」把整页变成错误页：
   * 那会让用户以为检索也坏了（此时恰恰是他最需要查日志的时候）。
   */
  const sourcesFailed = sources.isError;
  const sourceRecords = useMemo(() => sources.data?.records ?? [], [sources.data]);
  const servers = useMemo(() => {
    const seen = new Map<number, string>();
    for (const source of sourceRecords) {
      if (!seen.has(source.serverId)) {
        seen.set(source.serverId, source.serverName ?? `#${source.serverId}`);
      }
    }
    return [...seen.entries()].map(([id, name]) => ({ id, name }));
  }, [sourceRecords]);

  const searchParams: SearchParams | null = applied
    ? {
        serverId: applied.serverId,
        sourceId: applied.sourceId,
        keyword: applied.keyword || undefined,
        regex: applied.regex,
        caseSensitive: applied.caseSensitive,
        from: applied.from,
        to: applied.to,
        limit: LOG_PAGE_SIZE * 5,
        direction: "BACKWARD",
      }
    : null;
  const firstPage = useLogSearch(searchParams, applied !== null && !following);

  /** 点「检索」：定格当前筛选并清空累积态。 */
  function applySearch() {
    // ⚠️ 回车键也走这里 —— 只禁用按钮挡不住它。
    if (rangeInvalid) {
      return;
    }
    setFollowing(false);
    setExtraLines([]);
    setExpanded(null);
    setApplied({
      serverId: serverFilter,
      sourceId: sourceFilter,
      keyword: keyword.trim(),
      regex,
      caseSensitive,
      from: range.from,
      to: range.to,
    });
  }

  // 首屏结果到位后同步「加载更多」的游标。
  useEffect(() => {
    if (!applied || following) {
      return;
    }
    const page = firstPage.data?.data;
    if (page) {
      setNextFrom(page.nextFrom);
      setHasMore(page.hasMore);
    }
  }, [firstPage.data, applied, following]);

  /** 加载更多（⚠️ BACKWARD：nextFrom 作为下一轮的 `to` —— 原样回传，不解析 `|k`）。 */
  async function loadMore() {
    if (!applied || !nextFrom) {
      return;
    }
    // ⚠️ 翻页与跟随互斥：同一份列表不能既往回翻又往前追。
    setFollowing(false);
    setLoadingMore(true);
    try {
      const envelope = await logApi.search({
        ...applied,
        keyword: applied.keyword || undefined,
        from: applied.from,
        to: nextFrom,
        limit: LOG_PAGE_SIZE * 5,
        direction: "BACKWARD",
      });
      setExtraLines((previous) => [...previous, ...envelope.data.lines]);
      setNextFrom(envelope.data.nextFrom);
      setHasMore(envelope.data.hasMore);
    } finally {
      setLoadingMore(false);
    }
  }

  // ── 实时跟随（轮询）─────────────────────────────────────
  useEffect(() => {
    if (!following || !applied) {
      return undefined;
    }
    // ⚠️ 打开跟随时以「当前最新一行的 ts」为起点；打开前没有结果就从窗口起点跟。
    if (followCursor.current === null) {
      const last =
        extraLines.length > 0 ? extraLines[extraLines.length - 1] : firstPage.data?.data.lines[0];
      followCursor.current = last ? last.timestamp : applied.from;
    }
    const controller = new AbortController();
    const timer = window.setInterval(() => {
      void (async () => {
        try {
          const envelope = await logApi.search(
            {
              serverId: applied.serverId,
              sourceId: applied.sourceId,
              keyword: applied.keyword || undefined,
              regex: applied.regex,
              caseSensitive: applied.caseSensitive,
              from: followCursor.current as string,
              to: new Date().toISOString(),
              limit: 200,
              direction: "FORWARD",
            },
            controller.signal,
          );
          if (envelope.data.lines.length > 0) {
            setFollowLines((previous) => [...previous, ...envelope.data.lines]);
            followCursor.current =
              envelope.data.nextFrom ??
              envelope.data.lines[envelope.data.lines.length - 1].timestamp;
          }
        } catch {
          // 跟随失败（含中止）静默 —— 下一轮自动重试；首屏的错误态负责可见性。
        }
      })();
    }, FOLLOW_INTERVAL_MS);
    return () => {
      controller.abort();
      window.clearInterval(timer);
    };
  }, [following, applied, extraLines, firstPage.data]);

  /** 切换跟随。 */
  function toggleFollow() {
    if (following) {
      setFollowing(false);
      return;
    }
    setFollowLines([]);
    followCursor.current = null;
    setFollowing(true);
  }

  /** 展开某行的上下文（±5 分钟、同源 —— `04` §3.2）。 */
  async function expandContext(line: LogLine) {
    if (expanded?.line.timestamp === line.timestamp && expanded.line.line === line.line) {
      setExpanded(null);
      return;
    }
    setExpanded({ line, rows: [], busy: true });
    const hit = new Date(line.timestamp);
    const envelope = await logApi.search({
      sourceId: line.sourceId,
      from: new Date(hit.getTime() - 5 * 60_000).toISOString(),
      to: new Date(hit.getTime() + 5 * 60_000).toISOString(),
      limit: 100,
      direction: "BACKWARD",
    });
    setExpanded({ line, rows: envelope.data.lines, busy: false });
  }

  // ── 渲染 ────────────────────────────────────────────────
  const degradationText = describeStorageDegradation(firstPage.data?.degradations);
  const degraded = degradationText !== null;
  const baseLines = following
    ? followLines
    : [...(firstPage.data?.data.lines ?? []), ...extraLines];

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-xl font-semibold tracking-tight">日志检索</h1>
        <p className="text-muted-foreground text-xs">
          {limits.data
            ? `日志保留 ${limits.data.retentionDays} 天 · 单次查询最多 ${maxDays} 天 · 每次最多 ${limits.data.maxLimit} 条`
            : "正在读取上限…"}
        </p>
      </div>

      {/* 筛选区 */}
      <div className="grid gap-3 rounded-lg border p-3 lg:grid-cols-4">
        <div className="space-y-1">
          <Label className="text-xs text-muted-foreground" htmlFor="log-server">
            服务器
          </Label>
          <Select
            value={serverFilter === null ? "ALL" : String(serverFilter)}
            disabled={sourcesFailed}
            onValueChange={(value) => setServerFilter(value === "ALL" ? null : Number(value))}
          >
            <SelectTrigger id="log-server" className="w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">全部服务器</SelectItem>
              {servers.map((server) => (
                <SelectItem key={server.id} value={String(server.id)}>
                  {server.name}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="space-y-1">
          <Label className="text-xs text-muted-foreground" htmlFor="log-source">
            日志源
          </Label>
          <Select
            value={sourceFilter === null ? "ALL" : String(sourceFilter)}
            disabled={sourcesFailed}
            onValueChange={(value) => setSourceFilter(value === "ALL" ? null : Number(value))}
          >
            <SelectTrigger id="log-source" className="w-full">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="ALL">全部源</SelectItem>
              {sourceRecords.map((source) => (
                <SelectItem key={source.id} value={String(source.id)}>
                  {/* ⚠️「名称（类型）」—— 同名不同类型的源靠这一层区分（`07` §3.2） */}
                  {source.name}（{formatSourceKind(source.kind)}）
                  {source.enabled ? "" : "（已停用）"}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="lg:col-span-2">
          <TimeRangePicker
            preset={preset}
            range={range}
            presets={LOG_TIME_PRESETS}
            maxDays={maxDays}
            label="时间范围"
            id="log-range-preset"
            onChange={(next) => {
              setPreset(next.preset);
              setRange(next.range);
            }}
          />
        </div>
        <div className="space-y-1 lg:col-span-2">
          <Label className="text-xs text-muted-foreground" htmlFor="log-keyword">
            关键字（{regex ? "正则" : "包含"}）
          </Label>
          <Input
            id="log-keyword"
            placeholder={regex ? "例如：timeout.*(500|502)" : "例如：OutOfMemory"}
            value={keyword}
            onChange={(event) => setKeyword(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === "Enter") {
                applySearch();
              }
            }}
          />
        </div>
        <div className="flex items-end gap-4 lg:col-span-2">
          <label className="flex items-center gap-1 text-xs">
            <input
              type="checkbox"
              checked={regex}
              onChange={(event) => setRegex(event.target.checked)}
            />
            正则
          </label>
          <label className="flex items-center gap-1 text-xs">
            <input
              type="checkbox"
              checked={caseSensitive}
              onChange={(event) => setCaseSensitive(event.target.checked)}
            />
            区分大小写
          </label>
          <Button size="sm" disabled={rangeInvalid} onClick={applySearch}>
            <Search className="mr-1 size-3.5" />
            检索
          </Button>
          <Button size="sm" variant={following ? "default" : "outline"} onClick={toggleFollow}>
            {following ? <Pause className="mr-1 size-3.5" /> : <Play className="mr-1 size-3.5" />}
            {following ? "暂停跟随" : "实时跟随"}
          </Button>
        </div>
      </div>

      {/* ⚠️ 源列表拉不动：只降级两个下拉，检索照旧（`07` §3.8） */}
      {sourcesFailed ? (
        <p className="text-destructive text-xs">
          源列表读取失败 —— 服务器与日志源下拉暂不可用，可直接用时间范围 + 关键字检索。
        </p>
      ) : null}

      {/* ⚠️ 降级提示条（两种空的第一种） */}
      {degraded ? (
        <Alert variant="destructive">
          <AlertDescription>{degradationText}</AlertDescription>
        </Alert>
      ) : null}

      {following ? (
        <p className="text-muted-foreground text-xs">
          跟随中：每 3 秒追加一次新日志（只显示打开跟随之后的行）。手动滚动不会被拽回底部。
        </p>
      ) : null}

      {applied === null ? (
        <p className="text-muted-foreground text-sm">
          请设置时间范围（与可选的筛选条件）后点「检索」。
        </p>
      ) : null}

      {/* 结果区 */}
      <DataState
        loading={!following && applied !== null && firstPage.isLoading}
        error={applied !== null ? firstPage.error : null}
        empty={applied !== null && !following && baseLines.length === 0 && !firstPage.isLoading}
        emptyText={degraded ? "未取得日志（见上方说明）" : "这个范围内没有匹配的日志"}
        onRetry={() => void firstPage.refetch()}
      >
        <div className="overflow-hidden rounded-lg border">
          {baseLines.map((line, index) => (
            <div key={`${line.timestamp}-${index}`} className="border-b last:border-b-0">
              <button
                type="button"
                className="grid w-full grid-cols-[190px_140px_1fr] gap-2 px-3 py-1.5 text-left font-mono text-xs hover:bg-muted/50"
                onClick={() => void expandContext(line)}
              >
                <span className="text-muted-foreground">{formatLogTime(line.timestamp)}</span>
                <span>
                  <Badge variant="secondary">{line.sourceName ?? `#${line.sourceId}`}</Badge>
                </span>
                <span className="break-all whitespace-pre-wrap">{line.line}</span>
              </button>
              {expanded?.line.timestamp === line.timestamp && expanded.line.line === line.line ? (
                <div className="bg-muted/30 px-3 py-2">
                  <p className="text-muted-foreground mb-1 text-xs">
                    上下文是「命中时刻 ± 5 分钟的时间窗」，不保证与命中行相邻 N 行
                    （中间若有未采集的时段，窗口里不会有那些行）。
                  </p>
                  {expanded.busy ? (
                    <p className="text-muted-foreground text-xs">
                      <Loader2 className="mr-1 inline size-3 animate-spin" />
                      读取上下文中…
                    </p>
                  ) : (
                    expanded.rows.map((row, rowIndex) => (
                      <div
                        key={`${row.timestamp}-ctx-${rowIndex}`}
                        className="grid grid-cols-[190px_1fr] gap-2 font-mono text-xs"
                      >
                        <span className="text-muted-foreground">
                          {formatLogTime(row.timestamp)}
                        </span>
                        <span className="break-all whitespace-pre-wrap">{row.line}</span>
                      </div>
                    ))
                  )}
                </div>
              ) : null}
            </div>
          ))}
        </div>
      </DataState>

      {/* 底部：加载更多（浏览模式） */}
      {!following && applied !== null && baseLines.length > 0 ? (
        <div className="flex items-center gap-3">
          {/* ⚠️ `hasMore = false` 时**不渲染**按钮（`07` §3.1 底部 / `09` 用例 780）——
              留一个永远禁用的按钮只会让人反复去点它。 */}
          {hasMore ? (
            <Button
              size="sm"
              variant="outline"
              disabled={loadingMore || nextFrom === null}
              onClick={() => void loadMore()}
            >
              {loadingMore ? <Loader2 className="mr-1 size-3.5 animate-spin" /> : null}
              加载更多
            </Button>
          ) : null}
          <span className="text-muted-foreground text-xs">
            已显示 {baseLines.length} 条{hasMore ? "" : "（没有更多了）"}
          </span>
        </div>
      ) : null}
    </div>
  );
}

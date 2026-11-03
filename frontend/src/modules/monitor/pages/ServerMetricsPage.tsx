/**
 * 服务器指标页（`/monitor/servers/:id`）—— `07-ui-pages` §二 第 2 项。
 *
 * 三个标签：Metrics / Network / Traffic。
 * ⚠️ 它们是**标签**不是页面（`07-ui-pages` §三）：三个视图共用 `serverId`、
 * 共用时间范围、共用**同一个端点**（只换 `kind`）——
 * 做成三条路由会让「同一台服务器的指标」散在三个 URL 下，且时间范围状态三份重复。
 *
 * ## ⚠️ 指标清单从端点 4 来，**不硬编码**
 *
 * `kind` 的取值、单位、聚合方式都是后端的领域知识（`07-ui-pages` §5.1）——
 * 前端硬编码一份会让「加一个指标要改两处」，而两处会漂移。
 *
 * ## ⚠️ 时间范围是 §42 的 8 档（展示档位），不是 §59 的保留档位
 *
 * 「展示档位是查询参数、保留档位是存储结构」—— 用户选的是窗口，
 * 服务端**按 `maxPoints` 选存储档**，并把选中的 `granularity` 回显出来。
 * 因此本页把它显示在标题旁：否则「同样的曲线为什么点数不同」无法解释。
 */
import { useEffect, useMemo, useState } from "react";
import { Link, useParams } from "react-router-dom";

import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { Skeleton } from "@/components/ui/skeleton";
import { Tabs, TabsList, TabsTrigger } from "@/components/ui/tabs";

import { MetricSeriesChart } from "../components/MetricSeriesChart";
import { useLatestSample, useMetricKinds, useMetricSeries } from "../hooks/use-monitor";
import { describeMonitorError } from "../lib/monitor-error-messages";
import { formatDateTime } from "../lib/monitor-display";
import type { MetricKindInfo } from "../types";

/** §42 的 8 档（⚠️ 展示档位；对应到哪一档存储由服务端按 `maxPoints` 选）。 */
const RANGE_PRESETS = [
  // 「实时」= 最短可用窗口 + 要最多的点（最细档）。
  { key: "live", label: "实时", minutes: 15, maxPoints: 2000 },
  { key: "5m", label: "5 分钟", minutes: 5, maxPoints: 300 },
  { key: "15m", label: "15 分钟", minutes: 15, maxPoints: 500 },
  { key: "1h", label: "1 小时", minutes: 60, maxPoints: 500 },
  { key: "6h", label: "6 小时", minutes: 360, maxPoints: 500 },
  { key: "24h", label: "24 小时", minutes: 1440, maxPoints: 500 },
  { key: "7d", label: "7 天", minutes: 10080, maxPoints: 500 },
  { key: "30d", label: "30 天", minutes: 43200, maxPoints: 500 },
] as const;

type PresetKey = (typeof RANGE_PRESETS)[number]["key"];
type TabKey = "metrics" | "network" | "traffic";

/**
 * 按一个档位算出查询窗口。
 *
 * ⚠️ 每次都是**新算的** `from/to` —— 窗口不冻结会让「刷新」按钮失去意义
 * （每次都拿到缓存里那份），而冻结后不刷新会看到一条**停在过去**的曲线。
 * 因此刷新 = 重算窗口 = 新查询键 = 真的重拉。
 *
 * @param key 档位
 * @returns 查询窗口
 */
function makeRange(key: PresetKey): { from: string; to: string; maxPoints: number } {
  const preset = RANGE_PRESETS.find((item) => item.key === key) ?? RANGE_PRESETS[5];
  const to = new Date();
  const from = new Date(to.getTime() - preset.minutes * 60_000);
  return { from: from.toISOString(), to: to.toISOString(), maxPoints: preset.maxPoints };
}

/**
 * 按标签过滤指标清单。
 *
 * ⚠️ 归组依据是 `04-api-contract` §五 的对应表（Network = `NETWORK_*`；
 * Traffic = `NETWORK_*` / `TCP_CONNECTIONS`）—— 不是按名字猜的。
 *
 * @param kinds 全量指标清单
 * @param tab   标签
 * @returns 该标签可选的指标
 */
function kindsForTab(kinds: MetricKindInfo[], tab: TabKey): MetricKindInfo[] {
  if (tab === "metrics") {
    return kinds.filter(
      (info) => !info.code.startsWith("NETWORK_") && info.code !== "TCP_CONNECTIONS",
    );
  }
  if (tab === "network") {
    return kinds.filter((info) => info.code.startsWith("NETWORK_"));
  }
  return kinds.filter(
    (info) => info.code.startsWith("NETWORK_") || info.code === "TCP_CONNECTIONS",
  );
}

/**
 * 服务器指标页。
 *
 * @returns 页面
 */
export function ServerMetricsPage() {
  const { id } = useParams();
  const serverId = Number(id);

  const [tab, setTab] = useState<TabKey>("metrics");
  const [kind, setKind] = useState("");
  const [dimension, setDimension] = useState("");
  const [presetKey, setPresetKey] = useState<PresetKey>("24h");
  const [range, setRange] = useState(() => makeRange("24h"));

  const kindsQuery = useMetricKinds();
  const kinds = useMemo(() => kindsQuery.data ?? [], [kindsQuery.data]);

  const available = useMemo(() => kindsForTab(kinds, tab), [kinds, tab]);
  const selected = available.find((info) => info.code === kind);

  /** 换标签 / 清单到达后，保证选中的 `kind` 属于当前标签。 */
  useEffect(() => {
    if (available.length === 0) {
      return;
    }
    if (!available.some((info) => info.code === kind)) {
      setKind(available[0]?.code ?? "");
      setDimension("");
    }
  }, [available, kind]);

  const needsDimension = selected?.needsDimension === true;
  const dimensionMissing = needsDimension && dimension.trim() === "";
  const canQuery = kind !== "" && !dimensionMissing;

  const series = useMetricSeries(
    Number.isFinite(serverId) ? serverId : null,
    canQuery
      ? {
          kind,
          dimension: needsDimension ? dimension.trim() : undefined,
          from: range.from,
          to: range.to,
          maxPoints: range.maxPoints,
        }
      : null,
  );

  const latest = useLatestSample(Number.isFinite(serverId) ? serverId : null);

  if (!Number.isFinite(serverId)) {
    return <p className="text-destructive p-6 text-sm">服务器标识非法：{String(id)}</p>;
  }

  return (
    <div className="space-y-4">
      <div>
        <Link className="text-muted-foreground text-xs hover:underline" to="/monitor">
          ← 返回监控总览
        </Link>
        <div className="mt-1 flex flex-wrap items-baseline gap-3">
          <h1 className="text-xl font-semibold tracking-tight">服务器 #{serverId} 指标</h1>
          {series.data ? (
            <span className="text-muted-foreground text-xs">
              档位 {series.data.granularity} · 聚合 {series.data.aggregation}
              {series.data.aggregation === "COUNTER"
                ? "（计数器的值是速率，不能再做累计处理）"
                : ""}
            </span>
          ) : null}
        </div>
      </div>

      {/* 时间范围（§42 的 8 档）+ 刷新 */}
      <div className="flex flex-wrap items-end gap-3">
        <div className="space-y-1">
          <Label htmlFor="monitor-range">时间范围</Label>
          <Select
            value={presetKey}
            onValueChange={(value) => {
              const key = value as PresetKey;
              setPresetKey(key);
              setRange(makeRange(key));
            }}
          >
            <SelectTrigger id="monitor-range" className="w-40">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {RANGE_PRESETS.map((preset) => (
                <SelectItem key={preset.key} value={preset.key}>
                  {preset.label}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        {/* ⚠️ 刷新 = 重算窗口（新 from/to ⇒ 新查询键 ⇒ 真的重拉） */}
        <Button size="sm" variant="outline" onClick={() => setRange(makeRange(presetKey))}>
          刷新
        </Button>
        <span className="text-muted-foreground text-xs">
          窗口 {formatDateTime(range.from)} ~ {formatDateTime(range.to)}
        </span>
      </div>

      <Tabs value={tab} onValueChange={(value) => setTab(value as TabKey)}>
        <TabsList>
          <TabsTrigger value="metrics">系统指标</TabsTrigger>
          <TabsTrigger value="network">网络</TabsTrigger>
          <TabsTrigger value="traffic">流量 / 连接</TabsTrigger>
        </TabsList>
      </Tabs>

      {/* 指标选择（来自端点 4 的清单；按维度的指标多一个维度输入） */}
      <div className="flex flex-wrap items-end gap-3">
        <div className="space-y-1">
          <Label htmlFor="monitor-kind">指标</Label>
          <Select value={kind} onValueChange={setKind}>
            <SelectTrigger id="monitor-kind" className="w-60">
              <SelectValue placeholder="选择指标" />
            </SelectTrigger>
            <SelectContent>
              {available.map((info) => (
                <SelectItem key={info.code} value={info.code}>
                  {info.code}（{info.unit}）
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        {needsDimension ? (
          <div className="space-y-1">
            <Label htmlFor="monitor-dimension">维度</Label>
            <Input
              id="monitor-dimension"
              className="w-60"
              placeholder="挂载点 / 网卡 / 设备，如 / 或 eth0"
              value={dimension}
              onChange={(event) => setDimension(event.target.value)}
            />
          </div>
        ) : null}
      </div>

      <Card>
        <CardHeader className="pb-2">
          <CardTitle className="text-sm">
            {selected ? `${selected.code}（${selected.unit}）` : "指标曲线"}
          </CardTitle>
        </CardHeader>
        <CardContent>
          {kindsQuery.isError ? (
            <p className="text-destructive text-sm">
              指标清单加载失败：{describeMonitorError(kindsQuery.error)}
            </p>
          ) : dimensionMissing ? (
            <p className="text-muted-foreground py-12 text-center text-sm">
              这个指标按「维度」分开存储（挂载点 / 网卡 / 设备）—— 请先填维度。 ⚠️
              不填就查会把所有维度混成一条曲线。
            </p>
          ) : series.isPending ? (
            <Skeleton className="h-80 w-full" />
          ) : series.isError ? (
            <p className="text-destructive text-sm">
              曲线加载失败：{describeMonitorError(series.error)}
            </p>
          ) : (
            <MetricSeriesChart
              points={series.data?.points ?? []}
              unit={series.data?.unit ?? selected?.unit ?? ""}
            />
          )}
        </CardContent>
      </Card>

      <Card>
        <CardHeader className="pb-2">
          <CardTitle className="text-sm">最新样本</CardTitle>
        </CardHeader>
        <CardContent>
          {latest.isPending ? (
            <Skeleton className="h-16 w-full" />
          ) : latest.isError ? (
            <p className="text-destructive text-sm">
              最新样本加载失败：{describeMonitorError(latest.error)}
            </p>
          ) : latest.data === null ? (
            // ⚠️「从未采过」是正常结果（不是错误）—— 且必须与「采到 0 值」分开说
            <p className="text-muted-foreground text-sm">从未采集到样本（心跳可能还没跑）。</p>
          ) : (
            <div className="space-y-2">
              <p className="text-muted-foreground text-xs">
                采样于 {formatDateTime(latest.data.sampledAt)}
              </p>
              <div className="grid grid-cols-2 gap-3 md:grid-cols-4 lg:grid-cols-6">
                {Object.entries(latest.data.metrics).map(([code, value]) => (
                  <div key={code}>
                    <p className="text-muted-foreground text-xs">{code}</p>
                    <p className="text-sm font-medium tabular-nums">
                      {/* ⚠️ null → 「—」不是 0 */}
                      {value === null ? "—" : value}
                    </p>
                  </div>
                ))}
              </div>
            </div>
          )}
        </CardContent>
      </Card>
    </div>
  );
}

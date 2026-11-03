/**
 * 总览页（`/monitor`）—— 本模块的入口页（`07-ui-pages` §二 第 1 项）。
 *
 * 「服务器卡片 + 告警计数」。
 *
 * ## ⚠️⚠️ 三处「可能没有值」的渲染规则（本页最容易做错的地方）
 *
 * | 情况 | 后端给的 | 本页怎么画 |
 * |---|---|---|
 * | 从未采过 | `sampledAt: null`、`metrics` 为空 | ⚠️ 显示「**无数据**」，**不是 0** |
 * | 采到了但读不到 | `metrics[KIND] === null` | ⚠️ 显示「**—**」，**不是 0** |
 * | 真的空闲 | `metrics[KIND] === 0` | 显示 `0` |
 *
 * ⚠️⚠️ **把前两种渲染成 0 会让「一台死掉的机器看起来 CPU 空闲」** ——
 * 这是本模块**唯一**会误导运维判断的错误（`02-domain-model` §6.1）。
 *
 * ## ⚠️ `sampledAt` 必须显示
 *
 * 它是「**这份数据有多新**」的唯一依据 —— 没有它，
 * 「曲线不动」与「**数据停了**」**分不清**。
 *
 * ## ⚠️ 离线服务器也在列表里
 *
 * 清单来自「本租户的服务器」而不是「有样本的服务器」——
 * ⚠️ 用后者会让**一台已经死掉的服务器从总览里消失**，
 * 而它正是**最需要被看见**的一台。
 */
import { Link } from "react-router-dom";

import { Badge } from "@/components/ui/badge";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";

import { useMonitorOverview } from "../hooks/use-monitor";
import { ALERT_STATE_LABELS } from "../lib/monitor-display";
import type { AlertState, ServerCard } from "../types";

/** 总览页上展示的指标（⚠️ 只展示**标量**指标 —— 按维度的指标在总览上没有唯一值）。 */
const OVERVIEW_METRICS: { code: string; label: string }[] = [
  { code: "CPU_USAGE", label: "CPU" },
  { code: "MEMORY_AVAILABLE", label: "可用内存" },
  { code: "LOAD_1", label: "负载(1m)" },
  { code: "TCP_CONNECTIONS", label: "TCP 连接" },
];

/**
 * 把一个读数渲染成文本。
 *
 * ⚠️⚠️ `null` → `"—"`（**不是 0**）：它表示「采不到」，
 * 与「真的是 0」必须分得开。
 *
 * @param value 读数
 * @param suffix 单位后缀
 * @returns 显示文本
 */
function renderValue(value: number | null | undefined, suffix: string): string {
  if (value === null || value === undefined) {
    return "—";
  }
  return `${value}${suffix}`;
}

/**
 * 渲染一张服务器卡片。
 *
 * @param props 属性
 * @returns 卡片
 */
function ServerTile({ server }: { server: ServerCard }) {
  return (
    <Card>
      <CardHeader className="pb-3">
        <div className="flex items-center justify-between gap-2">
          <CardTitle className="text-base">
            <Link className="hover:underline" to={`/monitor/servers/${server.serverId}`}>
              {server.name}
            </Link>
          </CardTitle>
          <Badge variant={server.online ? "default" : "secondary"}>
            {server.online ? "在线" : "离线"}
          </Badge>
        </div>
        {/* ⚠️ sampledAt 是「这份数据有多新」的唯一依据 —— 必须显示。 */}
        <p className="text-muted-foreground text-xs">
          {server.sampledAt ? `采样于 ${new Date(server.sampledAt).toLocaleString()}` : "无数据"}
        </p>
      </CardHeader>
      <CardContent className="grid grid-cols-2 gap-3">
        {OVERVIEW_METRICS.map((metric) => (
          <div key={metric.code}>
            <p className="text-muted-foreground text-xs">{metric.label}</p>
            <p className="text-lg font-medium tabular-nums">
              {renderValue(server.metrics[metric.code], "")}
            </p>
          </div>
        ))}
      </CardContent>
    </Card>
  );
}

/**
 * 总览页。
 *
 * @returns 页面
 */
export function OverviewPage() {
  const { data, isPending, isError, error } = useMonitorOverview();

  if (isPending) {
    return (
      <div className="space-y-4 p-6">
        <Skeleton className="h-8 w-40" />
        <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
          <Skeleton className="h-40" />
          <Skeleton className="h-40" />
          <Skeleton className="h-40" />
        </div>
      </div>
    );
  }

  if (isError) {
    return (
      <div className="p-6">
        <p className="text-destructive text-sm">
          加载总览失败：{error instanceof Error ? error.message : "未知错误"}
        </p>
      </div>
    );
  }

  return (
    <div className="space-y-6 p-6">
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-semibold tracking-tight">监控总览</h1>
        <div className="flex gap-2">
          {(Object.keys(ALERT_STATE_LABELS) as AlertState[]).map((state) => (
            <span
              className={`rounded px-2 py-1 text-xs ${ALERT_STATE_LABELS[state].tone}`}
              key={state}
            >
              {ALERT_STATE_LABELS[state].label} {data.alertCounts[state] ?? 0}
            </span>
          ))}
        </div>
      </div>

      {data.servers.length === 0 ? (
        <p className="text-muted-foreground text-sm">
          本租户还没有服务器 —— 请先在「服务器」页添加。
        </p>
      ) : (
        <div className="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
          {data.servers.map((server) => (
            <ServerTile key={server.serverId} server={server} />
          ))}
        </div>
      )}
    </div>
  );
}

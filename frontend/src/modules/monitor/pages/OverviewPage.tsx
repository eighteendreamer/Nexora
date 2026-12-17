/**
 * 总览页（`/monitor`）—— 本模块的入口页（`07-ui-pages` §二 第 1 项）。
 *
 * <h2>⚠️⚠️ 2026-11-03 布局重构：这个页面原来「不是总览」</h2>
 *
 * 改造前只有「标题 + 四个告警计数色块 + 服务器卡片网格」，**下半屏 2/3 全空**。
 * 我第一版把它归因为「数据量少（5 台服务器）」，**这是错的**：
 * 一个叫「总览」的页面，本来就该有「总体健康度 + 最近告警 + 服务器明细」三层，
 * 而不是把「服务器列表」换个卡片样式当总览。空白是**信息架构缺失**，不是数据少。
 *
 * 现在的三层结构：
 * <ol>
 *   <li><b>指标卡</b>：服务器总数 / 在线率 / 触发中告警 / 待触发告警；</li>
 *   <li><b>左栏（2/3）</b>：服务器卡片网格 —— 离线服务器**也在**，它最需要被看见；</li>
 *   <li><b>右栏（1/3）</b>：最近告警列表 —— 原来只有「触发中 9」这个数字，
 *       看不到**是哪 9 条**。</li>
 * </ol>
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
 */
import { Link } from "react-router-dom";

import { PageHeader } from "@/components/page-header";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";
import { Skeleton } from "@/components/ui/skeleton";
import { useQueryErrorToast } from "@/lib/use-error-toast";

import { useAlerts, useMonitorOverview } from "../hooks/use-monitor";
import { ALERT_STATE_LABELS, SEVERITY_LABELS } from "../lib/monitor-display";
import type { Alert, ServerCard } from "../types";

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
    <Card className="py-3">
      <CardHeader className="px-3 pb-2">
        <div className="flex items-center justify-between gap-2">
          <CardTitle className="truncate text-sm">
            <Link className="hover:underline" to={`/monitor/servers/${server.serverId}`}>
              {server.name}
            </Link>
          </CardTitle>
          <Badge variant={server.online ? "default" : "secondary"} className="shrink-0">
            {server.online ? "在线" : "离线"}
          </Badge>
        </div>
        {/* ⚠️ sampledAt 是「这份数据有多新」的唯一依据 —— 必须显示。 */}
        <p className="truncate text-[11px] text-muted-foreground">
          {server.sampledAt ? `采样于 ${new Date(server.sampledAt).toLocaleString()}` : "无数据"}
        </p>
      </CardHeader>
      <CardContent className="grid grid-cols-2 gap-x-3 gap-y-1.5 px-3">
        {OVERVIEW_METRICS.map((metric) => (
          <div key={metric.code}>
            <p className="text-[11px] text-muted-foreground">{metric.label}</p>
            <p className="text-sm font-medium tabular-nums">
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
  const overview = useMonitorOverview();
  const { data, isPending, isError } = overview;
  // 最近告警：只取 5 条。总览不需要分页 —— 分页是 `/monitor/alerts` 的事。
  // ⚠️ 5 条而不是 8 条：这一块是「先看有没有事」，不是「逐条处理」。
  //    取太多会把它变成第二个告警列表页，反而稀释了指标卡的信号。
  const alerts = useAlerts({}, 1, 5);

  // 读取失败走 toast（常驻）；页面上不再内联红字
  useQueryErrorToast(
    overview,
    (error) => `加载总览失败：${error instanceof Error ? error.message : "未知错误"}`,
  );

  if (isPending) {
    return (
      <div className="space-y-4">
        <Skeleton className="h-8 w-40" />
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <Skeleton className="h-20" />
          <Skeleton className="h-20" />
          <Skeleton className="h-20" />
          <Skeleton className="h-20" />
        </div>
        {/*
          ⚠️ 骨架屏必须与真实布局同形（三个区块堆叠），否则加载完成的一瞬间
          页面会「跳一下」—— 而这种跳动在慢网络下会被当成「页面出错」。
          第一版这里还留着旧的「并排两栏」形状，与改后的布局不一致。
        */}
        <Skeleton className="h-28" />
        <Skeleton className="h-56" />
      </div>
    );
  }

  if (isError) {
    // 失败原因已在 toast 上（常驻），这里没有可信数据可画
    return null;
  }

  const online = data.servers.filter((server) => server.online).length;
  const firing = data.alertCounts.FIRING ?? 0;
  const pending = data.alertCounts.PENDING ?? 0;
  const onlineRate = data.servers.length
    ? `${Math.round((online / data.servers.length) * 100)}%`
    : "—";

  const stats = [
    { label: "服务器", value: data.servers.length, hint: `在线 ${online}` },
    { label: "在线率", value: onlineRate, hint: `${online} / ${data.servers.length}` },
    { label: "触发中告警", value: firing, hint: firing > 0 ? "需要处理" : "无" },
    { label: "待触发告警", value: pending, hint: pending > 0 ? "连续越界中" : "无" },
  ];

  const alertRows = alerts.data?.records ?? [];

  return (
    <>
      <PageHeader
        title="监控总览"
        actions={
          <Button asChild size="sm" variant="outline">
            <Link to="/monitor/alerts">全部告警</Link>
          </Button>
        }
      />

      <div className="mb-4 grid grid-cols-2 gap-3 lg:grid-cols-4">
        {stats.map((item) => (
          <Card key={item.label} className="py-3">
            <CardContent className="px-4">
              <div className="text-xs text-muted-foreground">{item.label}</div>
              <div className="mt-1 text-2xl font-semibold tabular-nums">{item.value}</div>
              <div className="mt-0.5 text-[11px] text-muted-foreground">{item.hint}</div>
            </CardContent>
          </Card>
        ))}
      </div>

      {/*
        ⚠️ 告警放在服务器上面、且全宽。
        第一版把它做成「右栏（1/3 宽）」—— 那是在「为了填满下半屏」而设计：
        左栏服务器只有 5 张卡，右栏就空着，于是塞一个列表进去「看起来满」。
        布局不该以「填满」为目标。告警更紧急 ⇒ 前置且全宽，服务器明细跟在后面。
      */}
      <section className="mb-4">
        <div className="mb-2 flex items-center justify-between">
          <h2 className="text-sm font-medium">最近告警</h2>
          <div className="flex items-center gap-3">
            <span className="text-xs text-muted-foreground">{alerts.data?.total ?? 0} 条</span>
            <Link
              to="/monitor/alerts"
              className="text-xs text-muted-foreground hover:text-foreground"
            >
              全部告警
            </Link>
          </div>
        </div>
        <Card className="py-0">
          {alerts.isPending ? (
            <div className="space-y-2 p-3">
              <Skeleton className="h-10" />
              <Skeleton className="h-10" />
            </div>
          ) : alertRows.length === 0 ? (
            <p className="px-4 py-6 text-center text-xs text-muted-foreground">暂无告警</p>
          ) : (
            <ul className="divide-y">
              {alertRows.map((alert) => (
                <AlertRow key={alert.id} alert={alert} />
              ))}
            </ul>
          )}
        </Card>
      </section>

      <section>
        <div className="mb-2 flex items-center justify-between">
          <h2 className="text-sm font-medium">服务器</h2>
          <Link to="/servers" className="text-xs text-muted-foreground hover:text-foreground">
            服务器管理
          </Link>
        </div>
        {data.servers.length === 0 ? (
          <Card className="py-8">
            <CardContent className="px-4 text-center">
              <p className="text-sm text-muted-foreground">暂无服务器</p>
              <Button asChild size="sm" className="mt-3">
                <Link to="/servers">去添加服务器</Link>
              </Button>
            </CardContent>
          </Card>
        ) : (
          /*
            ⚠️ 用 auto-fill + minmax 而不是固定列数：
            固定列数在「只有 1-2 台服务器」时会留下一个半宽的空格，
            那正是「为布局而布局」的痕迹。自适应列数让每张卡都有伴，
            服务器少时卡片变宽（信息密度降低但更易读），不会出现「空位」。
          */
          <div className="grid gap-3 [grid-template-columns:repeat(auto-fill,minmax(300px,1fr))]">
            {data.servers.map((server) => (
              <ServerTile key={server.serverId} server={server} />
            ))}
          </div>
        )}
      </section>
    </>
  );
}

/**
 * 一条告警。
 *
 * ⚠️ `ruleName` 可为 `null`（规则被停用或删除后，历史告警仍指向它）——
 * 那时显示 `subjectKey`，而不是空白行。
 */
function AlertRow({ alert }: { alert: Alert }) {
  const state = ALERT_STATE_LABELS[alert.state];
  const severity = alert.severity ? SEVERITY_LABELS[alert.severity] : null;
  const startedAt = alert.startedAt ?? alert.firstBreachAt;

  return (
    <li className="px-3 py-2">
      <div className="flex items-center gap-1.5">
        <span className={`rounded px-1.5 py-0.5 text-[10px] ${state.tone}`}>{state.label}</span>
        {severity ? (
          <span className={`rounded px-1.5 py-0.5 text-[10px] ${severity.tone}`}>
            {severity.label}
          </span>
        ) : null}
        <span className="ml-auto truncate text-[10px] text-muted-foreground">
          {startedAt ? new Date(startedAt).toLocaleString() : "—"}
        </span>
      </div>
      <p className="mt-1 truncate text-[13px]" title={alert.subjectKey}>
        {alert.ruleName ?? alert.subjectKey}
      </p>
    </li>
  );
}

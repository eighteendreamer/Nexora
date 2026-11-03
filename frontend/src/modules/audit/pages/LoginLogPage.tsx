/**
 * 登录日志 `/audit/login-logs`。
 *
 * <p>对应 {@code 07-ui-pages.md} §4.2。复用审计日志页的全部组件，
 * 但**只保留时间范围一个过滤条件**：服务端的登录视角固定了动作前缀，
 * 不接受其它维度（契约 §4.1 与实现的差异见 {@code api.ts} 顶部说明）。
 *
 * <p>四个不能省的呈现：
 * 1. **顶部三张统计卡**（登录成功 / 失败 / 登出，决策 D95）：窗口内发生了什么一眼可见；
 * 2. **登录失败的登录名高亮**：失败记录的 {@code resourceId} 是**登录名**，
 *    可能不存在对应账号——用 `userId` 会丢失「有人试图猜账号」这一信息；
 * 3. **操作人列为 `—` 是正常的**：登录失败时未认证，{@code actorType = ANONYMOUS}。
 *    列头用 Tooltip 说明，否则会被当成采集缺陷；
 * 4. **「账号已锁定」单独提示**：这是账号被锁的信号，
 *    让管理员不必去翻 IAM 的用户页就能发现异常。
 */
import { Lock } from "lucide-react";
import { useState } from "react";

import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card";

import { AuditActorCell } from "../components/AuditActorCell";
import { AuditDetailDrawer } from "../components/AuditDetailDrawer";
import { AuditFilterBar } from "../components/AuditFilterBar";
import { AuditImmutabilityNote } from "../components/AuditImmutabilityNote";
import { AuditResultBadge } from "../components/AuditResultBadge";
import { useLoginLogList, useLoginStatistics } from "../hooks/use-login-logs";
import {
  DEFAULT_TIME_RANGE_PRESET,
  formatTimestamp,
  presetRange,
  statisticsAvailable,
  TIME_RANGE_PRESETS,
  type TimeRangePreset,
} from "../lib/audit-query";
import {
  AUDIT_PAGE_SIZE,
  AUDIT_QUERY_MAX_DAYS,
  AUDIT_STATISTICS_MAX_DAYS,
  LOGIN_ACTIONS,
  type AuditLogRecord,
  type AuditStatistics,
} from "../types";

/** 从统计结果的动作 Top N 里取某个动作的条数；取不到返回 undefined。 */
function actionCount(statistics: AuditStatistics | undefined, action: string): number | undefined {
  return statistics?.topActions.find((item) => item.key === action)?.count;
}

export function LoginLogPage() {
  const [preset, setPreset] = useState<TimeRangePreset>(DEFAULT_TIME_RANGE_PRESET);
  const [range, setRange] = useState(() =>
    presetRange(DEFAULT_TIME_RANGE_PRESET, TIME_RANGE_PRESETS),
  );
  const [page, setPage] = useState(1);
  const [selected, setSelected] = useState<AuditLogRecord | null>(null);

  const { data, isLoading, error, refetch } = useLoginLogList({
    from: range.from,
    to: range.to,
    page,
    pageSize: AUDIT_PAGE_SIZE,
  });
  const statistics = useLoginStatistics(range);

  const records = data?.records ?? [];
  const statsReady = statisticsAvailable(range);

  const columns: DataTableColumn<AuditLogRecord>[] = [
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
      header: (
        <span title="登录失败时未认证（actorType = ANONYMOUS），操作人列为「—」属于正常情况，不是采集缺陷">
          操作人
        </span>
      ),
      cell: (row) => <AuditActorCell actorType={row.actorType} operatorId={row.operatorId} />,
    },
    {
      key: "action",
      header: "动作",
      className: "font-mono text-xs",
      cell: (row) => row.action,
    },
    {
      key: "resourceId",
      header: "登录名",
      cell: (row) => (
        <span
          className={
            row.result === "FAILED"
              ? "font-medium text-foreground"
              : "text-sm text-muted-foreground"
          }
          title={
            row.result === "FAILED"
              ? "登录失败时这里记录的是被尝试的登录名，可能并不存在对应账号"
              : undefined
          }
        >
          {row.resourceId ?? "—"}
        </span>
      ),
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
      cell: (row) => (
        <div className="space-y-0.5">
          <p className="break-all">{row.detail || "—"}</p>
          {row.detail.includes("锁定") ? (
            <p className="flex items-center gap-1 text-xs text-foreground">
              <Lock className="size-3" />
              该账号因连续失败被锁定，可在 IAM 用户页解锁
            </p>
          ) : null}
        </div>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-xl font-semibold tracking-tight">登录日志</h1>
        <p className="text-sm text-muted-foreground">
          登录成功 / 失败 / 登出三个动作的审计记录；过滤条件由服务端固定，界面只提供时间范围
        </p>
      </div>

      <div className="grid gap-3 sm:grid-cols-3">
        <Card>
          <CardHeader>
            <CardTitle className="text-xs text-muted-foreground">登录成功</CardTitle>
          </CardHeader>
          <CardContent className="text-xl font-semibold">
            {actionCount(statistics.data, LOGIN_ACTIONS.SUCCESS)?.toLocaleString("zh-CN") ?? "—"}
          </CardContent>
        </Card>
        <Card>
          <CardHeader>
            <CardTitle className="text-xs text-muted-foreground">登录失败</CardTitle>
          </CardHeader>
          <CardContent className="text-xl font-semibold">
            {actionCount(statistics.data, LOGIN_ACTIONS.FAILED)?.toLocaleString("zh-CN") ?? "—"}
          </CardContent>
        </Card>
        <Card>
          <CardHeader>
            <CardTitle className="text-xs text-muted-foreground">登出</CardTitle>
          </CardHeader>
          <CardContent className="text-xl font-semibold">
            {actionCount(statistics.data, LOGIN_ACTIONS.LOGOUT)?.toLocaleString("zh-CN") ?? "—"}
          </CardContent>
        </Card>
      </div>

      <p className="text-xs text-muted-foreground">
        {statsReady
          ? `统计来自统计接口的动作 Top 10（窗口上限 ${AUDIT_STATISTICS_MAX_DAYS} 天）；显示「—」表示该动作未进入 Top 10 或窗口内没有记录——「未进入 Top 10」与「确实是 0 条」是两回事。`
          : `统计接口的窗口上限为 ${AUDIT_STATISTICS_MAX_DAYS} 天，当前时间范围超出，未加载统计。`}
      </p>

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

      {statistics.error ? (
        <Alert variant="destructive">
          <AlertTitle>统计加载失败</AlertTitle>
          <AlertDescription>
            统计卡暂不可用，登录日志列表不受影响。可缩短时间范围后重试。
          </AlertDescription>
        </Alert>
      ) : null}

      <DataTable
        columns={columns}
        rows={records}
        rowKey={(row) => row.id}
        loading={isLoading}
        error={error}
        emptyText="该时间范围内没有登录记录。"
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

/**
 * 告警页（`/monitor/alerts`）—— `07-ui-pages` §二 第 5 项。
 *
 * ## ⚠️⚠️ 「确认」与「静默」是两件事，界面上必须分开
 *
 * | 动作 | 含义 | 对通知的影响 |
 * |---|---|---|
 * | 确认 | 「**我看到了**」 | ⚠️ **不影响** —— 沉默期外该通知还会通知 |
 * | 静默 | 「**暂时别烦我**」 | ⚠️ **影响** —— 沉默期内不再通知 |
 *
 * 合成一个「已处理」会让「我看到了但还没修」**静默地停止后续通知** ——
 * 而那正是漏掉告警的常见原因（`MEMORY.md` 1.8）。两者都不推进状态机：
 * 「我看到了」不是「问题解决了」，顺手改成 `RESOLVED` 会**发出假的恢复通知**。
 *
 * ## ⚠️ 权限不足时按钮是**禁用 + 说明**，不是不渲染
 *
 * 告警列表是**可见的** —— 用户看到一条 `FIRING` 却没有任何按钮，会以为界面坏了
 * （`07-ui-pages` §4.2）。⚠️ `components/ui/` 里没有 Tooltip 组件，且按纪律
 * **不新增**组件 —— 用原生 `title` 属性达到同样的「悬停说明」效果
 * （如实登记这一取舍）。
 */
import { useState } from "react";

import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { usePermission } from "@/app/permissions/permission-context";
import { useErrorToast, useQueryErrorToast } from "@/lib/use-error-toast";

import {
  MONITOR_PAGE_SIZE,
  useAcknowledgeAlert,
  useAlertEvents,
  useAlerts,
  useSilenceAlert,
  type AlertFilters,
} from "../hooks/use-monitor";
import { describeMonitorError } from "../lib/monitor-error-messages";
import { ALERT_STATE_LABELS, formatDateTime, SEVERITY_LABELS } from "../lib/monitor-display";
import { MONITOR_PERMISSIONS } from "../permissions";
import type { Alert, AlertEventType, AlertSeverity, AlertState } from "../types";

const ALERT_EVENT_LABELS: Record<AlertEventType, { label: string; tone: string }> = {
  FIRED: { label: "触发告警", tone: "bg-destructive/15 text-destructive" },
  RESOLVED: { label: "恢复正常", tone: "bg-emerald-500/15 text-emerald-700" },
  ACKNOWLEDGED: { label: "人工确认", tone: "bg-blue-500/15 text-blue-700" },
  SILENCED: { label: "设置静默", tone: "bg-amber-500/15 text-amber-700" },
};

/** 筛选下拉里的「全部」。 */
const ALL = "ALL";

/**
 * 告警页。
 *
 * @returns 页面
 */
export function AlertsPage() {
  const [state, setState] = useState<AlertState | typeof ALL>(ALL);
  const [severity, setSeverity] = useState<AlertSeverity | typeof ALL>(ALL);
  const [page, setPage] = useState(1);
  const [ackTarget, setAckTarget] = useState<Alert | null>(null);
  const [silenceTarget, setSilenceTarget] = useState<Alert | null>(null);
  const [silenceMinutes, setSilenceMinutes] = useState("60");
  const [historyTarget, setHistoryTarget] = useState<Alert | null>(null);

  const filters: AlertFilters = {
    state: state === ALL ? undefined : state,
    severity: severity === ALL ? undefined : severity,
  };
  const alerts = useAlerts(filters, page);
  const historyEvents = useAlertEvents(historyTarget?.id ?? null);
  const acknowledge = useAcknowledgeAlert();
  const silence = useSilenceAlert();

  // 静默失败（写）与历史轨迹读取失败都走消息提示，弹窗里不再内联红字
  useErrorToast(silence.error, silence.isError ? describeMonitorError(silence.error) : undefined);
  useQueryErrorToast(historyEvents, (error) => describeMonitorError(error));

  const { can } = usePermission();
  const canHandle = can(MONITOR_PERMISSIONS.ALERT_HANDLE);
  /** ⚠️ 权限不足时的说明 —— 用原生 title（见文件头注释）。 */
  const needPermissionTitle = canHandle ? undefined : "需要告警处理权限（monitor:alert:handle）";

  const columns: DataTableColumn<Alert>[] = [
    {
      key: "severity",
      header: "级别",
      headClassName: "w-20",
      cell: (alert) =>
        alert.severity === null ? (
          "—"
        ) : (
          <span className={`rounded px-2 py-0.5 text-xs ${SEVERITY_LABELS[alert.severity].tone}`}>
            {SEVERITY_LABELS[alert.severity].label}
          </span>
        ),
    },
    {
      key: "rule",
      header: "规则",
      // ⚠️ 规则被停用/删除后 ruleName 为 null —— 回落到 id，不假装它有名字
      cell: (alert) => alert.ruleName ?? `#${alert.ruleId}`,
    },
    {
      key: "subject",
      header: "对象",
      className: "font-mono text-xs",
      cell: (alert) => alert.subjectKey,
    },
    {
      key: "state",
      header: "状态",
      headClassName: "w-24",
      cell: (alert) => (
        <span className={`rounded px-2 py-0.5 text-xs ${ALERT_STATE_LABELS[alert.state].tone}`}>
          {ALERT_STATE_LABELS[alert.state].label}
        </span>
      ),
    },
    {
      key: "breaches",
      header: "连续超限",
      headClassName: "w-20",
      cell: (alert) => alert.consecutiveBreaches,
    },
    {
      key: "startedAt",
      header: "开始",
      className: "font-mono text-xs",
      cell: (alert) => formatDateTime(alert.startedAt ?? alert.firstBreachAt),
    },
    {
      key: "silencedUntil",
      header: "静默至",
      className: "font-mono text-xs",
      cell: (alert) => formatDateTime(alert.silencedUntil),
    },
    {
      key: "acknowledged",
      header: "已确认",
      cell: (alert) => (alert.acknowledgedAt === null ? "—" : formatDateTime(alert.acknowledgedAt)),
    },
    {
      key: "actions",
      header: "操作",
      headClassName: "w-56",
      cell: (alert) => (
        <div className="flex items-center gap-2">
          <Button
            size="sm"
            variant="outline"
            disabled={!canHandle || acknowledge.isPending}
            title={needPermissionTitle}
            onClick={() => setAckTarget(alert)}
          >
            确认
          </Button>
          <Button
            size="sm"
            variant="outline"
            disabled={!canHandle || silence.isPending}
            title={needPermissionTitle}
            onClick={() => {
              setSilenceMinutes("60");
              setSilenceTarget(alert);
            }}
          >
            静默
          </Button>
          <Button size="sm" variant="ghost" onClick={() => setHistoryTarget(alert)}>
            轨迹
          </Button>
        </div>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <h1 className="text-xl font-semibold tracking-tight">告警</h1>

      {/* 筛选（⚠️ 条件进查询键 —— 换筛选页必须回到第 1 页） */}
      <div className="flex flex-wrap items-end gap-3">
        <div className="space-y-1">
          <Label htmlFor="alert-state">状态</Label>
          <Select
            value={state}
            onValueChange={(value) => {
              setState(value as AlertState | typeof ALL);
              setPage(1);
            }}
          >
            <SelectTrigger id="alert-state" className="w-40">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={ALL}>全部</SelectItem>
              {(Object.keys(ALERT_STATE_LABELS) as AlertState[]).map((item) => (
                <SelectItem key={item} value={item}>
                  {ALERT_STATE_LABELS[item].label}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="space-y-1">
          <Label htmlFor="alert-severity">级别</Label>
          <Select
            value={severity}
            onValueChange={(value) => {
              setSeverity(value as AlertSeverity | typeof ALL);
              setPage(1);
            }}
          >
            <SelectTrigger id="alert-severity" className="w-40">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={ALL}>全部</SelectItem>
              {(Object.keys(SEVERITY_LABELS) as AlertSeverity[]).map((item) => (
                <SelectItem key={item} value={item}>
                  {SEVERITY_LABELS[item].label}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
      </div>

      <DataTable
        columns={columns}
        rows={alerts.data?.records ?? []}
        rowKey={(alert) => alert.id}
        loading={alerts.isLoading}
        error={alerts.isError ? { message: describeMonitorError(alerts.error) } : null}
        emptyText="当前筛选条件下没有告警。"
        onRetry={() => void alerts.refetch()}
        pagination={{
          page,
          pageSize: alerts.data?.pageSize ?? MONITOR_PAGE_SIZE,
          total: alerts.data?.total ?? 0,
          onPageChange: setPage,
        }}
      />

      {/* 确认（⚠️ 明确说明它**不**停止通知） */}
      <ConfirmDialog
        open={ackTarget !== null}
        onOpenChange={(open) => {
          if (!open) {
            setAckTarget(null);
          }
        }}
        title="确认告警？"
        description="确认只表示「你看到了」。它不会停止后续通知，也不会把告警改成「已恢复」—— 问题解决由系统按规则判定。"
        confirmText="确认我看到了"
        submitting={acknowledge.isPending}
        error={acknowledge.error}
        onConfirm={() => {
          if (ackTarget) {
            acknowledge.mutate(ackTarget.id, { onSuccess: () => setAckTarget(null) });
          }
        }}
      />

      {/* 静默（⚠️ 会改变通知行为 —— 需要填时长） */}
      <Dialog
        open={silenceTarget !== null}
        onOpenChange={(open) => {
          if (!open) {
            setSilenceTarget(null);
          }
        }}
      >
        <DialogContent>
          <DialogHeader>
            <DialogTitle>静默告警？</DialogTitle>
            <DialogDescription>
              沉默期内这条告警<strong>不再通知</strong>（状态仍会照常推进）—— 也就是「暂时别烦我」。
            </DialogDescription>
          </DialogHeader>
          <div className="space-y-2">
            <Label htmlFor="silence-minutes">静默时长（分钟，0 = 立即解除）</Label>
            <Input
              id="silence-minutes"
              type="number"
              min={0}
              max={10080}
              value={silenceMinutes}
              onChange={(event) => setSilenceMinutes(event.target.value)}
            />
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => setSilenceTarget(null)}>
              取消
            </Button>
            <Button
              disabled={silence.isPending || silenceMinutes.trim() === ""}
              onClick={() => {
                if (silenceTarget) {
                  silence.mutate(
                    { id: silenceTarget.id, minutes: Number(silenceMinutes) },
                    { onSuccess: () => setSilenceTarget(null) },
                  );
                }
              }}
            >
              {silence.isPending ? "处理中…" : "静默"}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      {/* 告警历史轨迹 */}
      <Dialog
        open={historyTarget !== null}
        onOpenChange={(open) => {
          if (!open) {
            setHistoryTarget(null);
          }
        }}
      >
        <DialogContent className="max-h-[80vh] max-w-lg overflow-y-auto">
          <DialogHeader>
            <DialogTitle>
              告警历史轨迹：
              {historyTarget?.ruleName ?? (historyTarget ? `#${historyTarget.ruleId}` : "")}
            </DialogTitle>
            <DialogDescription>对象：{historyTarget?.subjectKey ?? "—"}</DialogDescription>
          </DialogHeader>
          {historyEvents.isLoading ? (
            <p className="text-muted-foreground text-sm">正在加载历史事件…</p>
          ) : historyEvents.isError ? null : (historyEvents.data?.length ?? 0) === 0 ? (
            <p className="text-muted-foreground text-sm">暂无状态流转或人工处置记录。</p>
          ) : (
            <ol className="space-y-3">
              {(historyEvents.data ?? []).map((event) => {
                const badge = ALERT_EVENT_LABELS[event.eventType];
                return (
                  <li key={event.id} className="space-y-1 rounded-md border p-3 text-xs">
                    <div className="flex items-center justify-between gap-2">
                      <span className={`rounded px-2 py-0.5 font-medium ${badge.tone}`}>
                        {badge.label}
                      </span>
                      <span className="text-muted-foreground font-mono">
                        {formatDateTime(event.occurredAt)}
                      </span>
                    </div>
                    <div className="text-foreground">
                      {event.detail ?? `${event.fromState ?? "—"} → ${event.toState}`}
                    </div>
                    <div className="text-muted-foreground">
                      状态：{event.fromState ?? "—"} → {event.toState}
                      {event.operator ? ` · 操作人：${event.operator}` : ""}
                    </div>
                  </li>
                );
              })}
            </ol>
          )}
          <DialogFooter>
            <Button variant="outline" onClick={() => setHistoryTarget(null)}>
              关闭
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  );
}

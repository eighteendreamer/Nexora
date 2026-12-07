/**
 * 告警规则页（`/monitor/rules`）—— `07-ui-pages` §二 第 6 项。
 *
 * ## ⚠️⚠️ 保存规则是**高危**：它会静默改变告警行为
 *
 * 「以为它在盯着」而实际没有，是**最坏的一类错误**（`05-permission-matrix` §一）——
 * 因此保存走二次确认，且按钮权限单独判定（`monitor:rule:manage`）。
 *
 * ## 多维指标告警支持
 *
 * 按维度细分的指标（磁盘挂载点 / 网卡 / 块设备）同样可用于告警规则，后端会按维度
 * 分别取最新 5 分钟聚合桶并生成 `server:<id>:<dimension>` 告警对象；下拉选项中标注「按维度」。
 *
 * ## ⚠️ 渠道是**不透明字符串**
 *
 * 取值以 M20（通知模块）的渠道枚举为准，但**前端不校验取值**（`types.ts` 的注释）——
 * 用逗号分隔的文本输入，交后端判定。
 */
import { useEffect, useState } from "react";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Badge } from "@/components/ui/badge";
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
import { Switch } from "@/components/ui/switch";
import { useServers } from "@/modules/server/hooks/use-servers";
import type { ServerSummary } from "@/modules/server/types";

import {
  MONITOR_PAGE_SIZE,
  useMetricKinds,
  useProbes,
  useRules,
  useSaveRule,
} from "../hooks/use-monitor";
import { describeMonitorError } from "../lib/monitor-error-messages";
import { SEVERITY_LABELS } from "../lib/monitor-display";
import { MONITOR_PERMISSIONS } from "../permissions";
import type { AlertRule, AlertSeverity } from "../types";

/** 比较符（⚠️ 与后端 `Comparator` 的取值逐字一致：阈值型只有 > 与 < 有意义）。 */
const COMPARATORS = [
  { value: "GT", label: "大于（>）" },
  { value: "LT", label: "小于（<）" },
] as const;

const ALL_SERVERS = "__all__";

/**
 * 把渠道文本拆成清单。
 *
 * @param text 逗号分隔的文本（中英文逗号都接受）
 * @returns 去空白、去空的清单
 */
function parseChannels(text: string): string[] {
  return text
    .split(/[,，]/)
    .map((item) => item.trim())
    .filter((item) => item !== "");
}

/**
 * 规则表单对话框（新建 / 编辑共用）。
 */
function RuleFormDialog({
  open,
  onOpenChange,
  rule,
  servers,
  onSubmit,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** `null` = 新建 */
  rule: AlertRule | null;
  servers: ServerSummary[];
  onSubmit: (body: Record<string, unknown>) => void;
}) {
  const kinds = useMetricKinds();
  const probes = useProbes(1, 100);

  const [name, setName] = useState(rule?.name ?? "");
  const [source, setSource] = useState<"METRIC" | "PROBE">(rule?.source ?? "METRIC");
  const [metricKind, setMetricKind] = useState(rule?.metricKind ?? "");
  const [comparator, setComparator] = useState(rule?.comparator ?? "GT");
  const [threshold, setThreshold] = useState(rule?.threshold == null ? "" : String(rule.threshold));
  const [probeId, setProbeId] = useState(rule?.probeId == null ? "" : String(rule.probeId));
  const [serverId, setServerId] = useState(rule?.serverId == null ? "" : String(rule.serverId));
  const [runbookUrl, setRunbookUrl] = useState(rule?.runbookUrl ?? "");
  const [consecutiveBreaches, setConsecutiveBreaches] = useState(
    String(rule?.consecutiveBreaches ?? 3),
  );
  const [severity, setSeverity] = useState<AlertSeverity>(rule?.severity ?? "WARNING");
  const [silenceMinutes, setSilenceMinutes] = useState(String(rule?.silenceMinutes ?? 30));
  const [channels, setChannels] = useState(rule?.channels.join(", ") ?? "");
  const [enabled, setEnabled] = useState(rule?.enabled ?? true);

  // ⚠️ 每次打开都从当前规则重置（与探测项表单同一处置）。
  useEffect(() => {
    if (!open) {
      return;
    }
    setName(rule?.name ?? "");
    setSource(rule?.source ?? "METRIC");
    setMetricKind(rule?.metricKind ?? "");
    setComparator(rule?.comparator ?? "GT");
    setThreshold(rule?.threshold == null ? "" : String(rule.threshold));
    setProbeId(rule?.probeId == null ? "" : String(rule.probeId));
    setServerId(rule?.serverId == null ? "" : String(rule.serverId));
    setRunbookUrl(rule?.runbookUrl ?? "");
    setConsecutiveBreaches(String(rule?.consecutiveBreaches ?? 3));
    setSeverity(rule?.severity ?? "WARNING");
    setSilenceMinutes(String(rule?.silenceMinutes ?? 30));
    setChannels(rule?.channels.join(", ") ?? "");
    setEnabled(rule?.enabled ?? true);
  }, [open, rule]);

  const metricOptions = kinds.data ?? [];
  const probeOptions = probes.data?.records ?? [];

  const channelsList = parseChannels(channels);
  const ready =
    name.trim() !== "" &&
    channelsList.length > 0 &&
    (source === "METRIC"
      ? metricKind !== "" && comparator !== "" && threshold.trim() !== ""
      : probeId !== "");

  const submit = () => {
    const body: Record<string, unknown> = {
      name: name.trim(),
      source,
      consecutiveBreaches: Number(consecutiveBreaches),
      severity,
      silenceMinutes: Number(silenceMinutes),
      channels: channelsList,
      enabled,
      // ⚠️ 先 false（打开二次确认），确认之后才改成 true
      confirmed: false,
    };
    if (source === "METRIC") {
      body.metricKind = metricKind;
      body.comparator = comparator;
      body.threshold = Number(threshold);
      body.serverId = serverId === "" ? null : Number(serverId);
    } else {
      body.probeId = Number(probeId);
      body.serverId = null;
    }
    body.runbookUrl = runbookUrl.trim() === "" ? null : runbookUrl.trim();
    if (rule !== null) {
      body.version = rule.version;
    }
    onSubmit(body);
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-xl">
        <DialogHeader>
          <DialogTitle>{rule ? `编辑规则 #${rule.id}` : "新建规则"}</DialogTitle>
          <DialogDescription>
            规则决定「什么情况下告警」—— 保存前会再确认一次（改规则会静默改变告警行为）。
          </DialogDescription>
        </DialogHeader>

        <div className="grid gap-3">
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <Label htmlFor="rule-name">名称</Label>
              <Input
                id="rule-name"
                value={name}
                onChange={(event) => setName(event.target.value)}
              />
            </div>
            <div className="space-y-1">
              <Label htmlFor="rule-source">来源</Label>
              <Select
                value={source}
                disabled={rule !== null}
                onValueChange={(value) => setSource(value as "METRIC" | "PROBE")}
              >
                <SelectTrigger id="rule-source">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="METRIC">指标</SelectItem>
                  <SelectItem value="PROBE">探测</SelectItem>
                </SelectContent>
              </Select>
            </div>
          </div>

          {source === "METRIC" ? (
            <div className="grid gap-3">
              <div className="grid grid-cols-3 gap-3">
                <div className="space-y-1">
                  <Label htmlFor="rule-metric">指标</Label>
                  <Select value={metricKind} onValueChange={setMetricKind}>
                    <SelectTrigger id="rule-metric">
                      <SelectValue placeholder="选择指标" />
                    </SelectTrigger>
                    <SelectContent>
                      {metricOptions.map((info) => (
                        <SelectItem key={info.code} value={info.code}>
                          {info.code}
                          {info.unit ? `（${info.unit}）` : ""}
                          {info.needsDimension ? " · 按维度" : ""}
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                </div>
                <div className="space-y-1">
                  <Label htmlFor="rule-comparator">比较符</Label>
                  <Select value={comparator} onValueChange={setComparator}>
                    <SelectTrigger id="rule-comparator">
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      {COMPARATORS.map((item) => (
                        <SelectItem key={item.value} value={item.value}>
                          {item.label}
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                </div>
                <div className="space-y-1">
                  <Label htmlFor="rule-threshold">阈值</Label>
                  <Input
                    id="rule-threshold"
                    type="number"
                    value={threshold}
                    onChange={(event) => setThreshold(event.target.value)}
                  />
                </div>
              </div>
              <div className="space-y-1">
                <Label htmlFor="rule-server-scope">生效范围</Label>
                <Select
                  value={serverId === "" ? ALL_SERVERS : serverId}
                  onValueChange={(value) => setServerId(value === ALL_SERVERS ? "" : value)}
                >
                  <SelectTrigger id="rule-server-scope">
                    <SelectValue placeholder="全部服务器" />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value={ALL_SERVERS}>全部服务器（租户全局）</SelectItem>
                    {servers.map((server) => (
                      <SelectItem key={server.id} value={String(server.id)}>
                        {server.name}（{server.host}）
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </div>
            </div>
          ) : (
            <div className="space-y-1">
              <Label htmlFor="rule-probe">探测项</Label>
              <Select value={probeId} onValueChange={setProbeId}>
                <SelectTrigger id="rule-probe">
                  <SelectValue
                    placeholder={probeOptions.length === 0 ? "先创建探测项" : "选择探测项"}
                  />
                </SelectTrigger>
                <SelectContent>
                  {probeOptions.map((probe) => (
                    <SelectItem key={probe.id} value={String(probe.id)}>
                      #{probe.id} {probe.target}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
          )}

          <div className="grid grid-cols-3 gap-3">
            <div className="space-y-1">
              <Label htmlFor="rule-breaches">连续超限次数</Label>
              <Input
                id="rule-breaches"
                type="number"
                min={1}
                value={consecutiveBreaches}
                onChange={(event) => setConsecutiveBreaches(event.target.value)}
              />
            </div>
            <div className="space-y-1">
              <Label htmlFor="rule-severity">级别</Label>
              <Select
                value={severity}
                onValueChange={(value) => setSeverity(value as AlertSeverity)}
              >
                <SelectTrigger id="rule-severity">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {(Object.keys(SEVERITY_LABELS) as AlertSeverity[]).map((item) => (
                    <SelectItem key={item} value={item}>
                      {SEVERITY_LABELS[item].label}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1">
              <Label htmlFor="rule-silence">沉默期（分钟）</Label>
              <Input
                id="rule-silence"
                type="number"
                min={0}
                max={10080}
                value={silenceMinutes}
                onChange={(event) => setSilenceMinutes(event.target.value)}
              />
            </div>
          </div>

          <div className="space-y-1">
            <Label htmlFor="rule-channels">通知渠道（逗号分隔）</Label>
            <Input
              id="rule-channels"
              placeholder="email, webhook"
              value={channels}
              onChange={(event) => setChannels(event.target.value)}
            />
          </div>

          <div className="space-y-1">
            <Label htmlFor="rule-runbook">应急手册（Runbook 链接）</Label>
            <Input
              id="rule-runbook"
              placeholder="https://wiki.internal/runbooks/cpu-high"
              value={runbookUrl}
              onChange={(event) => setRunbookUrl(event.target.value)}
            />
          </div>

          <div className="flex items-center gap-2">
            <Switch id="rule-enabled" checked={enabled} onCheckedChange={setEnabled} />
            <Label htmlFor="rule-enabled">启用（停用后不再触发新告警）</Label>
          </div>
        </div>

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            取消
          </Button>
          <Button disabled={!ready} onClick={submit}>
            保存…
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

/**
 * 规则页。
 *
 * @returns 页面
 */
export function RulesPage() {
  const [page, setPage] = useState(1);
  const [creating, setCreating] = useState(false);
  const [editing, setEditing] = useState<AlertRule | null>(null);
  const [pendingSave, setPendingSave] = useState<{
    id: number | null;
    body: Record<string, unknown>;
  } | null>(null);

  const rules = useRules(page);
  const serversQuery = useServers({ pageNumber: 1, pageSize: 100 });
  const servers = serversQuery.data?.records ?? [];
  const serverNameById = new Map(servers.map((server) => [server.id, server.name]));
  const save = useSaveRule();

  const columns: DataTableColumn<AlertRule>[] = [
    {
      key: "name",
      header: "名称",
      cell: (rule) => (
        <div className="space-y-0.5">
          <div>{rule.name}</div>
          {rule.runbookUrl ? (
            <a
              href={rule.runbookUrl}
              target="_blank"
              rel="noreferrer"
              className="text-xs text-primary underline underline-offset-2"
            >
              Runbook
            </a>
          ) : null}
        </div>
      ),
    },
    {
      key: "source",
      header: "来源",
      headClassName: "w-20",
      cell: (rule) => <Badge variant="outline">{rule.source === "METRIC" ? "指标" : "探测"}</Badge>,
    },
    {
      key: "scope",
      header: "生效范围",
      className: "text-xs",
      cell: (rule) =>
        rule.source === "PROBE"
          ? `探测项 #${rule.probeId ?? "—"}`
          : rule.serverId == null
            ? "全部服务器"
            : (serverNameById.get(rule.serverId) ?? `服务器 #${rule.serverId}`),
    },
    {
      key: "condition",
      header: "条件",
      className: "font-mono text-xs",
      // ⚠️ 字段缺失（METRIC 没有 probeId 之类）显示「—」，不补默认值
      cell: (rule) =>
        rule.source === "METRIC"
          ? `${rule.metricKind ?? "—"} ${rule.comparator === "GT" ? ">" : rule.comparator === "LT" ? "<" : "—"} ${rule.threshold ?? "—"}`
          : `探测项 #${rule.probeId ?? "—"}（连续失败 ${rule.consecutiveBreaches} 次）`,
    },
    {
      key: "severity",
      header: "级别",
      headClassName: "w-20",
      cell: (rule) => (
        <span className={`rounded px-2 py-0.5 text-xs ${SEVERITY_LABELS[rule.severity].tone}`}>
          {SEVERITY_LABELS[rule.severity].label}
        </span>
      ),
    },
    {
      key: "silence",
      header: "沉默期",
      headClassName: "w-20",
      cell: (rule) => `${rule.silenceMinutes} 分钟`,
    },
    {
      key: "channels",
      header: "渠道",
      className: "text-xs",
      cell: (rule) => rule.channels.join(", "),
    },
    {
      key: "enabled",
      header: "状态",
      headClassName: "w-20",
      cell: (rule) =>
        rule.enabled ? <Badge>启用</Badge> : <Badge variant="secondary">停用</Badge>,
    },
    {
      key: "actions",
      header: "操作",
      headClassName: "w-24",
      cell: (rule) => (
        <Can permission={MONITOR_PERMISSIONS.RULE_MANAGE}>
          <Button size="sm" variant="outline" onClick={() => setEditing(rule)}>
            编辑
          </Button>
        </Can>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-semibold tracking-tight">告警规则</h1>
        <Can permission={MONITOR_PERMISSIONS.RULE_MANAGE}>
          <Button size="sm" onClick={() => setCreating(true)}>
            新建规则
          </Button>
        </Can>
      </div>

      <DataTable
        columns={columns}
        rows={rules.data?.records ?? []}
        rowKey={(rule) => rule.id}
        loading={rules.isLoading}
        error={rules.isError ? { message: describeMonitorError(rules.error) } : null}
        emptyText="暂无告警规则"
        onRetry={() => void rules.refetch()}
        pagination={{
          page,
          pageSize: rules.data?.pageSize ?? MONITOR_PAGE_SIZE,
          total: rules.data?.total ?? 0,
          onPageChange: setPage,
        }}
      />

      <RuleFormDialog
        open={creating || editing !== null}
        rule={editing}
        servers={servers}
        onOpenChange={(open) => {
          if (!open) {
            setCreating(false);
            setEditing(null);
          }
        }}
        onSubmit={(body) => {
          save.reset();
          setPendingSave({ id: editing?.id ?? null, body });
        }}
      />

      {/* 保存的二次确认（⚠️ 高危：规则改了，告警行为就变了） */}
      <ConfirmDialog
        open={pendingSave !== null}
        onOpenChange={(open) => {
          if (!open) {
            save.reset();
            setPendingSave(null);
          }
        }}
        title="保存规则？"
        description="改一条规则会静默改变告警行为 ——「以为它在盯着」而实际没有，是最坏的一类错误。请确认条件与阈值无误。"
        confirmText="确认保存"
        submitting={save.isPending}
        error={save.error}
        onConfirm={() => {
          if (pendingSave) {
            save.mutate(
              { id: pendingSave.id, body: { ...pendingSave.body, confirmed: true } },
              {
                onSuccess: () => {
                  setPendingSave(null);
                  setCreating(false);
                  setEditing(null);
                },
              },
            );
          }
        }}
      />
    </div>
  );
}

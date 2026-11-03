/**
 * 日志规则页（`/logs/rules`）—— `07-ui-pages.md` §五。
 *
 * ## ⚠️ 列表的「告警状态三联」必须分得开
 *
 * `alert: null` = **从未触发**；`FIRING` = 正在响；`RESOLVED` = 已恢复 ——
 * 合成一句会让「配了但没响过」与「响过了已恢复」看起来一样。
 *
 * ## ⚠️ 本页**没有行级动作按钮**（v1 无「确认 / 静默」）
 *
 * 冷却在**规则级**（`silenceMinutes`）；因此本模块没有「禁用 + 说明」的场景。
 *
 * ## ⚠️ 启用规则时提示 M20 工作流
 *
 * 告警经 M20 投递 —— 没配工作流会返回 `NO_WORKFLOW`（**是返回不是异常**）。
 * 提示常驻（是提示**不是阻断**：工作流可能稍后才配）。
 */
import { Plus } from "lucide-react";
import { useMemo, useState } from "react";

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
import { useQuery } from "@tanstack/react-query";

import { logApi } from "../api";
import { LOG_PAGE_SIZE, useCreateLogRule, useLogRules, useUpdateLogRule } from "../hooks/use-log";
import { logKeys } from "../lib/log-keys";
import { describeAlert, formatConditionKind } from "../lib/log-display";
import { describeLogError } from "../lib/log-error-messages";
import { LOG_PERMISSIONS } from "../permissions";
import type { AlertSeverity, ConditionKind, LogRule, SaveLogRulePayload } from "../types";

/** 表单态。 */
interface RuleForm {
  name: string;
  sourceId: number | null;
  conditionKind: ConditionKind;
  pattern: string;
  windowSeconds: number;
  threshold: number;
  severity: AlertSeverity;
  silenceMinutes: number;
  channels: string;
  enabled: boolean;
}

/** 空表单（⚠️ 默认值：窗口 5 分钟 / 阈值 1 / 冷却 0 —— 与后端「未给时」的缺省同源）。 */
function emptyForm(): RuleForm {
  return {
    name: "",
    sourceId: null,
    conditionKind: "KEYWORD",
    pattern: "",
    windowSeconds: 300,
    threshold: 1,
    severity: "WARNING",
    silenceMinutes: 0,
    channels: "email",
    enabled: true,
  };
}

/** 由既有规则生成表单。 */
function formOf(rule: LogRule): RuleForm {
  return {
    name: rule.name,
    sourceId: rule.sourceId,
    conditionKind: rule.conditionKind,
    pattern: rule.pattern ?? "",
    windowSeconds: rule.windowSeconds,
    threshold: rule.threshold,
    severity: rule.severity,
    silenceMinutes: rule.silenceMinutes,
    channels: rule.channels.join(", "),
    enabled: rule.enabled,
  };
}

/** 逗号分隔的渠道 → 数组（去空白、丢空项）。 */
function parseChannels(value: string): string[] {
  return value
    .split(",")
    .map((item) => item.trim())
    .filter((item) => item.length > 0);
}

export function RulesPage() {
  const [page, setPage] = useState(1);
  const rules = useLogRules(page);
  const createRule = useCreateLogRule();
  const updateRule = useUpdateLogRule();

  const [editing, setEditing] = useState<LogRule | null>(null);
  const [dialogOpen, setDialogOpen] = useState(false);
  const [form, setForm] = useState<RuleForm>(emptyForm());
  const [confirming, setConfirming] = useState(false);
  const [patternError, setPatternError] = useState<string | null>(null);

  // 源下拉（规则的 sourceId 必须指向存在的源）。
  const sourceOptions = useQuery({
    queryKey: logKeys.sources(null, 1, 100),
    queryFn: () => logApi.sources(null, { page: 1, pageSize: 100 }),
    staleTime: 60_000,
  });
  const sources = useMemo(() => sourceOptions.data?.records ?? [], [sourceOptions.data]);

  const records = rules.data?.records ?? [];
  const total = rules.data?.total ?? 0;

  /** 提交前的请求体。 */
  function payloadOf(formValue: RuleForm, confirmed: boolean): SaveLogRulePayload {
    return {
      name: formValue.name,
      sourceId: formValue.sourceId ?? undefined,
      conditionKind: formValue.conditionKind,
      // ⚠️ VOLUME 必须清空 pattern（空串 = 清空 —— 与后端语义对齐）
      pattern: formValue.conditionKind === "VOLUME" ? "" : formValue.pattern,
      windowSeconds: formValue.windowSeconds,
      threshold: formValue.threshold,
      severity: formValue.severity,
      silenceMinutes: formValue.silenceMinutes,
      channels: parseChannels(formValue.channels),
      enabled: formValue.enabled,
      confirmed,
    };
  }

  /** 提交前的前端预校验（正则先编译一次 —— 后端仍会拒，这里只是提前告知）。 */
  function beforeConfirm(): boolean {
    if (form.conditionKind === "REGEX" && form.pattern.trim() !== "") {
      try {
        new RegExp(form.pattern);
        setPatternError(null);
      } catch {
        setPatternError("正则编译不过：请先在本地验证（例如用浏览器控制台 new RegExp(...)）。");
        return false;
      }
    } else {
      setPatternError(null);
    }
    return true;
  }

  async function submit() {
    if (editing) {
      await updateRule.mutateAsync({
        id: editing.id,
        payload: { ...payloadOf(form, true), version: editing.version },
      });
    } else {
      await createRule.mutateAsync(payloadOf(form, true));
    }
    setConfirming(false);
    setDialogOpen(false);
  }

  const columns: DataTableColumn<LogRule>[] = [
    {
      key: "name",
      header: "名称",
      cell: (rule) => (
        <div>
          <div className="font-medium">{rule.name}</div>
          <div className="text-muted-foreground text-xs">
            源 {rule.sourceName ?? `#${rule.sourceId}`}
            {rule.enabled ? "" : " · 已停用"}
          </div>
        </div>
      ),
    },
    {
      key: "condition",
      header: "条件",
      cell: (rule) => (
        <div className="text-xs">
          <Badge variant="secondary">{formatConditionKind(rule.conditionKind)}</Badge>
          {rule.pattern ? <code className="ml-1">{rule.pattern}</code> : null}
          <div className="text-muted-foreground mt-0.5">
            {rule.windowSeconds} 秒内 ≥ {rule.threshold} 次
          </div>
        </div>
      ),
    },
    {
      key: "severity",
      header: "级别 / 冷却",
      cell: (rule) => (
        <div className="text-xs">
          <Badge variant={rule.severity === "CRITICAL" ? "destructive" : "outline"}>
            {rule.severity === "CRITICAL" ? "严重" : "警告"}
          </Badge>
          <div className="text-muted-foreground mt-0.5">
            {rule.silenceMinutes === 0 ? "不重发" : `每 ${rule.silenceMinutes} 分钟重发`}
          </div>
        </div>
      ),
    },
    {
      key: "channels",
      header: "渠道",
      cell: (rule) => <span className="text-xs">{rule.channels.join(", ")}</span>,
    },
    {
      key: "alert",
      header: "告警状态",
      cell: (rule) => {
        const alert = describeAlert(rule.alert);
        return (
          <Badge
            variant={
              alert.kind === "firing"
                ? "destructive"
                : alert.kind === "resolved"
                  ? "secondary"
                  : "outline"
            }
            title={alert.text}
          >
            {alert.text}
          </Badge>
        );
      },
    },
    {
      key: "actions",
      header: "操作",
      cell: (rule) => (
        <Can permission={LOG_PERMISSIONS.RULE_MANAGE}>
          <Button
            size="sm"
            variant="outline"
            onClick={() => {
              setEditing(rule);
              setForm(formOf(rule));
              setPatternError(null);
              setDialogOpen(true);
            }}
          >
            编辑
          </Button>
        </Can>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">日志规则</h1>
          <p className="text-muted-foreground text-xs">
            规则盯一个源：窗口内命中 ≥ 阈值即告警；恢复时发一次恢复通知（带持续时长）。
          </p>
        </div>
        <Can permission={LOG_PERMISSIONS.RULE_MANAGE}>
          <Button
            size="sm"
            onClick={() => {
              setEditing(null);
              setForm(emptyForm());
              setPatternError(null);
              setDialogOpen(true);
            }}
          >
            <Plus className="mr-1 size-3.5" />
            新建规则
          </Button>
        </Can>
      </div>

      <DataTable
        columns={columns}
        rows={records}
        rowKey={(rule) => rule.id}
        loading={rules.isLoading}
        error={rules.isError ? { message: describeLogError(rules.error) } : null}
        emptyText="还没有日志规则 —— 用右上角「新建规则」创建第一条。"
        onRetry={() => void rules.refetch()}
        pagination={{ page, pageSize: LOG_PAGE_SIZE, total, onPageChange: setPage }}
      />

      {/* 新建 / 编辑 */}
      <Dialog open={dialogOpen} onOpenChange={setDialogOpen}>
        <DialogContent className="max-w-lg">
          <DialogHeader>
            <DialogTitle>{editing ? `编辑规则：${editing.name}` : "新建日志规则"}</DialogTitle>
            <DialogDescription>⚠️ 规则会静默改变告警行为 —— 保存前会再确认一次。</DialogDescription>
          </DialogHeader>

          <div className="grid gap-3">
            <div className="space-y-1">
              <Label htmlFor="rule-name">名称（租户内唯一）</Label>
              <Input
                id="rule-name"
                value={form.name}
                onChange={(event) => setForm({ ...form, name: event.target.value })}
              />
            </div>
            <div className="space-y-1">
              <Label htmlFor="rule-source">盯的日志源</Label>
              <Select
                value={form.sourceId === null ? "" : String(form.sourceId)}
                disabled={editing !== null}
                onValueChange={(value) => setForm({ ...form, sourceId: Number(value) })}
              >
                <SelectTrigger id="rule-source">
                  <SelectValue placeholder="选择日志源" />
                </SelectTrigger>
                <SelectContent>
                  {sources.map((source) => (
                    <SelectItem key={source.id} value={String(source.id)}>
                      {source.name}
                      {source.enabled ? "" : "（已停用）"}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1">
              <Label htmlFor="rule-condition">条件类型</Label>
              <Select
                value={form.conditionKind}
                onValueChange={(value) =>
                  setForm({ ...form, conditionKind: value as ConditionKind })
                }
              >
                <SelectTrigger id="rule-condition">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="KEYWORD">关键字（不区分大小写）</SelectItem>
                  <SelectItem value="REGEX">正则</SelectItem>
                  <SelectItem value="VOLUME">日志条数（不看内容）</SelectItem>
                </SelectContent>
              </Select>
            </div>
            {/* ⚠️ VOLUME 隐藏 pattern 输入（显示一个「必须留空」的框是自找混淆） */}
            {form.conditionKind !== "VOLUME" ? (
              <div className="space-y-1">
                <Label htmlFor="rule-pattern">
                  {form.conditionKind === "REGEX" ? "正则表达式" : "关键字"}
                </Label>
                <Input
                  id="rule-pattern"
                  placeholder={
                    form.conditionKind === "REGEX" ? "timeout.*(500|502)" : "OutOfMemory"
                  }
                  value={form.pattern}
                  onChange={(event) => setForm({ ...form, pattern: event.target.value })}
                />
                {patternError ? <p className="text-destructive text-xs">{patternError}</p> : null}
              </div>
            ) : null}
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-1">
                <Label htmlFor="rule-window">回看窗口（秒，60–3600）</Label>
                <Input
                  id="rule-window"
                  type="number"
                  min={60}
                  max={3600}
                  value={form.windowSeconds}
                  onChange={(event) =>
                    setForm({ ...form, windowSeconds: Number(event.target.value) })
                  }
                />
              </div>
              <div className="space-y-1">
                <Label htmlFor="rule-threshold">阈值（窗口内 ≥ N 次）</Label>
                <Input
                  id="rule-threshold"
                  type="number"
                  min={1}
                  value={form.threshold}
                  onChange={(event) => setForm({ ...form, threshold: Number(event.target.value) })}
                />
              </div>
              <div className="space-y-1">
                <Label htmlFor="rule-severity">级别</Label>
                <Select
                  value={form.severity}
                  onValueChange={(value) => setForm({ ...form, severity: value as AlertSeverity })}
                >
                  <SelectTrigger id="rule-severity">
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value="WARNING">警告</SelectItem>
                    <SelectItem value="CRITICAL">严重</SelectItem>
                  </SelectContent>
                </Select>
              </div>
              <div className="space-y-1">
                <Label htmlFor="rule-silence">冷却（分钟，0 = 不重发）</Label>
                <Input
                  id="rule-silence"
                  type="number"
                  min={0}
                  max={1440}
                  value={form.silenceMinutes}
                  onChange={(event) =>
                    setForm({ ...form, silenceMinutes: Number(event.target.value) })
                  }
                />
              </div>
            </div>
            <div className="space-y-1">
              <Label htmlFor="rule-channels">通知渠道（逗号分隔）</Label>
              <Input
                id="rule-channels"
                placeholder="email, webhook"
                value={form.channels}
                onChange={(event) => setForm({ ...form, channels: event.target.value })}
              />
            </div>
            <label className="flex items-center gap-2 text-sm">
              <input
                type="checkbox"
                checked={form.enabled}
                onChange={(event) => setForm({ ...form, enabled: event.target.checked })}
              />
              启用规则
            </label>
            {/* ⚠️ 常驻提示（是提示不是阻断 —— 工作流可能稍后才配） */}
            <p className="text-muted-foreground text-xs">
              告警通过通知中心投递 —— 请确认已在通知模块为 log.alert.fired / log.alert.resolved
              配置工作流，否则告警不会到达任何人。
            </p>
          </div>

          <DialogFooter>
            <Button variant="outline" onClick={() => setDialogOpen(false)}>
              取消
            </Button>
            <Button
              onClick={() => {
                if (beforeConfirm()) {
                  setConfirming(true);
                }
              }}
            >
              {editing ? "保存" : "创建"}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      {/* 高危二次确认 */}
      <ConfirmDialog
        open={confirming}
        onOpenChange={setConfirming}
        title={editing ? "确认修改日志规则？" : "确认创建日志规则？"}
        description="规则会静默改变告警行为 —— 请确认条件、阈值与渠道是你想要的。"
        confirmText={editing ? "确认保存" : "确认创建"}
        submitting={createRule.isPending || updateRule.isPending}
        error={createRule.error ?? updateRule.error}
        onConfirm={() => void submit()}
      />
    </div>
  );
}

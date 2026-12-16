/**
 * 探测项列表（`/monitor/applications`）—— `07-ui-pages` §二 第 3 项。
 *
 * ## ⚠️ 三个写动作**全部**走二次确认
 *
 * 新建 / 编辑探测项、以及「立即探测一次」，都让平台**出站请求用户给的地址**
 * （`05-permission-matrix` §一 的高危项）—— 前端 `confirmed: true`，
 * 后端 `CommandSupport.requireConfirmed` 兜底（缺它 → **428**）。
 * ⚠️ 前端确认不是安全边界，只是防「手滑」。
 *
 * ## ⚠️⚠️「立即探测」的失败是**结果**，不是错误
 *
 * 后端对「连不上 / 超时 / DNS 失败」返回 **200 + `success: false`**
 * （`04-api-contract` §4.1）—— 「连不上」正是这个动作**要测的东西**。
 * 因此结果用**信息条**展示，不能用 `catch` 判断成败。
 *
 * ## ⚠️ 按钮权限：不渲染（不是禁用）
 *
 * 「新建 / 编辑 / 立即探测」在权限不足时**不渲染**（`07-ui-pages` §4.1）——
 * 用户看不到就不会去点。⚠️ 与告警页的「确认 / 静默」刻意不同：
 * 那里用户**看得见**告警却没有按钮，会以为界面坏了。
 */
import { Link } from "react-router-dom";
import { useEffect, useState } from "react";

import { Can } from "@/app/permissions/Can";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Alert, AlertDescription } from "@/components/ui/alert";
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

import { MONITOR_PAGE_SIZE, useProbes, useRunProbe, useSaveProbe } from "../hooks/use-monitor";
import { describeMonitorError } from "../lib/monitor-error-messages";
import { PROBE_KIND_LABELS } from "../lib/monitor-display";
import { MONITOR_PERMISSIONS } from "../permissions";
import type { Probe, ProbeKind, ProbeRunResult } from "../types";

/**
 * 探测项表单对话框（新建 / 编辑共用）。
 *
 * ⚠️ `kind` 是选择器而不是输入框 —— `TCP` / `PORT` 需要服务器，
 * 而这一点由**提示文字**说明（后端仍会校验，前端只是提前告知）。
 */
const NO_SERVER = "__none__";

function ProbeFormDialog({
  open,
  onOpenChange,
  probe,
  servers,
  onSubmit,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** `null` = 新建 */
  probe: Probe | null;
  servers: ServerSummary[];
  onSubmit: (body: Record<string, unknown>) => void;
}) {
  const [kind, setKind] = useState<ProbeKind>(probe?.kind ?? "HTTP");
  const [target, setTarget] = useState(probe?.target ?? "");
  const [serverId, setServerId] = useState(
    probe?.serverId === null || probe?.serverId === undefined ? "" : String(probe.serverId),
  );
  const [intervalSeconds, setIntervalSeconds] = useState(String(probe?.intervalSeconds ?? 60));
  const [timeoutMillis, setTimeoutMillis] = useState(String(probe?.timeoutMillis ?? 3000));
  const [failureThreshold, setFailureThreshold] = useState(String(probe?.failureThreshold ?? 3));
  const [enabled, setEnabled] = useState(probe?.enabled ?? true);

  // ⚠️ 每次打开都从当前探测项重置 —— 否则「编辑 A 后再新建」会带着 A 的残留值。
  useEffect(() => {
    if (!open) {
      return;
    }
    setKind(probe?.kind ?? "HTTP");
    setTarget(probe?.target ?? "");
    setServerId(probe?.serverId == null ? "" : String(probe.serverId));
    setIntervalSeconds(String(probe?.intervalSeconds ?? 60));
    setTimeoutMillis(String(probe?.timeoutMillis ?? 3000));
    setFailureThreshold(String(probe?.failureThreshold ?? 3));
    setEnabled(probe?.enabled ?? true);
  }, [open, probe]);

  const submit = () => {
    const body: Record<string, unknown> = {
      kind,
      target: target.trim(),
      intervalSeconds: Number(intervalSeconds),
      timeoutMillis: Number(timeoutMillis),
      failureThreshold: Number(failureThreshold),
      enabled,
      // ⚠️ 先 false（打开二次确认），确认之后才改成 true
      confirmed: false,
    };
    if (serverId.trim() !== "") {
      body.serverId = Number(serverId);
    }
    if (probe !== null) {
      body.version = probe.version;
    }
    onSubmit(body);
  };

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-w-lg">
        <DialogHeader>
          <DialogTitle>{probe ? `编辑探测项 #${probe.id}` : "新建探测项"}</DialogTitle>
          <DialogDescription>
            探测会让平台向目标地址发起真实请求，可能被目标方视为扫描；内网地址会被 SSRF
            防护拒绝。保存前会再确认一次。
          </DialogDescription>
        </DialogHeader>

        <div className="grid gap-3">
          <div className="grid grid-cols-2 gap-3">
            <div className="space-y-1">
              <Label htmlFor="probe-kind">类型</Label>
              {/* ⚠️ 编辑时禁用 —— `kind` 不可变（领域层逐字：换类型 = 新建 + 停用旧的）。
                  禁用（而不是不渲染）：用户看得见「它现在是什么类型」，但改不了。
                  后端会显式拒绝（400 MONITOR_PROBE_KIND_IMMUTABLE）—— 前端只是提前告知。 */}
              <Select
                value={kind}
                disabled={probe !== null}
                onValueChange={(value) => setKind(value as ProbeKind)}
              >
                <SelectTrigger id="probe-kind">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {(Object.keys(PROBE_KIND_LABELS) as ProbeKind[]).map((item) => (
                    <SelectItem key={item} value={item}>
                      {PROBE_KIND_LABELS[item]}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </div>
            <div className="space-y-1">
              <Label htmlFor="probe-server">服务器（TCP / 端口探测必填）</Label>
              <Select
                value={serverId === "" ? NO_SERVER : serverId}
                onValueChange={(value) => setServerId(value === NO_SERVER ? "" : value)}
              >
                <SelectTrigger id="probe-server">
                  <SelectValue placeholder="不绑定服务器（HTTP 适用）" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value={NO_SERVER}>不绑定服务器（HTTP 适用）</SelectItem>
                  {servers.map((server) => (
                    <SelectItem key={server.id} value={String(server.id)}>
                      {server.name}（{server.host}）
                    </SelectItem>
                  ))}
                  {serverId !== "" && !servers.some((s) => String(s.id) === serverId) ? (
                    <SelectItem value={serverId}>服务器 #{serverId}</SelectItem>
                  ) : null}
                </SelectContent>
              </Select>
            </div>
          </div>

          <div className="space-y-1">
            <Label htmlFor="probe-target">目标（URL 或 host:port）</Label>
            <Input
              id="probe-target"
              placeholder="https://example.com/health 或 db.example.com:5432"
              value={target}
              onChange={(event) => setTarget(event.target.value)}
            />
          </div>

          <div className="grid grid-cols-3 gap-3">
            <div className="space-y-1">
              <Label htmlFor="probe-interval">间隔（秒）</Label>
              <Input
                id="probe-interval"
                type="number"
                min={10}
                max={3600}
                value={intervalSeconds}
                onChange={(event) => setIntervalSeconds(event.target.value)}
              />
            </div>
            <div className="space-y-1">
              <Label htmlFor="probe-timeout">超时（毫秒，须短于间隔）</Label>
              <Input
                id="probe-timeout"
                type="number"
                min={1}
                value={timeoutMillis}
                onChange={(event) => setTimeoutMillis(event.target.value)}
              />
            </div>
            <div className="space-y-1">
              <Label htmlFor="probe-threshold">连续失败阈值</Label>
              <Input
                id="probe-threshold"
                type="number"
                min={1}
                max={10}
                value={failureThreshold}
                onChange={(event) => setFailureThreshold(event.target.value)}
              />
            </div>
          </div>

          <div className="flex items-center gap-2">
            <Switch id="probe-enabled" checked={enabled} onCheckedChange={setEnabled} />
            <Label htmlFor="probe-enabled">启用（停用后定时探测不再执行）</Label>
          </div>
        </div>

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            取消
          </Button>
          <Button
            disabled={
              target.trim() === "" || ((kind === "TCP" || kind === "PORT") && serverId === "")
            }
            onClick={submit}
          >
            保存…
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

/**
 * 探测项列表页。
 *
 * @returns 页面
 */
export function ProbesPage() {
  const [page, setPage] = useState(1);
  const [creating, setCreating] = useState(false);
  const [editing, setEditing] = useState<Probe | null>(null);
  const [pendingSave, setPendingSave] = useState<{
    id: number | null;
    body: Record<string, unknown>;
  } | null>(null);
  const [runTarget, setRunTarget] = useState<Probe | null>(null);
  const [runResult, setRunResult] = useState<ProbeRunResult | null>(null);
  const [runError, setRunError] = useState<string | null>(null);

  const probes = useProbes(page);
  const serversQuery = useServers({ pageNumber: 1, pageSize: 100 });
  const serverList = serversQuery.data?.records ?? [];
  const serverMap = new Map(serverList.map((s) => [s.id, s]));
  const save = useSaveProbe();
  const run = useRunProbe();

  const columns: DataTableColumn<Probe>[] = [
    {
      key: "kind",
      header: "类型",
      headClassName: "w-20",
      cell: (probe) => <Badge variant="outline">{PROBE_KIND_LABELS[probe.kind]}</Badge>,
    },
    {
      key: "target",
      header: "目标",
      className: "font-mono text-xs",
      cell: (probe) => probe.target,
    },
    {
      key: "server",
      header: "服务器",
      headClassName: "w-40",
      cell: (probe) => {
        if (probe.serverId === null) {
          return "—";
        }
        const server = serverMap.get(probe.serverId);
        return server ? `${server.name}（${server.host}）` : `#${probe.serverId}`;
      },
    },
    {
      key: "interval",
      header: "间隔",
      headClassName: "w-20",
      cell: (probe) => `${probe.intervalSeconds}s`,
    },
    {
      key: "timeout",
      header: "超时",
      headClassName: "w-20",
      cell: (probe) => `${probe.timeoutMillis}ms`,
    },
    {
      key: "threshold",
      header: "失败阈值",
      headClassName: "w-20",
      cell: (probe) => probe.failureThreshold,
    },
    {
      key: "enabled",
      header: "状态",
      headClassName: "w-20",
      cell: (probe) =>
        probe.enabled ? <Badge>启用</Badge> : <Badge variant="secondary">停用</Badge>,
    },
    {
      key: "actions",
      header: "操作",
      headClassName: "w-64",
      cell: (probe) => (
        <div className="flex items-center gap-2">
          <Can permission={MONITOR_PERMISSIONS.PROBE_MANAGE}>
            <Button size="sm" variant="outline" onClick={() => setEditing(probe)}>
              编辑
            </Button>
            <Button
              size="sm"
              variant="outline"
              disabled={run.isPending}
              onClick={() => setRunTarget(probe)}
            >
              立即探测
            </Button>
          </Can>
          <Link className="text-xs hover:underline" to={`/monitor/applications/${probe.id}`}>
            记录
          </Link>
        </div>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-semibold tracking-tight">探测项</h1>
        <Can permission={MONITOR_PERMISSIONS.PROBE_MANAGE}>
          <Button size="sm" onClick={() => setCreating(true)}>
            新建探测项
          </Button>
        </Can>
      </div>

      {/* ⚠️ 「探测连不上」是**结果**（200 + success:false），用信息条而不是错误提示 */}
      {runResult ? (
        <Alert variant={runResult.success ? "default" : "destructive"}>
          <AlertDescription className="flex items-center justify-between gap-3">
            <span>
              {runResult.success
                ? `探测成功：${runResult.latencyMs ?? "—"} ms${
                    runResult.statusCode === null ? "" : ` · HTTP ${runResult.statusCode}`
                  }`
                : `探测失败：${runResult.failureReason ?? "未知原因"}`}
            </span>
            <Button size="sm" variant="ghost" onClick={() => setRunResult(null)}>
              知道了
            </Button>
          </AlertDescription>
        </Alert>
      ) : null}
      {runError ? (
        <Alert variant="destructive">
          <AlertDescription className="flex items-center justify-between gap-3">
            <span>{runError}</span>
            <Button size="sm" variant="ghost" onClick={() => setRunError(null)}>
              知道了
            </Button>
          </AlertDescription>
        </Alert>
      ) : null}

      <DataTable
        columns={columns}
        rows={probes.data?.records ?? []}
        rowKey={(probe) => probe.id}
        loading={probes.isLoading}
        error={probes.isError ? { message: describeMonitorError(probes.error) } : null}
        emptyText="暂无探测项"
        onRetry={() => void probes.refetch()}
        pagination={{
          page,
          pageSize: probes.data?.pageSize ?? MONITOR_PAGE_SIZE,
          total: probes.data?.total ?? 0,
          onPageChange: setPage,
        }}
      />

      <ProbeFormDialog
        open={creating || editing !== null}
        probe={editing}
        servers={serverList}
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

      {/* 保存的二次确认（⚠️ 后端缺 confirmed 返回 428，不是 400） */}
      <ConfirmDialog
        open={pendingSave !== null}
        onOpenChange={(open) => {
          if (!open) {
            save.reset();
            setPendingSave(null);
          }
        }}
        title="保存探测项？"
        description="探测会让平台向目标地址发起真实请求（HTTP / TCP 建连），可能被目标方视为扫描；内网地址会被 SSRF 防护拒绝。"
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

      {/* 立即探测的二次确认 */}
      <ConfirmDialog
        open={runTarget !== null}
        onOpenChange={(open) => {
          if (!open) {
            run.reset();
            setRunTarget(null);
          }
        }}
        title="立即探测？"
        description={
          runTarget
            ? `将从平台向 ${runTarget.target} 发起一次真实请求。结果会记入探测记录。`
            : undefined
        }
        confirmText="发起探测"
        submitting={run.isPending}
        error={run.error}
        onConfirm={() => {
          if (runTarget) {
            run.mutate(
              { id: runTarget.id, confirmed: true },
              {
                onSuccess: (result) => {
                  setRunTarget(null);
                  setRunResult(result);
                  setRunError(null);
                },
                onError: (error) => {
                  setRunTarget(null);
                  setRunResult(null);
                  setRunError(describeMonitorError(error));
                },
              },
            );
          }
        }}
      />
    </div>
  );
}

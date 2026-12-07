/**
 * 服务器详情页（`/servers/:serverId`）—— 本模块最复杂的页面。
 *
 * ## ⚠️ 四处必须写清的（`07-ui-pages.md` §2.2）
 *
 * | # | 约束 | 理由 |
 * |---|---|---|
 * | 1 | 指标为 `null` 时显示「—」，**不显示 `0%`** | 「采集不到」与「CPU 0%」是两件事 |
 * | 2 | 指纹变更时**顶部弹红色告警条** | 那是**安全事件**，不能只在一个小卡片里 |
 * | 3 | 「确认变更」要求用户**粘贴当前指纹** | 防「无脑点确认」 |
 * | 4 | 命令历史显示 `commandDigest`，**不显示全文** | 后端本来就不下发全文 |
 *
 * ## ⚠️ 第 3 条是本页唯一「需要用户输入才能确认」的交互
 *
 * 其他二次确认是「确认 / 取消」，这一个是「**粘贴指纹** + 确认」。
 * 这处差异是刻意的：它是本模块唯一一个「确认的是一个**安全判断**」的操作 ——
 * 用户确认的不是「我知道后果」，而是「**我核对过指纹**」。
 *
 * ## ⚠️ 指纹变更的告警**不在详情里读**
 *
 * 后端**不持久化**「有待确认的变更」这个状态（`04-api-contract.md` §2.3 已更正）：
 * 指纹变更时连接被**直接拒绝**，库里仍是旧指纹。
 * 因此「有变更」只能由**连接测试**的结果给出 ——
 * 本页在连接测试返回 `hostKeyChanged` 后显示告警条。
 */
import { useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";
import { DataState } from "@/components/data-state";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";

import { ServerCommandPanel } from "../components/ServerCommandPanel";
import { ServerCredentialDialog } from "../components/ServerCredentialDialog";
import { ServerCredentialSelect } from "../components/ServerCredentialSelect";
import { ServerDeleteDialog } from "../components/ServerDeleteDialog";
import { ServerEnvironmentBadge } from "../components/ServerEnvironmentBadge";
import { ServerFormDialog } from "../components/ServerFormDialog";
import { ServerMetricChart } from "../components/ServerMetricChart";
import { ServerStatusBadge } from "../components/ServerStatusBadge";
import { ServerTagSelect } from "../components/ServerTagSelect";
import {
  useAssignCredential,
  useConfirmHostKey,
  useReplaceServerTags,
  useRestartServer,
  useTestConnection,
} from "../hooks/use-server-mutations";
import { useServerDetail, useServerMetrics } from "../hooks/use-servers";
import { SERVER_PATHS } from "../lib/server-paths";
import {
  FAILURE_REASON_LABELS,
  formatDateTime,
  formatKb,
  formatMetric,
  formatUptime,
  parseDiskJson,
  parseNetJson,
  parseOsInfo,
} from "../lib/server-format";
import { SERVER_PERMISSIONS } from "../permissions";

/**
 * 服务器详情页。
 */
export function ServerDetailPage() {
  const params = useParams();
  const serverId = Number(params.serverId);
  const navigate = useNavigate();
  const { can } = usePermission();

  const { data, isPending, isError, error, refetch } = useServerDetail(serverId);
  const { data: samples = [] } = useServerMetrics(serverId, Number.isFinite(serverId));

  const testMutation = useTestConnection(serverId);
  const restartMutation = useRestartServer(serverId);
  const credentialMutation = useAssignCredential();
  const replaceTagsMutation = useReplaceServerTags(serverId);
  const confirmHostKeyMutation = useConfirmHostKey(serverId);

  const [editOpen, setEditOpen] = useState(false);
  const [credentialDialogOpen, setCredentialDialogOpen] = useState(false);
  const [restartOpen, setRestartOpen] = useState(false);
  const [deleteOpen, setDeleteOpen] = useState(false);
  const [hostKeyOpen, setHostKeyOpen] = useState(false);
  const [fingerprint, setFingerprint] = useState("");
  const [reason, setReason] = useState("");

  if (isPending || isError || !data) {
    return (
      <div className="p-6">
        <DataState
          loading={isPending}
          error={isError ? error : null}
          empty={false}
          emptyText=""
          onRetry={() => void refetch()}
        >
          <span />
        </DataState>
      </div>
    );
  }

  const metrics = data.latestMetrics;
  const disks = parseDiskJson(metrics?.diskJson ?? null);
  const networks = parseNetJson(metrics?.netJson ?? null);
  const osInfo = parseOsInfo(data.osInfo);
  const testResult = testMutation.data;

  return (
    <div className="flex flex-col gap-4">
      <header className="flex flex-wrap items-start justify-between gap-3">
        <div className="space-y-1">
          <div className="flex items-center gap-2">
            <h1 className="text-xl font-semibold tracking-tight">{data.name}</h1>
            <ServerEnvironmentBadge environment={data.environment} />
            <ServerStatusBadge status={data.onlineStatus} />
          </div>
          <p className="font-mono text-sm text-muted-foreground">
            {data.sshUser}@{data.host}:{data.port}
          </p>
          {data.hostKeyFingerprint ? (
            <p className="text-xs text-muted-foreground">
              主机密钥指纹：<code className="font-mono">{data.hostKeyFingerprint}</code>
            </p>
          ) : (
            <p className="text-xs text-muted-foreground">尚未记录主机密钥</p>
          )}
        </div>
        <div className="flex flex-wrap gap-2">
          <Can permission={SERVER_PERMISSIONS.UPDATE}>
            <Button variant="outline" onClick={() => setEditOpen(true)}>
              编辑
            </Button>
          </Can>
          <Can permission={SERVER_PERMISSIONS.TEST}>
            <Button
              variant="outline"
              disabled={testMutation.isPending}
              onClick={() => testMutation.mutate()}
            >
              连接测试
            </Button>
          </Can>
          <Can permission={SERVER_PERMISSIONS.TERMINAL}>
            <Button variant="outline" asChild>
              <Link to={SERVER_PATHS.terminal(serverId)}>打开终端</Link>
            </Button>
          </Can>
          <Can permission={SERVER_PERMISSIONS.FILE_READ}>
            <Button variant="outline" asChild>
              <Link to={SERVER_PATHS.files(serverId)}>文件管理</Link>
            </Button>
          </Can>
          <Can permission={SERVER_PERMISSIONS.RESTART}>
            <Button
              variant="destructive"
              disabled={restartMutation.isPending}
              onClick={() => setRestartOpen(true)}
            >
              重启
            </Button>
          </Can>
          <Can permission={SERVER_PERMISSIONS.DELETE}>
            <Button variant="destructive" onClick={() => setDeleteOpen(true)}>
              删除
            </Button>
          </Can>
        </div>
      </header>

      {/* ⚠️ 指纹变更 = **安全事件**，用整条红色告警而不是小卡片 */}
      {testResult?.hostKeyChanged ? (
        <Alert variant="destructive">
          <AlertTitle>⚠️ 服务器主机密钥已变更，连接被拒绝</AlertTitle>
          <AlertDescription className="space-y-2">
            <p>
              这不是「连不上」—— 是<strong>对方出示的密钥与已记录的不一致</strong>。
              可能是重装了系统，也可能是<strong>中间人攻击</strong>。 请先用{" "}
              <code className="font-mono">ssh-keyscan</code> 从别的渠道核对指纹，
              确认无误后再点「确认变更」。
            </p>
            <Can permission={SERVER_PERMISSIONS.HOSTKEY_CONFIRM}>
              <Button size="sm" variant="destructive" onClick={() => setHostKeyOpen(true)}>
                确认变更
              </Button>
            </Can>
          </AlertDescription>
        </Alert>
      ) : null}

      {testMutation.error ? (
        <Alert variant="destructive">
          <AlertDescription>
            连接测试失败：
            {testMutation.error instanceof Error ? testMutation.error.message : "请求失败"}
          </AlertDescription>
        </Alert>
      ) : null}

      {testResult ? (
        <Alert variant={testResult.success ? "default" : "destructive"}>
          <AlertDescription>
            {testResult.success
              ? `连接成功（耗时 ${testResult.elapsedMs} ms）${
                  testResult.firstSeen ? "，已记录主机密钥" : ""
                }`
              : `连接失败：${
                  testResult.reason ? FAILURE_REASON_LABELS[testResult.reason] : "未知原因"
                }${testResult.elapsedMs > 0 ? `（耗时 ${testResult.elapsedMs} ms）` : ""}`}
          </AlertDescription>
        </Alert>
      ) : null}

      {/* 区块 1.5：资产元数据 */}
      <section className="space-y-2 rounded-lg border p-4">
        <h2 className="text-sm font-medium">资产信息</h2>
        <dl className="grid grid-cols-2 gap-3 text-sm md:grid-cols-4">
          <div>
            <dt className="text-xs text-muted-foreground">内网 IP</dt>
            <dd className="font-mono">{data.privateIp ?? "—"}</dd>
          </div>
          <div>
            <dt className="text-xs text-muted-foreground">云厂商 / 机房</dt>
            <dd>{data.cloudProvider ?? "—"}</dd>
          </div>
          <div>
            <dt className="text-xs text-muted-foreground">地域 / 可用区</dt>
            <dd>{data.region ?? "—"}</dd>
          </div>
          <div>
            <dt className="text-xs text-muted-foreground">资产负责人</dt>
            <dd>{data.ownerName ?? "—"}</dd>
          </div>
        </dl>
      </section>

      {/* 区块 2：指标 */}
      <section className="space-y-3 rounded-lg border p-4">
        <h2 className="text-sm font-medium">指标（最近 24 小时）</h2>
        <div className="grid grid-cols-2 gap-3 text-sm md:grid-cols-4">
          {/* ⚠️ null 渲染成「—」，不是 0% */}
          <MetricCell label="CPU" value={formatMetric(metrics?.cpuUsagePct ?? null, "%")} />
          <MetricCell
            label="内存"
            value={
              metrics?.memTotalKb === null || metrics?.memTotalKb === undefined
                ? "—"
                : `${formatKb((metrics.memTotalKb ?? 0) - (metrics.memAvailableKb ?? 0))} / ${formatKb(metrics.memTotalKb)}`
            }
          />
          <MetricCell label="1 分钟负载" value={formatMetric(metrics?.load1 ?? null, "", 2)} />
          <MetricCell label="运行时长" value={formatUptime(metrics?.uptimeSeconds ?? null)} />
        </div>
        <ServerMetricChart samples={samples} />
      </section>

      {/* 区块 4：端口 */}
      <section className="space-y-3 rounded-lg border p-4">
        <h2 className="text-sm font-medium">监听端口</h2>
        {data.ports.length === 0 ? (
          <p className="text-sm text-muted-foreground">暂无监听端口</p>
        ) : (
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>端口</TableHead>
                <TableHead>协议</TableHead>
                <TableHead>绑定地址</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {data.ports.map((port) => (
                <TableRow key={`${port.port}-${port.protocol}-${port.bindAddress ?? ""}`}>
                  <TableCell className="font-mono">{port.port}</TableCell>
                  <TableCell>{port.protocol}</TableCell>
                  <TableCell className="font-mono text-xs">{port.bindAddress ?? "—"}</TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        )}
      </section>

      {/* 区块 3：主机密钥 */}
      <section className="space-y-2 rounded-lg border p-4">
        <h2 className="text-sm font-medium">主机密钥</h2>
        {data.hostKey ? (
          <dl className="grid grid-cols-2 gap-2 text-sm">
            <dt className="text-muted-foreground">算法</dt>
            <dd className="font-mono">{data.hostKey.algorithm}</dd>
            <dt className="text-muted-foreground">指纹</dt>
            <dd className="font-mono break-all">SHA256:{data.hostKey.sha256}</dd>
            <dt className="text-muted-foreground">首次见到</dt>
            <dd>{formatDateTime(data.hostKey.firstSeenAt)}</dd>
          </dl>
        ) : (
          <p className="text-sm text-muted-foreground">尚未记录</p>
        )}
      </section>

      {/* 区块 5：OS */}
      <section className="space-y-2 rounded-lg border p-4">
        <h2 className="text-sm font-medium">系统信息</h2>
        {osInfo ? (
          <dl className="grid grid-cols-2 gap-2 text-sm">
            {Object.entries(osInfo).map(([key, value]) => (
              <div key={key} className="contents">
                <dt className="text-muted-foreground">{key}</dt>
                <dd className="break-all">{value}</dd>
              </div>
            ))}
          </dl>
        ) : (
          <p className="text-sm text-muted-foreground">还没有采集到系统信息</p>
        )}
        {disks.length > 0 ? (
          <div className="space-y-1">
            <p className="text-xs font-medium text-muted-foreground">磁盘</p>
            {disks.map((disk) => (
              <p key={disk.mount} className="text-sm">
                <code className="font-mono">{disk.mount}</code>：{formatKb(disk.usedKb)} /{" "}
                {formatKb(disk.totalKb)}
              </p>
            ))}
          </div>
        ) : null}
        {networks.length > 0 ? (
          <div className="space-y-1">
            <p className="text-xs font-medium text-muted-foreground">网卡（累计）</p>
            {networks.map((network) => (
              <p key={network.iface} className="text-sm">
                <code className="font-mono">{network.iface}</code>：↓
                {formatKb(network.rxBytes === null ? null : network.rxBytes / 1024)} ↑
                {formatKb(network.txBytes === null ? null : network.txBytes / 1024)}
              </p>
            ))}
          </div>
        ) : null}
      </section>

      {/* 区块 6 / 7：标签与凭据 */}
      <section className="grid gap-4 rounded-lg border p-4 md:grid-cols-2">
        <div className="space-y-2">
          <h2 className="text-sm font-medium">标签</h2>
          <ServerTagSelect
            value={data.tagIds}
            disabled={replaceTagsMutation.isPending}
            readOnly={!can(SERVER_PERMISSIONS.TAG_REPLACE)}
            onChange={(tagIds) => replaceTagsMutation.mutate(tagIds)}
          />
          {replaceTagsMutation.error ? (
            <p className="text-xs text-destructive" role="alert">
              更新标签失败：
              {replaceTagsMutation.error instanceof Error
                ? replaceTagsMutation.error.message
                : "未知错误"}
            </p>
          ) : null}
        </div>
        <div className="space-y-2">
          <h2 className="text-sm font-medium">凭据</h2>
          <p className="text-sm text-muted-foreground">当前：{data.credentialName ?? "未绑定"}</p>
          <Can permission={SERVER_PERMISSIONS.CREDENTIAL_ASSIGN}>
            <div className="flex flex-wrap items-end gap-2">
              <ServerCredentialSelect
                value={data.credentialId}
                onChange={(credentialId) =>
                  credentialMutation.mutate({
                    serverId,
                    credentialId,
                    version: data.version,
                  })
                }
              />
              {can(SERVER_PERMISSIONS.CREDENTIAL_VIEW) ||
              can(SERVER_PERMISSIONS.CREDENTIAL_CREATE) ? (
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  onClick={() => setCredentialDialogOpen(true)}
                >
                  管理 / 新建凭据
                </Button>
              ) : null}
            </div>
            {credentialMutation.error ? (
              <p className="text-xs text-destructive" role="alert">
                更换凭据失败：
                {credentialMutation.error instanceof Error
                  ? credentialMutation.error.message
                  : "未知错误"}
              </p>
            ) : null}
          </Can>
        </div>
      </section>

      {/* 区块 8：命令 */}
      <Can permission={SERVER_PERMISSIONS.VIEW}>
        <ServerCommandPanel serverId={serverId} />
      </Can>

      <ServerFormDialog open={editOpen} onOpenChange={setEditOpen} existing={data} />

      <ServerCredentialDialog
        open={credentialDialogOpen}
        onOpenChange={setCredentialDialogOpen}
        canCreate={can(SERVER_PERMISSIONS.CREDENTIAL_CREATE)}
        canRotate={can(SERVER_PERMISSIONS.CREDENTIAL_ROTATE)}
        canRetire={can(SERVER_PERMISSIONS.CREDENTIAL_RETIRE)}
      />

      <ConfirmDialog
        open={restartOpen}
        onOpenChange={(open) => {
          if (!open) {
            restartMutation.reset();
            setRestartOpen(false);
          }
        }}
        title="重启服务器"
        description={`将通过 SSH 向服务器「${data.name}」（${data.host}）下发重启指令，运行中的服务会中断。`}
        destructive
        confirmText="确认重启"
        submitting={restartMutation.isPending}
        error={restartMutation.error}
        onConfirm={() => {
          restartMutation.mutate(true, {
            onSuccess: () => setRestartOpen(false),
          });
        }}
      />

      <ServerDeleteDialog
        open={deleteOpen}
        onOpenChange={setDeleteOpen}
        server={data}
        onDeleted={() => navigate(SERVER_PATHS.list)}
      />

      {/* ⚠️ 本页唯一「需要用户输入」的确认 —— 确认的是一个**安全判断** */}
      <Dialog
        open={hostKeyOpen}
        onOpenChange={(open) => {
          if (!open) {
            confirmHostKeyMutation.reset();
          }
          setHostKeyOpen(open);
        }}
      >
        <DialogContent>
          <DialogHeader>
            <DialogTitle>确认主机密钥变更</DialogTitle>
            <DialogDescription>
              请先用 <code className="font-mono">ssh-keyscan</code> 从别的渠道取得指纹， 确认无误后
              <strong>粘贴</strong>到下面。服务端会校验它与当前观察到的一致 ——
              这样「无脑点确认」就过不去。
            </DialogDescription>
          </DialogHeader>
          <div className="space-y-3">
            <div className="space-y-2">
              <Label htmlFor="host-key-fingerprint">指纹（可带 SHA256: 前缀）</Label>
              <Input
                id="host-key-fingerprint"
                className="font-mono"
                value={fingerprint}
                onChange={(event) => setFingerprint(event.target.value)}
              />
            </div>
            <div className="space-y-2">
              <Label htmlFor="host-key-reason">变更原因（进审计）</Label>
              <Input
                id="host-key-reason"
                value={reason}
                onChange={(event) => setReason(event.target.value)}
              />
            </div>
            {confirmHostKeyMutation.error ? (
              <p className="text-sm text-destructive" role="alert">
                {confirmHostKeyMutation.error instanceof Error
                  ? confirmHostKeyMutation.error.message
                  : "确认失败"}
              </p>
            ) : null}
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => setHostKeyOpen(false)}>
              取消
            </Button>
            <Button
              variant="destructive"
              disabled={
                fingerprint.trim() === "" ||
                reason.trim() === "" ||
                confirmHostKeyMutation.isPending
              }
              onClick={() =>
                confirmHostKeyMutation.mutate(
                  { fingerprint, reason },
                  { onSuccess: () => setHostKeyOpen(false) },
                )
              }
            >
              确认变更
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>
    </div>
  );
}

/**
 * 一个指标格。
 *
 * @param props.label 标签
 * @param props.value 值（**已格式化，`null` 应为「—」**）
 */
function MetricCell({ label, value }: { label: string; value: string }) {
  return (
    <div className="rounded border p-2">
      <p className="text-xs text-muted-foreground">{label}</p>
      <p className="font-mono">{value}</p>
    </div>
  );
}

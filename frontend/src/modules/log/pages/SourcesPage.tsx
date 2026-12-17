/**
 * 日志源页（`/logs/sources`）—— `07-ui-pages.md` §四。
 *
 * ## ⚠️ 列表列的三条硬要求
 *
 * 1. **游标摘要三联**（从未成功 / 连续失败 N 次 / 最近成功）—— 否则
 *    「源还在、但采不动了」**看不见**（本页存在的意义之一）；
 * 2. **服务器名**（服务端批量补齐的 `serverName`）；
 * 3. **没有「删除」按钮**（源只停用不删除 —— 删了配置，过去的日志就失去「它是什么」）。
 *
 * ## ⚠️ 「立即采集」的结果是信息条不是错误
 *
 * 恒 200；失败是 `success:false + failureKind`，每种配「然后我做什么」。
 * ⚠️ 采集后**必须刷新列表**（游标摘要会变）—— `useCollectLogSource` 已内建失效。
 */
import { Play, Plus } from "lucide-react";
import { useMemo, useState } from "react";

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
import { useErrorToast } from "@/lib/use-error-toast";

import { useServers } from "@/modules/server/hooks/use-servers";

import {
  LOG_PAGE_SIZE,
  useCollectLogSource,
  useCreateLogSource,
  useLogSources,
  useUpdateLogSource,
} from "../hooks/use-log";
import {
  describeCollectResult,
  describeCursor,
  formatIntervalSeconds,
  formatSourceKind,
} from "../lib/log-display";
import { describeLogError } from "../lib/log-error-messages";
import { LOG_PERMISSIONS } from "../permissions";
import type { CollectResult, LogSource, SaveLogSourcePayload, SourceKind } from "../types";

/** 表单态（新建 / 编辑共用）。 */
interface SourceForm {
  name: string;
  serverId: number | null;
  kind: SourceKind;
  unitName: string;
  logPath: string;
  containerName: string;
  intervalSeconds: number;
  multilinePattern: string;
  enabled: boolean;
}

/** 空表单。 */
function emptyForm(): SourceForm {
  return {
    name: "",
    serverId: null,
    kind: "FILE",
    unitName: "",
    logPath: "",
    containerName: "",
    intervalSeconds: 60,
    multilinePattern: "",
    enabled: true,
  };
}

/** 由既有源生成表单。 */
function formOf(source: LogSource): SourceForm {
  return {
    name: source.name,
    serverId: source.serverId,
    kind: source.kind,
    unitName: source.unitName ?? "",
    logPath: source.logPath ?? "",
    containerName: source.containerName ?? "",
    intervalSeconds: source.intervalSeconds,
    multilinePattern: source.multilinePattern ?? "",
    enabled: source.enabled,
  };
}

export function SourcesPage() {
  const [page, setPage] = useState(1);
  const sources = useLogSources(null, page);
  const createSource = useCreateLogSource();
  const updateSource = useUpdateLogSource();
  const collectSource = useCollectLogSource();

  const [editing, setEditing] = useState<LogSource | null>(null);
  const [dialogOpen, setDialogOpen] = useState(false);
  const [form, setForm] = useState<SourceForm>(emptyForm());
  const [confirming, setConfirming] = useState(false);
  const [collectResult, setCollectResult] = useState<{
    source: LogSource;
    result: CollectResult;
  } | null>(null);

  /**
   * 服务器下拉（创建 / 编辑源用）—— ⚠️⚠️ **取 M10 的服务器清单，不是「有源的服务器」**。
   *
   * ## 为什么（2026-10-13 e2e 抓到的「鸡生蛋」）
   *
   * 本页最初复用了「从 `GET /log/sources` 派生服务器」的口径（那是**检索页**的正确口径：
   * 没有源就没有日志可查）—— 但在**创建源**的场景里，全新租户没有任何源 →
   * 下拉为空 → **第一个源永远建不出来**。
   * → 创建表单要的是「本租户有<u>哪些</u>服务器」（M10 的事实）。
   *
   * ## ⚠️ 权限前提（如实登记）
   *
   * 它需要 `server:view`（M10 的读权限）。只有 `log:source:manage` 而没有 `server:view` 的
   * 自定义角色会**加载失败** —— 下拉置空 + 明确提示（不是静默空下拉）。
   * ⚠️ 跨模块 import `@/modules/server` 是**平台的既有做法**（TD-11 未定约定前的现状），
   * 与「后端只能走 api」不同 —— 前端跨模块 import **无守卫**（`ROADMAP` TD-11 登记在案）。
   */
  const serverList = useServers({ pageNumber: 1, pageSize: 100 });
  const servers = useMemo(
    () =>
      (serverList.data?.records ?? []).map((server) => ({
        id: server.id,
        name: server.onlineStatus === "ONLINE" ? server.name : `${server.name}（离线）`,
      })),
    [serverList.data],
  );

  const records = sources.data?.records ?? [];
  const total = sources.data?.total ?? 0;

  // 立即采集的**请求失败**走 toast；采集结果（含 success:false）仍是信息条
  useErrorToast(
    collectSource.error,
    collectSource.error
      ? `立即采集失败：${collectSource.error instanceof Error ? collectSource.error.message : "请求失败"}`
      : undefined,
  );

  /** 提交前的请求体（⚠️ 按 kind 恰好填一个）。 */
  function payloadOf(formValue: SourceForm, confirmed: boolean): SaveLogSourcePayload {
    const trimmedPattern = formValue.multilinePattern.trim();
    return {
      serverId: formValue.serverId ?? undefined,
      name: formValue.name,
      kind: formValue.kind,
      unitName: formValue.kind === "SYSTEMD" ? formValue.unitName : null,
      logPath: formValue.kind === "FILE" ? formValue.logPath : null,
      containerName: formValue.kind === "DOCKER" ? formValue.containerName : null,
      intervalSeconds: formValue.intervalSeconds,
      ...(trimmedPattern !== "" ? { multilinePattern: trimmedPattern } : {}),
      ...(trimmedPattern === "" && editing?.multilinePattern != null
        ? { clearMultilinePattern: true }
        : {}),
      enabled: formValue.enabled,
      confirmed,
    };
  }

  async function submit() {
    try {
      if (editing) {
        await updateSource.mutateAsync({
          id: editing.id,
          payload: { ...payloadOf(form, true), version: editing.version },
        });
      } else {
        await createSource.mutateAsync(payloadOf(form, true));
      }
      setConfirming(false);
      setDialogOpen(false);
    } catch {
      // 错误已写入 mutation.error，由 ConfirmDialog 展示
    }
  }

  const columns: DataTableColumn<LogSource>[] = [
    {
      key: "name",
      header: "名称",
      cell: (source) => (
        <div>
          <div className="font-medium">{source.name}</div>
          <div className="text-muted-foreground text-xs">
            {formatSourceKind(source.kind)} · 服务器 {source.serverName ?? `#${source.serverId}`}
          </div>
        </div>
      ),
    },
    {
      key: "target",
      header: "配置",
      cell: (source) => (
        <div className="space-y-0.5">
          <code className="text-xs">
            {source.unitName ?? source.logPath ?? source.containerName ?? "—"}
          </code>
          {source.multilinePattern ? (
            <div className="text-muted-foreground font-mono text-[11px]" title="多行合并首行正则">
              多行：{source.multilinePattern}
            </div>
          ) : null}
        </div>
      ),
    },
    {
      key: "interval",
      header: "间隔",
      cell: (source) => formatIntervalSeconds(source.intervalSeconds),
    },
    {
      key: "enabled",
      header: "状态",
      cell: (source) =>
        source.enabled ? <Badge>启用</Badge> : <Badge variant="secondary">已停用</Badge>,
    },
    {
      key: "cursor",
      header: "游标摘要",
      cell: (source) => {
        const cursor = describeCursor(source.cursor);
        return (
          <span
            className={
              cursor.kind === "ok"
                ? "text-xs text-emerald-600"
                : cursor.kind === "failing"
                  ? "text-destructive text-xs"
                  : "text-muted-foreground text-xs"
            }
          >
            {cursor.text}
          </span>
        );
      },
    },
    {
      key: "actions",
      header: "操作",
      cell: (source) => (
        <div className="flex gap-2">
          <Can permission={LOG_PERMISSIONS.SOURCE_MANAGE}>
            <Button
              size="sm"
              variant="outline"
              onClick={() => {
                setEditing(source);
                setForm(formOf(source));
                setDialogOpen(true);
              }}
            >
              编辑
            </Button>
            <Button
              size="sm"
              variant="outline"
              disabled={collectSource.isPending}
              onClick={() => {
                void collectSource
                  .mutateAsync(source.id)
                  .then((result) => setCollectResult({ source, result }))
                  .catch(() => {
                    // 错误由 collectSource.error 展示
                  });
              }}
            >
              <Play className="mr-1 size-3.5" />
              立即采集
            </Button>
          </Can>
        </div>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-semibold tracking-tight">日志源</h1>
        <Can permission={LOG_PERMISSIONS.SOURCE_MANAGE}>
          <Button
            size="sm"
            onClick={() => {
              setEditing(null);
              setForm(emptyForm());
              setDialogOpen(true);
            }}
          >
            <Plus className="mr-1 size-3.5" />
            新建源
          </Button>
        </Can>
      </div>

      {/* 立即采集的结果（信息条 —— 失败也是「结果」不是错误） */}
      {collectResult ? (
        <Alert variant={collectResult.result.success ? "default" : "destructive"}>
          <AlertDescription className="flex items-start justify-between gap-3">
            <span>
              「{collectResult.source.name}」：{describeCollectResult(collectResult.result)}
            </span>
            <button
              type="button"
              className="text-muted-foreground text-xs underline"
              onClick={() => setCollectResult(null)}
            >
              关闭
            </button>
          </AlertDescription>
        </Alert>
      ) : null}

      <DataTable
        columns={columns}
        rows={records}
        rowKey={(source) => source.id}
        loading={sources.isLoading}
        error={sources.isError ? { message: describeLogError(sources.error) } : null}
        emptyText="暂无日志源"
        onRetry={() => void sources.refetch()}
        pagination={{ page, pageSize: LOG_PAGE_SIZE, total, onPageChange: setPage }}
      />

      {/* 新建 / 编辑（⚠️ 用原生 Dialog —— 与 M12 的 ProbesPage 同一手法） */}
      <Dialog open={dialogOpen} onOpenChange={setDialogOpen}>
        <DialogContent className="max-w-lg">
          <DialogHeader>
            <DialogTitle>{editing ? `编辑源：${editing.name}` : "新建日志源"}</DialogTitle>
            <DialogDescription>
              ⚠️ 这一步决定平台去目标机读什么（高危操作，保存前会再确认一次）。
            </DialogDescription>
          </DialogHeader>

          <div className="grid gap-3">
            <div className="space-y-1">
              <Label htmlFor="source-name">名称（同一服务器内唯一）</Label>
              <Input
                id="source-name"
                value={form.name}
                onChange={(event) => setForm({ ...form, name: event.target.value })}
              />
            </div>
            <div className="space-y-1">
              <Label htmlFor="source-server">服务器</Label>
              <Select
                value={form.serverId === null ? "" : String(form.serverId)}
                disabled={editing !== null}
                onValueChange={(value) => setForm({ ...form, serverId: Number(value) })}
              >
                <SelectTrigger id="source-server">
                  <SelectValue placeholder="选择服务器" />
                </SelectTrigger>
                <SelectContent>
                  {servers.map((server) => (
                    <SelectItem key={server.id} value={String(server.id)}>
                      {server.name}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
              {!editing && serverList.isError ? (
                <p className="text-destructive text-xs">
                  无法加载服务器清单（需要「服务器」查看权限）—— 请联系管理员授予后重试。
                </p>
              ) : null}
            </div>
            <div className="space-y-1">
              <Label htmlFor="source-kind">类型</Label>
              {/* ⚠️ 编辑时禁用（而不是不渲染）：用户看得见「它现在是什么」，但改不了。
                  后端也会显式拒绝（400 LOG_SOURCE_KIND_IMMUTABLE）—— 前端只是提前告知。 */}
              <Select
                value={form.kind}
                disabled={editing !== null}
                onValueChange={(value) => setForm({ ...form, kind: value as SourceKind })}
              >
                <SelectTrigger id="source-kind">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="SYSTEMD">系统单元（journalctl）</SelectItem>
                  <SelectItem value="FILE">日志文件（绝对路径）</SelectItem>
                  <SelectItem value="DOCKER">容器日志（容器名）</SelectItem>
                </SelectContent>
              </Select>
            </div>
            {/* ⚠️ 按 kind 只显示那一个配置字段（不显示另两个 —— 避免「三个都填了」的请求被后端拒） */}
            {form.kind === "SYSTEMD" ? (
              <div className="space-y-1">
                <Label htmlFor="source-unit">系统单元名</Label>
                <Input
                  id="source-unit"
                  placeholder="nginx.service"
                  value={form.unitName}
                  onChange={(event) => setForm({ ...form, unitName: event.target.value })}
                />
              </div>
            ) : null}
            {form.kind === "FILE" ? (
              <div className="space-y-1">
                <Label htmlFor="source-path">日志文件绝对路径</Label>
                <Input
                  id="source-path"
                  placeholder="/var/log/nginx/access.log"
                  value={form.logPath}
                  onChange={(event) => setForm({ ...form, logPath: event.target.value })}
                />
              </div>
            ) : null}
            {form.kind === "DOCKER" ? (
              <div className="space-y-1">
                <Label htmlFor="source-container">容器名</Label>
                <Input
                  id="source-container"
                  placeholder="web"
                  value={form.containerName}
                  onChange={(event) => setForm({ ...form, containerName: event.target.value })}
                />
              </div>
            ) : null}
            <div className="space-y-1">
              <Label htmlFor="source-interval">采集间隔（秒，30–3600）</Label>
              <Input
                id="source-interval"
                type="number"
                min={30}
                max={3600}
                value={form.intervalSeconds}
                onChange={(event) =>
                  setForm({ ...form, intervalSeconds: Number(event.target.value) })
                }
              />
            </div>
            <div className="space-y-1">
              <Label htmlFor="source-multiline">多行合并正则（可选）</Label>
              <Input
                id="source-multiline"
                placeholder="例如 ^\d{4}-\d{2}-\d{2}"
                value={form.multilinePattern}
                onChange={(event) => setForm({ ...form, multilinePattern: event.target.value })}
              />
            </div>
            {editing ? (
              <label className="flex items-center gap-2 text-sm">
                <input
                  type="checkbox"
                  checked={form.enabled}
                  onChange={(event) => setForm({ ...form, enabled: event.target.checked })}
                />
                启用采集（停用只影响采集，不影响查询历史日志）
              </label>
            ) : null}
          </div>

          <DialogFooter>
            <Button variant="outline" onClick={() => setDialogOpen(false)}>
              取消
            </Button>
            <Button onClick={() => setConfirming(true)}>{editing ? "保存" : "创建"}</Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      {/* 高危二次确认 */}
      <ConfirmDialog
        open={confirming}
        onOpenChange={setConfirming}
        title={editing ? "确认修改日志源？" : "确认创建日志源？"}
        description="这决定平台去目标机读什么 —— 请确认路径 / 单元 / 容器名是你想要的那个。"
        confirmText={editing ? "确认保存" : "确认创建"}
        submitting={createSource.isPending || updateSource.isPending}
        error={createSource.error ?? updateSource.error}
        onConfirm={() => void submit()}
      />
    </div>
  );
}

/**
 * 数据库连接页（`/database`）—— `07-ui-pages.md` §三。
 *
 * ## ⚠️ 列表列的四条硬要求
 *
 * 1. **凭据只显示账号名**（`credential.username`）—— ⚠️ **无任何「查看凭据」入口**
 *    （形状即防线：接口里没有，界面里也不该有）；
 * 2. `host:port/databaseName` 一体显示（库名为空显示「默认库」）；
 * 3. `serverName` 为 null 显示「—」（M10 不可用时的降级）；
 * 4. 停用中的连接**整行弱化**但**测试连接仍可用**（`02` §3.4 的刻意例外）。
 *
 * ## ⚠️ 三个高危动作各有确认（`07` §3.4）
 *
 * 新建 / 修改 / 删除 / 启停都走 `manage` 权限 + 二次确认（428 机制的前端面）；
 * **删除的确认文案**必须写明「历史中的查询记录会保留（连接名以快照保存）」。
 */
import { useQuery } from "@tanstack/react-query";
import { Pencil, Plus, Power, Trash2, Zap } from "lucide-react";
import { useState } from "react";
import { Link } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataState } from "@/components/data-state";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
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
import { useAuthStore } from "@/modules/iam/auth/auth-store";
import { projectApi } from "@/modules/project/api";
import { useServers } from "@/modules/server/hooks/use-servers";

import {
  DATABASE_PAGE_SIZE,
  useCreateConnection,
  useDatabaseConnections,
  useDeleteConnection,
  useTestConnection,
  useUpdateConnection,
} from "../hooks/use-database";
import {
  defaultPortOf,
  describeAccountReadOnly,
  describeConnectionStatus,
  describeTestConclusion,
  formatDatabaseKind,
} from "../lib/database-display";
import { DATABASE_PERMISSIONS } from "../permissions";
import type {
  DatabaseConnectionView,
  DatabaseKind,
  SaveConnectionPayload,
  TestConnectionResult,
} from "../types";

/** 表单状态（编辑时凭据留空 = 不修改）。 */
interface ConnectionForm {
  name: string;
  kind: DatabaseKind;
  host: string;
  port: string;
  databaseName: string;
  requireSsl: boolean;
  serverId: number | null;
  projectId: number | null;
  username: string;
  password: string;
}

const EMPTY_FORM: ConnectionForm = {
  name: "",
  kind: "POSTGRESQL",
  host: "",
  port: String(defaultPortOf("POSTGRESQL")),
  databaseName: "",
  requireSsl: false,
  serverId: null,
  projectId: null,
  username: "",
  password: "",
};

export function ConnectionsPage() {
  const { can } = usePermission();
  const canViewProjects = can("project:view");
  const tenantId = useAuthStore((state) => state.tenantId);
  const hasBusinessTenant = tenantId != null && tenantId > 0;
  const [page, setPage] = useState(1);
  const connections = useDatabaseConnections(page);
  const createConnection = useCreateConnection();
  const updateConnection = useUpdateConnection();
  const deleteConnection = useDeleteConnection();
  const testConnection = useTestConnection();
  const [dialogOpen, setDialogOpen] = useState(false);
  const [editing, setEditing] = useState<DatabaseConnectionView | null>(null);
  const [form, setForm] = useState<ConnectionForm>(EMPTY_FORM);
  const [confirming, setConfirming] = useState(false);
  const [deleting, setDeleting] = useState<DatabaseConnectionView | null>(null);
  const [toggling, setToggling] = useState<DatabaseConnectionView | null>(null);
  const [testResult, setTestResult] = useState<{
    id: number;
    result: TestConnectionResult;
  } | null>(null);

  // ⚠️ 服务器下拉取「世界的事实」（M13 的「鸡生蛋」教训）：直接调 M10 的既有设施，
  //    不从本模块的连接列表派生（全新租户没有连接 → 派生会把第一个连接卡死）。
  const serverList = useServers({ pageNumber: 1, pageSize: 100 }, hasBusinessTenant);
  const servers = serverList.data?.records ?? [];
  const projectList = useQuery({
    queryKey: ["database", "projects"],
    queryFn: async () => (await projectApi.list({ status: "ACTIVE", page: 1, pageSize: 100 })).data,
    enabled: hasBusinessTenant && canViewProjects,
  });
  const projects = projectList.data?.records ?? [];
  const projectNameById = new Map(projects.map((p) => [p.id, p.name]));

  const records = connections.data?.records ?? [];
  const total = connections.data?.total ?? 0;

  /** 新建与编辑态凭据「成对」规则（前端先拦 — 后端 400 兜底）。 */
  const credentialPairInvalid = (form.username.trim() === "") !== (form.password === "");
  const formIncomplete =
    form.name.trim() === "" || form.host.trim() === "" || form.port.trim() === "";
  const submitDisabled =
    formIncomplete ||
    credentialPairInvalid ||
    (!editing && (form.username.trim() === "" || form.password === ""));

  function openCreate() {
    if (!hasBusinessTenant) return;
    createConnection.reset();
    updateConnection.reset();
    setEditing(null);
    setForm(EMPTY_FORM);
    setDialogOpen(true);
  }

  function openEdit(connection: DatabaseConnectionView) {
    createConnection.reset();
    updateConnection.reset();
    setEditing(connection);
    setForm({
      name: connection.name,
      kind: connection.kind,
      host: connection.host,
      port: String(connection.port),
      databaseName: connection.databaseName ?? "",
      requireSsl:
        connection.kind === "POSTGRESQL"
          ? connection.params["sslmode"] === "require" ||
            connection.params["sslmode"] === "verify-ca" ||
            connection.params["sslmode"] === "verify-full"
          : connection.params["useSsl"] === "true",
      serverId: connection.serverId,
      projectId: connection.projectId ?? null,
      username: "",
      password: "",
    });
    setDialogOpen(true);
  }

  /** 表单 → 请求体（编辑时保留原有非 SSL 参数，不静默抹掉 connectTimeout 等配置）。 */
  function paramsOf(
    value: ConnectionForm,
    existingParams?: Record<string, string>,
  ): Record<string, string> {
    const merged: Record<string, string> = existingParams ? { ...existingParams } : {};
    if (value.kind === "POSTGRESQL") {
      if (value.requireSsl) {
        if (
          !merged["sslmode"] ||
          merged["sslmode"] === "disable" ||
          merged["sslmode"] === "prefer"
        ) {
          merged["sslmode"] = "require";
        }
      } else {
        delete merged["sslmode"];
      }
      return merged;
    }
    if (value.requireSsl) {
      merged["useSsl"] = "true";
    } else {
      delete merged["useSsl"];
    }
    return merged;
  }

  async function submit() {
    const trimmedUser = form.username.trim();
    const base = {
      name: form.name.trim(),
      host: form.host.trim(),
      port: Number(form.port),
      databaseName: form.databaseName.trim() === "" ? null : form.databaseName.trim(),
      params: paramsOf(form, editing?.params),
      serverId: form.serverId,
      projectId: form.projectId,
    };
    try {
      if (editing) {
        // 编辑：凭据成对给才带上（空 = 不轮换）；清空库名用显式标志
        const clearDatabase = editing.databaseName !== null && base.databaseName === null;
        await updateConnection.mutateAsync({
          id: editing.id,
          payload: {
            name: base.name,
            host: base.host,
            port: base.port,
            clearDatabaseName: clearDatabase,
            databaseName: clearDatabase ? undefined : (base.databaseName ?? undefined),
            params: base.params,
            serverId: base.serverId ?? undefined,
            clearServer: base.serverId === null,
            projectId: base.projectId ?? undefined,
            clearProject: base.projectId === null && editing.projectId != null,
            ...(trimmedUser !== "" ? { username: trimmedUser, password: form.password } : {}),
            version: editing.version,
            confirmed: true,
          },
        });
      } else {
        const payload: SaveConnectionPayload = {
          ...base,
          kind: form.kind,
          username: trimmedUser,
          password: form.password,
          confirmed: true,
        };
        await createConnection.mutateAsync(payload);
      }
      setConfirming(false);
      setDialogOpen(false);
    } catch {
      // 错误由 ConfirmDialog 展示 mutation.error
    }
  }

  const columns: DataTableColumn<DatabaseConnectionView>[] = [
    {
      key: "name",
      header: "名称",
      cell: (connection) => (
        <div>
          <div className="font-medium">{connection.name}</div>
          <div className="text-muted-foreground text-xs">
            {formatDatabaseKind(connection.kind)}
            {connection.status === "DISABLED" ? " · 已停用" : ""}
          </div>
        </div>
      ),
    },
    {
      key: "target",
      header: "目标",
      cell: (connection) => (
        <code className="text-xs">
          {connection.host}:{connection.port}/{connection.databaseName ?? "默认库"}
        </code>
      ),
    },
    {
      key: "credential",
      header: "账号",
      cell: (connection) => (
        <span className="text-xs">
          {connection.credential.username}
          {connection.credential.rotationNo > 0
            ? `（已轮换 ${connection.credential.rotationNo} 次）`
            : ""}
        </span>
      ),
    },
    {
      key: "serverName",
      header: "服务器",
      cell: (connection) => connection.serverName ?? "—",
    },
    {
      key: "project",
      header: "所属项目",
      cell: (connection) =>
        connection.projectId != null ? (
          <Link className="text-xs underline" to={`/projects/${connection.projectId}`}>
            {projectNameById.get(connection.projectId) ?? `项目 #${connection.projectId}`}
          </Link>
        ) : (
          <span className="text-muted-foreground text-xs">—</span>
        ),
    },
    {
      key: "status",
      header: "状态",
      cell: (connection) => {
        const status = describeConnectionStatus(connection.status);
        return (
          <Badge variant={status.tone === "ok" ? "default" : "secondary"}>{status.label}</Badge>
        );
      },
    },
    {
      key: "actions",
      header: "操作",
      cell: (connection) => (
        <div className="flex flex-wrap gap-2">
          <Button
            size="sm"
            variant="outline"
            disabled={testConnection.isPending}
            onClick={() => {
              testConnection.mutate(connection.id, {
                onSuccess: (result) => setTestResult({ id: connection.id, result }),
              });
            }}
          >
            <Zap className="mr-1 size-3.5" />
            测试连接
          </Button>
          <Can permission={DATABASE_PERMISSIONS.CONNECTION_MANAGE}>
            <Button size="sm" variant="outline" onClick={() => openEdit(connection)}>
              <Pencil className="mr-1 size-3.5" />
              编辑
            </Button>
            <Button size="sm" variant="outline" onClick={() => setToggling(connection)}>
              <Power className="mr-1 size-3.5" />
              {connection.status === "ENABLED" ? "停用" : "启用"}
            </Button>
            <Button
              size="sm"
              variant="outline"
              className="text-destructive"
              onClick={() => setDeleting(connection)}
            >
              <Trash2 className="mr-1 size-3.5" />
              删除
            </Button>
          </Can>
        </div>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <div className="flex items-start justify-between gap-4">
        <h1 className="text-xl font-semibold tracking-tight">数据库连接</h1>
        {hasBusinessTenant ? (
          <Can permission={DATABASE_PERMISSIONS.CONNECTION_MANAGE}>
            <Button onClick={openCreate}>
              <Plus className="mr-1 size-4" />
              新建连接
            </Button>
          </Can>
        ) : null}
      </div>

      {tenantId === 0 ? (
        <Alert>
          <AlertTitle>数据库连接归属业务租户</AlertTitle>
          <AlertDescription>请使用目标租户中有连接管理权限的账号登录后创建连接。</AlertDescription>
        </Alert>
      ) : null}

      {testConnection.error ? (
        <Alert variant="destructive">
          <AlertDescription>
            测试连接失败：
            {testConnection.error instanceof Error ? testConnection.error.message : "请求失败"}
          </AlertDescription>
        </Alert>
      ) : null}

      {testResult ? <TestResultBanner entry={testResult} /> : null}

      <DataState
        loading={connections.isLoading}
        error={connections.error}
        empty={records.length === 0}
        emptyText="暂无数据库连接"
        emptyAction={
          hasBusinessTenant ? (
            <Can permission={DATABASE_PERMISSIONS.CONNECTION_MANAGE}>
              <Button size="sm" onClick={openCreate}>
                新建连接
              </Button>
            </Can>
          ) : undefined
        }
        onRetry={() => void connections.refetch()}
      >
        <div
          className={
            records.some((connection) => connection.status === "DISABLED") ? "opacity-95" : ""
          }
        >
          <DataTable
            columns={columns}
            rows={records}
            rowKey={(connection) => connection.id}
            emptyText="暂无数据库连接"
          />
        </div>
      </DataState>

      <div className="flex items-center justify-between text-sm">
        <span className="text-muted-foreground">
          共 {total} 条 · 第 {page} 页
        </span>
        <div className="flex gap-2">
          <Button
            size="sm"
            variant="outline"
            disabled={page <= 1}
            onClick={() => setPage((current) => current - 1)}
          >
            上一页
          </Button>
          <Button
            size="sm"
            variant="outline"
            disabled={page * DATABASE_PAGE_SIZE >= total}
            onClick={() => setPage((current) => current + 1)}
          >
            下一页
          </Button>
        </div>
      </div>

      {/* 新建 / 编辑弹窗 */}
      <Dialog open={dialogOpen} onOpenChange={setDialogOpen}>
        <DialogContent className="max-h-[85vh] overflow-y-auto">
          <DialogHeader>
            <DialogTitle>{editing ? "编辑连接" : "新建连接"}</DialogTitle>
          </DialogHeader>
          <div className="grid gap-3">
            <div className="space-y-1">
              <Label htmlFor="db-name">名称</Label>
              <Input
                id="db-name"
                value={form.name}
                onChange={(event) => setForm({ ...form, name: event.target.value })}
              />
            </div>
            <div className="grid grid-cols-3 gap-3">
              <div className="space-y-1">
                <Label>类型</Label>
                <Select
                  value={form.kind}
                  disabled={editing !== null}
                  onValueChange={(value) =>
                    setForm({
                      ...form,
                      kind: value as DatabaseKind,
                      port: String(defaultPortOf(value as DatabaseKind)),
                    })
                  }
                >
                  <SelectTrigger>
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value="POSTGRESQL">PostgreSQL</SelectItem>
                    <SelectItem value="MYSQL">MySQL</SelectItem>
                  </SelectContent>
                </Select>
              </div>
              <div className="col-span-2 space-y-1">
                <Label htmlFor="db-host">主机</Label>
                <Input
                  id="db-host"
                  placeholder="db.example.com"
                  value={form.host}
                  onChange={(event) => setForm({ ...form, host: event.target.value })}
                />
              </div>
            </div>
            <div className="grid grid-cols-3 gap-3">
              <div className="space-y-1">
                <Label htmlFor="db-port">端口</Label>
                <Input
                  id="db-port"
                  value={form.port}
                  onChange={(event) => setForm({ ...form, port: event.target.value })}
                />
              </div>
              <div className="col-span-2 space-y-1">
                <Label htmlFor="db-database">默认库</Label>
                <Input
                  id="db-database"
                  value={form.databaseName}
                  onChange={(event) => setForm({ ...form, databaseName: event.target.value })}
                />
              </div>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-1">
                <Label>SSL 要求</Label>
                <Select
                  value={form.requireSsl ? "require" : "default"}
                  onValueChange={(value) => setForm({ ...form, requireSsl: value === "require" })}
                >
                  <SelectTrigger>
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value="default">不强制（按目标库）</SelectItem>
                    <SelectItem value="require">要求加密连接</SelectItem>
                  </SelectContent>
                </Select>
              </div>
              <div className="space-y-1">
                <Label>服务器（可选）</Label>
                <Select
                  value={form.serverId === null ? "none" : String(form.serverId)}
                  onValueChange={(value) =>
                    setForm({ ...form, serverId: value === "none" ? null : Number(value) })
                  }
                >
                  <SelectTrigger>
                    <SelectValue placeholder="仅作标注" />
                  </SelectTrigger>
                  <SelectContent>
                    <SelectItem value="none">不关联</SelectItem>
                    {servers.map((server) => (
                      <SelectItem key={server.id} value={String(server.id)}>
                        {server.name}
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </div>
            </div>
            <div className="space-y-1">
              <Label>所属项目（可选）</Label>
              <Select
                value={form.projectId === null ? "none" : String(form.projectId)}
                onValueChange={(value) =>
                  setForm({ ...form, projectId: value === "none" ? null : Number(value) })
                }
              >
                <SelectTrigger>
                  <SelectValue placeholder="不关联项目" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="none">不关联</SelectItem>
                  {projects.map((project) => (
                    <SelectItem key={project.id} value={String(project.id)}>
                      {project.name}
                    </SelectItem>
                  ))}
                  {editing?.projectId != null && !projectNameById.has(editing.projectId) ? (
                    <SelectItem value={String(editing.projectId)}>
                      项目 #{editing.projectId}
                    </SelectItem>
                  ) : null}
                </SelectContent>
              </Select>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-1">
                <Label htmlFor="db-username">账号</Label>
                <Input
                  id="db-username"
                  autoComplete="off"
                  value={form.username}
                  onChange={(event) => setForm({ ...form, username: event.target.value })}
                />
              </div>
              <div className="space-y-1">
                <Label htmlFor="db-password">密码{editing ? "（留空 = 不修改）" : ""}</Label>
                <Input
                  id="db-password"
                  type="password"
                  autoComplete="new-password"
                  value={form.password}
                  onChange={(event) => setForm({ ...form, password: event.target.value })}
                />
              </div>
            </div>
            {credentialPairInvalid ? (
              <p className="text-destructive text-xs">账号与密码必须成对填写。</p>
            ) : null}
          </div>
          <DialogFooter>
            <Button variant="outline" onClick={() => setDialogOpen(false)}>
              取消
            </Button>
            <Button disabled={submitDisabled} onClick={() => setConfirming(true)}>
              {editing ? "保存" : "创建"}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      {/* 提交的高危确认（428 机制的前端面） */}
      <ConfirmDialog
        open={confirming}
        onOpenChange={setConfirming}
        title={editing ? "确认修改这条连接？" : "确认创建这条连接？"}
        description={`确认以账号「${form.username || "沿用原凭据"}」连接 ${form.host}:${form.port}${
          form.databaseName ? `/${form.databaseName}` : ""
        }？`}
        confirmText={editing ? "确认保存" : "确认创建"}
        submitting={createConnection.isPending || updateConnection.isPending}
        error={createConnection.error ?? updateConnection.error}
        onConfirm={() => void submit()}
      />

      {/* 启停确认（可逆，但也走 manage + 确认） */}
      <ConfirmDialog
        open={toggling !== null}
        onOpenChange={(open) => {
          if (!open) {
            setToggling(null);
          }
        }}
        title={toggling?.status === "ENABLED" ? "停用这条连接？" : "启用这条连接？"}
        description={
          toggling?.status === "ENABLED"
            ? "停用后不可执行查询，随时可重新启用。"
            : "启用后该连接可执行只读查询。"
        }
        confirmText={toggling?.status === "ENABLED" ? "确认停用" : "确认启用"}
        submitting={updateConnection.isPending}
        error={updateConnection.error}
        onConfirm={() => {
          const target = toggling;
          if (!target) {
            return;
          }
          void updateConnection
            .mutateAsync({
              id: target.id,
              payload: {
                status: target.status === "ENABLED" ? "DISABLED" : "ENABLED",
                version: target.version,
                confirmed: true,
              },
            })
            .then(() => setToggling(null));
        }}
      />

      {/* 删除确认（⚠️ 写明历史保留） */}
      <ConfirmDialog
        open={deleting !== null}
        onOpenChange={(open) => {
          if (!open) {
            setDeleting(null);
          }
        }}
        title="删除这条连接？"
        description="删除后连接与凭据将被移除，历史查询记录会保留。此操作不可撤销。"
        destructive
        confirmText="确认删除"
        submitting={deleteConnection.isPending}
        error={deleteConnection.error}
        onConfirm={() => {
          const target = deleting;
          if (!target) {
            return;
          }
          void deleteConnection
            .mutateAsync({ id: target.id, version: target.version, confirmed: true })
            .then(() => setDeleting(null));
        }}
      />
    </div>
  );
}

/** 测试连接结论条（`07` §3.3 —— 信息条不是弹窗）。 */
function TestResultBanner({ entry }: { entry: { id: number; result: TestConnectionResult } }) {
  const { result } = entry;
  const conclusion = describeTestConclusion(result);
  return (
    <Alert variant={result.ok ? "default" : "destructive"}>
      <AlertTitle>
        {result.ok ? "✅ " : "❌ "}
        {conclusion.label}
        {result.ok ? `（${result.elapsedMillis}ms）` : ""}
      </AlertTitle>
      <AlertDescription className="space-y-1">
        <p>{conclusion.suggestion}</p>
        {result.ok ? (
          <p className="text-xs">{describeAccountReadOnly(result.accountReadOnly)}</p>
        ) : (
          <p className="text-xs opacity-80">{result.message}</p>
        )}
      </AlertDescription>
    </Alert>
  );
}

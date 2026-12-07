/**
 * 部署目标（`/deploy/targets`）—— `07-ui-pages.md` §五。
 *
 * ## ⚠️ 命令用共享层 `CodeEditor`（TD-15 已上提）
 *
 * 五段命令都是**多行 shell** —— 用 `@/components/code-editor/`（等宽 + 行号栏）。
 * ⚠️ **不要在页面里自造行号栏**：`guard/code-editor-single-home.test.ts` 会红。
 *
 * ## ⚠️ 前端只提示、不校验
 *
 * 部署目录的形状（绝对路径 / 不含 `..`）与命令长度上限**由后端 400 直出** ——
 * 前端复制一套校验必然与后端分叉（而分叉后用户看到的是「前端说可以、后端说不行」）。
 * 唯一的例外是**必填**（`deployCommand`），因为空提交毫无意义。
 *
 * ## ⚠️ 受保护环境缺备份命令 → 警示条（不阻止保存）
 *
 * 校验在**发起时**（`01` D204）—— 保存时只提醒（否则用户无法先建目标再补备份）。
 */
import { useQuery } from "@tanstack/react-query";
import { Plus, Trash2 } from "lucide-react";
import { useState } from "react";
import { Link } from "react-router-dom";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";
import { CodeEditor } from "@/components/code-editor/code-editor";
import { DataTable } from "@/components/data-table";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { FormDialog } from "@/components/form/form-dialog";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { projectApi } from "@/modules/project/api";
import { PROJECT_PERMISSIONS } from "@/modules/project/permissions";
import { useServers } from "@/modules/server/hooks/use-servers";

import {
  DEPLOY_PAGE_SIZE,
  useCreateTarget,
  useDeleteTarget,
  useEnvironments,
  useTargets,
  useUpdateTarget,
} from "../hooks/use-deployment";
import { DEPLOY_TONE_CLASS, describeHealthCheck, formatRelativeTime } from "../lib/deploy-display";
import { describeDeployError, describeServerNameDegradation } from "../lib/deploy-error-messages";
import { DEPLOY_PERMISSIONS } from "../permissions";
import type { DeployTarget } from "../types";

const targetSchema = z.object({
  environmentId: z.string().min(1, "请选择环境"),
  serverId: z.string().min(1, "请选择服务器"),
  projectId: z.string().optional(),
  name: z.string().min(1, "请填写名称").max(64, "名称不能超过 64 个字符"),
  deployPath: z.string().min(1, "请填写部署目录").max(512, "目录不能超过 512 个字符"),
  deployCommand: z.string().min(1, "部署命令必填"),
  healthCheckRetries: z.string().min(1, "请填写重试次数"),
  healthCheckIntervalSeconds: z.string().min(1, "请填写间隔"),
});

type TargetFormValues = z.infer<typeof targetSchema>;

const EMPTY_FORM: TargetFormValues = {
  environmentId: "",
  serverId: "",
  projectId: "",
  name: "",
  deployPath: "/opt/app",
  deployCommand: "",
  healthCheckRetries: "3",
  healthCheckIntervalSeconds: "5",
};

/** 五段命令（表单里用 CodeEditor 渲染 —— 顺序与执行顺序一致）。 */
const COMMAND_FIELDS = [
  { key: "preCheckCommand", label: "前置检查（可空）", placeholder: 'test -d "$NX_DEPLOY_PATH"' },
  { key: "backupCommand", label: "备份（可空；受保护环境必填）", placeholder: "tar czf …" },
  {
    key: "healthCheckCommand",
    label: "健康检查（可空）",
    placeholder: "curl -sf http://127.0.0.1/health",
  },
  { key: "rollbackCommand", label: "回滚（可空；空 = 失败后不自动回滚）", placeholder: "…" },
] as const;

type CommandKey = (typeof COMMAND_FIELDS)[number]["key"];

export function TargetsPage() {
  const { can } = usePermission();
  const [environmentId, setEnvironmentId] = useState<number | null>(null);
  const [page, setPage] = useState(1);
  const targets = useTargets(environmentId, page);
  const environments = useEnvironments();
  const servers = useServers({ pageNumber: 1, pageSize: 100 });
  const projectsQuery = useQuery({
    queryKey: ["deployment", "projects-lookup"],
    queryFn: () => projectApi.list({ status: "ACTIVE", page: 1, pageSize: 100 }),
    enabled: can(PROJECT_PERMISSIONS.VIEW),
    staleTime: 60_000,
  });
  const projectList = projectsQuery.data?.data.records ?? [];
  const projectNameById = new Map(projectList.map((p) => [p.id, `${p.name}（${p.code}）`]));
  const createTarget = useCreateTarget();
  const updateTarget = useUpdateTarget();
  const deleteTarget = useDeleteTarget();

  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<DeployTarget | null>(null);
  const [commands, setCommands] = useState<Record<CommandKey, string>>({
    preCheckCommand: "",
    backupCommand: "",
    healthCheckCommand: "",
    rollbackCommand: "",
  });
  const [pendingDelete, setPendingDelete] = useState<DeployTarget | null>(null);

  const records = targets.data?.data?.records ?? [];
  const degraded = describeServerNameDegradation(targets.data?.degradations);
  const error = createTarget.error ?? updateTarget.error ?? deleteTarget.error;

  const openCreate = () => {
    setEditing(null);
    setCommands({
      preCheckCommand: "",
      backupCommand: "",
      healthCheckCommand: "",
      rollbackCommand: "",
    });
    setFormOpen(true);
  };

  const openEdit = (target: DeployTarget) => {
    setEditing(target);
    setCommands({
      preCheckCommand: target.preCheckCommand ?? "",
      backupCommand: target.backupCommand ?? "",
      healthCheckCommand: target.healthCheckCommand ?? "",
      rollbackCommand: target.rollbackCommand ?? "",
    });
    setFormOpen(true);
  };

  const submit = (values: TargetFormValues) => {
    // ⚠️ 空串 = 清空可空段（与 `null`（不改）的语义不同 —— MEMORY 2.14）
    const parsedProjectId = values.projectId && values.projectId.trim() !== ""
      ? Number(values.projectId)
      : null;
    const payload = {
      environmentId: Number(values.environmentId),
      serverId: Number(values.serverId),
      projectId: parsedProjectId,
      clearProject: editing !== null && parsedProjectId === null && editing.projectId != null,
      name: values.name,
      deployPath: values.deployPath,
      preCheckCommand: commands.preCheckCommand,
      backupCommand: commands.backupCommand,
      deployCommand: values.deployCommand,
      healthCheckCommand: commands.healthCheckCommand,
      rollbackCommand: commands.rollbackCommand,
      healthCheckRetries: Number(values.healthCheckRetries),
      healthCheckIntervalSeconds: Number(values.healthCheckIntervalSeconds),
      confirmed: true,
    };
    if (editing === null) {
      createTarget.mutate(payload, { onSuccess: () => setFormOpen(false) });
      return;
    }
    updateTarget.mutate(
      { id: editing.id, payload: { ...payload, version: editing.version } },
      { onSuccess: () => setFormOpen(false) },
    );
  };

  const selectedEnvironment = environments.data?.find(
    (environment) => environment.id === editing?.environmentId,
  );

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-semibold tracking-tight">部署目标</h1>
        <Can permission={DEPLOY_PERMISSIONS.CONFIG_MANAGE}>
          <Button onClick={openCreate}>
            <Plus />
            新建目标
          </Button>
        </Can>
      </div>

      {degraded ? (
        <Alert>
          <AlertDescription>{degraded}</AlertDescription>
        </Alert>
      ) : null}

      {error ? (
        <Alert variant="destructive">
          <AlertDescription>{describeDeployError(error)}</AlertDescription>
        </Alert>
      ) : null}

      <div className="flex items-center gap-2">
        <span className="text-muted-foreground text-sm">环境</span>
        <Select
          value={environmentId === null ? "all" : String(environmentId)}
          onValueChange={(value) => {
            setEnvironmentId(value === "all" ? null : Number(value));
            setPage(1);
          }}
        >
          <SelectTrigger className="w-56">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem value="all">全部环境</SelectItem>
            {(environments.data ?? []).map((environment) => (
              <SelectItem key={environment.id} value={String(environment.id)}>
                {environment.name}
              </SelectItem>
            ))}
          </SelectContent>
        </Select>
      </div>

      <DataTable
        columns={[
          {
            key: "name",
            header: "名称",
            cell: (target) => (
              <button
                type="button"
                className="font-medium underline-offset-4 hover:underline"
                onClick={() => openEdit(target)}
              >
                {target.name}
              </button>
            ),
          },
          {
            key: "environment",
            header: "环境",
            cell: (target) => <span className="text-sm">{target.environmentName}</span>,
          },
          {
            key: "project",
            header: "所属项目",
            cell: (target) =>
              target.projectId != null ? (
                <Link
                  className="text-xs text-primary hover:underline"
                  to={`/projects/${target.projectId}/overview`}
                >
                  {projectNameById.get(target.projectId) ?? `项目 #${target.projectId}`}
                </Link>
              ) : (
                <span className="text-xs text-muted-foreground">—</span>
              ),
          },
          {
            key: "server",
            header: "服务器",
            cell: (target) => (
              <span className="text-sm">
                {target.serverName ?? `#${target.serverId}（名称不可用）`}
              </span>
            ),
          },
          {
            key: "path",
            header: "部署目录",
            cell: (target) => (
              <span className="font-mono text-xs" title={target.deployPath}>
                {target.deployPath}
              </span>
            ),
          },
          {
            key: "health",
            header: "健康检查",
            cell: (target) => (
              <span className="text-sm">
                {describeHealthCheck(
                  target.healthCheckCommand,
                  target.healthCheckRetries,
                  target.healthCheckIntervalSeconds,
                )}
              </span>
            ),
          },
          {
            key: "enabled",
            header: "启用",
            cell: (target) => (
              <Badge variant="outline">
                <span className={DEPLOY_TONE_CLASS[target.enabled ? "success" : "muted"]}>
                  {target.enabled ? "启用" : "停用"}
                </span>
              </Badge>
            ),
          },
          {
            key: "updatedAt",
            header: "更新于",
            cell: (target) => (
              <span className="text-muted-foreground text-xs" title={target.updatedAt}>
                {formatRelativeTime(target.updatedAt)}
              </span>
            ),
          },
          {
            key: "actions",
            header: "操作",
            cell: (target) => (
              <Can permission={DEPLOY_PERMISSIONS.CONFIG_MANAGE}>
                <div className="flex gap-1">
                  <Button size="sm" variant="ghost" onClick={() => openEdit(target)}>
                    编辑
                  </Button>
                  <Button size="sm" variant="ghost" onClick={() => setPendingDelete(target)}>
                    <Trash2 />
                    删除
                  </Button>
                </div>
              </Can>
            ),
          },
        ]}
        rows={records}
        rowKey={(target) => target.id}
        loading={targets.isLoading}
        error={targets.error}
        emptyText="暂无部署目标"
        emptyAction={
          <Can permission={DEPLOY_PERMISSIONS.CONFIG_MANAGE}>
            <Button variant="outline" onClick={openCreate}>
              <Plus />
              新建第一个目标
            </Button>
          </Can>
        }
        onRetry={() => void targets.refetch()}
        pagination={{
          page,
          pageSize: DEPLOY_PAGE_SIZE,
          total: targets.data?.data?.total ?? 0,
          onPageChange: setPage,
        }}
      />

      <FormDialog<TargetFormValues>
        open={formOpen}
        onOpenChange={(open) => {
          if (!open) {
            createTarget.reset();
            updateTarget.reset();
            setFormOpen(false);
          }
        }}
        title={editing === null ? "新建部署目标" : `编辑部署目标 · ${editing.name}`}
        schema={targetSchema}
        defaultValues={
          editing === null
            ? EMPTY_FORM
            : {
                environmentId: String(editing.environmentId),
                serverId: String(editing.serverId),
                projectId: editing.projectId != null ? String(editing.projectId) : "",
                name: editing.name,
                deployPath: editing.deployPath,
                deployCommand: editing.deployCommand,
                healthCheckRetries: String(editing.healthCheckRetries),
                healthCheckIntervalSeconds: String(editing.healthCheckIntervalSeconds),
              }
        }
        submitting={createTarget.isPending || updateTarget.isPending}
        error={error}
        onSubmit={submit}
      >
        {(form) => (
          <>
            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-2">
                <Label htmlFor="target-name">名称</Label>
                <Input id="target-name" placeholder="web" {...form.register("name")} />
                {form.formState.errors.name ? (
                  <p className="text-destructive text-xs">{form.formState.errors.name.message}</p>
                ) : null}
              </div>
              <div className="space-y-2">
                <Label htmlFor="target-environment">环境</Label>
                {editing === null ? (
                  <Select
                    value={form.watch("environmentId")}
                    onValueChange={(value) => form.setValue("environmentId", value)}
                  >
                    <SelectTrigger id="target-environment">
                      <SelectValue placeholder="选择环境" />
                    </SelectTrigger>
                    <SelectContent>
                      {(environments.data ?? []).map((environment) => (
                        <SelectItem key={environment.id} value={String(environment.id)}>
                          {environment.name}
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                ) : (
                  <Input
                    id="target-environment"
                    value={
                      editing.environmentName ??
                      selectedEnvironment?.name ??
                      `#${editing.environmentId}`
                    }
                    disabled
                  />
                )}
                {form.formState.errors.environmentId ? (
                  <p className="text-destructive text-xs">
                    {form.formState.errors.environmentId.message}
                  </p>
                ) : null}
              </div>
            </div>

            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-2">
                <Label htmlFor="target-server">服务器</Label>
                <Select
                  value={form.watch("serverId")}
                  disabled={editing !== null}
                  onValueChange={(value) =>
                    form.setValue("serverId", value, { shouldValidate: true })
                  }
                >
                  <SelectTrigger id="target-server">
                    <SelectValue placeholder="选择服务器" />
                  </SelectTrigger>
                  <SelectContent>
                    {(servers.data?.records ?? []).map((server) => (
                      <SelectItem key={server.id} value={String(server.id)}>
                        {server.name}（{server.host}:{server.port}）
                      </SelectItem>
                    ))}
                    {editing !== null &&
                    !(servers.data?.records ?? []).some((s) => s.id === editing.serverId) ? (
                      <SelectItem value={String(editing.serverId)}>
                        {editing.serverName ?? `服务器 #${editing.serverId}`}
                      </SelectItem>
                    ) : null}
                  </SelectContent>
                </Select>
                {form.formState.errors.serverId ? (
                  <p className="text-destructive text-xs">
                    {form.formState.errors.serverId.message}
                  </p>
                ) : null}
              </div>
              <div className="space-y-2">
                <Label htmlFor="target-path">部署目录（绝对路径）</Label>
                <Input id="target-path" placeholder="/opt/app" {...form.register("deployPath")} />
                {form.formState.errors.deployPath ? (
                  <p className="text-destructive text-xs">
                    {form.formState.errors.deployPath.message}
                  </p>
                ) : null}
              </div>
            </div>

            <div className="space-y-2">
              <Label htmlFor="target-project">所属项目（可选）</Label>
              <select
                id="target-project"
                className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                {...form.register("projectId")}
              >
                <option value="">不关联项目</option>
                {projectList.map((p) => (
                  <option key={p.id} value={String(p.id)}>
                    {p.name}（{p.code}）
                  </option>
                ))}
              </select>
            </div>

            <div className="space-y-2">
              <Label htmlFor="target-deploy-command">部署命令（必填）</Label>
              <CodeEditor
                id="target-deploy-command"
                value={form.watch("deployCommand")}
                onChange={(value) => form.setValue("deployCommand", value)}
                minHeight={96}
                placeholder={'set -e\ncd "$NX_DEPLOY_PATH"\n# …'}
              />
            </div>

            {COMMAND_FIELDS.map((field) => (
              <div key={field.key} className="space-y-2">
                <Label htmlFor={`target-${field.key}`}>{field.label}</Label>
                <CodeEditor
                  id={`target-${field.key}`}
                  value={commands[field.key]}
                  onChange={(value) =>
                    setCommands((previous) => ({ ...previous, [field.key]: value }))
                  }
                  minHeight={64}
                  placeholder={field.placeholder}
                />
              </div>
            ))}

            <div className="grid grid-cols-2 gap-3">
              <div className="space-y-2">
                <Label htmlFor="target-retries">健康检查重试</Label>
                <Input
                  id="target-retries"
                  inputMode="numeric"
                  {...form.register("healthCheckRetries")}
                />
              </div>
              <div className="space-y-2">
                <Label htmlFor="target-interval">健康检查间隔（秒）</Label>
                <Input
                  id="target-interval"
                  inputMode="numeric"
                  {...form.register("healthCheckIntervalSeconds")}
                />
              </div>
            </div>

            {editing !== null &&
            environments.data?.find((environment) => environment.id === editing.environmentId)
              ?.protectionLevel === "PROTECTED" &&
            commands.backupCommand.trim() === "" ? (
              <Alert>
                <AlertDescription className="text-xs">
                  受保护环境发起发布时必须配置备份命令。
                </AlertDescription>
              </Alert>
            ) : null}
          </>
        )}
      </FormDialog>

      <ConfirmDialog
        open={pendingDelete !== null}
        onOpenChange={(open) => {
          if (!open) {
            deleteTarget.reset();
            setPendingDelete(null);
          }
        }}
        title={`删除部署目标 · ${pendingDelete?.name ?? ""}`}
        destructive
        confirmText="确认删除"
        description="删除后该目标不可再发起发布，历史记录将保留。"
        submitting={deleteTarget.isPending}
        error={deleteTarget.error}
        onConfirm={() => {
          if (pendingDelete === null) {
            return;
          }
          deleteTarget.mutate(
            { id: pendingDelete.id, version: pendingDelete.version, confirmed: true },
            { onSuccess: () => setPendingDelete(null) },
          );
        }}
      />
    </div>
  );
}

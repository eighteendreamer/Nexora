/**
 * 流水线列表（`/ci`）—— `07-ui-pages.md` §三。
 *
 * ## ⚠️⚠️ 三种「空」要分得开（§3.3）
 *
 * | 状态 | 页面 |
 * |---|---|
 * | 列表空 + **仓库也空** | 「还没有仓库——流水线要挂在仓库下」+「去添加仓库」 |
 * | 列表空 + 有仓库 | 「还没有流水线」+「新建流水线」 |
 * | 有数据 | 正常渲染 |
 *
 * ⚠️ 第一种空态**必须**能一键到仓库页 —— 否则用户卡在死链上
 * （`07` §一 的缺口演示：新租户点「新建流水线」→ 表单要选仓库 → 仓库从哪来？）。
 *
 * ## ⚠️ 行级动作全部走 `ConfirmDialog`（前端 UX；后端 428 兜底）
 *
 * 触发、启停、删除三个动作都改变平台对目标机的行为 —— 前端给确认面，
 * 但**真正的拦截在后端**（绕过前端直接调接口同样被拒）。
 */
import { useQuery } from "@tanstack/react-query";
import { Plus, RefreshCw } from "lucide-react";
import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";
import { projectApi } from "@/modules/project/api";
import { PROJECT_PERMISSIONS } from "@/modules/project/permissions";
import { DataTable, type DataTableColumn } from "@/components/data-table";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { CodeEditor } from "@/components/code-editor/code-editor";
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
import { Switch } from "@/components/ui/switch";
import { useErrorToast } from "@/lib/use-error-toast";

import { TriggersForm } from "../components/TriggersForm";
import { TriggerRunDialog, type TriggerTarget } from "../components/TriggerRunDialog";
import {
  CI_PAGE_SIZE,
  useCreatePipeline,
  useDeletePipeline,
  usePipelines,
  useRepositoryOptions,
  useRunners,
  useUpdatePipeline,
} from "../hooks/use-cicd";
import {
  PIPELINE_TEMPLATE,
  describePipelineTriggers,
  formatCiTime,
  formatRelativeTime,
  formatRunStatus,
} from "../lib/ci-display";
import { describeCiError, describeRunnerNameDegradation } from "../lib/ci-error-messages";
import { CI_PERMISSIONS } from "../permissions";
import type { Pipeline, PipelineTriggers } from "../types";

/** 新建表单态。 */
interface CreateForm {
  name: string;
  repositoryId: number | null;
  runnerServerId: number | null;
  projectId: number | null;
  yamlText: string;
  triggers: PipelineTriggers;
}

/** 空表单（⚠️ YAML 预填脚手架模板 —— 用户接下来一定是要编它）。 */
function emptyForm(): CreateForm {
  return {
    name: "",
    repositoryId: null,
    runnerServerId: null,
    projectId: null,
    yamlText: PIPELINE_TEMPLATE,
    triggers: { manual: true, webhook: null, schedule: null },
  };
}

/** 是否至少启用一种触发（不变式 4 的前端提前告知）。 */
function hasAnyTrigger(triggers: PipelineTriggers): boolean {
  return triggers.manual || triggers.webhook !== null || triggers.schedule !== null;
}

export function PipelinesPage() {
  const navigate = useNavigate();
  const { can } = usePermission();
  const [page, setPage] = useState(1);
  const pipelines = usePipelines(page);
  const repositories = useRepositoryOptions();
  const runners = useRunners();
  const projectsQuery = useQuery({
    queryKey: ["cicd", "projects-lookup"],
    queryFn: () => projectApi.list({ status: "ACTIVE", page: 1, pageSize: 100 }),
    enabled: can(PROJECT_PERMISSIONS.VIEW),
    staleTime: 60_000,
  });
  const projectList = projectsQuery.data?.data.records ?? [];
  const projectNameById = new Map(projectList.map((p) => [p.id, `${p.name}（${p.code}）`]));
  const createPipeline = useCreatePipeline();
  const updatePipeline = useUpdatePipeline();
  const deletePipeline = useDeletePipeline();

  const [createOpen, setCreateOpen] = useState(false);
  const [form, setForm] = useState<CreateForm>(emptyForm());

  const [triggerTarget, setTriggerTarget] = useState<TriggerTarget | null>(null);
  const [triggerOpen, setTriggerOpen] = useState(false);

  const [toggleTarget, setToggleTarget] = useState<Pipeline | null>(null);
  const [deleteTarget, setDeleteTarget] = useState<Pipeline | null>(null);

  // ⚠️ 列表返回的是**信封**（`{data, degradations, traceId}`）：
  //    `runnerServerName` 为 null 有两种原因 ——「服务器本来就没名字」与
  //    「M10 不可用」，只有信封上的 `degradations` 能分开它们。
  const records = pipelines.data?.data?.records ?? [];
  const total = pipelines.data?.data?.total ?? 0;
  const repoRecords = repositories.data?.records ?? [];
  const repoTotal = repositories.data?.total ?? 0;
  const runnerRecords = runners.data?.data ?? [];
  const runnerDegradation = runners.data?.degradations ?? [];
  const runnerNameDegradation = describeRunnerNameDegradation(pipelines.data?.degradations);

  const createInvalid =
    form.name.trim() === "" ||
    form.repositoryId === null ||
    form.runnerServerId === null ||
    form.yamlText.trim() === "" ||
    !hasAnyTrigger(form.triggers);

  // 新建失败的提示走全局消息提示，弹窗里不再留红字（2026-12-17 口径）。
  useErrorToast(
    createPipeline.error,
    createPipeline.isError ? describeCiError(createPipeline.error) : undefined,
  );

  async function submitCreate() {
    if (createInvalid || form.repositoryId === null || form.runnerServerId === null) {
      return;
    }
    const detail = await createPipeline.mutateAsync({
      name: form.name.trim(),
      repositoryId: form.repositoryId,
      yamlText: form.yamlText,
      triggers: form.triggers,
      runnerServerId: form.runnerServerId,
      projectId: form.projectId,
      confirmed: true,
    });
    setCreateOpen(false);
    setForm(emptyForm());
    // ⚠️ 创建成功 → **直接进详情页**（用户接下来一定是要编 YAML）
    navigate(`/ci/pipelines/${detail.id}`);
  }

  const columns: DataTableColumn<Pipeline>[] = [
    {
      key: "name",
      header: "名称",
      cell: (pipeline) => (
        <Link className="font-medium hover:underline" to={`/ci/pipelines/${pipeline.id}`}>
          {pipeline.name}
        </Link>
      ),
    },
    {
      key: "repository",
      header: "仓库",
      cell: (pipeline) => (
        <span className="text-xs">{pipeline.repositoryName ?? `#${pipeline.repositoryId}`}</span>
      ),
    },
    {
      key: "project",
      header: "所属项目",
      cell: (pipeline) =>
        pipeline.projectId != null ? (
          <Link
            className="text-xs text-primary hover:underline"
            to={`/projects/${pipeline.projectId}/overview`}
          >
            {projectNameById.get(pipeline.projectId) ?? `项目 #${pipeline.projectId}`}
          </Link>
        ) : (
          <span className="text-xs text-muted-foreground">—</span>
        ),
    },
    {
      key: "triggers",
      header: "触发",
      cell: (pipeline) => (
        <div className="flex flex-wrap gap-1">
          {describePipelineTriggers(pipeline.triggers).map((label) => (
            <Badge key={label} variant="secondary" className="text-xs">
              {label}
            </Badge>
          ))}
        </div>
      ),
    },
    {
      key: "runner",
      header: "执行器",
      cell: (pipeline) => (
        <span className="text-xs">
          {pipeline.runnerServerName ?? `#${pipeline.runnerServerId}（名称不可用）`}
        </span>
      ),
    },
    {
      key: "lastRun",
      header: "最近运行",
      cell: (pipeline) =>
        pipeline.lastRun === null ? (
          <span className="text-muted-foreground text-xs">从未运行</span>
        ) : (
          <Link className="text-xs hover:underline" to={`/ci/runs/${pipeline.lastRun.runId}`}>
            {formatRunStatus(pipeline.lastRun.status)} ·{" "}
            <span title={formatCiTime(pipeline.lastRun.createdAt)}>
              {formatRelativeTime(pipeline.lastRun.createdAt)}
            </span>
          </Link>
        ),
    },
    {
      key: "enabled",
      header: "启用",
      cell: (pipeline) => (
        <Can permission={CI_PERMISSIONS.PIPELINE_MANAGE}>
          <Switch
            aria-label={`${pipeline.name} 启用`}
            checked={pipeline.enabled}
            disabled={updatePipeline.isPending}
            onCheckedChange={() => setToggleTarget(pipeline)}
          />
        </Can>
      ),
    },
    {
      key: "actions",
      header: "操作",
      cell: (pipeline) => (
        <div className="flex gap-2">
          <Button size="sm" variant="outline" asChild>
            <Link to={`/ci/pipelines/${pipeline.id}`}>详情</Link>
          </Button>
          <Can permission={CI_PERMISSIONS.RUN_TRIGGER}>
            <Button
              size="sm"
              variant="outline"
              onClick={() => {
                setTriggerTarget({
                  id: pipeline.id,
                  name: pipeline.name,
                  revisionNo: pipeline.revisionNo,
                  runnerServerId: pipeline.runnerServerId,
                  runnerServerName: pipeline.runnerServerName,
                });
                setTriggerOpen(true);
              }}
            >
              触发
            </Button>
          </Can>
          <Can permission={CI_PERMISSIONS.PIPELINE_MANAGE}>
            <Button size="sm" variant="outline" onClick={() => setDeleteTarget(pipeline)}>
              删除
            </Button>
          </Can>
        </div>
      ),
    },
  ];

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-semibold tracking-tight">流水线</h1>
        <div className="flex gap-2">
          <Button size="sm" variant="outline" onClick={() => void pipelines.refetch()}>
            <RefreshCw className="mr-1 size-3.5" />
            刷新
          </Button>
          <Can permission={CI_PERMISSIONS.PIPELINE_MANAGE}>
            <Button
              size="sm"
              onClick={() => {
                setForm(emptyForm());
                setCreateOpen(true);
              }}
            >
              <Plus className="mr-1 size-3.5" />
              新建流水线
            </Button>
          </Can>
        </div>
      </div>

      {/* 降级提示必须渲染在表格**之上**：M10 不可用时列表照常返回（200 + degradations），
          每行执行器名称变成 `#id（名称不可用）` —— 只看到这个后缀会以为「这台机器没配名字」。 */}
      {runnerNameDegradation !== null ? (
        <p className="text-destructive text-xs" role="status">
          {runnerNameDegradation}
        </p>
      ) : null}

      <DataTable
        columns={columns}
        rows={records}
        rowKey={(pipeline) => pipeline.id}
        loading={pipelines.isLoading || repositories.isLoading}
        error={pipelines.isError ? { message: describeCiError(pipelines.error) } : null}
        emptyText={repoTotal === 0 ? "暂无仓库" : "暂无流水线"}
        emptyAction={
          repoTotal === 0 ? (
            <Button size="sm" asChild>
              <Link to="/ci/repositories">去添加仓库</Link>
            </Button>
          ) : (
            <Can permission={CI_PERMISSIONS.PIPELINE_MANAGE}>
              <Button size="sm" onClick={() => setCreateOpen(true)}>
                新建流水线
              </Button>
            </Can>
          )
        }
        onRetry={() => void pipelines.refetch()}
        pagination={{ page, pageSize: CI_PAGE_SIZE, total, onPageChange: setPage }}
      />

      {/* 新建流水线（⚠️ 用原生 Dialog —— 自持状态，与 M12 ProbesPage 同一手法） */}
      <Dialog
        open={createOpen}
        onOpenChange={(next) => {
          setCreateOpen(next);
          if (!next) {
            setForm(emptyForm());
          }
        }}
      >
        <DialogContent className="max-h-[90vh] max-w-3xl overflow-y-auto">
          <DialogHeader>
            <DialogTitle>新建流水线</DialogTitle>
          </DialogHeader>

          <div className="space-y-4">
            <div className="space-y-1">
              <Label htmlFor="pipeline-name">名称（同一仓库内唯一）</Label>
              <Input
                id="pipeline-name"
                value={form.name}
                onChange={(event) => setForm({ ...form, name: event.target.value })}
              />
            </div>

            <div className="space-y-1">
              <Label htmlFor="pipeline-repository">仓库</Label>
              <Select
                value={form.repositoryId === null ? "" : String(form.repositoryId)}
                onValueChange={(value) => setForm({ ...form, repositoryId: Number(value) })}
              >
                <SelectTrigger id="pipeline-repository">
                  <SelectValue placeholder="选择仓库" />
                </SelectTrigger>
                <SelectContent>
                  {repoRecords.map((repository) => (
                    <SelectItem key={repository.id} value={String(repository.id)}>
                      {repository.name}
                      {repository.enabled ? "" : "（已停用）"}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
              {repoTotal === 0 ? (
                <p className="text-destructive text-xs">
                  还没有仓库 —— 先到{" "}
                  <Link className="underline" to="/ci/repositories">
                    仓库页
                  </Link>
                  添加一个。
                </p>
              ) : null}
            </div>

            <div className="space-y-1">
              <Label htmlFor="pipeline-project">所属项目（可选）</Label>
              <select
                id="pipeline-project"
                className="h-9 w-full rounded-md border border-input bg-background px-3 text-sm"
                value={form.projectId === null ? "" : String(form.projectId)}
                onChange={(event) =>
                  setForm({
                    ...form,
                    projectId: event.target.value ? Number(event.target.value) : null,
                  })
                }
              >
                <option value="">不关联项目</option>
                {projectList.map((p) => (
                  <option key={p.id} value={String(p.id)}>
                    {p.name}（{p.code}）
                  </option>
                ))}
              </select>
            </div>

            <div className="space-y-1">
              <Label htmlFor="pipeline-runner">执行器</Label>
              <Select
                value={form.runnerServerId === null ? "" : String(form.runnerServerId)}
                onValueChange={(value) => setForm({ ...form, runnerServerId: Number(value) })}
              >
                <SelectTrigger id="pipeline-runner">
                  <SelectValue placeholder="选择执行器" />
                </SelectTrigger>
                <SelectContent>
                  {runnerRecords.map((runner) => (
                    <SelectItem key={runner.serverId} value={String(runner.serverId)}>
                      {runner.name}
                      {runner.online ? "" : "（离线）"}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
              {runnerDegradation.length > 0 ? (
                <p className="text-destructive text-xs">
                  服务器模块当前不可用 —— 未取得执行器清单，暂时无法新建流水线。
                </p>
              ) : null}
            </div>

            <div className="space-y-1">
              <Label>定义（YAML）</Label>
              <CodeEditor
                value={form.yamlText}
                onChange={(value) => setForm({ ...form, yamlText: value })}
                minHeight={240}
                ariaLabel="流水线定义（YAML）"
              />
            </div>

            <div className="space-y-1">
              <Label>触发</Label>
              <TriggersForm
                value={form.triggers}
                onChange={(triggers) => setForm({ ...form, triggers })}
              />
            </div>
          </div>

          <DialogFooter>
            <Button variant="outline" onClick={() => setCreateOpen(false)}>
              取消
            </Button>
            <Button
              disabled={createInvalid || createPipeline.isPending}
              onClick={() => void submitCreate()}
            >
              {createPipeline.isPending ? "创建中…" : "创建"}
            </Button>
          </DialogFooter>
        </DialogContent>
      </Dialog>

      {/* 触发（⚠️ 模块内组件 —— 与详情页共用） */}
      <TriggerRunDialog
        open={triggerOpen}
        onOpenChange={setTriggerOpen}
        target={triggerTarget}
        onTriggered={(runId) => navigate(`/ci/runs/${runId}`)}
      />

      {/* 启停确认 */}
      <ConfirmDialog
        open={toggleTarget !== null}
        onOpenChange={(next) => {
          if (!next) {
            setToggleTarget(null);
          }
        }}
        title={toggleTarget?.enabled === true ? "停用这条流水线？" : "启用这条流水线？"}
        description={
          toggleTarget?.enabled === true
            ? "停用后将暂停所有触发，不影响正在运行的任务。"
            : "启用后将恢复触发。"
        }
        confirmText={toggleTarget?.enabled === true ? "确认停用" : "确认启用"}
        submitting={updatePipeline.isPending}
        error={updatePipeline.error}
        onConfirm={() => {
          if (toggleTarget === null) {
            return;
          }
          void updatePipeline
            .mutateAsync({
              id: toggleTarget.id,
              payload: {
                enabled: !toggleTarget.enabled,
                version: toggleTarget.version,
                confirmed: true,
              },
            })
            .then(() => setToggleTarget(null));
        }}
      />

      {/* 删除确认 */}
      <ConfirmDialog
        open={deleteTarget !== null}
        onOpenChange={(next) => {
          if (!next) {
            setDeleteTarget(null);
          }
        }}
        title="删除这条流水线？"
        description="删除后该流水线不可再触发，运行历史将保留。"
        destructive
        confirmText="确认删除"
        submitting={deletePipeline.isPending}
        error={deletePipeline.error}
        onConfirm={() => {
          if (deleteTarget === null) {
            return;
          }
          void deletePipeline
            .mutateAsync({ id: deleteTarget.id, version: deleteTarget.version, confirmed: true })
            .then(() => setDeleteTarget(null));
        }}
      />
    </div>
  );
}

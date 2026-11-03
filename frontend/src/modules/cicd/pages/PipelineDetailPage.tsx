/**
 * 流水线详情（`/ci/pipelines/:id`）—— ⭐ 本模块的主页面（`07-ui-pages.md` §四）。
 *
 * ## 四段
 *
 * ```text
 * [头部]   名称 · 仓库 · 执行器 · 修订 #N · 启用 badge        [立即运行] [删除]
 * [编辑区] YAML 编辑器（等宽 + 行号）+ [保存]        ← Can ci:pipeline:manage
 * [触发区] 触发配置的结构化表单（TriggersForm）      ← 同上
 * [历史区] 运行历史（端点 12 按 pipelineId 过滤 —— 复用 RunsTable）
 * ```
 *
 * ## ⚠️⚠️ 只读档（本模块**唯一**的「禁用 + 说明」—— §4.3）
 *
 * 判据（M12 §4.2）：「用户看得见结果、但不该动它」→ **禁用 + 说明**。
 * YAML 内容对「只有 view」的人是**必要的可见事实**（它是运行的可解释性），
 * 只是不能改 —— 所以**不能整块隐藏**。
 *
 * ## ⚠️ 保存失败时**保留编辑区内容**（§4.2）
 *
 * 400（`CI_YAML_INVALID` / `CI_YAML_FORBIDDEN_SYNTAX` / `CI_DEFINITION_INVALID`）
 * 直出后端 message（含「第 N 行第 M 列」）；**不清空编辑器** ——
 * 「最让人恼火的错误处理」就是让用户重打一遍（M13 §3.7 同款纪律）。
 *
 * ## ⚠️ 409 `CI_VERSION_CONFLICT`：**不自动覆盖、不自动重试**
 *
 * 只给「重新载入」按钮（点它先二次确认「未保存的改动将丢失」）。
 */
import { RefreshCw, Save } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";
import { CodeEditor } from "@/components/code-editor/code-editor";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { Switch } from "@/components/ui/switch";

import { RunsTable } from "../components/RunsTable";
import { TriggersForm } from "../components/TriggersForm";
import { TriggerRunDialog, type TriggerTarget } from "../components/TriggerRunDialog";
import {
  CI_PAGE_SIZE,
  useDeletePipeline,
  usePipeline,
  useRuns,
  useRunners,
  useUpdatePipeline,
} from "../hooks/use-cicd";
import { formatCiTime, formatRelativeTime } from "../lib/ci-display";
import { CI_VERSION_CONFLICT, describeCiError } from "../lib/ci-error-messages";
import { CI_PERMISSIONS } from "../permissions";
import type { PipelineTriggers } from "../types";

/** 是否至少启用一种触发（不变式 4 的前端提前告知）。 */
function hasAnyTrigger(triggers: PipelineTriggers): boolean {
  return triggers.manual || triggers.webhook !== null || triggers.schedule !== null;
}

export function PipelineDetailPage() {
  const params = useParams();
  const navigate = useNavigate();
  const pipelineId = Number(params.id);
  const { can } = usePermission();
  const canManage = can(CI_PERMISSIONS.PIPELINE_MANAGE);
  const canTrigger = can(CI_PERMISSIONS.RUN_TRIGGER);

  const detail = usePipeline(Number.isFinite(pipelineId) ? pipelineId : null);
  const runners = useRunners();
  const updatePipeline = useUpdatePipeline();
  const deletePipeline = useDeletePipeline();

  const [historyPage, setHistoryPage] = useState(1);
  const history = useRuns({ pipelineId }, historyPage, false);

  // ── 可编辑态（⚠️ 由服务端数据播种；保存成功后随 version 变化重新播种）──
  const [yamlText, setYamlText] = useState("");
  const [triggers, setTriggers] = useState<PipelineTriggers>({
    manual: true,
    webhook: null,
    schedule: null,
  });
  const [runnerServerId, setRunnerServerId] = useState<number | null>(null);
  const [enabled, setEnabled] = useState(true);
  /** 已播种的版本（⚠️ 用它判断「要不要重新播种」，而不是每次 data 变化都覆盖用户输入）。 */
  const seededVersion = useRef<number | null>(null);

  useEffect(() => {
    const data = detail.data;
    if (data === undefined || seededVersion.current === data.version) {
      return;
    }
    seededVersion.current = data.version;
    setYamlText(data.yamlText);
    setTriggers(data.triggers);
    setRunnerServerId(data.runnerServerId);
    setEnabled(data.enabled);
  }, [detail.data]);

  const [triggerOpen, setTriggerOpen] = useState(false);
  const [deleteOpen, setDeleteOpen] = useState(false);
  const [reloadOpen, setReloadOpen] = useState(false);

  const runnerRecords = runners.data?.data ?? [];
  const saveDisabled =
    !canManage ||
    detail.data === undefined ||
    yamlText.trim() === "" ||
    runnerServerId === null ||
    !hasAnyTrigger(triggers);

  /** 版本冲突（409）—— 页面据此渲染「重新载入」。 */
  const versionConflict =
    updatePipeline.isError &&
    (updatePipeline.error as { code?: string } | null)?.code === CI_VERSION_CONFLICT;

  async function save() {
    const data = detail.data;
    if (data === undefined || runnerServerId === null || saveDisabled) {
      return;
    }
    await updatePipeline.mutateAsync({
      id: data.id,
      payload: {
        yamlText,
        triggers,
        runnerServerId,
        enabled,
        version: data.version,
        confirmed: true,
      },
    });
  }

  /**
   * 重新载入（⚠️ 不自动覆盖、不自动重试 —— 由用户确认后显式触发）。
   *
   * ⚠️ 必须**清掉播种版本**：否则「版本号没变」时 `useEffect` 会认为无需播种，
   * 编辑区仍留着用户的旧内容（重新载入看起来没生效）。
   */
  async function reload() {
    seededVersion.current = null;
    updatePipeline.reset();
    await detail.refetch();
    setReloadOpen(false);
  }

  if (detail.isLoading) {
    return <p className="text-muted-foreground text-sm">加载中…</p>;
  }

  if (detail.isError || detail.data === undefined) {
    return (
      <Alert variant="destructive">
        <AlertTitle>无法打开这条流水线</AlertTitle>
        <AlertDescription className="space-y-2">
          <p>{describeCiError(detail.error)}</p>
          <Link className="text-xs underline" to="/ci">
            返回流水线列表
          </Link>
        </AlertDescription>
      </Alert>
    );
  }

  const data = detail.data;
  const triggerTarget: TriggerTarget = {
    id: data.id,
    name: data.name,
    revisionNo: data.revisionNo,
    runnerServerId: data.runnerServerId,
    runnerServerName: data.runnerServerName,
  };

  return (
    <div className="space-y-5">
      {/* ① 头部 */}
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="space-y-1">
          <div className="flex items-center gap-2">
            <h1 className="text-xl font-semibold tracking-tight">{data.name}</h1>
            <Badge variant={data.enabled ? "default" : "secondary"}>
              {data.enabled ? "启用" : "已停用"}
            </Badge>
            <Badge variant="outline">修订 #{data.revisionNo}</Badge>
          </div>
          <p className="text-muted-foreground text-xs">
            仓库 {data.repositoryName ?? `#${data.repositoryId}`} · 执行器{" "}
            {data.runnerServerName ?? `#${data.runnerServerId}（名称不可用）`} · 更新于{" "}
            <span title={formatCiTime(data.updatedAt)}>{formatRelativeTime(data.updatedAt)}</span>
          </p>
        </div>
        <div className="flex gap-2">
          <Button size="sm" variant="outline" asChild>
            <Link to="/ci">返回列表</Link>
          </Button>
          {canTrigger ? (
            <Button size="sm" onClick={() => setTriggerOpen(true)}>
              立即运行
            </Button>
          ) : null}
          <Can permission={CI_PERMISSIONS.PIPELINE_MANAGE}>
            <Button size="sm" variant="outline" onClick={() => setDeleteOpen(true)}>
              删除
            </Button>
          </Can>
        </div>
      </div>

      {/* ② 编辑区 */}
      <div className="space-y-2">
        <div className="flex items-center justify-between">
          <Label htmlFor="pipeline-yaml">定义（YAML）</Label>
          <div className="flex items-center gap-2">
            <Can permission={CI_PERMISSIONS.PIPELINE_MANAGE}>
              <label className="flex items-center gap-1.5 text-xs">
                <Switch
                  aria-label="启用流水线"
                  checked={enabled}
                  onCheckedChange={setEnabled}
                  disabled={updatePipeline.isPending}
                />
                {enabled ? "启用" : "停用"}
              </label>
              <Button
                size="sm"
                disabled={saveDisabled || updatePipeline.isPending}
                onClick={() => void save()}
              >
                <Save className="mr-1 size-3.5" />
                {updatePipeline.isPending ? "保存中…" : "保存"}
              </Button>
            </Can>
          </div>
        </div>

        {!canManage ? (
          <p className="text-muted-foreground text-xs">
            你没有编辑权限（需要 ci:pipeline:manage）—— 以下为当前定义，只读。
          </p>
        ) : null}

        <CodeEditor
          id="pipeline-yaml"
          value={yamlText}
          onChange={setYamlText}
          minHeight={480}
          disabled={!canManage}
          ariaLabel="流水线定义（YAML）"
        />

        <p className="text-muted-foreground text-xs">
          平台不支持 YAML 锚点（&amp;）/ 别名（*）/ 类型标签（!!）—— 需要复用时请把写法展开。
        </p>

        {updatePipeline.isError ? (
          <Alert variant="destructive">
            <AlertTitle>
              {versionConflict ? "定义已被他人保存" : "保存失败（你的内容没有被清空）"}
            </AlertTitle>
            <AlertDescription className="space-y-2">
              <p>{describeCiError(updatePipeline.error)}</p>
              {versionConflict ? (
                <Button size="sm" variant="outline" onClick={() => setReloadOpen(true)}>
                  <RefreshCw className="mr-1 size-3.5" />
                  重新载入
                </Button>
              ) : null}
            </AlertDescription>
          </Alert>
        ) : null}
      </div>

      {/* ③ 触发区 */}
      <div className="space-y-2">
        <Label>触发</Label>
        <TriggersForm value={triggers} onChange={setTriggers} disabled={!canManage} />
      </div>

      {/* ④ 执行器（与触发一起保存 —— 同一份定义的一部分） */}
      <div className="w-72 space-y-1">
        <Label htmlFor="pipeline-runner-detail">执行器</Label>
        <Select
          value={runnerServerId === null ? "" : String(runnerServerId)}
          disabled={!canManage}
          onValueChange={(value) => setRunnerServerId(Number(value))}
        >
          <SelectTrigger id="pipeline-runner-detail">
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
        <p className="text-muted-foreground text-xs">
          改执行器与改定义一样，保存后成为新修订（修订号 +1）。
        </p>
      </div>

      {/* ⑤ 历史区 */}
      <div className="space-y-2">
        <div className="flex items-center justify-between">
          <Label>运行历史</Label>
          <Link className="text-muted-foreground text-xs hover:underline" to="/ci/runs">
            查看全部运行
          </Link>
        </div>
        <RunsTable
          runs={history.data?.records ?? []}
          loading={history.isLoading}
          error={history.isError ? { message: describeCiError(history.error) } : null}
          emptyText="这条流水线还没有运行记录。"
          showPipelineColumn={false}
          onRetry={() => void history.refetch()}
          pagination={{
            page: historyPage,
            pageSize: CI_PAGE_SIZE,
            total: history.data?.total ?? 0,
            onPageChange: setHistoryPage,
          }}
        />
      </div>

      {/* 触发（模块内组件 —— 与列表页共用） */}
      <TriggerRunDialog
        open={triggerOpen}
        onOpenChange={setTriggerOpen}
        target={triggerTarget}
        onTriggered={(runId) => navigate(`/ci/runs/${runId}`)}
      />

      {/* 版本冲突后的重新载入（⚠️ 先确认「未保存的改动将丢失」） */}
      <ConfirmDialog
        open={reloadOpen}
        onOpenChange={setReloadOpen}
        title="重新载入最新定义？"
        description="未保存的改动将丢失 —— 服务端已是别人保存的版本。"
        destructive
        confirmText="重新载入"
        onConfirm={() => void reload()}
      />

      {/* 删除 */}
      <ConfirmDialog
        open={deleteOpen}
        onOpenChange={setDeleteOpen}
        title="删除这条流水线？"
        description="运行历史与修订会保留；定义不再可触发（软删）。"
        destructive
        confirmText="确认删除"
        submitting={deletePipeline.isPending}
        error={deletePipeline.error}
        onConfirm={() => {
          void deletePipeline
            .mutateAsync({ id: data.id, version: data.version, confirmed: true })
            .then(() => navigate("/ci"));
        }}
      />

      {/* ⚠️ 保存成功的提示：只说事实（修订号已变），不假装「实时生效」 */}
      {updatePipeline.isSuccess ? (
        <p className="text-xs text-emerald-600">
          已保存为修订 #{data.revisionNo}（更新于 {formatRelativeTime(data.updatedAt)}）。
        </p>
      ) : null}
    </div>
  );
}

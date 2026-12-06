/**
 * 数据集（`/reports/datasets`）—— {@code 07} §二。
 *
 * ⚠️ 「校验」按钮需要 `report:run`（它**真的连库**）；没有 run 的人看不到它。
 * ⚠️ 未校验的行**醒目** —— 未校验的数据集渲染会 400。
 */
import { useQuery } from "@tanstack/react-query";
import { Pencil, Plus, ShieldCheck, Trash2 } from "lucide-react";
import { useState } from "react";
import { Link } from "react-router-dom";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { usePermission } from "@/app/permissions/permission-context";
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
import { formatAbsoluteTime, formatRelativeTime } from "@/lib/time-format";
// ⚠️ 跨模块 import：M22 的「AI 起草」按钮（`Nexora_AI/07-ui-pages.md` §五）。
//    只 import 一个组件，不 import 它的 api/hooks —— 依赖面收窄到「一个 UI 入口」。
import { AiReportDraftButton } from "@/modules/ai/components/AiReportDraftButton";
import { toDatasetFormValues } from "@/modules/ai/lib/report-draft";
import { useConnectionOptions } from "@/modules/database/hooks/use-database";
import { projectApi } from "@/modules/project/api";

import {
  REPORT_PAGE_SIZE,
  useCreateDataset,
  useDatasets,
  useDeleteDataset,
  useUpdateDataset,
  useValidateDataset,
} from "../hooks/use-report";
import { describeReportError } from "../lib/report-error-messages";
import { REPORT_PERMISSIONS } from "../permissions";
import type { Dataset } from "../types";

const schema = z.object({
  name: z.string().min(1, "请填写名称").max(64, "名称不能超过 64 个字符"),
  connectionId: z.string().regex(/^\d+$/, "请选择数据库连接"),
  projectId: z.string(),
  sqlText: z.string().min(1, "请填写 SQL").max(20000, "SQL 不能超过 20000 字符"),
  description: z.string().max(200, "描述不能超过 200 个字符"),
});

type Values = z.infer<typeof schema>;

const EMPTY: Values = { name: "", connectionId: "", projectId: "", sqlText: "", description: "" };

export function DatasetsPage() {
  const { can } = usePermission();
  const canViewProjects = can("project:view");
  const [keyword, setKeyword] = useState<string | null>(null);
  const [page, setPage] = useState(1);
  const datasets = useDatasets(keyword, page);
  const connections = useConnectionOptions();
  const projects = useQuery({
    queryKey: ["report", "projects"],
    queryFn: async () => (await projectApi.list({ status: "ACTIVE", page: 1, pageSize: 100 })).data,
    enabled: canViewProjects,
  });
  const createDataset = useCreateDataset();
  const updateDataset = useUpdateDataset();
  const deleteDataset = useDeleteDataset();
  const validateDataset = useValidateDataset();

  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<Dataset | null>(null);
  const [pendingDelete, setPendingDelete] = useState<Dataset | null>(null);
  const [message, setMessage] = useState<string | null>(null);

  const connectionList = connections.data?.records ?? [];
  const connectionMap = new Map(connectionList.map((c) => [c.id, c]));
  const projectList = projects.data?.records ?? [];
  const projectNameById = new Map(projectList.map((p) => [p.id, p.name]));
  const records = datasets.data?.records ?? [];

  const openCreate = () => {
    setEditing(null);
    createDataset.reset();
    updateDataset.reset();
    setFormOpen(true);
  };

  const openEdit = (dataset: Dataset) => {
    setEditing(dataset);
    createDataset.reset();
    updateDataset.reset();
    setFormOpen(true);
  };

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-semibold tracking-tight">数据集</h1>
        <Can permission={REPORT_PERMISSIONS.MANAGE}>
          <Button onClick={openCreate}>
            <Plus />
            新建数据集
          </Button>
        </Can>
      </div>

      <Input
        className="w-64"
        placeholder="搜索名称…"
        value={keyword ?? ""}
        onChange={(event) => {
          setKeyword(event.target.value === "" ? null : event.target.value);
          setPage(1);
        }}
      />

      {message !== null ? (
        <Alert>
          <AlertDescription>{message}</AlertDescription>
        </Alert>
      ) : null}

      <DataTable
        columns={[
          {
            key: "name",
            header: "名称",
            cell: (dataset: Dataset) => <span className="font-medium">{dataset.name}</span>,
          },
          {
            key: "connection",
            header: "连接",
            cell: (dataset) => {
              const conn = connectionMap.get(dataset.connectionId);
              return (
                <span className="text-sm">
                  {conn ? `${conn.name}（${conn.host}）` : `#${dataset.connectionId}`}
                </span>
              );
            },
          },
          {
            key: "project",
            header: "所属项目",
            cell: (dataset) =>
              dataset.projectId != null ? (
                <Link className="text-xs underline" to={`/projects/${dataset.projectId}`}>
                  {projectNameById.get(dataset.projectId) ?? `项目 #${dataset.projectId}`}
                </Link>
              ) : (
                <span className="text-muted-foreground text-xs">—</span>
              ),
          },
          {
            key: "columns",
            header: "列数",
            cell: (dataset) => (
              <span className="text-sm">{dataset.validated ? dataset.columns.length : "—"}</span>
            ),
          },
          {
            key: "charts",
            header: "图表数",
            cell: (dataset) => <span className="text-sm">{dataset.chartCount}</span>,
          },
          {
            key: "validated",
            header: "校验",
            cell: (dataset) =>
              dataset.validated ? (
                <Badge variant="outline">
                  <span className="text-emerald-600">
                    已校验（{formatRelativeTime(dataset.validatedAt)}）
                  </span>
                </Badge>
              ) : (
                <Badge variant="outline">
                  <span className="text-amber-600">未校验</span>
                </Badge>
              ),
          },
          {
            key: "updatedAt",
            header: "更新于",
            cell: (dataset) => (
              <span
                className="text-muted-foreground text-xs"
                title={formatAbsoluteTime(dataset.updatedAt)}
              >
                {formatRelativeTime(dataset.updatedAt)}
              </span>
            ),
          },
          {
            key: "actions",
            header: "操作",
            cell: (dataset) => (
              <div className="flex items-center gap-1">
                <Can permission={REPORT_PERMISSIONS.RUN}>
                  <Button
                    size="sm"
                    variant="ghost"
                    onClick={() =>
                      validateDataset.mutate(
                        { id: dataset.id, params: {} },
                        {
                          onSuccess: (result) =>
                            setMessage(
                              `校验通过：${result.columns.length} 列（${result.columns
                                .map((column) => `${column.name}:${column.kind}`)
                                .join("、")}）`,
                            ),
                          onError: (error) => setMessage(describeReportError(error)),
                        },
                      )
                    }
                  >
                    <ShieldCheck />
                    校验
                  </Button>
                </Can>
                <Can permission={REPORT_PERMISSIONS.MANAGE}>
                  <Button size="sm" variant="ghost" onClick={() => openEdit(dataset)}>
                    <Pencil />
                    编辑
                  </Button>
                  <Button size="sm" variant="ghost" onClick={() => setPendingDelete(dataset)}>
                    <Trash2 />
                    删除
                  </Button>
                </Can>
              </div>
            ),
          },
        ]}
        rows={records}
        rowKey={(dataset) => dataset.id}
        loading={datasets.isLoading}
        error={datasets.error}
        emptyText="暂无数据集"
        onRetry={() => void datasets.refetch()}
        pagination={{
          page,
          pageSize: REPORT_PAGE_SIZE,
          total: datasets.data?.total ?? 0,
          onPageChange: setPage,
        }}
      />

      <FormDialog
        key={editing ? `edit-dataset-${editing.id}` : "create-dataset"}
        open={formOpen}
        onOpenChange={(open) => {
          setFormOpen(open);
          if (!open) {
            setEditing(null);
          }
        }}
        title={editing ? `编辑数据集 · ${editing.name}` : "新建数据集"}
        schema={schema}
        defaultValues={
          editing
            ? {
                name: editing.name,
                connectionId: String(editing.connectionId),
                projectId: editing.projectId != null ? String(editing.projectId) : "",
                sqlText: editing.sqlText,
                description: editing.description ?? "",
              }
            : EMPTY
        }
        submitting={createDataset.isPending || updateDataset.isPending}
        error={editing ? updateDataset.error : createDataset.error}
        onSubmit={(values) => {
          const parsedProjectId = values.projectId === "" ? null : Number(values.projectId);
          if (editing) {
            updateDataset.mutate(
              {
                id: editing.id,
                body: {
                  name: values.name,
                  description: values.description === "" ? null : values.description,
                  connectionId: Number(values.connectionId),
                  projectId: parsedProjectId ?? undefined,
                  clearProject: parsedProjectId === null && editing.projectId != null,
                  sqlText: values.sqlText,
                  version: editing.version,
                  confirmed: true,
                },
              },
              {
                onSuccess: () => {
                  setFormOpen(false);
                  setEditing(null);
                },
              },
            );
            return;
          }
          createDataset.mutate(
            {
              name: values.name,
              description: values.description === "" ? null : values.description,
              connectionId: Number(values.connectionId),
              projectId: parsedProjectId,
              sqlText: values.sqlText,
              confirmed: true,
            },
            { onSuccess: () => setFormOpen(false) },
          );
        }}
      >
        {(form) => (
          <>
            {/* ⚠️ AI 起草只预填名称/SQL/描述 —— 维度与图表类型属于「图表」，不属于数据集 */}
            <div className="flex items-center justify-between rounded-md border border-dashed p-2">
              <span className="text-xs text-muted-foreground">AI 辅助起草</span>
              <AiReportDraftButton
                connectionId={
                  /^\d+$/.test(form.watch("connectionId"))
                    ? Number(form.watch("connectionId"))
                    : null
                }
                onDraft={(draft) => {
                  const values = toDatasetFormValues(draft);
                  form.setValue("name", values.name, { shouldValidate: true });
                  form.setValue("sqlText", values.sqlText, { shouldValidate: true });
                  form.setValue("description", values.description);
                }}
              />
            </div>
            <div className="space-y-2">
              <Label htmlFor="dataset-name">名称</Label>
              <Input id="dataset-name" {...form.register("name")} />
              {form.formState.errors.name ? (
                <p className="text-destructive text-xs">{form.formState.errors.name.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="dataset-connection">数据库连接</Label>
              <Select
                value={form.watch("connectionId")}
                onValueChange={(value) =>
                  form.setValue("connectionId", value, { shouldValidate: true })
                }
              >
                <SelectTrigger id="dataset-connection">
                  <SelectValue placeholder="选择数据库连接" />
                </SelectTrigger>
                <SelectContent>
                  {connectionList.map((conn) => (
                    <SelectItem key={conn.id} value={String(conn.id)}>
                      {conn.name}（{conn.host}:{conn.port}/{conn.databaseName}）
                    </SelectItem>
                  ))}
                  {editing && !connectionList.some((c) => c.id === editing.connectionId) ? (
                    <SelectItem value={String(editing.connectionId)}>
                      连接 #{editing.connectionId}
                    </SelectItem>
                  ) : null}
                </SelectContent>
              </Select>
              {form.formState.errors.connectionId ? (
                <p className="text-destructive text-xs">
                  {form.formState.errors.connectionId.message}
                </p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="dataset-project">所属项目（可选）</Label>
              <Select
                value={form.watch("projectId") || "none"}
                onValueChange={(value) =>
                  form.setValue("projectId", value === "none" ? "" : value)
                }
              >
                <SelectTrigger id="dataset-project">
                  <SelectValue placeholder="不关联项目" />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="none">不关联</SelectItem>
                  {projectList.map((project) => (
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
            <div className="space-y-2">
              <Label htmlFor="dataset-sql">SQL（支持 :name 命名参数）</Label>
              <textarea
                id="dataset-sql"
                className="border-input bg-background h-32 w-full rounded-md border p-2 font-mono text-xs"
                {...form.register("sqlText")}
              />
              {form.formState.errors.sqlText ? (
                <p className="text-destructive text-xs">{form.formState.errors.sqlText.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="dataset-description">描述（可空）</Label>
              <Input id="dataset-description" {...form.register("description")} />
            </div>
          </>
        )}
      </FormDialog>

      <ConfirmDialog
        open={pendingDelete !== null}
        onOpenChange={(open) => {
          if (!open) {
            setPendingDelete(null);
            deleteDataset.reset();
          }
        }}
        title="删除数据集？"
        destructive
        confirmText="确认删除"
        description={
          pendingDelete === null ? null : (
            <>
              将删除「{pendingDelete.name}」。
              {pendingDelete.chartCount > 0 ? (
                <strong>它仍被 {pendingDelete.chartCount} 个图表引用，无法直接删除。</strong>
              ) : null}
            </>
          )
        }
        submitting={deleteDataset.isPending}
        error={deleteDataset.error}
        onConfirm={() => {
          if (pendingDelete === null) {
            return;
          }
          deleteDataset.mutate(
            { id: pendingDelete.id, confirmed: true },
            { onSuccess: () => setPendingDelete(null) },
          );
        }}
      />
    </div>
  );
}

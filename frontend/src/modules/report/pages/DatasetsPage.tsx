/**
 * 数据集（`/reports/datasets`）—— {@code 07} §二。
 *
 * ⚠️ 「校验」按钮需要 `report:run`（它**真的连库**）；没有 run 的人看不到它。
 * ⚠️ 未校验的行**醒目** —— 未校验的数据集渲染会 400。
 */
import { Plus, ShieldCheck, Trash2 } from "lucide-react";
import { useState } from "react";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { DataTable } from "@/components/data-table";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { FormDialog } from "@/components/form/form-dialog";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { formatAbsoluteTime, formatRelativeTime } from "@/lib/time-format";
// ⚠️ 跨模块 import：M22 的「AI 起草」按钮（`Nexora_AI/07-ui-pages.md` §五）。
//    只 import 一个组件，不 import 它的 api/hooks —— 依赖面收窄到「一个 UI 入口」。
//    ⚠️ 前端模块间 import 目前无守卫（ROADMAP TD-11）。
import { AiReportDraftButton } from "@/modules/ai/components/AiReportDraftButton";
import { toDatasetFormValues } from "@/modules/ai/lib/report-draft";

import {
  REPORT_PAGE_SIZE,
  useCreateDataset,
  useDatasets,
  useDeleteDataset,
  useValidateDataset,
} from "../hooks/use-report";
import { describeReportError } from "../lib/report-error-messages";
import { REPORT_PERMISSIONS } from "../permissions";
import type { Dataset } from "../types";

const schema = z.object({
  name: z.string().min(1, "请填写名称").max(64, "名称不能超过 64 个字符"),
  connectionId: z.string().regex(/^\d+$/, "请填写数据库连接 id（来自「数据库」页）"),
  sqlText: z.string().min(1, "请填写 SQL").max(20000, "SQL 不能超过 20000 字符"),
  description: z.string().max(200, "描述不能超过 200 个字符"),
});

type Values = z.infer<typeof schema>;

const EMPTY: Values = { name: "", connectionId: "", sqlText: "", description: "" };

export function DatasetsPage() {
  const [keyword, setKeyword] = useState<string | null>(null);
  const [page, setPage] = useState(1);
  const datasets = useDatasets(keyword, page);
  const createDataset = useCreateDataset();
  const deleteDataset = useDeleteDataset();
  const validateDataset = useValidateDataset();

  const [formOpen, setFormOpen] = useState(false);
  const [pendingDelete, setPendingDelete] = useState<Dataset | null>(null);
  const [message, setMessage] = useState<string | null>(null);

  const records = datasets.data?.records ?? [];

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">数据集</h1>
          <p className="text-muted-foreground text-sm">
            数据集 = 一条只读 SQL + 参数 + 列快照。⚠️ 校验会真的连库试跑一次。
          </p>
        </div>
        <Can permission={REPORT_PERMISSIONS.MANAGE}>
          <Button onClick={() => setFormOpen(true)}>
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
            cell: (dataset) => <span className="text-sm">#{dataset.connectionId}</span>,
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
        emptyText="还没有数据集 —— 数据集是报表的取数单元（一条只读 SQL）。"
        onRetry={() => void datasets.refetch()}
        pagination={{
          page,
          pageSize: REPORT_PAGE_SIZE,
          total: datasets.data?.total ?? 0,
          onPageChange: setPage,
        }}
      />

      <FormDialog
        open={formOpen}
        onOpenChange={setFormOpen}
        title="新建数据集"
        description="⚠️ 建完要「校验」一次才能被图表渲染。"
        schema={schema}
        defaultValues={EMPTY}
        submitting={createDataset.isPending}
        error={createDataset.error}
        onSubmit={(values) => {
          createDataset.mutate(
            {
              name: values.name,
              description: values.description === "" ? null : values.description,
              connectionId: Number(values.connectionId),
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
              <span className="text-xs text-muted-foreground">
                不知道怎么写？让 AI 起草一版（草稿不会保存，仍要你自己校验）
              </span>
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
              <Label htmlFor="dataset-connection">数据库连接 id</Label>
              <Input id="dataset-connection" placeholder="1" {...form.register("connectionId")} />
              <p className="text-muted-foreground text-xs">
                ⚠️ 连接在「数据库」页管理（本模块只存 id，凭据不出 M17）。
              </p>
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
                <strong>它仍被 {pendingDelete.chartCount} 个图表引用 —— 后端会拒绝（409）。</strong>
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

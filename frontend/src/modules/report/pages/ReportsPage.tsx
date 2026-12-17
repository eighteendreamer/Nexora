/**
 * 报表（`/reports`）—— {@code 07} §三（⭐ 主页面）。
 *
 * ⚠️⚠️ 三处「必须说出来」的警告（源截断 / 分组截断 / 非数字跳过）——
 * 少任何一条，用户都会把「前 N 行的和」当成「总和」。
 */
import { Download, Pencil, Play, Plus, Trash2 } from "lucide-react";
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
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { useErrorToast } from "@/lib/use-error-toast";

import { ChartRenderer } from "../components/ChartRenderer";
import {
  REPORT_PAGE_SIZE,
  useChartData,
  useCharts,
  useCreateChart,
  useDatasets,
  useDeleteChart,
  useUpdateChart,
} from "../hooks/use-report";
import { exportCsv } from "../api";
import { describeReportError } from "../lib/report-error-messages";
import { describeWarnings, formatChartType } from "../lib/report-display";
import { REPORT_PERMISSIONS } from "../permissions";
import type { AggregateType, Chart, ChartType } from "../types";

const CHART_TYPES: ChartType[] = [
  "TABLE",
  "LINE",
  "BAR",
  "AREA",
  "PIE",
  "FUNNEL",
  "KPI",
  "RANKING",
];
const AGGREGATES: AggregateType[] = ["SUM", "AVG", "COUNT", "MIN", "MAX"];

const schema = z.object({
  name: z.string().min(1, "请填写名称").max(64, "名称不能超过 64 个字符"),
  datasetId: z.string().regex(/^\d+$/, "请选择数据集"),
  chartType: z.string().min(1),
  groupBy: z.string(),
  metricField: z.string(),
  aggregate: z.string().min(1),
});

type Values = z.infer<typeof schema>;
const EMPTY: Values = {
  name: "",
  datasetId: "",
  chartType: "BAR",
  groupBy: "name",
  metricField: "id",
  aggregate: "SUM",
};

export function ReportsPage() {
  const [page, setPage] = useState(1);
  const charts = useCharts(null, page);
  const datasets = useDatasets(null, 1);
  const createChart = useCreateChart();
  const updateChart = useUpdateChart();
  const deleteChart = useDeleteChart();
  const chartData = useChartData();

  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<Chart | null>(null);
  const [pendingDelete, setPendingDelete] = useState<Chart | null>(null);
  const [selected, setSelected] = useState<Chart | null>(null);
  const [message, setMessage] = useState<unknown>(null);

  const datasetList = datasets.data?.records ?? [];

  // 「运行报表 / 导出 CSV」失败的提示走全局消息提示（2026-12-17 口径），页面上不再出现红条。
  useErrorToast(message, message === null ? undefined : describeReportError(message));

  const openCreate = () => {
    setEditing(null);
    createChart.reset();
    updateChart.reset();
    setFormOpen(true);
  };

  const openEdit = (chart: Chart) => {
    setEditing(chart);
    createChart.reset();
    updateChart.reset();
    setFormOpen(true);
  };

  const run = (chart: Chart) =>
    chartData.mutate(
      { id: chart.id, params: {} },
      {
        onSuccess: () => {
          setMessage(null);
          setSelected(chart);
        },
        onError: (error) => setMessage(error),
      },
    );

  const data = chartData.data;
  const warnings = data === null || data === undefined ? [] : describeWarnings(data);

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-semibold tracking-tight">报表</h1>
        <Can permission={REPORT_PERMISSIONS.MANAGE}>
          <Button onClick={openCreate}>
            <Plus />
            新建图表
          </Button>
        </Can>
      </div>

      <DataTable
        columns={[
          {
            key: "name",
            header: "名称",
            cell: (chart: Chart) => <span className="font-medium">{chart.name}</span>,
          },
          {
            key: "dataset",
            header: "数据集",
            cell: (chart) => <span className="text-sm">{chart.datasetName ?? "—"}</span>,
          },
          {
            key: "type",
            header: "类型",
            cell: (chart) => <Badge variant="outline">{formatChartType(chart.chartType)}</Badge>,
          },
          {
            key: "dims",
            header: "维度",
            cell: (chart) => <span className="text-sm">{chart.groupBy.join("、") || "—"}</span>,
          },
          {
            key: "metrics",
            header: "度量",
            cell: (chart) => (
              <span className="text-sm">
                {chart.metrics.map((metric) => metric.label ?? metric.field).join("、") || "—"}
              </span>
            ),
          },
          {
            key: "actions",
            header: "操作",
            cell: (chart) => (
              <div className="flex items-center gap-1">
                <Can permission={REPORT_PERMISSIONS.RUN}>
                  <Button size="sm" variant="ghost" onClick={() => run(chart)}>
                    <Play />
                    运行
                  </Button>
                </Can>
                <Can permission={REPORT_PERMISSIONS.EXPORT}>
                  <Button
                    size="sm"
                    variant="ghost"
                    onClick={() =>
                      void exportCsv(chart.id, {})
                        .then((blob) => {
                          const url = URL.createObjectURL(blob);
                          const link = document.createElement("a");
                          link.href = url;
                          link.download = `chart-${chart.id}.csv`;
                          link.click();
                          URL.revokeObjectURL(url);
                        })
                        .catch((error) => setMessage(error))
                    }
                  >
                    <Download />
                    导出
                  </Button>
                </Can>
                <Can permission={REPORT_PERMISSIONS.MANAGE}>
                  <Button size="sm" variant="ghost" onClick={() => openEdit(chart)}>
                    <Pencil />
                    编辑
                  </Button>
                  <Button size="sm" variant="ghost" onClick={() => setPendingDelete(chart)}>
                    <Trash2 />
                    删除
                  </Button>
                </Can>
              </div>
            ),
          },
        ]}
        rows={charts.data?.records ?? []}
        rowKey={(chart) => chart.id}
        loading={charts.isLoading}
        error={charts.error}
        emptyText="暂无图表"
        onRetry={() => void charts.refetch()}
        pagination={{
          page,
          pageSize: REPORT_PAGE_SIZE,
          total: charts.data?.total ?? 0,
          onPageChange: setPage,
        }}
      />

      {data !== null && data !== undefined ? (
        <div className="space-y-2 rounded-md border p-4">
          <div className="flex items-center justify-between">
            <h2 className="font-medium">
              {selected?.name ?? "渲染结果"}（{formatChartType(data.chartType)}）
            </h2>
            <span className="text-muted-foreground text-xs">
              {data.totalRows} 行 · 源 {data.sourceRows} 行 · {data.elapsedMillis}ms
            </span>
          </div>
          {warnings.map((warning) => (
            <Alert key={warning}>
              <AlertDescription>{warning}</AlertDescription>
            </Alert>
          ))}
          <ChartRenderer data={data} />
        </div>
      ) : null}

      <FormDialog
        key={editing ? `edit-chart-${editing.id}` : "create-chart"}
        open={formOpen}
        onOpenChange={(open) => {
          setFormOpen(open);
          if (!open) {
            setEditing(null);
          }
        }}
        title={editing ? `编辑图表 · ${editing.name}` : "新建图表"}
        schema={schema}
        defaultValues={
          editing
            ? {
                name: editing.name,
                datasetId: String(editing.datasetId),
                chartType: editing.chartType,
                groupBy: editing.groupBy.join(", "),
                metricField: editing.metrics[0]?.field ?? "",
                aggregate: editing.metrics[0]?.aggregate ?? "SUM",
              }
            : EMPTY
        }
        submitting={createChart.isPending || updateChart.isPending}
        error={editing ? updateChart.error : createChart.error}
        onSubmit={(values) => {
          const isTable = values.chartType === "TABLE";
          const groupBy =
            isTable || values.chartType === "KPI"
              ? []
              : values.groupBy
                  .split(",")
                  .map((item) => item.trim())
                  .filter((item) => item !== "");
          const metrics = isTable
            ? []
            : [{ field: values.metricField, aggregate: values.aggregate }];
          if (editing) {
            updateChart.mutate(
              {
                id: editing.id,
                body: {
                  name: values.name,
                  chartType: values.chartType,
                  groupBy,
                  metrics,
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
          createChart.mutate(
            {
              name: values.name,
              datasetId: Number(values.datasetId),
              chartType: values.chartType,
              groupBy,
              metrics,
              confirmed: true,
            },
            { onSuccess: () => setFormOpen(false) },
          );
        }}
      >
        {(form) => {
          const selectedDataset = datasetList.find(
            (item) => String(item.id) === form.watch("datasetId"),
          );
          const validatedColumns = selectedDataset?.validated ? selectedDataset.columns : [];
          return (
            <>
              <div className="space-y-2">
                <Label htmlFor="chart-name">名称</Label>
                <Input id="chart-name" {...form.register("name")} />
                {form.formState.errors.name ? (
                  <p className="text-destructive text-xs">{form.formState.errors.name.message}</p>
                ) : null}
              </div>
              <div className="space-y-2">
                <Label htmlFor="chart-dataset">数据集</Label>
                <Select
                  value={form.watch("datasetId")}
                  disabled={editing !== null}
                  onValueChange={(value) => {
                    form.setValue("datasetId", value, { shouldValidate: true });
                    const picked = datasetList.find((item) => String(item.id) === value);
                    if (picked?.validated && picked.columns.length > 0) {
                      const dimCol = picked.columns.find((c) => c.kind !== "NUMBER");
                      const numCol = picked.columns.find((c) => c.kind === "NUMBER");
                      if (dimCol) {
                        form.setValue("groupBy", dimCol.name);
                      }
                      if (numCol) {
                        form.setValue("metricField", numCol.name);
                      }
                    }
                  }}
                >
                  <SelectTrigger id="chart-dataset">
                    <SelectValue placeholder="选择数据集" />
                  </SelectTrigger>
                  <SelectContent>
                    {datasetList.map((item) => (
                      <SelectItem key={item.id} value={String(item.id)}>
                        {item.name}（{item.validated ? `${item.columns.length} 列` : "未校验"}）
                      </SelectItem>
                    ))}
                    {editing && !datasetList.some((item) => item.id === editing.datasetId) ? (
                      <SelectItem value={String(editing.datasetId)}>
                        {editing.datasetName ?? `数据集 #${editing.datasetId}`}
                      </SelectItem>
                    ) : null}
                  </SelectContent>
                </Select>
                {form.formState.errors.datasetId ? (
                  <p className="text-destructive text-xs">
                    {form.formState.errors.datasetId.message}
                  </p>
                ) : null}
              </div>
              <div className="space-y-2">
                <Label>图表类型</Label>
                <Select
                  value={form.watch("chartType")}
                  onValueChange={(value) => form.setValue("chartType", value)}
                >
                  <SelectTrigger>
                    <SelectValue />
                  </SelectTrigger>
                  <SelectContent>
                    {CHART_TYPES.map((type) => (
                      <SelectItem key={type} value={type}>
                        {formatChartType(type)}
                      </SelectItem>
                    ))}
                  </SelectContent>
                </Select>
              </div>
              <div className="space-y-2">
                <Label htmlFor="chart-group">维度（列名，逗号分隔）</Label>
                <Input id="chart-group" {...form.register("groupBy")} />
                {validatedColumns.length > 0 ? (
                  <div className="flex flex-wrap gap-1">
                    {validatedColumns.map((col) => (
                      <Button
                        key={`dim-${col.name}`}
                        type="button"
                        size="sm"
                        variant="outline"
                        className="h-6 px-2 text-xs"
                        onClick={() => {
                          const current = form
                            .getValues("groupBy")
                            .split(",")
                            .map((s) => s.trim())
                            .filter((s) => s !== "");
                          if (!current.includes(col.name)) {
                            form.setValue("groupBy", [...current, col.name].join(", "));
                          }
                        }}
                      >
                        + {col.name}
                      </Button>
                    ))}
                  </div>
                ) : null}
              </div>
              <div className="grid grid-cols-2 gap-2">
                <div className="space-y-2">
                  <Label htmlFor="chart-metric">度量字段</Label>
                  {validatedColumns.length > 0 ? (
                    <Select
                      value={form.watch("metricField")}
                      onValueChange={(value) => form.setValue("metricField", value)}
                    >
                      <SelectTrigger id="chart-metric">
                        <SelectValue placeholder="选择字段" />
                      </SelectTrigger>
                      <SelectContent>
                        {validatedColumns.map((col) => (
                          <SelectItem key={`metric-${col.name}`} value={col.name}>
                            {col.name}（{col.kind}）
                          </SelectItem>
                        ))}
                      </SelectContent>
                    </Select>
                  ) : (
                    <Input id="chart-metric" {...form.register("metricField")} />
                  )}
                </div>
                <div className="space-y-2">
                  <Label>聚合</Label>
                  <Select
                    value={form.watch("aggregate")}
                    onValueChange={(value) => form.setValue("aggregate", value)}
                  >
                    <SelectTrigger>
                      <SelectValue />
                    </SelectTrigger>
                    <SelectContent>
                      {AGGREGATES.map((aggregate) => (
                        <SelectItem key={aggregate} value={aggregate}>
                          {aggregate}
                        </SelectItem>
                      ))}
                    </SelectContent>
                  </Select>
                </div>
              </div>
            </>
          );
        }}
      </FormDialog>

      <ConfirmDialog
        open={pendingDelete !== null}
        onOpenChange={(open) => {
          if (!open) {
            setPendingDelete(null);
            deleteChart.reset();
          }
        }}
        title="删除图表？"
        destructive
        confirmText="确认删除"
        description={
          pendingDelete ? `将删除图表「${pendingDelete.name}」，引用它的看板会显示已删除。` : null
        }
        submitting={deleteChart.isPending}
        error={deleteChart.error}
        onConfirm={() => {
          if (pendingDelete === null) {
            return;
          }
          deleteChart.mutate(
            { id: pendingDelete.id, confirmed: true },
            { onSuccess: () => setPendingDelete(null) },
          );
        }}
      />
    </div>
  );
}

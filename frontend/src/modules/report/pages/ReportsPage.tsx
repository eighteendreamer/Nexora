/**
 * 报表（`/reports`）—— {@code 07} §三（⭐ 主页面）。
 *
 * ⚠️⚠️ 三处「必须说出来」的警告（源截断 / 分组截断 / 非数字跳过）——
 * 少任何一条，用户都会把「前 N 行的和」当成「总和」。
 */
import { Download, Play, Plus, Trash2 } from "lucide-react";
import { useState } from "react";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { DataTable } from "@/components/data-table";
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

import { ChartRenderer } from "../components/ChartRenderer";
import {
  REPORT_PAGE_SIZE,
  useChartData,
  useCharts,
  useCreateChart,
  useDatasets,
  useDeleteChart,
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
  const deleteChart = useDeleteChart();
  const chartData = useChartData();

  const [formOpen, setFormOpen] = useState(false);
  const [selected, setSelected] = useState<Chart | null>(null);
  const [message, setMessage] = useState<string | null>(null);

  const run = (chart: Chart) =>
    chartData.mutate(
      { id: chart.id, params: {} },
      {
        onSuccess: () => setSelected(chart),
        onError: (error) => setMessage(describeReportError(error)),
      },
    );

  const data = chartData.data;
  const warnings = data === null || data === undefined ? [] : describeWarnings(data);

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">报表</h1>
          <p className="text-muted-foreground text-sm">
            图表 = 数据集 + 类型 + 维度 + 度量。⚠️ 取数需要 <code>report:run</code>。
          </p>
        </div>
        <Can permission={REPORT_PERMISSIONS.MANAGE}>
          <Button onClick={() => setFormOpen(true)}>
            <Plus />
            新建图表
          </Button>
        </Can>
      </div>

      {message !== null ? (
        <Alert variant="destructive">
          <AlertDescription>{message}</AlertDescription>
        </Alert>
      ) : null}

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
                        .catch((error) => setMessage(describeReportError(error)))
                    }
                  >
                    <Download />
                    导出
                  </Button>
                </Can>
                <Can permission={REPORT_PERMISSIONS.MANAGE}>
                  <Button
                    size="sm"
                    variant="ghost"
                    onClick={() => deleteChart.mutate({ id: chart.id, confirmed: true })}
                  >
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
        emptyText="还没有图表 —— 先建一个数据集（并校验），再建图表。"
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
          {data.chartType === "FUNNEL" ? (
            <p className="text-muted-foreground text-xs">
              漏斗按值从大到小排列（与源数据顺序无关）。
            </p>
          ) : null}
          <ChartRenderer data={data} />
        </div>
      ) : null}

      <FormDialog
        open={formOpen}
        onOpenChange={setFormOpen}
        title="新建图表"
        description="⚠️ 类型与维度 / 度量的数量必须搭：TABLE 无维度无度量、KPI 1 度量、PIE/FUNNEL/RANKING 1 维度 1 度量、LINE/BAR/AREA 1–2 维度。"
        schema={schema}
        defaultValues={EMPTY}
        submitting={createChart.isPending}
        error={createChart.error}
        onSubmit={(values) => {
          const isTable = values.chartType === "TABLE";
          createChart.mutate(
            {
              name: values.name,
              datasetId: Number(values.datasetId),
              chartType: values.chartType,
              groupBy:
                isTable || values.chartType === "KPI"
                  ? []
                  : values.groupBy
                      .split(",")
                      .map((item) => item.trim())
                      .filter((item) => item !== ""),
              metrics: isTable ? [] : [{ field: values.metricField, aggregate: values.aggregate }],
              confirmed: true,
            },
            { onSuccess: () => setFormOpen(false) },
          );
        }}
      >
        {(form) => (
          <>
            <div className="space-y-2">
              <Label htmlFor="chart-name">名称</Label>
              <Input id="chart-name" {...form.register("name")} />
              {form.formState.errors.name ? (
                <p className="text-destructive text-xs">{form.formState.errors.name.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label htmlFor="chart-dataset">数据集 id</Label>
              <Input id="chart-dataset" placeholder="1" {...form.register("datasetId")} />
              <p className="text-muted-foreground text-xs">
                可选：
                {(datasets.data?.records ?? [])
                  .map((item) => `${item.id}=${item.name}`)
                  .join("、") || "（还没有数据集）"}
              </p>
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
            </div>
            <div className="grid grid-cols-2 gap-2">
              <div className="space-y-2">
                <Label htmlFor="chart-metric">度量字段</Label>
                <Input id="chart-metric" {...form.register("metricField")} />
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
        )}
      </FormDialog>
    </div>
  );
}

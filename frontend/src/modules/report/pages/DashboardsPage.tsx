/**
 * 看板（`/reports/dashboards`）—— {@code 07} §四。
 *
 * ⚠️ 12 列网格；布局用**列表编排**（不做拖拽 —— §28 禁止低代码 builder）。
 * ⚠️ 单图失败显示该图的错误（不拖垮整块）。
 */
import { ArrowDown, ArrowUp, Pencil, Play, Plus, Trash2 } from "lucide-react";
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
import { useErrorToast } from "@/lib/use-error-toast";

import { ChartRenderer } from "../components/ChartRenderer";
import {
  REPORT_PAGE_SIZE,
  useCharts,
  useCreateDashboard,
  useDashboardData,
  useDashboards,
  useDeleteDashboard,
  useUpdateDashboard,
} from "../hooks/use-report";
import { formatChartType } from "../lib/report-display";
import { describeReportError } from "../lib/report-error-messages";
import { REPORT_PERMISSIONS } from "../permissions";
import type { Dashboard } from "../types";

const schema = z.object({
  name: z.string().min(1, "请填写名称").max(64, "名称不能超过 64 个字符"),
});

type Values = z.infer<typeof schema>;
const EMPTY: Values = { name: "" };

export function DashboardsPage() {
  const [page, setPage] = useState(1);
  const dashboards = useDashboards(page);
  const chartsQuery = useCharts(null, 1);
  const createDashboard = useCreateDashboard();
  const updateDashboard = useUpdateDashboard();
  const deleteDashboard = useDeleteDashboard();
  const dashboardData = useDashboardData();

  const [formOpen, setFormOpen] = useState(false);
  const [editing, setEditing] = useState<Dashboard | null>(null);
  const [selectedChartIds, setSelectedChartIds] = useState<number[]>([]);
  const [pendingDelete, setPendingDelete] = useState<Dashboard | null>(null);
  const [selected, setSelected] = useState<Dashboard | null>(null);
  const [message, setMessage] = useState<unknown>(null);

  const chartList = chartsQuery.data?.records ?? [];
  const chartMap = new Map(chartList.map((chart) => [chart.id, chart]));

  // 「运行看板」失败的提示走全局消息提示（2026-12-17 口径），页面上不再出现红条。
  useErrorToast(message, message === null ? undefined : describeReportError(message));

  const openCreate = () => {
    setEditing(null);
    setSelectedChartIds([]);
    createDashboard.reset();
    updateDashboard.reset();
    setFormOpen(true);
  };

  const openEdit = (dashboard: Dashboard) => {
    setEditing(dashboard);
    setSelectedChartIds(dashboard.items.map((item) => item.chartId));
    createDashboard.reset();
    updateDashboard.reset();
    setFormOpen(true);
  };

  const toggleChart = (chartId: number) => {
    setSelectedChartIds((previous) =>
      previous.includes(chartId) ? previous.filter((id) => id !== chartId) : [...previous, chartId],
    );
  };

  const moveChart = (index: number, delta: -1 | 1) => {
    setSelectedChartIds((previous) => {
      const target = index + delta;
      if (target < 0 || target >= previous.length) {
        return previous;
      }
      const next = [...previous];
      const temp = next[index]!;
      next[index] = next[target]!;
      next[target] = temp;
      return next;
    });
  };

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <h1 className="text-xl font-semibold tracking-tight">看板</h1>
        <Can permission={REPORT_PERMISSIONS.MANAGE}>
          <Button onClick={openCreate}>
            <Plus />
            新建看板
          </Button>
        </Can>
      </div>

      <DataTable
        columns={[
          {
            key: "name",
            header: "名称",
            cell: (dashboard: Dashboard) => <span className="font-medium">{dashboard.name}</span>,
          },
          {
            key: "items",
            header: "图表数",
            cell: (dashboard) => <span className="text-sm">{dashboard.items.length}</span>,
          },
          {
            key: "actions",
            header: "操作",
            cell: (dashboard) => (
              <div className="flex items-center gap-1">
                <Can permission={REPORT_PERMISSIONS.RUN}>
                  <Button
                    size="sm"
                    variant="ghost"
                    onClick={() =>
                      dashboardData.mutate(
                        { id: dashboard.id, params: {} },
                        {
                          onSuccess: () => {
                            setMessage(null);
                            setSelected(dashboard);
                          },
                          onError: (error) => setMessage(error),
                        },
                      )
                    }
                  >
                    <Play />
                    运行
                  </Button>
                </Can>
                <Can permission={REPORT_PERMISSIONS.MANAGE}>
                  <Button size="sm" variant="ghost" onClick={() => openEdit(dashboard)}>
                    <Pencil />
                    编辑
                  </Button>
                  <Button size="sm" variant="ghost" onClick={() => setPendingDelete(dashboard)}>
                    <Trash2 />
                    删除
                  </Button>
                </Can>
              </div>
            ),
          },
        ]}
        rows={dashboards.data?.records ?? []}
        rowKey={(dashboard) => dashboard.id}
        loading={dashboards.isLoading}
        error={dashboards.error}
        emptyText="暂无看板"
        onRetry={() => void dashboards.refetch()}
        pagination={{
          page,
          pageSize: REPORT_PAGE_SIZE,
          total: dashboards.data?.total ?? 0,
          onPageChange: setPage,
        }}
      />

      {dashboardData.data !== undefined ? (
        <div className="space-y-3">
          <h2 className="font-medium">
            {selected?.name ?? "看板"}（{dashboardData.data.charts.length} 块）
          </h2>
          <div className="grid grid-cols-1 gap-3 lg:grid-cols-2">
            {dashboardData.data.charts.map((block) => (
              <div key={block.chartId} className="space-y-2 rounded-md border p-3">
                {block.ok && block.data !== null ? (
                  <ChartRenderer data={block.data} height={240} />
                ) : (
                  <Alert variant="destructive">
                    <AlertDescription>
                      图表 #{block.chartId}：{block.message ?? block.errorCode ?? "渲染失败"}
                    </AlertDescription>
                  </Alert>
                )}
              </div>
            ))}
          </div>
        </div>
      ) : null}

      <FormDialog
        key={editing ? `edit-dashboard-${editing.id}` : "create-dashboard"}
        open={formOpen}
        onOpenChange={(open) => {
          setFormOpen(open);
          if (!open) {
            setEditing(null);
          }
        }}
        title={editing ? `编辑看板 · ${editing.name}` : "新建看板"}
        schema={schema}
        defaultValues={editing ? { name: editing.name } : EMPTY}
        submitting={createDashboard.isPending || updateDashboard.isPending}
        error={editing ? updateDashboard.error : createDashboard.error}
        onSubmit={(values) => {
          const items = selectedChartIds.map((chartId, index) => ({
            chartId,
            x: (index % 2) * 6,
            y: Math.floor(index / 2) * 4,
            w: 6,
            h: 4,
          }));
          if (editing) {
            updateDashboard.mutate(
              {
                id: editing.id,
                body: {
                  name: values.name,
                  items,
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
          createDashboard.mutate(
            {
              name: values.name,
              items,
              confirmed: true,
            },
            { onSuccess: () => setFormOpen(false) },
          );
        }}
      >
        {(form) => (
          <>
            <div className="space-y-2">
              <Label htmlFor="dashboard-name">名称</Label>
              <Input id="dashboard-name" {...form.register("name")} />
              {form.formState.errors.name ? (
                <p className="text-destructive text-xs">{form.formState.errors.name.message}</p>
              ) : null}
            </div>
            <div className="space-y-2">
              <Label>选择图表（已选 {selectedChartIds.length} 项）</Label>
              {chartList.length === 0 ? (
                <p className="text-muted-foreground text-xs">
                  暂无可选图表，请先到「报表」页创建。
                </p>
              ) : (
                <div className="max-h-44 space-y-1 overflow-y-auto rounded-md border p-2">
                  {chartList.map((chart) => {
                    const checked = selectedChartIds.includes(chart.id);
                    return (
                      <label
                        key={chart.id}
                        className="flex cursor-pointer items-center justify-between rounded px-2 py-1 text-sm hover:bg-muted"
                      >
                        <span className="flex items-center gap-2">
                          <input
                            type="checkbox"
                            checked={checked}
                            onChange={() => toggleChart(chart.id)}
                          />
                          <span>{chart.name}</span>
                        </span>
                        <Badge variant="outline">{formatChartType(chart.chartType)}</Badge>
                      </label>
                    );
                  })}
                </div>
              )}
              {selectedChartIds.length > 0 ? (
                <div className="space-y-1">
                  <p className="text-muted-foreground text-xs">展示顺序</p>
                  <ul className="space-y-1">
                    {selectedChartIds.map((chartId, index) => {
                      const chart = chartMap.get(chartId);
                      return (
                        <li
                          key={`order-${chartId}`}
                          className="flex items-center justify-between rounded border px-2 py-1 text-xs"
                        >
                          <span className={chart ? undefined : "text-destructive"}>
                            {index + 1}. {chart?.name ?? `图表 #${chartId}（已删除，请移除）`}
                          </span>
                          <span className="flex gap-1">
                            <Button
                              type="button"
                              size="sm"
                              variant="ghost"
                              className="h-6 w-6 p-0"
                              disabled={index === 0}
                              onClick={() => moveChart(index, -1)}
                            >
                              <ArrowUp className="h-3 w-3" />
                            </Button>
                            <Button
                              type="button"
                              size="sm"
                              variant="ghost"
                              className="h-6 w-6 p-0"
                              disabled={index === selectedChartIds.length - 1}
                              onClick={() => moveChart(index, 1)}
                            >
                              <ArrowDown className="h-3 w-3" />
                            </Button>
                            <Button
                              type="button"
                              size="sm"
                              variant="ghost"
                              className="h-6 px-1.5 text-destructive"
                              title="移除此图表"
                              onClick={() => toggleChart(chartId)}
                            >
                              ×
                            </Button>
                          </span>
                        </li>
                      );
                    })}
                  </ul>
                </div>
              ) : null}
            </div>
          </>
        )}
      </FormDialog>

      <ConfirmDialog
        open={pendingDelete !== null}
        onOpenChange={(open) => {
          if (!open) {
            setPendingDelete(null);
            deleteDashboard.reset();
          }
        }}
        title="删除看板？"
        destructive
        confirmText="确认删除"
        description={pendingDelete ? `将删除看板「${pendingDelete.name}」。` : null}
        submitting={deleteDashboard.isPending}
        error={deleteDashboard.error}
        onConfirm={() => {
          if (pendingDelete === null) {
            return;
          }
          deleteDashboard.mutate(
            { id: pendingDelete.id, confirmed: true },
            { onSuccess: () => setPendingDelete(null) },
          );
        }}
      />
    </div>
  );
}

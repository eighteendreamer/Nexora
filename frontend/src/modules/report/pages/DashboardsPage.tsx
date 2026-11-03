/**
 * 看板（`/reports/dashboards`）—— {@code 07} §四。
 *
 * ⚠️ 12 列网格；布局用**表格编辑**（不做拖拽 —— §28 禁止低代码 builder）。
 * ⚠️ 单图失败显示该图的错误（不拖垮整块）。
 */
import { Plus, Play } from "lucide-react";
import { useState } from "react";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { DataTable } from "@/components/data-table";
import { FormDialog } from "@/components/form/form-dialog";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

import { ChartRenderer } from "../components/ChartRenderer";
import {
  REPORT_PAGE_SIZE,
  useCreateDashboard,
  useDashboardData,
  useDashboards,
} from "../hooks/use-report";
import { describeReportError } from "../lib/report-error-messages";
import { REPORT_PERMISSIONS } from "../permissions";
import type { Dashboard } from "../types";

const schema = z.object({
  name: z.string().min(1, "请填写名称").max(64, "名称不能超过 64 个字符"),
  chartIds: z.string(),
});

type Values = z.infer<typeof schema>;
const EMPTY: Values = { name: "", chartIds: "" };

export function DashboardsPage() {
  const [page, setPage] = useState(1);
  const dashboards = useDashboards(page);
  const createDashboard = useCreateDashboard();
  const dashboardData = useDashboardData();

  const [formOpen, setFormOpen] = useState(false);
  const [selected, setSelected] = useState<Dashboard | null>(null);
  const [message, setMessage] = useState<string | null>(null);

  return (
    <div className="space-y-4">
      <div className="flex items-center justify-between">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">看板</h1>
          <p className="text-muted-foreground text-sm">
            看板 = 若干图表的 12 列网格布局。⚠️ 一个图坏了不影响其它图。
          </p>
        </div>
        <Can permission={REPORT_PERMISSIONS.MANAGE}>
          <Button onClick={() => setFormOpen(true)}>
            <Plus />
            新建看板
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
              <Can permission={REPORT_PERMISSIONS.RUN}>
                <Button
                  size="sm"
                  variant="ghost"
                  onClick={() =>
                    dashboardData.mutate(
                      { id: dashboard.id, params: {} },
                      {
                        onSuccess: () => setSelected(dashboard),
                        onError: (error) => setMessage(describeReportError(error)),
                      },
                    )
                  }
                >
                  <Play />
                  运行
                </Button>
              </Can>
            ),
          },
        ]}
        rows={dashboards.data?.records ?? []}
        rowKey={(dashboard) => dashboard.id}
        loading={dashboards.isLoading}
        error={dashboards.error}
        emptyText="还没有看板 —— 看板把几个图表摆在一起。"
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
        open={formOpen}
        onOpenChange={setFormOpen}
        title="新建看板"
        description="布局：图表 id 逗号分隔，自动按 6 列宽、每行 2 个排列（12 列网格）。"
        schema={schema}
        defaultValues={EMPTY}
        submitting={createDashboard.isPending}
        error={createDashboard.error}
        onSubmit={(values) => {
          const ids = values.chartIds
            .split(",")
            .map((item) => Number(item.trim()))
            .filter((id) => Number.isFinite(id) && id > 0);
          createDashboard.mutate(
            {
              name: values.name,
              items: ids.map((chartId, index) => ({
                chartId,
                x: (index % 2) * 6,
                y: Math.floor(index / 2) * 4,
                w: 6,
                h: 4,
              })),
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
              <Label htmlFor="dashboard-charts">图表 id（逗号分隔）</Label>
              <Input id="dashboard-charts" placeholder="1,2" {...form.register("chartIds")} />
            </div>
          </>
        )}
      </FormDialog>
    </div>
  );
}

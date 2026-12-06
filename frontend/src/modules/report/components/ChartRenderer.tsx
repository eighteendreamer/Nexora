/**
 * 图表渲染（8 种类型）。
 *
 * ⚠️ ECharts **按需引入**（`echarts/core`）—— 全量引入会给首屏加 ~700 KB。
 * ⚠️ `TABLE` / `KPI` / `RANKING` **不用图表库**（它们是纯前端形状）。
 * ⚠️ `FUNNEL` 的值必须递减：ECharts 会按值重排 —— 页面另给一行提示。
 */
import { BarChart, FunnelChart, LineChart, PieChart } from "echarts/charts";
import { GridComponent, LegendComponent, TooltipComponent } from "echarts/components";
import * as echarts from "echarts/core";
import { CanvasRenderer } from "echarts/renderers";
import { useEffect, useMemo, useRef } from "react";

import { DataTable } from "@/components/data-table";

import { formatCellValue } from "../lib/report-display";
import type { ChartData } from "../types";

echarts.use([
  LineChart,
  BarChart,
  PieChart,
  FunnelChart,
  GridComponent,
  LegendComponent,
  TooltipComponent,
  CanvasRenderer,
]);

/**
 * 渲染一份图表数据。
 *
 * @param props.data 数据
 * @param props.height 高度（像素）
 */
export function ChartRenderer({ data, height = 320 }: { data: ChartData; height?: number }) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const chartRef = useRef<echarts.ECharts | null>(null);

  const firstMetricIndex = useMemo(() => {
    const idx = data.columns.findIndex((col, i) => i >= 1 && col.kind === "NUMBER");
    return idx >= 1 ? idx : Math.min(1, data.columns.length);
  }, [data.columns]);

  const metrics = useMemo(
    () => data.columns.slice(firstMetricIndex),
    [data.columns, firstMetricIndex],
  );

  const option = useMemo(() => {
    const categories = data.rows.map((row) =>
      row
        .slice(0, firstMetricIndex)
        .map((cell) => formatCellValue(cell ?? null))
        .join(" / "),
    );
    const series = metrics.map((metric, index) => ({
      name: metric.name,
      type: (data.chartType === "AREA" ? "line" : data.chartType.toLowerCase()) as "line" | "bar",
      areaStyle: data.chartType === "AREA" ? {} : undefined,
      data: data.rows.map((row) => {
        const raw = row[firstMetricIndex + index];
        return raw === undefined || raw === null || raw === "" ? null : Number(raw);
      }),
    }));
    return {
      tooltip: { trigger: "axis" as const },
      legend: { bottom: 0 },
      grid: { left: 56, right: 24, top: 24, bottom: 48 },
      xAxis: { type: "category" as const, data: categories },
      yAxis: { type: "value" as const },
      series,
    };
  }, [data, firstMetricIndex, metrics]);

  const pieOption = useMemo(
    () => ({
      tooltip: { trigger: "item" as const },
      legend: { bottom: 0 },
      series: [
        {
          type: data.chartType === "FUNNEL" ? ("funnel" as const) : ("pie" as const),
          radius: data.chartType === "FUNNEL" ? undefined : "60%",
          data: data.rows.map((row) => ({
            name: formatCellValue(row[0] ?? null),
            value: row[1] === null || row[1] === undefined ? 0 : Number(row[1]),
          })),
        },
      ],
    }),
    [data],
  );

  const needsChart = ["LINE", "BAR", "AREA", "PIE", "FUNNEL"].includes(data.chartType);

  useEffect(() => {
    if (!needsChart || containerRef.current === null) {
      return;
    }
    if (chartRef.current === null) {
      chartRef.current = echarts.init(containerRef.current);
    }
    chartRef.current.setOption(
      data.chartType === "PIE" || data.chartType === "FUNNEL" ? pieOption : option,
      true,
    );
    return () => {
      chartRef.current?.dispose();
      chartRef.current = null;
    };
  }, [data.chartType, needsChart, option, pieOption]);

  if (data.chartType === "TABLE") {
    return (
      <DataTable
        columns={data.columns.map((column, index) => ({
          key: column.name,
          header: column.name,
          cell: (row: string[]) => (
            <span className="text-sm">{formatCellValue(row[index] ?? null)}</span>
          ),
        }))}
        rows={data.rows}
        rowKey={(row) => row.join("|")}
      />
    );
  }

  if (data.chartType === "KPI") {
    const first = data.rows[0];
    const value = first === undefined ? null : formatCellValue(first[0] ?? null);
    const label = data.columns[0]?.name ?? "";
    return (
      <div className="flex flex-col items-start gap-1">
        <span className="text-3xl font-semibold">{value}</span>
        {label ? <span className="text-muted-foreground text-xs">{label}</span> : null}
      </div>
    );
  }

  if (data.chartType === "RANKING") {
    return (
      <ol className="space-y-1">
        {data.rows.map((row, index) => (
          <li key={index} className="flex items-center justify-between gap-2 text-sm">
            <span>
              {index + 1}. {formatCellValue(row[0] ?? null)}
            </span>
            <span className="font-mono">{formatCellValue(row[1] ?? null)}</span>
          </li>
        ))}
      </ol>
    );
  }

  return <div ref={containerRef} style={{ height }} className="w-full" />;
}

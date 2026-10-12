/**
 * 指标曲线（ECharts）—— Nexora_Monitor 的 `MetricPoint[]` 版本。
 *
 * ## ⚠️⚠️ `avg === null` 必须是**断点**，不能补 0
 *
 * `02-domain-model` §6.1：把 `null` 渲染成 0 会让「**一台死掉的机器看起来 CPU 空闲**」——
 * 这是本模块**唯一**会误导运维判断的错误。
 * ECharts 对 `null` 的默认行为就是断点，因此**原样传进去**，不做任何 `?? 0`。
 *
 * ## ⚠️ 与 M10 的 `ServerMetricChart` 是**两份**（不是重复实现）
 *
 * 那一份画的是 M10 的 `ServerMetricSample`（上行/下行字节、内存 KB 等原始样本），
 * 本份画的是 M12 的**聚合桶**（`avg/min/max/sampleCount`）—— 形状不同、
 * 「一个桶等于几个点」的语义也不同。两份都各自只画自己模块的类型。
 *
 * ## ⚠️ 用 `echarts/core` 按需引入
 *
 * 全量引入会把整个 echarts（含地图 / 3D / GL）打进产物；本图只需要
 * 「折线 + 提示框 + 直角坐标系 + 图例」四件套。
 */
import { LineChart } from "echarts/charts";
import { GridComponent, LegendComponent, TooltipComponent } from "echarts/components";
import * as echarts from "echarts/core";
import { CanvasRenderer } from "echarts/renderers";
import { useEffect, useMemo, useRef } from "react";

import type { MetricPoint } from "../types";

echarts.use([LineChart, GridComponent, LegendComponent, TooltipComponent, CanvasRenderer]);

export interface MetricSeriesChartProps {
  /** 聚合桶（按时间升序）。 */
  points: MetricPoint[];
  /** 单位（来自指标清单，**不硬编码**）。 */
  unit: string;
  /** 容器高度（像素）。 */
  height?: number;
}

/**
 * 指标曲线。
 *
 * @param props 组件属性
 */
export function MetricSeriesChart({ points, unit, height = 320 }: MetricSeriesChartProps) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const chartRef = useRef<echarts.ECharts | null>(null);

  const option = useMemo(() => {
    const times = points.map((point) => formatBucket(point.bucketStart));

    return {
      tooltip: {
        trigger: "axis" as const,
        formatter: (params: Array<{ dataIndex: number }>) => {
          const point = points[params[0]?.dataIndex ?? 0];
          if (!point) {
            return "";
          }
          const lines = [formatBucket(point.bucketStart)];
          lines.push(`平均：${renderMaybe(point.avg, unit)}`);
          lines.push(
            `最小 / 最大：${renderMaybe(point.min, unit)} / ${renderMaybe(point.max, unit)}`,
          );
          lines.push(`样本数：${point.sampleCount}`);
          return lines.join("<br/>");
        },
      },
      legend: { data: ["平均", "最小", "最大"], bottom: 0 },
      grid: { left: 56, right: 24, top: 24, bottom: 48 },
      xAxis: { type: "category" as const, data: times, boundaryGap: false },
      yAxis: { type: "value" as const, name: unit },
      series: [
        {
          name: "平均",
          type: "line" as const,
          showSymbol: false,
          // ⚠️ null 就是 null：不连线
          connectNulls: false,
          data: points.map((point) => point.avg),
        },
        {
          name: "最小",
          type: "line" as const,
          showSymbol: false,
          connectNulls: false,
          lineStyle: { opacity: 0.35 },
          data: points.map((point) => point.min),
        },
        {
          name: "最大",
          type: "line" as const,
          showSymbol: false,
          connectNulls: false,
          lineStyle: { opacity: 0.35 },
          data: points.map((point) => point.max),
        },
      ],
    };
  }, [points, unit]);

  useEffect(() => {
    if (!containerRef.current) {
      return;
    }
    if (!chartRef.current) {
      chartRef.current = echarts.init(containerRef.current);
    }
    chartRef.current.setOption(option, true);
  }, [option]);

  /** 容器尺寸变化时重绘（侧栏折叠不会触发 window.resize）。 */
  useEffect(() => {
    const container = containerRef.current;
    if (!container) {
      return;
    }
    const observer = new ResizeObserver(() => chartRef.current?.resize());
    observer.observe(container);
    return () => observer.disconnect();
  }, []);

  /** 卸载时释放。 */
  useEffect(
    () => () => {
      chartRef.current?.dispose();
      chartRef.current = null;
    },
    [],
  );

  if (points.length === 0) {
    return (
      <p className="text-muted-foreground py-12 text-center text-sm">
        该时间范围内没有数据 —— 心跳可能还没跑，或服务器不可达
      </p>
    );
  }

  // ⚠️ 「采到了样本但一次也没读到」是**合法状态**（`sampleCount > 0` 而 `avg === null`）——
  //    它与「真的空闲」必须分开说，否则读者会把空白当成 0。
  if (points.every((point) => point.avg === null)) {
    return (
      <p className="text-muted-foreground py-12 text-center text-sm">
        该时间范围内采到过样本，但没有任何可用读数（采集可能一直失败）
      </p>
    );
  }

  return <div ref={containerRef} style={{ height }} className="w-full" />;
}

/**
 * 把桶起点格式化成横轴标签。
 *
 * @param iso ISO 时间串
 * @returns 形如 `14:05`
 */
function formatBucket(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return "";
  }
  return date.toLocaleTimeString("zh-CN", { hour12: false, hour: "2-digit", minute: "2-digit" });
}

/**
 * 渲染一个「可能有值 / 可能没有」的读数。
 *
 * @param value  读数
 * @param suffix 单位
 * @returns 展示文本（⚠️ `null` → 「无数据」而不是 0）
 */
function renderMaybe(value: number | null, suffix: string): string {
  if (value === null) {
    return "无数据";
  }
  return `${value}${suffix}`;
}

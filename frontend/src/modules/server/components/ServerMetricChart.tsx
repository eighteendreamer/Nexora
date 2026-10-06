/**
 * 指标曲线（ECharts）。
 *
 * ## ⚠️⚠️ `null` 必须是**断点**，不能补 0
 *
 * `03-database-design.md` §3.6：指标的数值列可为 `null`，因为
 * 「**采集不到**」与「**值是 0**」是两件事。
 * 把 `null` 补成 0 会把「采集失败的那段时间」画成「**CPU 空闲**」——
 * 而用户会据此判断「这台机器很闲」。
 *
 * ECharts 对 `null` 的默认行为就是**断点**（不连线、不画点），
 * 因此本组件**直接把 `null` 传进去**，不做任何 `?? 0`。
 *
 * ## ⚠️ 为什么用 `echarts/core` 而不是 `import * as echarts from "echarts"`
 *
 * 全量引入会把整个 echarts（含地图、3D、GL）打进产物。
 * 本图只需要「折线 + 提示框 + 直角坐标系 + 图例」四件套，
 * 按需引入能让这一块小一个数量级。
 *
 * ## ⚠️ 为什么用 `ResizeObserver` 而不是 `window.resize`
 *
 * 本图挂在详情页的卡片里，**卡片宽度会因侧栏折叠而变化**，
 * 而窗口尺寸没变 —— 只听 `window.resize` 会让图在侧栏折叠后**变形**
 * （且用户不知道要手动刷新）。
 */
import { LineChart } from "echarts/charts";
import {
  GridComponent,
  LegendComponent,
  TitleComponent,
  TooltipComponent,
} from "echarts/components";
import * as echarts from "echarts/core";
import { CanvasRenderer } from "echarts/renderers";
import { useEffect, useMemo, useRef } from "react";

import type { ServerMetricSample } from "../types";

echarts.use([
  LineChart,
  GridComponent,
  LegendComponent,
  TitleComponent,
  TooltipComponent,
  CanvasRenderer,
]);

export interface ServerMetricChartProps {
  /** 指标样本（按时间升序）。 */
  samples: ServerMetricSample[];
  /** 容器高度（像素）。 */
  height?: number;
}

/**
 * 指标曲线。
 *
 * @param props 组件属性
 */
export function ServerMetricChart({ samples, height = 260 }: ServerMetricChartProps) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const chartRef = useRef<echarts.ECharts | null>(null);

  /**
   * 曲线数据。
   *
   * ⚠️ **不做 `?? 0`** —— `null` 原样传给 ECharts，由它画成断点。
   */
  const option = useMemo(() => {
    const times = samples.map((sample) => formatTime(sample.sampledAt));
    const memoryPercent = samples.map((sample) => {
      if (sample.memTotalKb === null || sample.memAvailableKb === null || sample.memTotalKb <= 0) {
        return null;
      }
      return Number(
        (((sample.memTotalKb - sample.memAvailableKb) / sample.memTotalKb) * 100).toFixed(2),
      );
    });

    return {
      tooltip: { trigger: "axis" as const },
      legend: { data: ["CPU 使用率", "内存使用率", "1 分钟负载"], bottom: 0 },
      grid: { left: 48, right: 24, top: 24, bottom: 48 },
      xAxis: { type: "category" as const, data: times, boundaryGap: false },
      yAxis: [
        { type: "value" as const, name: "%", max: 100, min: 0 },
        { type: "value" as const, name: "load" },
      ],
      series: [
        {
          name: "CPU 使用率",
          type: "line" as const,
          showSymbol: false,
          // ⚠️ 不连断点：null 就是 null
          connectNulls: false,
          data: samples.map((sample) => sample.cpuUsagePct),
        },
        {
          name: "内存使用率",
          type: "line" as const,
          showSymbol: false,
          connectNulls: false,
          data: memoryPercent,
        },
        {
          name: "1 分钟负载",
          type: "line" as const,
          yAxisIndex: 1,
          showSymbol: false,
          connectNulls: false,
          data: samples.map((sample) => sample.load1),
        },
      ],
    };
  }, [samples]);

  /** 初始化 + 更新。 */
  useEffect(() => {
    if (!containerRef.current) {
      return;
    }
    if (!chartRef.current) {
      chartRef.current = echarts.init(containerRef.current);
    }
    chartRef.current.setOption(option, true);
  }, [option]);

  /** 容器尺寸变化时重绘（**侧栏折叠不会触发 window.resize**）。 */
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

  if (samples.length === 0) {
    return (
      <p className="py-8 text-center text-sm text-muted-foreground">
        最近 24 小时没有采集到指标（心跳可能还没跑，或服务器不可达）
      </p>
    );
  }

  return <div ref={containerRef} style={{ height }} className="w-full" />;
}

/**
 * 把采样时间格式化成横轴标签。
 *
 * @param iso ISO 时间串
 * @returns 形如 `14:05`
 */
function formatTime(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return "";
  }
  return date.toLocaleTimeString("zh-CN", { hour12: false, hour: "2-digit", minute: "2-digit" });
}

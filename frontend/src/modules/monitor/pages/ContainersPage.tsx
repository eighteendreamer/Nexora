/**
 * 容器监控页（`/monitor/containers`）—— `07-ui-pages` §二 第 6 项（D5 落地后的页面）。
 *
 * <h2>⚠️⚠️ 「两种空」必须在界面上<u>分得开</u></h2>
 * <table border="1">
 *   <caption>后端两种「空」</caption>
 *   <tr><th>后端返回</th><th>页面显示</th></tr>
 *   <tr><td>{@code degradations} 含 {@code MONITOR_CADVISOR_UNAVAILABLE}</td>
 *       <td><strong>降级提示</strong>（提示词来自后端 `hint`，含服务器名与失败原因码）
 *           + 列表区「未取得容器列表（见上方说明）」</td></tr>
 *   <tr><td>{@code degradations} 为空 且 列表空</td>
 *       <td>「这台服务器上没有容器」</td></tr>
 * </table>
 * ⚠️ 合成一句话会让「**没部署 cAdvisor**」被读成「这台机器很干净」——而那是**静默**的误导。
 *
 * <h2>⚠️ 速率 `null` → 「—」，<u>不许</u>补 0</h2>
 * 容器的速率是**两个抓取点的差分**：「采不到 / 计数器重置」与「真的是 0」必须分得开
 * （`formatPercent` / `formatBytesPerSecond` 都是 null → `"—"`）。
 *
 * <h2>⚠️ CPU% 是<u>单核</u>百分比（列头标明口径）</h2>
 * 与 `docker stats` 同口径：多核容器**可超 100%** —— 不截断，只说明。
 *
 * <h2>⚠️ 实时抓取：一次约 2 秒</h2>
 * 后端每次调用都去目标机抓**两次**（算速率）→ 页面给**手动刷新**按钮，
 * 且切换服务器时用查询 key 隔离（**绝不显示上一台的数据**）。
 */
import { RefreshCw } from "lucide-react";
import { useState } from "react";

import { DataTable, type DataTableColumn } from "@/components/data-table";
import { Button } from "@/components/ui/button";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { DegradationNotice } from "@/modules/project/components/DegradationNotice";

import { useContainerMetrics, useMonitorOverview } from "../hooks/use-monitor";
import { formatBytes, formatBytesPerSecond, formatPercent } from "../lib/monitor-display";
import { describeCadvisorDegradation, describeMonitorError } from "../lib/monitor-error-messages";
import type { ContainerMetric } from "../types";

/** 表格列。 */
const COLUMNS: DataTableColumn<ContainerMetric>[] = [
  {
    key: "name",
    header: "容器",
    cell: (container) => (
      // ⚠️ 容器名是显示键；容器 id（cgroup 名里提取的 64 位）挂在 title 上便于排查。
      <span className="font-medium" title={container.containerId ?? undefined}>
        {container.name}
      </span>
    ),
  },
  {
    key: "image",
    header: "镜像",
    className: "max-w-[16rem] truncate text-muted-foreground",
    cell: (container) => <span title={container.image}>{container.image}</span>,
  },
  {
    key: "cpu",
    // ⚠️ 列头标明口径：「单核」——否则「250%」看起来像 bug。
    header: "CPU%（单核）",
    className: "tabular-nums",
    cell: (container) => formatPercent(container.cpuPercent),
  },
  {
    key: "memory",
    header: "内存",
    className: "tabular-nums",
    cell: (container) => {
      // ⚠️ 上限为 null = 未设上限或不得而知 —— 只显示使用量，不编一个「上限」出来。
      const used = formatBytes(container.memoryUsedBytes);
      if (container.memoryLimitBytes === null) {
        return used;
      }
      return `${used} / ${formatBytes(container.memoryLimitBytes)}`;
    },
  },
  {
    key: "network",
    header: "网络（收 / 发）",
    className: "tabular-nums",
    cell: (container) =>
      `↓ ${formatBytesPerSecond(container.networkRxBytesPerSecond)} · ↑ ${formatBytesPerSecond(
        container.networkTxBytesPerSecond,
      )}`,
  },
  {
    key: "disk",
    header: "磁盘 IO（读 / 写）",
    className: "tabular-nums",
    cell: (container) =>
      `${formatBytesPerSecond(container.diskReadBytesPerSecond)} / ${formatBytesPerSecond(
        container.diskWriteBytesPerSecond,
      )}`,
  },
  {
    key: "restart",
    header: "重启次数",
    className: "tabular-nums",
    cell: (container) => (
      <span title="cAdvisor 仅在重启次数 > 0 时给出该值，缺省即 0 次">
        {container.restartCount}
      </span>
    ),
  },
];

/**
 * 容器监控页。
 *
 * @returns 页面
 */
export function ContainersPage() {
  // ⚠️ 只存「用户选过的服务器」；默认值**现算**（servers[0]）而不是存进 state ——
  //    否则「服务器列表变化后，默认值停在旧的第一台」。
  const [pickedServerId, setPickedServerId] = useState<number | null>(null);
  const overview = useMonitorOverview();
  const servers = overview.data?.servers ?? [];
  const selectedServerId = pickedServerId ?? servers[0]?.serverId ?? null;

  const containers = useContainerMetrics(selectedServerId);
  const rows = containers.data?.data.containers ?? [];
  const degradationText = describeCadvisorDegradation(containers.data?.degradations);

  return (
    <div className="space-y-4 p-6">
      <div className="flex items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">容器监控</h1>
          <p className="text-muted-foreground text-sm">
            实时读数（每次抓取约 2 秒）：CPU 为单核百分比，多核容器可超 100%
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Select
            value={selectedServerId === null ? "" : String(selectedServerId)}
            onValueChange={(value) => setPickedServerId(Number(value))}
            disabled={servers.length === 0}
          >
            <SelectTrigger className="w-56" id="container-server">
              <SelectValue placeholder={servers.length === 0 ? "没有服务器" : "选择服务器"} />
            </SelectTrigger>
            <SelectContent>
              {servers.map((server) => (
                <SelectItem key={server.serverId} value={String(server.serverId)}>
                  {/* ⚠️ 离线标记留在选项里 —— 它解释了「为什么接下来会看到降级提示」。 */}
                  {server.online ? server.name : `${server.name}（离线）`}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          <Button
            size="sm"
            variant="outline"
            onClick={() => void containers.refetch()}
            disabled={selectedServerId === null || containers.isFetching}
          >
            <RefreshCw className={containers.isFetching ? "animate-spin" : undefined} />
            刷新
          </Button>
        </div>
      </div>

      {/* ⚠️ 降级提示：文案来自后端 `hint`（含服务器名与失败原因码）——
          与「没有容器」是**两句话**。 */}
      <DegradationNotice text={degradationText} />

      <DataTable
        columns={COLUMNS}
        rows={rows}
        rowKey={(container) => container.containerId ?? container.name}
        loading={selectedServerId !== null && containers.isLoading}
        error={containers.isError ? { message: describeMonitorError(containers.error) } : null}
        // ⚠️ 两种空两句话：降级时空文案指向**上方提示**（原因在那里），
        //    没有降级时才是「这台服务器上没有容器」。
        emptyText={
          degradationText === null ? "这台服务器上没有容器" : "未取得容器列表（见上方说明）"
        }
        onRetry={() => void containers.refetch()}
      />
    </div>
  );
}

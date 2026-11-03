/**
 * 资源页（`/resources`）—— 本模块的入口页。
 *
 * 它是**跨服务器**的容器清单（`07-ui-pages` §2.2）。
 *
 * ## ⚠️⚠️ 它是唯一能拿到「容器行 id」的页面
 *
 * 容器操作端点的路径参数是**行 id**，而
 * `GET /servers/{id}/resources` 返回的容器**没有**行 id
 * （`DiscoveredContainer` 是观测记录，身份由 Docker 的 64 位 id 决定）。
 * 因此要操作容器，必须走 `GET /resources/containers`。
 *
 * ## ⚠️ `state` 是**单值**筛选
 *
 * 与 M06–M10 同一处理：多值会被后端判非法并返回 400。
 */
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { DataState } from "@/components/data-state";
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
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";

import { ContainerActions } from "../components/ContainerActions";
import { ContainerStateBadge } from "../components/ResourceBadges";
import { ResourceServerSelect } from "../components/ResourceServerSelect";
import { useContainerList } from "../hooks/use-resources";
import { formatPorts, shortId } from "../lib/resource-format";
import { RESOURCE_PERMISSIONS } from "../permissions";
import type { ContainerState } from "../types";

/** 「全部」的哨兵值（Radix 不接受空串）。 */
const ANY = "__any__";

/** 状态筛选项（**单值**）。 */
const STATE_OPTIONS: Array<{ value: ContainerState; label: string }> = [
  { value: "RUNNING", label: "运行中" },
  { value: "EXITED", label: "已退出" },
  { value: "CREATED", label: "已创建" },
  { value: "PAUSED", label: "已暂停" },
  { value: "RESTARTING", label: "重启中" },
  { value: "DEAD", label: "已死" },
  { value: "REMOVING", label: "移除中" },
  { value: "UNKNOWN", label: "未知状态" },
];

/**
 * 资源页。
 */
export function ResourcesPage() {
  const [serverId, setServerId] = useState<number | null>(null);
  const [state, setState] = useState<ContainerState | null>(null);
  const [keyword, setKeyword] = useState("");
  const [pageNumber, setPageNumber] = useState(1);

  const query = {
    pageNumber,
    pageSize: 20,
    ...(serverId === null ? {} : { serverId }),
    // ⚠️ 单值 —— 传数组会被后端判非法并 400
    ...(state === null ? {} : { state }),
    ...(keyword.trim() === "" ? {} : { keyword: keyword.trim() }),
  };

  const { data, isPending, isError, error, refetch } = useContainerList(query);
  const records = data?.records ?? [];

  return (
    <div className="flex flex-col gap-4">
      <header>
        <h1 className="text-xl font-semibold tracking-tight">资源</h1>
        <p className="text-sm text-muted-foreground">
          跨服务器的容器清单。⚠️ 资源是<strong>发现出来的</strong>，不是手工登记的 ——
          先在一台服务器上触发发现，它才会出现在这里。
        </p>
      </header>

      <div className="flex flex-wrap items-end gap-3 rounded-lg border p-3">
        <div className="flex items-center gap-1.5">
          <Label htmlFor="resource-filter-server" className="shrink-0 text-xs text-muted-foreground">服务器</Label>
          <ResourceServerSelect
            value={serverId}
            onChange={(next) => {
              setServerId(next);
              setPageNumber(1);
            }}
          />
        </div>
        <div className="flex items-center gap-1.5">
          <Label htmlFor="resource-filter-state" className="shrink-0 text-xs text-muted-foreground">状态</Label>
          <Select
            value={state ?? ANY}
            onValueChange={(next) => {
              setState(next === ANY ? null : (next as ContainerState));
              setPageNumber(1);
            }}
          >
            <SelectTrigger id="resource-filter-state" className="w-40">
              <SelectValue placeholder="全部" />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={ANY}>全部</SelectItem>
              {STATE_OPTIONS.map((option) => (
                <SelectItem key={option.value} value={option.value}>
                  {option.label}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <div className="flex items-center gap-1.5">
          <Label htmlFor="resource-filter-keyword" className="shrink-0 text-xs text-muted-foreground">名称关键字</Label>
          <Input
            id="resource-filter-keyword"
            className="w-56"
            value={keyword}
            onChange={(event) => {
              setKeyword(event.target.value);
              setPageNumber(1);
            }}
            placeholder="容器名（不区分大小写）"
          />
        </div>
        <Button variant="outline" onClick={() => void refetch()}>
          刷新
        </Button>
      </div>

      <DataState
        loading={isPending}
        error={isError ? error : undefined}
        empty={records.length === 0}
        emptyText="还没有发现到任何容器 —— 先在「Docker」页选一台服务器触发发现。"
        onRetry={() => void refetch()}
      >
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>名称</TableHead>
              <TableHead>状态</TableHead>
              <TableHead>镜像</TableHead>
              <TableHead>端口</TableHead>
              <TableHead>Compose 项目</TableHead>
              <TableHead>容器 id</TableHead>
              <TableHead>操作</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {records.map((record) => (
              <TableRow key={record.rowId}>
                <TableCell className="font-medium">{record.container.name}</TableCell>
                <TableCell>
                  <ContainerStateBadge
                    status={record.container.state}
                    statusText={record.container.statusText}
                  />
                </TableCell>
                <TableCell className="max-w-xs truncate font-mono text-xs">
                  {record.container.imageRef}
                </TableCell>
                <TableCell className="text-xs">
                  {formatPorts(record.container.publishedPorts)}
                </TableCell>
                <TableCell>{record.container.composeProject ?? "—"}</TableCell>
                {/* ⚠️ 只显示头尾 —— 64 位全显示会把表格撑破 */}
                <TableCell className="font-mono text-xs" title={record.container.containerId}>
                  {shortId(record.container.containerId)}
                </TableCell>
                <TableCell>
                  <ContainerActions container={record} />
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      </DataState>

      <div className="flex items-center justify-between text-sm text-muted-foreground">
        <span>
          共 {data?.total ?? 0} 条，第 {pageNumber} 页
        </span>
        <div className="flex gap-2">
          <Button
            variant="outline"
            size="sm"
            disabled={pageNumber <= 1}
            onClick={() => setPageNumber((page) => Math.max(1, page - 1))}
          >
            上一页
          </Button>
          <Button
            variant="outline"
            size="sm"
            disabled={records.length < (data?.pageSize ?? 20)}
            onClick={() => setPageNumber((page) => page + 1)}
          >
            下一页
          </Button>
        </div>
      </div>

      {/* ⚠️ 这里的「清理」是**服务器级**的，因此只在该页有服务器筛选时出现 */}
      {serverId !== null && (
        <Can permission={RESOURCE_PERMISSIONS.CLEAN}>
          <p className="text-xs text-muted-foreground">
            服务器级清理（<code className="font-mono">docker system prune</code>）在「Docker」页 ——
            它可能删掉别的项目的镜像。
          </p>
        </Can>
      )}
    </div>
  );
}

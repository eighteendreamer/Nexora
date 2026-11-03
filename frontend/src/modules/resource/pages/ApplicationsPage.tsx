/**
 * 应用页（`/resources/applications`）—— **本模块最有业务价值的一页**（`07-ui-pages` §2.5）。
 *
 * ## ⚠️ 它是**跨服务器**的（因此有「来源」列，也不需要先选服务器）
 *
 * 与「Docker / Nginx / 进程」三页刻意不同 —— 那三页的资源属于**某台机器**，
 * 而「哪个应用该归到哪个项目」是一个**跨机器的**问题。
 *
 * ## ⚠️ 三种「所属项目」状态在 {@link ApplicationTable} 里
 *
 * 抽出去的理由见该文件的说明：那三种状态是本模块最要紧的一处交互，
 * 而「两页各写一遍」正是它会走样的方式。
 */
import { useState } from "react";

import { Button } from "@/components/ui/button";
import { DataState } from "@/components/data-state";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

import { ApplicationTable } from "../components/ApplicationTable";
import { ResourceServerSelect } from "../components/ResourceServerSelect";
import { useApplicationList } from "../hooks/use-resources";

/**
 * 应用页。
 */
export function ApplicationsPage() {
  const [serverId, setServerId] = useState<number | null>(null);
  const [keyword, setKeyword] = useState("");
  const [pageNumber, setPageNumber] = useState(1);

  const query = {
    pageNumber,
    pageSize: 20,
    ...(serverId === null ? {} : { serverId }),
    ...(keyword.trim() === "" ? {} : { keyword: keyword.trim() }),
  };

  const { data, isPending, isError, error, refetch } = useApplicationList(query);
  const records = data?.records ?? [];

  return (
    <div className="flex flex-col gap-4">
      <header>
        <h1 className="text-xl font-semibold tracking-tight">应用</h1>
        <p className="text-sm text-muted-foreground">
          把发现出来的应用关联到项目。⚠️ <strong>关联由人确认</strong> ——
          平台只给建议（以及它为什么这么建议），不会替你决定。
        </p>
      </header>

      <div className="flex flex-wrap items-end gap-3 rounded-lg border p-3">
        <div className="flex items-center gap-1.5">
          <Label htmlFor="application-filter-server" className="shrink-0 text-xs text-muted-foreground">服务器</Label>
          <ResourceServerSelect
            value={serverId}
            onChange={(next) => {
              setServerId(next);
              setPageNumber(1);
            }}
          />
        </div>
        <div className="flex items-center gap-1.5">
          <Label htmlFor="application-filter-keyword" className="shrink-0 text-xs text-muted-foreground">应用名 / 身份</Label>
          <Input
            id="application-filter-keyword"
            className="w-64"
            value={keyword}
            onChange={(event) => {
              setKeyword(event.target.value);
              setPageNumber(1);
            }}
            placeholder="如 dify 或 compose:dify"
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
        emptyText="还没有发现到任何应用 —— 先在「Docker」页选一台服务器触发发现。"
        onRetry={() => void refetch()}
      >
        <ApplicationTable applications={records} />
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
    </div>
  );
}

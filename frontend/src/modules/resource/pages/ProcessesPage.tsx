/**
 * 进程页（`/resources/processes`）。
 *
 * ## ⚠️⚠️ 本页与其它四页有一处根本差异：它**不落库**（`00-scope` D6）
 *
 * 因此界面**必须明说**「进程列表是实时拉取的，不保存历史」——
 * 否则用户会以为「刷新一下能看到刚才的进程」，而那是**做不到**的
 * （进程表是**即时快照**，且 pid 会复用）。
 * **判据：一个「不做某事」的界面，要明说它不做，否则用户会以为它坏了。**
 *
 * ## ⚠️⚠️ 必须先选服务器
 *
 * `07-ui-pages` §2.4：它是**按需拉取**的，没有「全租户的进程」这种东西。
 *
 * ## ⚠️⚠️ `truncated` 提示不能省
 *
 * `ps … | head N` 会截断。用户必须知道「这不是全部」——
 * 否则他会以为「那个进程不见了」。
 *
 * ## ⚠️ CPU% / 内存% 可能是「—」
 *
 * 后端 `ProcessEntry.cpuPct` 可为 `null`（`ps` 的某一列读不到）——
 * 显示成 `0%` 会让用户误判「这个进程没吃 CPU」。
 */
import { useState } from "react";

import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { DataState } from "@/components/data-state";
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

import { ResourceServerSelect, ServerRequiredHint } from "../components/ResourceServerSelect";
import { useProcesses } from "../hooks/use-resources";
import { formatPercent } from "../lib/resource-format";

/** 可选的条数上限（**后端上限是 500**）。 */
const LIMIT_OPTIONS = [50, 100, 200, 500];

/**
 * 进程页。
 */
export function ProcessesPage() {
  const [serverId, setServerId] = useState<number | null>(null);
  const [limit, setLimit] = useState(100);
  const { data, isPending, isError, error, refetch, isFetching } = useProcesses(serverId, limit);
  const processes = data?.processes ?? [];

  return (
    <div className="flex flex-col gap-4">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">进程</h1>
          <p className="text-sm text-muted-foreground">
            ⚠️ 进程列表是<strong>实时拉取</strong>的，<strong>不保存历史</strong> ——
            刷新会得到一份新的快照，而不是「刚才那些进程」。
          </p>
        </div>
        <div className="flex items-end gap-2">
          <Select value={String(limit)} onValueChange={(next) => setLimit(Number(next))}>
            <SelectTrigger className="w-32">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {LIMIT_OPTIONS.map((option) => (
                <SelectItem key={option} value={String(option)}>
                  最多 {option} 条
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          <ResourceServerSelect value={serverId} onChange={setServerId} />
          <Button
            variant="outline"
            disabled={serverId === null || isFetching}
            onClick={() => void refetch()}
          >
            {isFetching ? "拉取中…" : "重新拉取"}
          </Button>
        </div>
      </header>

      {serverId === null ? (
        <ServerRequiredHint />
      ) : (
        <>
          {data?.truncated === true && (
            <Alert>
              <AlertDescription>
                只显示前 {data.limit} 条（<strong>按 CPU 降序</strong>）——
                这台机器上的进程比这更多， 这里<strong>不是全部</strong>
                。要提高上限请用上面的选择器（最多 500 条）。
              </AlertDescription>
            </Alert>
          )}

          <DataState
            loading={isPending}
            error={isError ? error : undefined}
            empty={processes.length === 0}
            emptyText="没有读到任何进程 —— 可能是服务器不可达，或这台机器上的 ps 不可用。"
            onRetry={() => void refetch()}
          >
            <Table>
              <TableHeader>
                <TableRow>
                  <TableHead className="w-24">PID</TableHead>
                  <TableHead className="w-32">用户</TableHead>
                  <TableHead>命令</TableHead>
                  <TableHead className="w-24">CPU%</TableHead>
                  <TableHead className="w-24">内存%</TableHead>
                </TableRow>
              </TableHeader>
              <TableBody>
                {processes.map((process) => (
                  <TableRow key={process.pid}>
                    <TableCell className="font-mono text-xs">{process.pid}</TableCell>
                    <TableCell className="font-mono text-xs">{process.user}</TableCell>
                    <TableCell
                      className="max-w-2xl truncate font-mono text-xs"
                      title={process.command}
                    >
                      {process.command}
                    </TableCell>
                    {/* ⚠️ null 显示「—」而不是 0% —— 「采不到」与「是 0%」是两件事 */}
                    <TableCell>{formatPercent(process.cpuPct)}</TableCell>
                    <TableCell>{formatPercent(process.memPct)}</TableCell>
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </DataState>
        </>
      )}
    </div>
  );
}

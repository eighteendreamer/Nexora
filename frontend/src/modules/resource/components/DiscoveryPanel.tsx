/**
 * 发现面板：触发一次发现、轮询它的进展、展示逐条命令与差异。
 *
 * ## ⚠️⚠️ 界面必须表现「发现是异步的」（`07-ui-pages` §3.2）
 *
 * ```
 * ① 点「发现」→ 立刻显示「正在发现…」（**不是 loading 遮罩**）
 * ② 每 1.5 秒轮询 GET /discovery-runs/{runId}
 * ③ 终态时给出结果，PARTIAL 要能点开看**哪一条失败**
 * ```
 *
 * ⚠️ 「不是 loading 遮罩」是要紧的：遮罩会让用户以为**页面卡住了**，
 * 而实际上他可以去别的页签做别的事。
 *
 * ## ⚠️⚠️ 409（已有发现在跑）**不是错误**
 *
 * 后端在 409 的 `data` 里带 `runId` —— 前端应当**直接开始跟踪那一次**，
 * 而不是弹「请稍后再试」让用户干等。
 * **判据：一个「已经在做了」的响应，应当能让人接着往下走，而不是只能重试。**
 *
 * ## ⚠️ `PARTIAL` 必须给到「哪一条失败、为什么」
 *
 * 只给一个「部分成功」会让用户**无从下手**（「部分成功是什么意思？」）。
 */
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@/components/ui/table";
import { useErrorToast } from "@/lib/use-error-toast";

import { useDiscoveryRunDetail } from "../hooks/use-resources";
import { useResourceMutations } from "../hooks/use-resource-mutations";
import {
  COMMAND_KEY_LABELS,
  FAILURE_KIND_LABELS,
  discoveryInProgressData,
  formatDateTime,
} from "../lib/resource-format";
import { RESOURCE_PERMISSIONS } from "../permissions";
import type { FailureKind } from "../types";
import {
  ChangeTypeBadge,
  CommandStatusBadge,
  ResourceTypeBadge,
  RunStatusBadge,
} from "./ResourceBadges";

/**
 * 发现面板。
 *
 * @param props.serverId 服务器标识
 */
export function DiscoveryPanel({ serverId }: { serverId: number }) {
  const [runId, setRunId] = useState<number | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [failure, setFailure] = useState<{ error: unknown; text: string } | null>(null);
  const { triggerDiscovery } = useResourceMutations();
  const detail = useDiscoveryRunDetail(runId, true);

  // 触发失败的提示走全局消息组件；409（已有发现在跑）是**可继续的状态**，留在页面上。
  useErrorToast(failure?.error, failure?.text);

  const run = detail.data;

  const handleTrigger = () => {
    setNotice(null);
    setFailure(null);
    triggerDiscovery.mutate(serverId, {
      onSuccess: (response) => setRunId(response.runId),
      onError: (error) => {
        // ⚠️ 409 **不是失败** —— 它带 runId，可以直接开始跟踪那一次
        const inProgress = discoveryInProgressData(error);
        if (inProgress !== null) {
          setRunId(inProgress.runId);
          setNotice(`这台服务器上已有一次发现在进行中，正在跟踪那一次。`);
          return;
        }
        setFailure({ error, text: error instanceof Error ? error.message : "触发发现失败" });
      },
    });
  };

  return (
    <section className="flex flex-col gap-3 rounded-lg border p-4">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="text-base font-semibold">资源发现</h2>
        <Can permission={RESOURCE_PERMISSIONS.DISCOVER}>
          <Button onClick={handleTrigger} disabled={triggerDiscovery.isPending}>
            {triggerDiscovery.isPending ? "正在触发…" : "立即发现"}
          </Button>
        </Can>
      </header>

      {notice !== null && (
        <Alert>
          <AlertDescription>{notice}</AlertDescription>
        </Alert>
      )}

      {runId !== null && run === undefined && (
        // ⚠️ 不是遮罩，只是一行提示 —— 用户可以继续用页面的其它部分
        <p className="text-sm text-muted-foreground">正在发现…（轮次 {runId}）</p>
      )}

      {run !== undefined && (
        <div className="flex flex-col gap-3">
          <div className="flex flex-wrap items-center gap-3 text-sm">
            <RunStatusBadge status={run.status} />
            <span className="text-muted-foreground">
              轮次 {run.id} · 开始 {formatDateTime(run.startedAt)}
              {run.finishedAt === null ? "" : ` · 结束 ${formatDateTime(run.finishedAt)}`}
            </span>
          </div>

          {run.status === "PARTIAL" && (
            <Alert>
              <AlertDescription>
                发现完成，但<strong>有命令失败</strong> —— 下面逐条列出了失败原因。
                未采集到的类型在界面上是空的，而不是「真的没有」。
              </AlertDescription>
            </Alert>
          )}

          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>分节</TableHead>
                <TableHead>状态</TableHead>
                <TableHead>退出码</TableHead>
                <TableHead>条目数</TableHead>
                <TableHead>失败原因</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {run.commands.map((command) => (
                <TableRow key={command.key}>
                  <TableCell>{COMMAND_KEY_LABELS[command.key] ?? command.key}</TableCell>
                  <TableCell>
                    <CommandStatusBadge status={command.status} />
                  </TableCell>
                  <TableCell>{command.exitCode ?? "—"}</TableCell>
                  <TableCell>{command.itemCount}</TableCell>
                  <TableCell className="max-w-md truncate text-muted-foreground">
                    {command.failureKind === null
                      ? "—"
                      : `${FAILURE_KIND_LABELS[command.failureKind as FailureKind] ?? command.failureKind}${command.stderrExcerpt === null ? "" : `：${command.stderrExcerpt}`}`}
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>

          <div>
            <h3 className="mb-2 text-sm font-semibold">本次变化（{run.changes.length}）</h3>
            {run.changes.length === 0 ? (
              <p className="text-sm text-muted-foreground">与上一轮相比没有变化。</p>
            ) : (
              <Table>
                <TableHeader>
                  <TableRow>
                    <TableHead>类型</TableHead>
                    <TableHead>变化</TableHead>
                    <TableHead>名称</TableHead>
                    <TableHead>字段</TableHead>
                  </TableRow>
                </TableHeader>
                <TableBody>
                  {run.changes.map((change) => (
                    <TableRow
                      key={`${change.resourceType}:${change.naturalKey}:${change.changeType}`}
                    >
                      <TableCell>
                        <ResourceTypeBadge resourceType={change.resourceType} />
                      </TableCell>
                      <TableCell>
                        <ChangeTypeBadge changeType={change.changeType} />
                      </TableCell>
                      <TableCell>{change.displayName}</TableCell>
                      <TableCell className="text-muted-foreground">
                        {change.changedFields === null
                          ? "—"
                          : Object.entries(change.changedFields)
                              .map(([field, value]) => `${field}: ${value.from} → ${value.to}`)
                              .join("，")}
                      </TableCell>
                    </TableRow>
                  ))}
                </TableBody>
              </Table>
            )}
          </div>
        </div>
      )}
    </section>
  );
}

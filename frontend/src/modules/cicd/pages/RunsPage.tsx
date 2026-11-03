/**
 * 运行列表（`/ci/runs`）—— `07-ui-pages.md` §五。
 *
 * ## ⚠️ 自动刷新是**有条件**的（刻意行为，不是漏了 —— §5.2）
 *
 * 列表里有 `PENDING` / `RUNNING` 的行 → 每 5 秒重取；全部终态 → **停止**。
 * 用 React Query 的 `refetchInterval` **函数形式**（不引入第二套计时器实现）——
 * `App.tsx` 全局 `refetchOnWindowFocus: false`，所以必须显式给。
 *
 * ⚠️ 本页只是「看板」级顺手刷新 —— **「实时」的主场是运行详情页的日志轮询**。
 *
 * ## ⚠️ 两种「空」要分得开
 *
 * 「筛选没有结果」与「从来没有运行记录」是两句不同的话 ——
 * 前者要引导用户放宽筛选，后者要引导去触发。
 */
import { RefreshCw } from "lucide-react";
import { useState } from "react";
import { Link } from "react-router-dom";

import { Button } from "@/components/ui/button";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

import { RunsTable } from "../components/RunsTable";
import { CI_PAGE_SIZE, usePipelineOptions, useRuns } from "../hooks/use-cicd";
import {
  RUNS_REFETCH_MS,
  RUN_STATUS_OPTIONS,
  TRIGGER_KIND_OPTIONS,
  isRunActive,
} from "../lib/ci-display";
import { describeCiError } from "../lib/ci-error-messages";
import type { RunStatus, TriggerKind } from "../types";

/** 「全部」的哨兵值（Radix Select 不接受空串作为 value）。 */
const ANY = "__any__";

export function RunsPage() {
  const [page, setPage] = useState(1);
  const [pipelineId, setPipelineId] = useState<number | null>(null);
  const [status, setStatus] = useState<RunStatus | null>(null);
  const [triggerKind, setTriggerKind] = useState<TriggerKind | null>(null);

  const pipelines = usePipelineOptions();
  const runs = useRuns({ pipelineId, status, triggerKind }, page, (rows) =>
    rows.some((run) => isRunActive(run.status)) ? RUNS_REFETCH_MS : false,
  );

  const records = runs.data?.records ?? [];
  const total = runs.data?.total ?? 0;
  const pipelineRecords = pipelines.data?.data?.records ?? [];
  const filtered = pipelineId !== null || status !== null || triggerKind !== null;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold tracking-tight">运行</h1>
          <p className="text-muted-foreground text-xs">
            有排队中 / 执行中的运行时本页每 5 秒自动刷新；全部结束就停。
          </p>
        </div>
        <Button size="sm" variant="outline" onClick={() => void runs.refetch()}>
          <RefreshCw className="mr-1 size-3.5" />
          刷新
        </Button>
      </div>

      {/* 筛选行（⚠️ 三个都是**服务端**参数） */}
      <div className="flex flex-wrap items-end gap-3">
        <div className="w-56 space-y-1">
          <span className="text-muted-foreground text-xs">流水线</span>
          <Select
            value={pipelineId === null ? ANY : String(pipelineId)}
            onValueChange={(value) => {
              setPipelineId(value === ANY ? null : Number(value));
              setPage(1);
            }}
          >
            <SelectTrigger aria-label="按流水线筛选">
              <SelectValue placeholder="全部流水线" />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={ANY}>全部流水线</SelectItem>
              {pipelineRecords.map((pipeline) => (
                <SelectItem key={pipeline.id} value={String(pipeline.id)}>
                  {pipeline.name}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>

        <div className="w-40 space-y-1">
          <span className="text-muted-foreground text-xs">状态</span>
          <Select
            value={status ?? ANY}
            onValueChange={(value) => {
              setStatus(value === ANY ? null : (value as RunStatus));
              setPage(1);
            }}
          >
            <SelectTrigger aria-label="按状态筛选">
              <SelectValue placeholder="全部状态" />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={ANY}>全部状态</SelectItem>
              {RUN_STATUS_OPTIONS.map((option) => (
                <SelectItem key={option.value} value={option.value}>
                  {option.label}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>

        <div className="w-40 space-y-1">
          <span className="text-muted-foreground text-xs">触发</span>
          <Select
            value={triggerKind ?? ANY}
            onValueChange={(value) => {
              setTriggerKind(value === ANY ? null : (value as TriggerKind));
              setPage(1);
            }}
          >
            <SelectTrigger aria-label="按触发来源筛选">
              <SelectValue placeholder="全部来源" />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value={ANY}>全部来源</SelectItem>
              {TRIGGER_KIND_OPTIONS.map((option) => (
                <SelectItem key={option.value} value={option.value}>
                  {option.label}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
      </div>

      <RunsTable
        runs={records}
        loading={runs.isLoading}
        error={runs.isError ? { message: describeCiError(runs.error) } : null}
        emptyText={
          filtered
            ? "没有匹配的运行 —— 放宽筛选条件看看。"
            : "还没有运行记录 —— 到流水线页点「触发」，或配置 Webhook / 定时触发。"
        }
        onRetry={() => void runs.refetch()}
        pagination={{ page, pageSize: CI_PAGE_SIZE, total, onPageChange: setPage }}
      />

      {filtered ? (
        <p className="text-muted-foreground text-xs">
          当前有筛选条件 ——{" "}
          <button
            type="button"
            className="underline"
            onClick={() => {
              setPipelineId(null);
              setStatus(null);
              setTriggerKind(null);
              setPage(1);
            }}
          >
            清空筛选
          </button>
          {" · "}
          <Link className="underline" to="/ci">
            回到流水线
          </Link>
        </p>
      ) : null}
    </div>
  );
}

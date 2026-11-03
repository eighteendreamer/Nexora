/**
 * 运行详情（`/ci/runs/:id`）—— 「Logs」页（`07-ui-pages.md` §六）。
 *
 * ## 布局
 *
 * ```text
 * [头部]  pipelineNameSnapshot · 状态 badge · 触发（kind + triggeredBy）· 修订 #N ·
 *         执行器 · 开始 / 结束 / 耗时
 * [动作]  [取消]（活跃时） [重试]（终态时）                ← Can ci:run:trigger
 * [日志]  分段日志流（四种 kind 的样式）+ 失败步骤的呈现
 * [尾栏]  「⬇ N 段新日志」／ 段级「输出已截断」提示
 * ```
 *
 * ## ⚠️⚠️ 渲染纪律（§6.3）
 *
 * `STEP_OUTPUT` **原样**渲染（`whitespace-pre-wrap break-all` 的 `<pre>`）——
 * 已脱敏（脱敏在写侧），**不做** markdown / 高亮（只经 React 文本节点）。
 *
 * ## ⚠️⚠️ 失败原因**不由前端再解释**（§6.4）
 *
 * 三种失败在 `STEP_FINISHED` 的 payload 里是**后端写好的中文人话**（措辞归写侧）——
 * 前端**不做「错误码 → 原因」的二次解释**：它是**日志文本**不是 API 错误码
 * （「这是世界的记录，不是请求的失败」的同族判据）。
 * ⚠️ 唯一的样式强调是：`failedStepName` 对应的步骤标题行加破坏性色（让「哪一步炸了」一眼可见）。
 *
 * ## ⚠️ 跟随行为（**刻意** —— §6.5）
 *
 * 追加新段后：视口**原本**就在底部附近（≤ 80px）→ 自动滚到底；
 * 否则**不动视口** + 显示「⬇ N 段新日志」（点击才滚）。
 * ⚠️ 判据用的是「追加**之前**的位置」—— 在 effect 里现算会把新内容算进去，
 * 于是**永远不会**判定为「在底部」（首屏之后就不跟随了）。
 */
import { ArrowDown, RefreshCw, Square } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";

import { usePermission } from "@/app/permissions/permission-context";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";

import { useCancelRun, useCiLimits, useRetryRun, useRun, useRunLogs } from "../hooks/use-cicd";
import {
  CI_TONE_CLASS,
  describeRunStatus,
  describeStepFinished,
  describeTriggeredBy,
  formatCiTime,
  formatDuration,
  formatRunStatus,
  formatTriggerKind,
  isRunActive,
} from "../lib/ci-display";
import { describeCiError } from "../lib/ci-error-messages";
import { CI_PERMISSIONS } from "../permissions";
import type { LogSegment } from "../types";

/** 视口「在底部附近」的阈值（px —— §6.5）。 */
const NEAR_BOTTOM_PX = 80;

export function RunDetailPage() {
  const params = useParams();
  const navigate = useNavigate();
  const { can } = usePermission();
  const canTrigger = can(CI_PERMISSIONS.RUN_TRIGGER);

  const runId = Number(params.id);
  const validId = Number.isFinite(runId) ? runId : null;

  const run = useRun(validId);
  const limits = useCiLimits();
  const logs = useRunLogs(validId);
  const cancelRun = useCancelRun();
  const retryRun = useRetryRun();

  const [retryOpen, setRetryOpen] = useState(false);

  // ── 跟随行为 ────────────────────────────────────────────────
  const scrollRef = useRef<HTMLDivElement>(null);
  /** 追加**之前**视口是否在底部附近（由 onScroll 维护）。 */
  const nearBottom = useRef(true);
  const [pendingNew, setPendingNew] = useState(0);
  const previousCount = useRef(0);

  useEffect(() => {
    const added = logs.segments.length - previousCount.current;
    if (added <= 0) {
      previousCount.current = logs.segments.length;
      return;
    }
    previousCount.current = logs.segments.length;
    if (nearBottom.current) {
      const element = scrollRef.current;
      if (element !== null) {
        element.scrollTop = element.scrollHeight;
      }
      setPendingNew(0);
    } else {
      setPendingNew((count) => count + added);
    }
  }, [logs.segments.length]);

  function handleScroll() {
    const element = scrollRef.current;
    if (element === null) {
      return;
    }
    nearBottom.current =
      element.scrollHeight - element.scrollTop - element.clientHeight <= NEAR_BOTTOM_PX;
    if (nearBottom.current) {
      setPendingNew(0);
    }
  }

  function scrollToBottom() {
    const element = scrollRef.current;
    if (element !== null) {
      element.scrollTop = element.scrollHeight;
    }
    nearBottom.current = true;
    setPendingNew(0);
  }

  if (run.isLoading) {
    return <p className="text-muted-foreground text-sm">加载中…</p>;
  }

  if (run.isError || run.data === undefined) {
    return (
      <Alert variant="destructive">
        <AlertTitle>无法打开这次运行</AlertTitle>
        <AlertDescription className="space-y-2">
          <p>{describeCiError(run.error)}</p>
          <Link className="text-xs underline" to="/ci/runs">
            返回运行列表
          </Link>
        </AlertDescription>
      </Alert>
    );
  }

  const detail = run.data;
  // ⚠️ 状态以「日志轮询拿到的 runStatus」为准（它每 3 秒更新一次，比详情更及时）；
  //    终态时轮询会失效详情 key，两者随即一致。
  const effectiveStatus = logs.runStatus ?? detail.status;
  const active = isRunActive(effectiveStatus);

  return (
    <div className="space-y-4">
      {/* ① 头部 */}
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="space-y-1">
          <div className="flex items-center gap-2">
            <h1 className="text-xl font-semibold tracking-tight">运行 #{detail.id}</h1>
            <Badge variant={effectiveStatus === "FAILED" ? "destructive" : "secondary"}>
              {formatRunStatus(effectiveStatus)}
            </Badge>
            <Badge variant="outline">修订 #{detail.revisionNo}</Badge>
            {detail.retryOfRunId === null ? null : (
              <Link className="text-xs underline" to={`/ci/runs/${detail.retryOfRunId}`}>
                重试自 #{detail.retryOfRunId}
              </Link>
            )}
          </div>
          <p className="text-muted-foreground text-xs">
            {detail.pipelineNameSnapshot} ·{" "}
            <Link className="underline" to={`/ci/pipelines/${detail.pipelineId}`}>
              查看流水线
            </Link>{" "}
            · {formatTriggerKind(detail.triggerKind)}
            {describeTriggeredBy(detail.triggerKind, detail.triggeredBy) === null
              ? ""
              : `（${describeTriggeredBy(detail.triggerKind, detail.triggeredBy)}）`}{" "}
            · 执行器 {detail.runnerServerName ?? `#${detail.runnerServerId}（名称不可用）`}
          </p>
          <p className="text-muted-foreground text-xs">
            开始 {formatCiTime(detail.startedAt)} · 结束 {formatCiTime(detail.finishedAt)} · 耗时{" "}
            {formatDuration(detail.startedAt, detail.finishedAt)}
          </p>
        </div>
        <div className="flex gap-2">
          <Button size="sm" variant="outline" asChild>
            <Link to="/ci/runs">返回列表</Link>
          </Button>
          {canTrigger && active ? (
            <Button
              size="sm"
              variant="outline"
              disabled={cancelRun.isPending || detail.cancelRequested}
              onClick={() => void cancelRun.mutateAsync(detail.id)}
            >
              <Square className="mr-1 size-3.5" />
              {detail.cancelRequested ? "已请求取消" : "取消"}
            </Button>
          ) : null}
          {canTrigger && !active ? (
            <Button size="sm" onClick={() => setRetryOpen(true)}>
              <RefreshCw className="mr-1 size-3.5" />
              重试
            </Button>
          ) : null}
        </div>
      </div>

      {/* ② 状态说明（⚠️ 如实 —— 不夸大「已取消」的效果） */}
      <p className={`text-xs ${CI_TONE_CLASS[active ? "info" : "muted"]}`}>
        {describeRunStatus({ ...detail, status: effectiveStatus })}
      </p>

      {detail.cancelRequested ? (
        <Alert>
          <AlertDescription>
            已记录取消请求 —— <strong>正在执行的步骤会跑完才停</strong>
            （平台不保证立即中止，也不保证后续步骤一定不执行）。
          </AlertDescription>
        </Alert>
      ) : null}

      {cancelRun.isError ? (
        <Alert variant="destructive">
          <AlertDescription>{describeCiError(cancelRun.error)}</AlertDescription>
        </Alert>
      ) : null}

      {/* ③ 日志 */}
      <div className="relative">
        <div
          ref={scrollRef}
          onScroll={handleScroll}
          className="max-h-[560px] overflow-auto rounded-md border p-3"
          role="log"
          aria-label="运行日志"
        >
          {logs.loading ? (
            <p className="text-muted-foreground text-sm">正在加载日志…</p>
          ) : logs.error !== null ? (
            <p className="text-destructive text-sm">日志加载失败 —— 稍后会自动重试。</p>
          ) : logs.segments.length === 0 ? (
            <p className="text-muted-foreground text-sm">
              还没有日志段 —— 运行可能仍在排队（等待执行线程接单）。
            </p>
          ) : (
            <div className="space-y-1">
              {logs.segments.map((segment) => (
                <LogSegmentView
                  key={segment.seq}
                  segment={segment}
                  failedStepName={detail.failedStepName}
                />
              ))}
            </div>
          )}
        </div>

        {pendingNew > 0 ? (
          <Button
            size="sm"
            variant="outline"
            className="absolute bottom-3 left-1/2 -translate-x-1/2 shadow"
            onClick={scrollToBottom}
          >
            <ArrowDown className="mr-1 size-3.5" />
            {pendingNew} 段新日志
          </Button>
        ) : null}
      </div>

      <p className="text-muted-foreground text-xs">
        {active ? "运行中：日志每 3 秒增量拉取，结束即停止。" : "这次运行已结束，日志不再变化。"}
        {limits.data === undefined
          ? ""
          : ` · 单段输出上限 ${limits.data.logSegmentMaxKb} KB（超出会截断）`}
      </p>

      {/* 重试确认（⚠️ 428 —— 文案说清「从头重跑」） */}
      <ConfirmDialog
        open={retryOpen}
        onOpenChange={setRetryOpen}
        title="重试这次运行？"
        description="会创建一个新的运行，从头重跑（不是从失败点继续）—— CI 步骤的幂等性不由平台保证。"
        confirmText="确认重试"
        submitting={retryRun.isPending}
        error={retryRun.error}
        onConfirm={() => {
          void retryRun.mutateAsync({ id: detail.id, confirmed: true }).then((result) => {
            setRetryOpen(false);
            navigate(`/ci/runs/${result.runId}`);
          });
        }}
      />
    </div>
  );
}

/**
 * 一段日志的渲染（`kind` → 样式 —— §6.3 的四态）。
 *
 * @param props 段与失败步骤名
 * @returns 渲染结果
 */
function LogSegmentView({
  segment,
  failedStepName,
}: {
  segment: LogSegment;
  failedStepName: string | null;
}) {
  const isFailedStep = failedStepName !== null && segment.stepName === failedStepName;

  switch (segment.kind) {
    case "RUN_META":
      return <p className="text-muted-foreground text-xs">{segment.payload}</p>;

    case "STEP_STARTED":
      return (
        <p className={`pt-2 text-sm font-medium ${isFailedStep ? CI_TONE_CLASS.danger : ""}`}>
          ▸ 步骤 {segment.stepName} 开始
        </p>
      );

    case "STEP_OUTPUT":
      return (
        <pre className="font-mono text-xs break-all whitespace-pre-wrap">{segment.payload}</pre>
      );

    case "STEP_FINISHED": {
      const finished = describeStepFinished(segment.payload);
      return (
        <p className={`text-sm ${finished.ok ? CI_TONE_CLASS.ok : CI_TONE_CLASS.danger}`}>
          {finished.ok ? "✓" : "✗"} {finished.text}
          {segment.truncated ? (
            <span className="text-muted-foreground ml-2 text-xs">（本段输出被截断）</span>
          ) : null}
        </p>
      );
    }

    default:
      return (
        <pre className="font-mono text-xs break-all whitespace-pre-wrap">{segment.payload}</pre>
      );
  }
}

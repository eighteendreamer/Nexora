/**
 * AI 运维分析（`/ai/ops`）—— `07` §三。
 *
 * ## ⚠️⚠️ 上下文输入框必须显示字符数与上限
 * `AI_CONTEXT_TOO_LARGE` 是 400（**不静默截断**）。不显示计数的话，用户会贴一大段日志、
 * 点分析、然后拿到一个错误 —— 而**他不知道该删多少**。
 *
 * ## ⚠️ 「建议动作」必须标注不会自动执行
 * 用户看到「回滚 release-x」很容易以为平台会去做（v1 没有任何自动执行，`01` D2203）。
 */
import { Play } from "lucide-react";
import { useState } from "react";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { DataTable } from "@/components/data-table";
import { FormDialog } from "@/components/form/form-dialog";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { formatAbsoluteTime } from "@/lib/time-format";

import { AI_PAGE_SIZE, useAiLimits, useAnalyses, useAnalyze } from "../hooks/use-ai";
import { actionCaveat, describeContextUsage, describeFindingKind } from "../lib/ai-display";
import { describeAiError } from "../lib/ai-error-messages";
import { AI_PERMISSIONS } from "../permissions";
import type { AiAnalysis, AiFinding } from "../types";

const TONE_CLASS: Record<string, string> = {
  info: "bg-sky-100 text-sky-800",
  success: "bg-emerald-100 text-emerald-800",
  danger: "bg-red-100 text-red-800",
  warning: "bg-amber-100 text-amber-800",
  muted: "bg-muted text-muted-foreground",
};

const analyzeSchema = z.object({
  subject: z.string().min(1, "主题必填").max(200, "主题最多 200 字符"),
  context: z.string().min(1, "上下文必填"),
});

export function AiOpsPage() {
  const [page, setPage] = useState(1);
  const [analyzing, setAnalyzing] = useState(false);
  const [latest, setLatest] = useState<AiAnalysis | null>(null);

  const analyses = useAnalyses(page);
  const limits = useAiLimits();
  const analyze = useAnalyze();

  return (
    <div className="space-y-6">
      <header className="flex flex-wrap items-end justify-between gap-3">
        <div className="space-y-1">
          <h1 className="text-xl font-semibold tracking-tight">智能分析</h1>
          <p className="text-sm text-muted-foreground">
            ⚠️ 一次分析 = 一次付费调用，且会把上下文发给模型服务商。请勿粘贴密钥或个人敏感信息。
          </p>
        </div>
        <Can permission={AI_PERMISSIONS.INVOKE}>
          <Button onClick={() => setAnalyzing(true)}>
            <Play className="mr-1 h-4 w-4" />
            开始分析
          </Button>
        </Can>
      </header>

      {analyze.isError ? (
        <Alert variant="destructive">
          <AlertDescription>{describeAiError(analyze.error)}</AlertDescription>
        </Alert>
      ) : null}

      {latest !== null ? (
        <section className="space-y-3 rounded-lg border p-4">
          <div className="flex items-center justify-between">
            <h2 className="text-sm font-medium">分析结果：{latest.subject}</h2>
            <span className="text-xs text-muted-foreground">
              {formatAbsoluteTime(latest.createdAt)}
            </span>
          </div>
          <p className="text-sm">{latest.summary}</p>
          <div className="space-y-2">
            {latest.findings.map((finding) => (
              <FindingCard key={`${finding.kind}-${finding.summary}`} finding={finding} />
            ))}
          </div>
        </section>
      ) : null}

      <section className="space-y-2">
        <h2 className="text-sm font-medium">分析历史</h2>
        <DataTable
          rows={analyses.data?.records ?? []}
          rowKey={(row) => row.id}
          loading={analyses.isLoading}
          error={analyses.error}
          emptyText="还没有分析记录。"
          pagination={{
            page,
            pageSize: AI_PAGE_SIZE,
            total: analyses.data?.total ?? 0,
            onPageChange: setPage,
          }}
          columns={[
            { key: "subject", header: "主题", cell: (row: AiAnalysis) => row.subject },
            {
              key: "summary",
              header: "结论",
              cell: (row: AiAnalysis) => (
                <span className="line-clamp-2 text-sm text-muted-foreground">{row.summary}</span>
              ),
            },
            {
              key: "findings",
              header: "发现",
              cell: (row: AiAnalysis) => `${row.findings.length} 条`,
            },
            {
              key: "time",
              header: "时间",
              cell: (row: AiAnalysis) => formatAbsoluteTime(row.createdAt),
            },
            {
              key: "actions",
              header: "操作",
              cell: (row: AiAnalysis) => (
                <Button size="sm" variant="ghost" onClick={() => setLatest(row)}>
                  查看
                </Button>
              ),
            },
          ]}
        />
      </section>

      <AnalyzeDialog
        open={analyzing}
        onOpenChange={setAnalyzing}
        maxChars={limits.data?.maxContextChars ?? 40_000}
        onDone={(result) => setLatest(result)}
      />
    </div>
  );
}

function FindingCard({ finding }: { finding: AiFinding }) {
  const described = describeFindingKind(finding.kind);
  const caveat = actionCaveat(finding.kind);
  return (
    <div className="rounded-md border p-3">
      <Badge className={TONE_CLASS[described.tone]}>{described.label}</Badge>
      <p className="mt-1 text-sm">{finding.summary}</p>
      {caveat === null ? null : (
        // ⚠️ 这一行是必须的：不加的话用户会以为平台会去做
        <p className="mt-1 text-xs text-muted-foreground">⚠️ {caveat}</p>
      )}
    </div>
  );
}

function AnalyzeDialog({
  open,
  onOpenChange,
  maxChars,
  onDone,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  maxChars: number;
  onDone: (result: AiAnalysis) => void;
}) {
  const analyze = useAnalyze();
  const [chars, setChars] = useState(0);
  const usage = describeContextUsage(chars, maxChars);

  return (
    <FormDialog
      open={open}
      onOpenChange={(next) => {
        if (!next) {
          analyze.reset();
          setChars(0);
        }
        onOpenChange(next);
      }}
      title="开始分析"
      description="只把下面的上下文发给模型 —— 它看不到你的系统，也读不到别的数据。"
      submitText="分析（会消耗一次调用额度）"
      schema={analyzeSchema}
      defaultValues={{ subject: "", context: "" }}
      submitting={analyze.isPending}
      error={analyze.error}
      onSubmit={(values) => {
        analyze.mutate(
          { subject: values.subject, context: values.context, confirmed: true },
          {
            onSuccess: (result) => {
              onDone(result);
              onOpenChange(false);
            },
          },
        );
      }}
    >
      {(form) => (
        <>
          <div className="space-y-2">
            <Label htmlFor="ai-subject">主题（如「prod 集群 · 过去 1 小时」）</Label>
            <input
              id="ai-subject"
              className="border-input bg-background h-9 w-full rounded-md border px-3 text-sm"
              {...form.register("subject")}
            />
            {form.formState.errors.subject ? (
              <p className="text-xs text-destructive">{form.formState.errors.subject.message}</p>
            ) : null}
          </div>
          <div className="space-y-2">
            <div className="flex items-center justify-between">
              <Label htmlFor="ai-context">上下文</Label>
              {/* ⚠️ 必须显示计数：否则用户不知道要删多少 */}
              <span
                className={
                  usage.exceeded ? "text-xs text-destructive" : "text-xs text-muted-foreground"
                }
              >
                {usage.text}
              </span>
            </div>
            <textarea
              id="ai-context"
              className="border-input bg-background h-40 w-full rounded-md border p-2 font-mono text-xs"
              {...form.register("context", {
                onChange: (event: React.ChangeEvent<HTMLTextAreaElement>) =>
                  setChars([...event.target.value].length),
              })}
            />
            {form.formState.errors.context ? (
              <p className="text-xs text-destructive">{form.formState.errors.context.message}</p>
            ) : null}
            {usage.exceeded ? (
              <p className="text-xs text-destructive">
                超过上限 {maxChars} 字符 —— 后端会直接报错（不会截断），请删减后再提交。
              </p>
            ) : null}
          </div>
        </>
      )}
    </FormDialog>
  );
}

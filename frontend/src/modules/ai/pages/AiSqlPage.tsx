/**
 * AI SQL（`/ai/sql`）—— `07` §四。
 *
 * ## ⚠️⚠️ 生成与执行是两个动作
 * 生成要 `ai:invoke`；执行要 `ai:sql:execute`。执行前的确认框是本模块**第二重要**的文案
 * （第一是 M21 的「确认到账」）：只读校验挡得住写操作，挡不住「这条 SELECT 会不会把敏感数据读出来」。
 *
 * ## ⚠️ 校验不通过的提案**仍然显示**，但执行按钮禁用
 * 后端照样落库（人能看见模型写了什么）；页面不隐藏它，而是标红 + 给原因 + 禁用执行。
 */
import { Play, ShieldAlert } from "lucide-react";
import { useState } from "react";
import { z } from "zod";

import { Can } from "@/app/permissions/Can";
import { DataTable } from "@/components/data-table";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { FormDialog } from "@/components/form/form-dialog";
import { Alert, AlertDescription } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { formatAbsoluteTime } from "@/lib/time-format";
import { useConnectionOptions } from "@/modules/database/hooks/use-database";
import type { DatabaseConnectionView } from "@/modules/database/types";

import {
  AI_PAGE_SIZE,
  useExecuteProposal,
  useProposals,
  usePropose,
  useRejectProposal,
} from "../hooks/use-ai";
import { describeProposalStatus } from "../lib/ai-display";
import { describeAiError } from "../lib/ai-error-messages";
import { AI_PERMISSIONS } from "../permissions";
import type { ExecuteResult, SqlProposal } from "../types";

const TONE_CLASS: Record<string, string> = {
  info: "bg-sky-100 text-sky-800",
  success: "bg-emerald-100 text-emerald-800",
  danger: "bg-red-100 text-red-800",
  warning: "bg-amber-100 text-amber-800",
  muted: "bg-muted text-muted-foreground",
};

const proposeSchema = z.object({
  connectionId: z.string().regex(/^\d+$/, "请选择数据库连接"),
  naturalLanguage: z.string().min(1, "必填").max(2000, "最多 2000 字符"),
});

export function AiSqlPage() {
  const [page, setPage] = useState(1);
  const [proposing, setProposing] = useState(false);
  const [executing, setExecuting] = useState<SqlProposal | null>(null);
  const [result, setResult] = useState<ExecuteResult | null>(null);

  const proposals = useProposals(page);
  const connections = useConnectionOptions();
  const connectionList = connections.data?.records ?? [];
  const connectionMap = new Map(connectionList.map((c) => [c.id, c]));
  const execute = useExecuteProposal();
  const reject = useRejectProposal();

  return (
    <div className="space-y-6">
      <header className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-xl font-semibold tracking-tight">智能 SQL</h1>
        <Can permission={AI_PERMISSIONS.INVOKE}>
          <Button onClick={() => setProposing(true)}>
            <Play className="mr-1 h-4 w-4" />
            生成 SQL 提案
          </Button>
        </Can>
      </header>

      {execute.isError ? (
        <Alert variant="destructive">
          <AlertDescription>{describeAiError(execute.error)}</AlertDescription>
        </Alert>
      ) : null}
      {reject.isError ? (
        <Alert variant="destructive">
          <AlertDescription>{describeAiError(reject.error)}</AlertDescription>
        </Alert>
      ) : null}

      {result !== null ? (
        <section className="space-y-2 rounded-lg border p-4">
          <div className="flex items-center justify-between">
            <h2 className="text-sm font-medium">
              执行结果（{result.proposal.executedRows ?? 0} 行）
            </h2>
            <Button size="sm" variant="ghost" onClick={() => setResult(null)}>
              收起
            </Button>
          </div>
          {result.result.truncated ? (
            <p className="text-xs text-amber-700">⚠️ 结果已截断（只显示前若干行）</p>
          ) : null}
          <div className="overflow-auto">
            <table className="w-full text-xs">
              <thead>
                <tr className="border-b">
                  {result.result.columns.map((column) => (
                    <th key={column.name} className="px-2 py-1 text-left font-medium">
                      {column.name}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {result.result.rows.map((row, rowIndex) => (
                  <tr key={rowIndex} className="border-b last:border-0">
                    {row.map((cell, cellIndex) => (
                      <td key={cellIndex} className="px-2 py-1 font-mono">
                        {cell}
                      </td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      ) : null}

      <section className="space-y-2">
        <h2 className="text-sm font-medium">提案列表</h2>
        <DataTable
          rows={proposals.data?.records ?? []}
          rowKey={(row) => row.id}
          loading={proposals.isLoading}
          error={proposals.error}
          emptyText="暂无提案"
          pagination={{
            page,
            pageSize: AI_PAGE_SIZE,
            total: proposals.data?.total ?? 0,
            onPageChange: setPage,
          }}
          columns={[
            {
              key: "nl",
              header: "需求",
              cell: (row: SqlProposal) => (
                <div className="max-w-xs">
                  <div className="text-sm">{row.naturalLanguage}</div>
                  <div className="text-xs text-muted-foreground">
                    {(() => {
                      const conn = connectionMap.get(row.connectionId);
                      return conn ? `${conn.name}（${conn.host}）` : `连接 #${row.connectionId}`;
                    })()}
                  </div>
                </div>
              ),
            },
            {
              key: "sql",
              header: "SQL",
              cell: (row: SqlProposal) => (
                <pre className="max-w-md overflow-x-auto whitespace-pre-wrap rounded bg-muted p-1 font-mono text-xs">
                  {row.generatedSql}
                </pre>
              ),
            },
            {
              key: "validation",
              header: "只读校验",
              cell: (row: SqlProposal) =>
                row.validationPassed ? (
                  <Badge className={TONE_CLASS.success}>通过</Badge>
                ) : (
                  <div className="space-y-1">
                    <Badge className={TONE_CLASS.danger}>
                      <ShieldAlert className="mr-1 h-3 w-3" />
                      不通过
                    </Badge>
                    <div className="max-w-xs text-xs text-destructive">{row.validationMessage}</div>
                  </div>
                ),
            },
            {
              key: "status",
              header: "状态",
              cell: (row: SqlProposal) => {
                const described = describeProposalStatus(row.status);
                return <Badge className={TONE_CLASS[described.tone]}>{described.label}</Badge>;
              },
            },
            {
              key: "time",
              header: "时间",
              cell: (row: SqlProposal) => formatAbsoluteTime(row.createdAt),
            },
            {
              key: "actions",
              header: "操作",
              cell: (row: SqlProposal) => (
                <div className="flex flex-wrap gap-1">
                  <Can permission={AI_PERMISSIONS.SQL_EXECUTE}>
                    <Button
                      size="sm"
                      variant="ghost"
                      // ⚠️ 校验不通过 / 已终态 → **禁用**（不是隐藏：用户要能看见它为什么不能执行）
                      disabled={!row.validationPassed || row.status !== "PROPOSED"}
                      onClick={() => setExecuting(row)}
                    >
                      执行
                    </Button>
                    <Button
                      size="sm"
                      variant="ghost"
                      disabled={row.status !== "PROPOSED"}
                      onClick={() => reject.mutate({ id: row.id, version: row.version })}
                    >
                      拒绝
                    </Button>
                  </Can>
                </div>
              ),
            },
          ]}
        />
      </section>

      <ProposeDialog open={proposing} onOpenChange={setProposing} connections={connectionList} />

      <ConfirmDialog
        open={executing !== null}
        onOpenChange={(open) => {
          if (!open) {
            setExecuting(null);
            execute.reset();
          }
        }}
        title="执行这条 SQL？"
        destructive
        confirmText="确认执行"
        description={
          <span className="space-y-1">
            <span className="block font-mono text-xs">{executing?.generatedSql}</span>
            <span className="block">
              ⚠️ 它会被送到「
              {executing
                ? (connectionMap.get(executing.connectionId)?.name ??
                  `连接 #${executing.connectionId}`)
                : "—"}
              」上以只读身份执行。
            </span>
            <span className="block">
              只读校验只能挡住写操作，挡不住「这条 SELECT 会不会把敏感数据读出来」——
              请先看一眼上面的 SQL 正文。
            </span>
          </span>
        }
        submitting={execute.isPending}
        error={execute.error}
        onConfirm={() => {
          if (executing === null) {
            return;
          }
          execute.mutate(
            { id: executing.id, version: executing.version },
            {
              onSuccess: (outcome) => {
                setResult(outcome);
                setExecuting(null);
              },
            },
          );
        }}
      />
    </div>
  );
}

function ProposeDialog({
  open,
  onOpenChange,
  connections,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  connections: DatabaseConnectionView[];
}) {
  const propose = usePropose();
  return (
    <FormDialog
      open={open}
      onOpenChange={(next) => {
        if (!next) {
          propose.reset();
        }
        onOpenChange(next);
      }}
      title="生成 SQL 提案"
      submitText="生成（会消耗一次调用额度）"
      schema={proposeSchema}
      defaultValues={{ connectionId: "", naturalLanguage: "" }}
      submitting={propose.isPending}
      error={propose.error}
      onSubmit={(values) => {
        propose.mutate(
          {
            connectionId: Number(values.connectionId),
            naturalLanguage: values.naturalLanguage,
            confirmed: true,
          },
          { onSuccess: () => onOpenChange(false) },
        );
      }}
    >
      {(form) => (
        <>
          <div className="space-y-2">
            <Label htmlFor="ai-connection">数据库连接</Label>
            <Select
              value={form.watch("connectionId")}
              onValueChange={(value) =>
                form.setValue("connectionId", value, { shouldValidate: true })
              }
            >
              <SelectTrigger id="ai-connection">
                <SelectValue placeholder="选择数据库连接" />
              </SelectTrigger>
              <SelectContent>
                {connections.map((conn) => (
                  <SelectItem key={conn.id} value={String(conn.id)}>
                    {conn.name}（{conn.host}:{conn.port}/{conn.databaseName}）
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
            {form.formState.errors.connectionId ? (
              <p className="text-xs text-destructive">
                {form.formState.errors.connectionId.message}
              </p>
            ) : null}
          </div>
          <div className="space-y-2">
            <Label htmlFor="ai-nl">你要查什么</Label>
            <textarea
              id="ai-nl"
              className="border-input bg-background h-24 w-full rounded-md border p-2 text-sm"
              placeholder="查询过去 7 天每天的下单量"
              {...form.register("naturalLanguage")}
            />
            {form.formState.errors.naturalLanguage ? (
              <p className="text-xs text-destructive">
                {form.formState.errors.naturalLanguage.message}
              </p>
            ) : null}
          </div>
        </>
      )}
    </FormDialog>
  );
}

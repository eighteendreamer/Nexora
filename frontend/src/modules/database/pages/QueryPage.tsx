/**
 * 查询页（`/database/query`）—— ⭐ 主页面（`07-ui-pages.md` §五）。
 *
 * ## ⚠️ 自上而下四段
 *
 * 1. 工具条：连接选择器 + 「执行」 + 快捷键（`Ctrl/⌘ + Enter`）；
 * 2. 编辑器：等宽 `textarea`（⚠️ v1 **不做语法高亮** —— 已登记第二阶段）；
 *    单语句纪律写在占位文案里；
 * 3. 状态条：成功 `12ms · 2 行` / **截断（黄 —— 不是错误）** / 失败（规则号 + 人话）；
 * 4. 结果表格：列头 = 名称 + 类型小字；NUMBER 右对齐、null 灰 `NULL`、容器内滚动。
 *
 * ## ⚠️ 执行**不弹二次确认**（`04` §2.4）——治理的<u>可见性</u>代替摩擦
 *
 * 按钮旁常驻「查询将被记录（审计与查询历史）」；每次成功（或被拒也落历史）后
 * 出现「已记入历史 · 查看」。
 *
 * ## ⚠️ 「两种空」分得开（§5.3）
 *
 * 「没执行过」（编辑器空态）与「查询成功但没有匹配行」（绿）是两种状态；
 * 失败是第三种 —— 三者视觉上互不混用。
 */
import { History, Play } from "lucide-react";
import { useCallback, useEffect, useMemo, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";

import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

import { useDatabaseConnections, useDatabaseLimits, useExecuteQuery } from "../hooks/use-database";
import {
  DATABASE_RULE_MESSAGES,
  describeDatabaseError,
  violationRuleOf,
} from "../lib/database-error-messages";
import { formatElapsed } from "../lib/database-display";
import type { QueryResultEnvelope } from "../types";

/** 结果已就绪时的渲染数据（含历史 id）。 */
type Executed = QueryResultEnvelope;

export function QueryPage() {
  const [searchParams] = useSearchParams();
  const [connectionId, setConnectionId] = useState<number | null>(() => {
    const raw = searchParams.get("connectionId");
    return raw === null ? null : Number(raw);
  });
  const [sql, setSql] = useState(() => searchParams.get("sql") ?? "");
  const [result, setResult] = useState<Executed | null>(null);
  const executeQuery = useExecuteQuery();
  const limits = useDatabaseLimits();
  const connections = useDatabaseConnections(1);
  const records = connections.data?.records ?? [];

  /** 快捷键执行（Ctrl/⌘ + Enter）。 */
  const run = useCallback(() => {
    if (connectionId === null || sql.trim() === "" || executeQuery.isPending) {
      return;
    }
    setResult(null);
    void executeQuery
      .mutateAsync({ connectionId, sql })
      .then((envelope) => setResult(envelope))
      .catch(() => {
        // 失败路径由 executeQuery.error 渲染（规则号/超时/目标库原文）
      });
  }, [connectionId, sql, executeQuery]);

  useEffect(() => {
    const handler = (event: KeyboardEvent) => {
      if ((event.ctrlKey || event.metaKey) && event.key === "Enter") {
        event.preventDefault();
        run();
      }
    };
    window.addEventListener("keydown", handler);
    return () => window.removeEventListener("keydown", handler);
  }, [run]);

  const lineCount = useMemo(() => sql.split("\n").length, [sql]);
  const rule = violationRuleOf(executeQuery.error);
  const timeoutSeconds = limits.data?.timeoutSeconds;
  const maxRows = limits.data?.maxRows;

  return (
    <div className="space-y-4">
      <div>
        <h1 className="text-lg font-semibold">SQL 查询</h1>
        <p className="text-muted-foreground text-sm">
          只读查询：单条 SELECT / WITH / EXPLAIN —— 平台强制会话只读，被拒时给出规则号。
        </p>
      </div>

      {/* ① 工具条 */}
      <div className="flex flex-wrap items-end gap-3">
        <div className="w-72 space-y-1">
          <Label htmlFor="query-connection">连接</Label>
          <Select
            value={connectionId === null ? "" : String(connectionId)}
            onValueChange={(value) => setConnectionId(value === "" ? null : Number(value))}
          >
            <SelectTrigger id="query-connection">
              <SelectValue placeholder="选择一条连接" />
            </SelectTrigger>
            <SelectContent>
              {records.map((connection) => (
                <SelectItem key={connection.id} value={String(connection.id)}>
                  {connection.name} · {connection.host}/{connection.databaseName ?? "默认库"}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
        <Button
          disabled={connectionId === null || sql.trim() === "" || executeQuery.isPending}
          onClick={run}
        >
          <Play className="mr-1 size-4" />
          执行
        </Button>
        <span className="text-muted-foreground pb-2 text-xs">
          Ctrl/⌘ + Enter 执行 · 查询将被记录（审计与查询历史）
        </span>
      </div>

      {/* ② 编辑器（等宽 + 行号） */}
      <div className="flex overflow-hidden rounded-md border">
        <div
          aria-hidden
          className="bg-muted text-muted-foreground select-none px-2 py-3 text-right font-mono text-xs leading-5"
        >
          {Array.from({ length: lineCount }, (_, index) => (
            <div key={index}>{index + 1}</div>
          ))}
        </div>
        <textarea
          className="min-h-[160px] flex-1 resize-y px-3 py-3 font-mono text-sm leading-5 outline-none"
          placeholder={"一条只读语句，例如：\nSELECT id, name FROM demo_user ORDER BY id"}
          spellCheck={false}
          value={sql}
          onChange={(event) => setSql(event.target.value)}
        />
      </div>

      {/* ③ 状态条 */}
      {executeQuery.isError ? (
        <Alert variant="destructive">
          <AlertTitle>
            {rule === null ? "查询未完成" : `SQL 被只读检查器拒绝（${rule}）`}
          </AlertTitle>
          <AlertDescription className="space-y-1">
            <p>{describeDatabaseError(executeQuery.error)}</p>
            {rule !== null ? <p className="text-xs">{DATABASE_RULE_MESSAGES[rule]}</p> : null}
            {executeQuery.error instanceof Error &&
            executeQuery.error.message.includes("timeout") === false &&
            timeoutSeconds !== undefined &&
            describeDatabaseError(executeQuery.error).includes("超时") ? (
              <p className="text-xs">当前超时上限 {timeoutSeconds} 秒（可由管理员调整）。</p>
            ) : null}
          </AlertDescription>
        </Alert>
      ) : null}

      {/* ④ 结果 */}
      {result !== null ? (
        <div className="space-y-2">
          <div className="flex items-center gap-3 text-sm">
            {result.status === "TRUNCATED" ? (
              <span className="text-amber-600">
                已截断为 {result.rowCount.toLocaleString("zh-CN")} 行
                {maxRows !== undefined ? `（上限 ${maxRows.toLocaleString("zh-CN")}）` : ""}
                —— 加 WHERE / LIMIT 收窄
              </span>
            ) : (
              <span className="text-emerald-600">
                {formatElapsed(result.elapsedMillis)} · {result.rowCount.toLocaleString("zh-CN")} 行
              </span>
            )}
            <Link
              className="text-muted-foreground hover:underline inline-flex items-center gap-1 text-xs"
              to={`/database/history?highlight=${result.historyId}`}
            >
              <History className="size-3" />
              已记入历史 · 查看
            </Link>
          </div>

          {result.rowCount === 0 ? (
            <Alert>
              <AlertDescription>
                查询成功，没有匹配的行（这与「执行失败」是两回事）。
              </AlertDescription>
            </Alert>
          ) : (
            <ResultTable result={result} />
          )}
        </div>
      ) : executeQuery.isPending ? (
        <p className="text-muted-foreground text-sm">正在执行…</p>
      ) : (
        <p className="text-muted-foreground py-4 text-center text-sm">
          写一条 SQL 点「执行」，或从
          <Link className="underline" to="/database/history">
            历史
          </Link>
          回填。
        </p>
      )}
    </div>
  );
}

/** 结果表格（⚠️ 容器内滚动 —— v1 不分页，行数已被 maxRows 限制）。 */
function ResultTable({ result }: { result: Executed }) {
  return (
    <div className="max-h-[420px] overflow-auto rounded-md border">
      <table className="w-full border-collapse text-sm">
        <thead className="bg-muted sticky top-0">
          <tr>
            {result.columns.map((column) => (
              <th key={column.name} className="border-b px-3 py-1.5 text-left font-medium">
                <div>{column.name}</div>
                <div className="text-muted-foreground text-xs font-normal">{column.typeName}</div>
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {result.rows.map((row, rowIndex) => (
            <tr key={rowIndex} className="even:bg-muted/40">
              {row.map((cell, cellIndex) => {
                const column = result.columns[cellIndex];
                const numeric = column?.kind === "NUMBER";
                return (
                  <td
                    key={cellIndex}
                    className={`border-b px-3 py-1 font-mono text-xs ${
                      numeric ? "text-right" : ""
                    }`}
                  >
                    {cell === null ? (
                      <span className="text-muted-foreground italic">NULL</span>
                    ) : (
                      cell
                    )}
                  </td>
                );
              })}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

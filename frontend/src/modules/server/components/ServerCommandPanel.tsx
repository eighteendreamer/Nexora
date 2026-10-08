/**
 * 命令执行与历史面板（详情页的区块 8）。
 *
 * ## ⚠️⚠️ 危险命令的 428 是**可以继续**的，不能当错误弹窗
 *
 * 命中 `CONFIRM` 规则时后端返回 **428**，`data` 里带 `ruleId` / `mode` / `digest`。
 * 此时正确做法是**展示规则 + 让用户确认后带 `confirmed: true` 重发** ——
 * 而不是弹一个「操作失败」。后者会让用户以为平台坏了，
 * 而实际上他只需要点一下「确认执行」。
 *
 * 命中 `DENY` 规则时返回 **403**，那才是**终局**（用户无法覆盖）。
 *
 * ## ⚠️ 输出原样展示，**不脱敏**
 *
 * `04-api-contract.md` §2.7：`stdout` / `stderr` 本次响应**原样返回** ——
 * 用户**刚刚输入**了这条命令，它对他不是秘密；
 * 而脱敏会让「看输出」这个功能失效。
 * **「日志里不留」与「不还给本人」是两件事。**
 *
 * ## ⚠️ 历史里只显示 `commandDigest`
 *
 * 后端**根本不下发**命令全文（只存 SHA-256 与脱敏摘要），
 * 因此这里没有「查看全文」这个选项 —— 它不是「还没做」。
 */
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { ApiError } from "@/lib/api-client";

import { useExecuteCommand } from "../hooks/use-server-mutations";
import { useServerCommandHistory } from "../hooks/use-servers";
import {
  commandDeniedData,
  formatBytes,
  formatDateTime,
  isConfirmationRequired,
} from "../lib/server-format";
import { SERVER_PERMISSIONS } from "../permissions";
import type { CommandExecutionResult } from "../types";

export interface ServerCommandPanelProps {
  /** 服务器标识。 */
  serverId: number;
}

/**
 * 命令执行与历史面板。
 *
 * @param props 组件属性
 */
export function ServerCommandPanel({ serverId }: ServerCommandPanelProps) {
  const [command, setCommand] = useState("");
  const [result, setResult] = useState<CommandExecutionResult | null>(null);
  const [pageNumber, setPageNumber] = useState(1);
  const mutation = useExecuteCommand(serverId);
  const { data: history } = useServerCommandHistory(serverId, pageNumber, 10);

  const denied = commandDeniedData(mutation.error);
  const needsConfirm = isConfirmationRequired(mutation.error);

  /**
   * 执行命令。
   *
   * @param confirmed 是否已二次确认
   */
  const run = (confirmed: boolean) => {
    setResult(null);
    mutation.mutate(
      { command, confirmed },
      {
        onSuccess: (data) => {
          setResult(data);
          setPageNumber(1);
        },
      },
    );
  };

  return (
    <section className="space-y-3 rounded-lg border p-4">
      <h2 className="text-sm font-medium">命令执行</h2>

      <div className="flex flex-wrap items-end gap-2">
        <div className="grow space-y-2">
          <Label htmlFor="server-command">命令</Label>
          <Input
            id="server-command"
            className="font-mono"
            placeholder="systemctl status nginx"
            value={command}
            onChange={(event) => setCommand(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === "Enter" && command.trim() !== "") {
                run(false);
              }
            }}
          />
        </div>
        <Can permission={SERVER_PERMISSIONS.COMMAND_EXECUTE}>
          <Button disabled={command.trim() === "" || mutation.isPending} onClick={() => run(false)}>
            执行
          </Button>
        </Can>
      </div>

      {/* ⚠️ 428：**可以继续** —— 展示规则并给「确认执行」按钮 */}
      {needsConfirm && denied ? (
        <Alert>
          <AlertTitle>该命令命中危险规则，需要二次确认</AlertTitle>
          <AlertDescription className="space-y-2">
            <p>
              命中规则 <code className="font-mono">{denied.ruleId}</code>
              {denied.digest ? (
                <>
                  ，命令摘要：<code className="font-mono">{denied.digest}</code>
                </>
              ) : null}
            </p>
            <p className="text-muted-foreground">
              ⚠️ 危险命令策略只拦得住「手滑」与「习惯性粘贴」，<strong>拦不住有心人</strong> ——
              请确认你确实要执行它。
            </p>
            <Button size="sm" variant="destructive" onClick={() => run(true)}>
              确认执行
            </Button>
          </AlertDescription>
        </Alert>
      ) : null}

      {/* ⚠️ 403：**终局** —— 用户无法覆盖 */}
      {mutation.error && !needsConfirm ? (
        <Alert variant="destructive">
          <AlertDescription>
            {denied
              ? `命令命中规则 ${denied.ruleId}，已被拒绝执行（该规则不允许覆盖）。`
              : mutation.error instanceof ApiError
                ? mutation.error.message
                : "执行失败"}
          </AlertDescription>
        </Alert>
      ) : null}

      {result ? (
        <div className="space-y-2">
          <div className="flex flex-wrap items-center gap-2 text-xs text-muted-foreground">
            <span>退出码 {result.exitCode ?? "—"}</span>
            <span>耗时 {result.durationMs} ms</span>
            <span>输出 {formatBytes(result.outputBytes)}</span>
            {result.truncated ? <Badge variant="outline">输出已截断</Badge> : null}
          </div>
          {/* ⚠️ 原样展示，不脱敏 —— 用户刚刚输入了它 */}
          <pre className="max-h-64 overflow-auto rounded bg-muted p-2 text-xs whitespace-pre-wrap">
            {result.stdout}
            {result.stderr}
          </pre>
        </div>
      ) : null}

      <div className="space-y-2">
        <h3 className="text-xs font-medium text-muted-foreground">命令历史</h3>
        {!history || history.records.length === 0 ? (
          <p className="text-sm text-muted-foreground">还没有命令记录</p>
        ) : (
          <table className="w-full text-xs">
            <thead className="text-muted-foreground">
              <tr className="border-b">
                <th className="py-1 text-left font-medium">摘要</th>
                <th className="py-1 text-left font-medium">退出码</th>
                <th className="py-1 text-left font-medium">耗时</th>
                <th className="py-1 text-left font-medium">执行人</th>
                <th className="py-1 text-left font-medium">时间</th>
              </tr>
            </thead>
            <tbody>
              {history.records.map((log) => (
                <tr key={log.id} className="border-b last:border-0">
                  {/* ⚠️ 只显示脱敏摘要 —— 后端不下发全文 */}
                  <td className="py-1 font-mono">{log.commandDigest}</td>
                  <td className="py-1">
                    {log.denied ? (
                      <Badge variant="destructive">已拒绝（{log.deniedRule}）</Badge>
                    ) : (
                      (log.exitCode ?? "—")
                    )}
                  </td>
                  <td className="py-1">{log.durationMs === null ? "—" : `${log.durationMs} ms`}</td>
                  <td className="py-1">{log.executedBy}</td>
                  <td className="py-1">{formatDateTime(log.executedAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
        {history && history.total > history.pageSize ? (
          <div className="flex items-center justify-between">
            <span className="text-xs text-muted-foreground">共 {history.total} 条</span>
            <div className="flex gap-2">
              <Button
                size="sm"
                variant="outline"
                disabled={pageNumber <= 1}
                onClick={() => setPageNumber((current) => Math.max(1, current - 1))}
              >
                上一页
              </Button>
              <Button
                size="sm"
                variant="outline"
                disabled={pageNumber * history.pageSize >= history.total}
                onClick={() => setPageNumber((current) => current + 1)}
              >
                下一页
              </Button>
            </div>
          </div>
        ) : null}
      </div>
    </section>
  );
}

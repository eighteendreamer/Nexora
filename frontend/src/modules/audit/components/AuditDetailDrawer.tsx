import { useEffect, useState } from "react";
import { Copy } from "lucide-react";

import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";

import { formatTimestamp, formatTimestampWithMillis, writeLatencyMs } from "../lib/audit-query";
import { ACTOR_TYPE_LABELS, type AuditLogRecord } from "../types";
import { AuditActorCell } from "./AuditActorCell";
import { AuditImmutabilityNote } from "./AuditImmutabilityNote";
import { AuditResultBadge } from "./AuditResultBadge";
import { RedactedHint } from "./RedactedHint";

/**
 * 审计详情抽屉。
 *
 * 用 Dialog 承载（当前组件库没有独立的 Sheet）。四项**必须展示**的内容：
 *
 * | 项 | 理由 |
 * |---|---|
 * | `createdAt` 与写入延迟 | 这是「审计写入是否积压」的唯一界面证据 |
 * | IP 为空时显示「—（非请求触发）」 | 定时任务与 Agent 回调本来就没有 IP，空白会被当成采集失败 |
 * | `truncated` / `redacted` 提示 | 否则用户看到「说明只有半句话」会以为审计漏记了内容 |
 * | traceId + 复制按钮 | 审计与业务事务独立提交，traceId 是事后对齐两者的唯一线索 |
 *
 * **抽屉里没有编辑与删除按钮**，并显示不可修改的说明——用户找不到删除按钮时，
 * 必须能立刻知道这是刻意的。
 *
 * 数据直接取自列表行：详情响应与列表项同构，且审计记录**不可变**，
 * 因此再发一次详情请求纯属浪费（详情接口的 `occurredAt` 只用于定位分区）。
 */
export function AuditDetailDrawer({
  record,
  onOpenChange,
}: {
  record: AuditLogRecord | null;
  onOpenChange: (open: boolean) => void;
}) {
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    setCopied(false);
  }, [record?.id]);

  const latency = record ? writeLatencyMs(record.occurredAt, record.createdAt) : null;

  const copyTraceId = async () => {
    if (!record?.traceId) {
      return;
    }
    try {
      await navigator.clipboard.writeText(record.traceId);
      setCopied(true);
    } catch {
      // 剪贴板不可用（非安全上下文 / 权限被拒）时不做提示，用户可手动选中复制
    }
  };

  return (
    <Dialog open={record !== null} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-2xl">
        <DialogHeader>
          <DialogTitle>审计详情</DialogTitle>
          <DialogDescription>审计记录是只读的：本模块不提供修改与删除接口。</DialogDescription>
        </DialogHeader>

        {record ? (
          <dl className="grid gap-3 text-sm sm:grid-cols-[9rem_1fr]">
            <dt className="text-muted-foreground">时间</dt>
            <dd className="font-mono text-xs">
              {formatTimestamp(record.occurredAt)}
              <span className="pl-2 text-muted-foreground">
                落库 {formatTimestampWithMillis(record.createdAt)}
                {latency === null ? "" : `，写入延迟 ${latency}ms`}
              </span>
            </dd>

            <dt className="text-muted-foreground">租户</dt>
            <dd className="font-mono text-xs">
              #{record.tenantId}
              {record.tenantId === 0 ? (
                <span className="pl-2 text-muted-foreground">平台级</span>
              ) : null}
            </dd>

            <dt className="text-muted-foreground">操作人</dt>
            <dd>
              <AuditActorCell actorType={record.actorType} operatorId={record.operatorId} />
              <span className="pl-2 text-xs text-muted-foreground">
                主体类型 {record.actorType}（{ACTOR_TYPE_LABELS[record.actorType]}）
              </span>
            </dd>

            <dt className="text-muted-foreground">客户端 IP</dt>
            <dd
              className="font-mono text-xs"
              title={
                record.clientIp === null
                  ? "该记录不是由 HTTP 请求触发（定时任务 / Agent 回调），本来就没有客户端 IP，不是采集失败"
                  : undefined
              }
            >
              {record.clientIp ?? "—（非请求触发）"}
            </dd>

            <dt className="text-muted-foreground">User-Agent</dt>
            <dd className="text-xs break-all">{record.userAgent ?? "—（非请求触发）"}</dd>

            <dt className="text-muted-foreground">动作</dt>
            <dd className="font-mono text-xs">{record.action}</dd>

            <dt className="text-muted-foreground">资源</dt>
            <dd className="font-mono text-xs">
              {record.resourceType ?? "—"}
              {record.resourceId ? ` / #${record.resourceId}` : ""}
            </dd>

            <dt className="text-muted-foreground">结果</dt>
            <dd>
              <AuditResultBadge result={record.result} />
            </dd>

            <dt className="text-muted-foreground">高危</dt>
            <dd>{record.highRisk ? <Badge variant="outline">高危</Badge> : "否"}</dd>

            <dt className="text-muted-foreground">说明</dt>
            <dd className="space-y-1">
              <p className="text-sm break-all whitespace-pre-wrap">{record.detail || "—"}</p>
              <RedactedHint truncated={record.detailTruncated} redacted={record.detailRedacted} />
            </dd>

            <dt className="text-muted-foreground">TraceId</dt>
            <dd className="flex items-center gap-2">
              <span className="font-mono text-xs break-all">{record.traceId ?? "—"}</span>
              {record.traceId ? (
                <Button type="button" variant="ghost" size="sm" onClick={() => void copyTraceId()}>
                  <Copy />
                  {copied ? "已复制" : "复制"}
                </Button>
              ) : null}
            </dd>
          </dl>
        ) : null}

        <DialogFooter className="sm:justify-start">
          <AuditImmutabilityNote />
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

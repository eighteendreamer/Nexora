import { CircleAlert, Download } from "lucide-react";

import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { ApiError } from "@/lib/api-client";
import { useErrorToast } from "@/lib/use-error-toast";

import { useAuditExport } from "../hooks/use-audit-export";
import { describeFilters, formatTimestamp } from "../lib/audit-query";
import { AUDIT_EXPORT_ROW_LIMIT, type AuditQueryParams } from "../types";

/**
 * 导出确认框（含行数预览与风险提示）。
 *
 * 导出必须二次确认（决策 D58）：导出的数据里有**操作人、IP、User-Agent**——
 * 这是一份完整的内部人员行为档案，可以离线分析。它比「看列表」的风险高一个量级：
 * 看列表受在线权限约束，而导出文件可以无限复制。
 * 因此确认框里必须**写明这一点**，而不是只问一句「确定吗」。
 *
 * 行数预览来自当前列表的 `total`（同窗口、同过滤条件），
 * 让用户在导出前就知道这次要拿走多少数据，并在超限时**在本地就拦住**
 * （后端也会拒绝：`AUDIT_EXPORT_ROW_LIMIT_EXCEEDED`）。
 */
export function AuditExportDialog({
  open,
  onOpenChange,
  params,
  rowCount,
}: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** 导出条件（与列表完全一致，不含 `confirmed`）。 */
  params: AuditQueryParams;
  /** 当前条件命中的行数；未知时传 undefined。 */
  rowCount?: number;
}) {
  const exportMutation = useAuditExport();

  const overLimit = rowCount !== undefined && rowCount > AUDIT_EXPORT_ROW_LIMIT;
  const rowLimitError =
    exportMutation.error instanceof ApiError &&
    exportMutation.error.code === "AUDIT_EXPORT_ROW_LIMIT_EXCEEDED";
  const error = exportMutation.error instanceof ApiError ? exportMutation.error : undefined;
  const filters = describeFilters(params);

  // 导出失败的提示走全局消息提示（2026-12-17 口径）：错误码不能丢 ——
  // 它是用户报障时唯一能与后端日志对上的线索。
  useErrorToast(
    exportMutation.error,
    error
      ? `${
          rowLimitError
            ? `结果超过 ${AUDIT_EXPORT_ROW_LIMIT.toLocaleString("zh-CN")} 行，请缩小时间范围后再导出。`
            : error.message
        }（${error.code}）`
      : undefined,
  );

  const close = (next: boolean) => {
    if (!next) {
      exportMutation.reset();
    }
    onOpenChange(next);
  };

  return (
    <Dialog open={open} onOpenChange={close}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>导出审计数据（CSV）</DialogTitle>
          <DialogDescription>导出为一次性流式下载，不会生成可分享的下载链接。</DialogDescription>
        </DialogHeader>

        <Alert>
          <CircleAlert />
          <AlertTitle>导出内容含操作人与 IP，是一份完整的行为档案</AlertTitle>
          <AlertDescription>
            <p>
              文件包含操作人、客户端 IP、User-Agent 与操作对象。它可以被无限复制、离线分析，
              <span className="font-medium text-foreground">导出后如何流转无法追溯</span>
              ——这是它与「在线看列表」最大的区别。
            </p>
            <p>每次导出自身会产生一条审计记录（含过滤条件与行数）。</p>
          </AlertDescription>
        </Alert>

        <div className="space-y-2 text-sm">
          <div className="flex items-center justify-between">
            <span className="text-muted-foreground">时间范围</span>
            <span className="font-mono text-xs">
              {formatTimestamp(params.from)} ~ {formatTimestamp(params.to)}
            </span>
          </div>
          <div className="flex items-center justify-between">
            <span className="text-muted-foreground">命中行数</span>
            <span className={overLimit ? "text-destructive" : "font-mono text-xs"}>
              {rowCount === undefined
                ? "未知（可先查询一次以估算）"
                : `${rowCount.toLocaleString("zh-CN")} 行`}
            </span>
          </div>
          {filters.length > 0 ? (
            <div className="flex items-start justify-between gap-4">
              <span className="text-muted-foreground">过滤条件</span>
              <span className="text-right text-xs">
                {filters.map((item) => `${item.label}=${item.value}`).join(" · ")}
              </span>
            </div>
          ) : (
            <div className="flex items-center justify-between">
              <span className="text-muted-foreground">过滤条件</span>
              <span className="text-xs text-muted-foreground">无（仅时间范围）</span>
            </div>
          )}
        </div>

        {overLimit ? (
          <p className="text-xs text-destructive">
            结果超过单次上限 {AUDIT_EXPORT_ROW_LIMIT.toLocaleString("zh-CN")} 行，
            请缩小时间范围后再导出。
          </p>
        ) : null}

        <DialogFooter>
          <Button variant="outline" onClick={() => close(false)}>
            取消
          </Button>
          <Button
            disabled={exportMutation.isPending || overLimit}
            onClick={() =>
              exportMutation.mutate(
                { ...params, confirmed: true },
                { onSuccess: () => close(false) },
              )
            }
          >
            <Download />
            {exportMutation.isPending ? "导出中…" : "确认导出"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

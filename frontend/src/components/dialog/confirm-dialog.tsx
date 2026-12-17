import { useEffect, useState, type ReactNode } from "react";

import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { ApiError } from "@/lib/api-client";
import { useErrorToast } from "@/lib/use-error-toast";

/**
 * 统一确认对话框。
 *
 * 对应实施文档 §58「高危操作二次确认」：
 * - `destructive` 控制确认按钮是否为破坏性样式；
 * - `requireReason` 要求填写原因，未填写时确认按钮不可点（与迁移前一致）。
 *
 * 错误同样按 `{message}（{code}）` 展示；关闭时清空原因。
 */

export interface ConfirmDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  title: string;
  description?: ReactNode;
  /** 确认按钮使用破坏性样式。 */
  destructive?: boolean;
  /** 是否要求填写原因。 */
  requireReason?: boolean;
  reasonLabel?: string;
  reasonPlaceholder?: string;
  confirmText?: string;
  /** 确认回调；requireReason 为真时 reason 保证非空。 */
  onConfirm: (reason: string) => void;
  /** 提交进行中。 */
  submitting?: boolean;
  /** 提交失败的 mutation 错误。 */
  error?: unknown;
}

export function ConfirmDialog({
  open,
  onOpenChange,
  title,
  description,
  destructive = false,
  requireReason = false,
  reasonLabel = "操作原因",
  reasonPlaceholder = "请填写原因",
  confirmText = "确认",
  onConfirm,
  submitting = false,
  error,
}: ConfirmDialogProps) {
  const [reason, setReason] = useState("");

  // 关闭时清空原因——与迁移前 StatusActionDialog 的 reset 时机保持一致。
  useEffect(() => {
    if (!open) {
      setReason("");
    }
  }, [open]);

  const errorText =
    error instanceof ApiError
      ? `${error.message}（${error.code}）`
      : error instanceof Error
        ? error.message
        : typeof error === "string" && error.trim() !== ""
          ? error
          : undefined;
  const confirmDisabled = submitting || (requireReason && !reason);
  useErrorToast(error, errorText);

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto">
        <DialogHeader>
          <DialogTitle>{title}</DialogTitle>
          {description ? <DialogDescription>{description}</DialogDescription> : null}
        </DialogHeader>

        {requireReason ? (
          <div className="space-y-2">
            <Label htmlFor="confirm-reason">{reasonLabel}</Label>
            <Input
              id="confirm-reason"
              value={reason}
              placeholder={reasonPlaceholder}
              onChange={(event) => setReason(event.target.value)}
            />
          </div>
        ) : null}

        {/* 失败提示统一走 toast（见表单对话框的同款处理），弹窗内不再内联红字 */}

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            取消
          </Button>
          <Button
            variant={destructive ? "destructive" : "default"}
            disabled={confirmDisabled}
            onClick={() => onConfirm(reason)}
          >
            {submitting ? "处理中…" : confirmText}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

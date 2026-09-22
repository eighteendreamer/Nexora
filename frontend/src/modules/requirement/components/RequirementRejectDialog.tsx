import { useEffect, useState } from "react";

import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Label } from "@/components/ui/label";
import { ApiError } from "@/lib/api-client";

import { describeRequirementError } from "../lib/requirement-format";
import type { RequirementDetail } from "../types";

import { RequirementTextarea } from "./RequirementTextarea";

/**
 * 驳回对话框（**必填理由**）。
 *
 * ## 为什么不用通用的 `ConfirmDialog`
 *
 * `ConfirmDialog` 的 `requireReason` 用一个**单行 `Input`**。驳回理由要写
 * 「哪里不对、期望是什么」——一句话写不完，而单行输入框会引导用户写出一句
 * 无信息量的「不行」。用多行输入是**让理由真的有用**的前提。
 * （M06 的归档对话框同样没有复用 `ConfirmDialog`，理由同源：语义不同。）
 *
 * ## 为什么理由必须非空（前端也拦一次）
 *
 * 后端对空理由返回 400 `REQUIREMENT_REJECT_REASON_REQUIRED`。前端再拦一次不是
 * 重复校验，而是**避免一次必然失败的往返**：驳回是「把需求打回去」的动作，
 * 创建者只能看到理由——没有理由的驳回等于让创建者去猜。
 *
 * ## 影响面必须写清
 *
 * 驳回后需求回到 `REJECTED`，创建者可以**修改后重新提交**。不写这一句会让用户
 * 以为驳回等于否决（终态），从而不敢用——而它其实是评审循环里的正常一步。
 */
export interface RequirementRejectDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  requirement: RequirementDetail;
  /** 提交中。 */
  submitting: boolean;
  /** 提交失败。 */
  error: unknown;
  onConfirm: (rejectReason: string) => void;
}

export function RequirementRejectDialog({
  open,
  onOpenChange,
  requirement,
  submitting,
  error,
  onConfirm,
}: RequirementRejectDialogProps) {
  const [reason, setReason] = useState("");

  // 关闭时清空——与 `ConfirmDialog` 的 reset 时机一致（避免上次的理由被误提交）
  useEffect(() => {
    if (!open) {
      setReason("");
    }
  }, [open]);

  const trimmed = reason.trim();
  const canSubmit = trimmed !== "" && !submitting;

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>驳回需求</DialogTitle>
          <DialogDescription>
            驳回后需求回到「已驳回」，创建者可以修改后重新提交。理由会展示给创建者。
          </DialogDescription>
        </DialogHeader>

        <p className="text-sm">
          <span className="font-mono text-xs">{requirement.code}</span>
          <span className="ml-2">{requirement.title}</span>
        </p>

        <div className="space-y-2">
          <Label htmlFor="requirement-reject-reason">
            驳回理由 <span className="text-destructive">*</span>
          </Label>
          <RequirementTextarea
            id="requirement-reject-reason"
            value={reason}
            maxLength={1000}
            placeholder="请说明哪里不符合预期、期望改成什么（创建者只能看到这段理由）"
            aria-invalid={trimmed === ""}
            onChange={(event) => setReason(event.target.value)}
          />
          <p className="text-xs text-muted-foreground">
            必填，最多 1000 个字符。写清「问题 + 期望」比「不行」有用得多。
          </p>
        </div>

        {error !== null && error !== undefined ? (
          <p className="text-sm text-destructive">{describeRequirementError(error)}</p>
        ) : null}

        {error instanceof ApiError ? (
          <p className="text-xs text-muted-foreground">
            错误码 {error.code}
            {error.traceId ? ` · 追踪号 ${error.traceId}` : ""}
          </p>
        ) : null}

        <DialogFooter>
          <Button variant="outline" onClick={() => onOpenChange(false)}>
            取消
          </Button>
          <Button variant="destructive" disabled={!canSubmit} onClick={() => onConfirm(trimmed)}>
            {submitting ? "驳回中…" : "确认驳回"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

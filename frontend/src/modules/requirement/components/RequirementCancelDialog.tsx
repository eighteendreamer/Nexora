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
import { Skeleton } from "@/components/ui/skeleton";
import { Switch } from "@/components/ui/switch";
import { ApiError } from "@/lib/api-client";

import { useUnfinishedChildren } from "../hooks/use-requirement-tree";
import { describeRequirementError } from "../lib/requirement-format";
import { REQUIREMENT_LIMITS, type RequirementDetail } from "../types";

import { RequirementStatusBadge } from "./RequirementStatusBadge";
import { RequirementTextarea } from "./RequirementTextarea";

/**
 * 取消需求对话框（**必填理由 + 级联开关 + 二次确认**）。
 *
 * ## 影响面必须显示「几个」——而这个数字不在详情响应里
 *
 * `07-ui-pages.md` §6.3 说「『7 个』这个数字来自详情接口的 `childCount`」，
 * 但**详情的 DTO 里没有 `childCount`**（那是列表响应 `RequirementSummaryResponse`
 * 的字段）。这是又一处「文档与实现不一致」。
 *
 * 本实现改用**真实可用的来源**：打开对话框时调
 * `GET /requirements/{id}/unfinished-children`，直接拿到「哪几个子需求没完成」
 * 的完整列表。这比一个数字更好——用户能看见具体是哪些，而不是只看到一个 7。
 *
 * 接口失败时**不阻塞取消**：把开关保留、数量位置显示「无法获取」，并在确认文案里
 * 说明「实际取消数量以后端返回的 `cascadedCount` 为准」。拿不到预览不是拒绝执行的理由。
 *
 * ## 不勾选级联时的行为必须写清
 *
 * 不勾选时子需求**保持当前状态**（不会被连带取消，也不会被阻断）。
 * 这是最容易被误解的一点：用户会以为「取消父需求，子需求自然也废了」。
 */
export interface RequirementCancelDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  requirement: RequirementDetail;
  submitting: boolean;
  error: unknown;
  onConfirm: (cancelReason: string, cascadeCancel: boolean) => void;
}

export function RequirementCancelDialog({
  open,
  onOpenChange,
  requirement,
  submitting,
  error,
  onConfirm,
}: RequirementCancelDialogProps) {
  const [reason, setReason] = useState("");
  const [cascadeCancel, setCascadeCancel] = useState(false);

  // 只在打开时请求：这个列表是「影响面预览」，平时不需要
  const unfinished = useUnfinishedChildren(requirement.id, open);
  const unfinishedChildren = unfinished.data ?? [];

  // 关闭时清空并复位级联开关——避免上一次的勾选被带进下一次取消
  useEffect(() => {
    if (!open) {
      setReason("");
      setCascadeCancel(false);
    }
  }, [open]);

  const trimmed = reason.trim();
  const canSubmit = trimmed !== "" && !submitting;

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>取消需求</DialogTitle>
          <DialogDescription>
            取消是<strong>终态且不可逆</strong>：取消后不能再提交、批准或重开。
            需求本身不会被删除，历史与评论都会保留。
          </DialogDescription>
        </DialogHeader>

        <p className="text-sm">
          <span className="font-mono text-xs">{requirement.code}</span>
          <span className="ml-2">{requirement.title}</span>
        </p>

        <div className="space-y-2">
          <Label htmlFor="requirement-cancel-reason">
            取消理由 <span className="text-destructive">*</span>
          </Label>
          <RequirementTextarea
            id="requirement-cancel-reason"
            value={reason}
            maxLength={1000}
            placeholder="请说明为什么取消（会记入变更历史）"
            aria-invalid={trimmed === ""}
            onChange={(event) => setReason(event.target.value)}
          />
          <p className="text-xs text-muted-foreground">必填，最多 1000 个字符。</p>
        </div>

        <div className="space-y-2 rounded-lg border p-3">
          <div className="flex items-center gap-2">
            <Switch
              id="requirement-cancel-cascade"
              checked={cascadeCancel}
              onCheckedChange={setCascadeCancel}
            />
            <Label htmlFor="requirement-cancel-cascade">
              同时取消
              {unfinished.isLoading ? (
                <Skeleton className="ml-1 inline-block h-4 w-8 align-middle" />
              ) : unfinished.isError ? (
                <span className="ml-1 text-muted-foreground">（数量无法获取）</span>
              ) : (
                <span className="ml-1 font-medium">{unfinishedChildren.length}</span>
              )}
              个未完成的子需求
            </Label>
          </div>

          <p className="text-xs text-muted-foreground">
            {cascadeCancel
              ? "这些子需求会被一并取消（同样是终态）。"
              : "不勾选时子需求保持当前状态、仍可继续推进——它们不会被自动取消，也不会阻止本次取消。"}
          </p>

          {unfinished.isError ? (
            <p className="text-xs text-muted-foreground">
              无法预览未完成的子需求（这不影响取消操作）。实际取消数量以后端返回为准。
            </p>
          ) : null}

          {cascadeCancel && unfinishedChildren.length > 0 ? (
            <ul className="space-y-1">
              {unfinishedChildren.slice(0, REQUIREMENT_LIMITS.CHILDREN_MAX_COUNT).map((child) => (
                <li key={child.id} className="flex items-center gap-2 text-xs">
                  <span className="font-mono">{child.code}</span>
                  <span className="truncate" title={child.title}>
                    {child.title}
                  </span>
                  <RequirementStatusBadge status={child.status} />
                </li>
              ))}
            </ul>
          ) : null}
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
            返回
          </Button>
          <Button
            variant="destructive"
            disabled={!canSubmit}
            onClick={() => onConfirm(trimmed, cascadeCancel)}
          >
            {submitting ? "取消中…" : "确认取消需求"}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

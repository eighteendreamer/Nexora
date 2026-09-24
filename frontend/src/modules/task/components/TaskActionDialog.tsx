import { useState } from "react";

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
import { Label } from "@/components/ui/label";
import { ApiError } from "@/lib/api-client";

import { describeTaskError, isVersionConflict } from "../lib/task-format";
import { TASK_ACTION_META } from "../lib/task-status-flow";
import { TASK_LIMITS, type TaskAction, type TaskDetail } from "../types";

import { TaskTextarea } from "./TaskTextarea";

/**
 * 状态流转的二次确认对话框（`07-ui-pages.md` §4.2.2 与 §5.2 的第 8 项）。
 *
 * ## 只承载「需要额外入参」的三个动作
 *
 * | 动作 | 是否走本对话框 | 为什么 |
 * |---|---|---|
 * | `start` / `submit-review` / `complete` / `verify` | **否** | 正向推进，可被后续动作修正；由 `TaskActionButtons` 直接提交 |
 * | `request-changes` | 是 | 会退回「进行中」，理由必填 |
 * | `reopen` | 是 | 会清空 `completedAt`，是否定一次完成，理由必填 |
 * | `cancel` | 是 | **终态，不可逆**，理由必填 |
 *
 * 「走不走对话框」由 `TASK_ACTION_META[action].dialog` 决定（**唯一来源**），
 * 本组件不自己判断动作集合——否则「元数据说需要确认、组件却直接提交」
 * 这类分叉会静默发生。
 *
 * ## ⚠️ 为什么没有 `confirmed` 复选框
 *
 * `07-ui-pages.md` §5.2 提到本对话框「含 `confirmed` 复选框」。本实现**没有**它，
 * 理由是：
 *
 * 1. `confirmed` 是**请求体字段**，`useTaskWorkflow` 与 `use-task-mutations`
 *    已经**硬编码** `confirmed: true`（`use-task-mutations.ts` 的注释写明：
 *    「界面已经弹过确认框」是调用方的事实，而「请求必须带 confirmed」是 hook 的责任）。
 *    让调用方传会让「某个调用点忘记传」变成一个 428 而不是编译错误；
 * 2. 在一个**本身就是二次确认**的对话框里再放一个「我确认」勾选框，
 *    是对同一件事确认两次——用户会开始无视它，于是它连第一次确认的作用也失去。
 *
 * **本对话框本身就是二次确认**：它有独立的标题、写明后果的说明、
 * 以及一个文案明确的确认按钮（「确认取消」而不是「确定」）。
 * 这是一处**如实记录的偏差**，不是漏做。
 *
 * ## 关闭即卸载
 *
 * 主体只在 `action !== null` 时挂载，因此理由不会从一次操作带到下一次
 * ——不需要 `useEffect` 去 reset，也就不会引入 lint 抑制注释。
 */
export interface TaskActionDialogProps {
  /** 当前动作；`null` 表示关闭。 */
  action: TaskAction | null;
  onOpenChange: (open: boolean) => void;
  /** 当前任务（用于展示编码与标题，以及判断治理者提示）。 */
  task: TaskDetail;
  /** 是否正在提交。 */
  submitting: boolean;
  /** 提交失败的错误。 */
  error: unknown;
  /** 确认回调；`reason` 在需要理由的动作上保证非空。 */
  onConfirm: (action: TaskAction, reason: string) => void;
}

export function TaskActionDialog({
  action,
  onOpenChange,
  task,
  submitting,
  error,
  onConfirm,
}: TaskActionDialogProps) {
  const meta = action === null ? null : TASK_ACTION_META[action];
  const needsReason = meta !== null && meta.dialog !== "none";

  return (
    <Dialog open={action !== null} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>{meta === null ? "" : `${meta.label}任务`}</DialogTitle>
          <DialogDescription>
            {action === null ? "" : TASK_DIALOG_DESCRIPTIONS[action]}
          </DialogDescription>
        </DialogHeader>

        {action !== null ? (
          <TaskActionBody
            action={action}
            task={task}
            needsReason={needsReason}
            submitting={submitting}
            error={error}
            onConfirm={onConfirm}
            onClose={() => onOpenChange(false)}
          />
        ) : null}
      </DialogContent>
    </Dialog>
  );
}

/**
 * 每个动作的后果说明（**必须写「会发生什么」而不是「这是什么」**）。
 *
 * 单独一张表而不是写在 JSX 的三元里：新增动作时「它的后果是什么」是一个
 * 必须回答的问题，放在这里能被一眼看到。
 */
const TASK_DIALOG_DESCRIPTIONS: Record<TaskAction, string> = {
  start: "把任务从「待办」推进到「进行中」。",
  "submit-review": "表示已完成开发，等待复核。复核不通过时会被打回「进行中」。",
  complete: "把任务标记为已完成。对缺陷而言这不是终点——还需要有人「确认修复」。",
  "request-changes": "把任务退回「进行中」。执行人会看到理由，并据此继续。",
  verify: "确认缺陷已被修复。受四眼原则约束：确认修复的人不能是负责人本人。",
  reopen: "把任务从「已完成」退回「重新打开」，并清空完成时间。",
  cancel: "取消是终态且不可逆：取消后不能再提交、完成或重开。",
};

/** 每个动作的「后果提示」标题。 */
const TASK_DIALOG_WARNINGS: Record<TaskAction, string> = {
  start: "开始后任务进入「进行中」",
  "submit-review": "提交后进入「复核中」",
  complete: "完成后任务标记为已完成",
  "request-changes": "打回会把任务退回到「进行中」",
  verify: "确认修复后缺陷进入终态",
  reopen: "重新打开会否定一次完成",
  cancel: "取消后不可恢复",
};

interface TaskActionBodyProps {
  action: TaskAction;
  task: TaskDetail;
  needsReason: boolean;
  submitting: boolean;
  error: unknown;
  onConfirm: (action: TaskAction, reason: string) => void;
  onClose: () => void;
}

function TaskActionBody({
  action,
  task,
  needsReason,
  submitting,
  error,
  onConfirm,
  onClose,
}: TaskActionBodyProps) {
  const [reason, setReason] = useState("");

  const meta = TASK_ACTION_META[action];
  const trimmed = reason.trim();
  const canSubmit = !needsReason || trimmed !== "";
  const conflict = isVersionConflict(error);

  return (
    <div className="space-y-4">
      <p className="text-sm">
        <span className="font-mono text-xs">{task.code}</span>
        <span className="ml-2">{task.title}</span>
      </p>

      <Alert variant={meta.destructive ? "destructive" : "default"}>
        <AlertTitle>{TASK_DIALOG_WARNINGS[action]}</AlertTitle>
        <AlertDescription>
          {action === "cancel"
            ? "任务将变为「已取消」。它不会被删除，评论、附件与变更历史都会保留，但不能再次流转。"
            : action === "reopen"
              ? "任务会回到「重新打开」状态，完成时间被清空。执行人需要重新处理它。"
              : action === "request-changes"
                ? "任务会回到「进行中」。请写清需要改什么，理由会记入变更历史。"
                : TASK_DIALOG_DESCRIPTIONS[action]}
        </AlertDescription>
      </Alert>

      {needsReason ? (
        <div className="space-y-2">
          <Label htmlFor="task-action-reason">
            {action === "cancel" ? "取消理由" : action === "reopen" ? "重开理由" : "打回理由"}{" "}
            <span className="text-destructive">*</span>
          </Label>
          <TaskTextarea
            id="task-action-reason"
            value={reason}
            maxLength={TASK_LIMITS.REASON_MAX_LENGTH}
            placeholder={
              action === "cancel"
                ? "请说明为什么取消（会记入变更历史）"
                : action === "reopen"
                  ? "请说明为什么要重新打开"
                  : "请说明需要改什么"
            }
            aria-invalid={trimmed === ""}
            onChange={(event) => setReason(event.target.value)}
          />
          <p className="text-xs text-muted-foreground">
            必填，最多 {TASK_LIMITS.REASON_MAX_LENGTH} 个字符。
          </p>
        </div>
      ) : null}

      {task.governor ? (
        <p className="text-xs text-muted-foreground">
          你正以管理员身份（治理者）操作，本次操作会被记入审计。
        </p>
      ) : null}

      {error !== null && error !== undefined ? (
        <div className="space-y-1">
          <p className={conflict ? "text-sm" : "text-sm text-destructive"}>
            {conflict
              ? "这条任务已被他人修改，你的操作尚未生效。请刷新详情后重新确认。"
              : describeTaskError(error)}
          </p>
          {error instanceof ApiError ? (
            <p className="text-xs text-muted-foreground">
              错误码 {error.code}
              {error.traceId ? ` · 追踪号 ${error.traceId}` : ""}
            </p>
          ) : null}
        </div>
      ) : null}

      <DialogFooter>
        <Button variant="outline" disabled={submitting} onClick={onClose}>
          返回
        </Button>
        <Button
          variant={meta.destructive ? "destructive" : "default"}
          disabled={!canSubmit || submitting}
          onClick={() => onConfirm(action, trimmed)}
        >
          {submitting ? "处理中…" : `确认${meta.label}`}
        </Button>
      </DialogFooter>
    </div>
  );
}

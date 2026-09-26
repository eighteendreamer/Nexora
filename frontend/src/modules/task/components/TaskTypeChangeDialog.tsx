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
import { ApiError } from "@/lib/api-client";

import { useChangeTaskType } from "../hooks/use-task-mutations";
import { describeTaskError, isVersionConflict } from "../lib/task-format";
import { supportsVerification, TASK_TYPES, type TaskDetail } from "../types";

import { TaskTypeBadge } from "./TaskTypeBadge";

/**
 * 变更任务类型对话框（**高危操作，需要二次确认**）。
 *
 * ## 为什么它是高危的
 *
 * `05-permission-matrix.md` §9.1 把「变更类型」列为高危动作。理由不是「改错了麻烦」，
 * 而是**它会改变可达状态集合**：
 *
 * | 变更 | 后果 |
 * |---|---|
 * | 缺陷 → 非缺陷 | `VERIFIED` 对非缺陷**不可达**，因此后端会拒绝（409 `TASK_TYPE_CHANGE_NOT_ALLOWED`） |
 * | 非缺陷 → 缺陷 | 解锁 `verify` / `reopen` 两个动作 |
 *
 * 因此界面必须写清「类型决定了有哪些动作」，而不是只问一句「确定改吗」。
 *
 * ## 两步式：先选、再确认
 *
 * 与 M07 的 `RequirementMoveDialog` 同一形态：选择态与确认态**分成两个视图**，
 * 确认视图把「当前类型 → 新类型」与后果并列出来。这样用户不会在
 * 「点一下下拉就改掉了」的路径上误操作。
 *
 * ## `confirmed` 由 hook 带上
 *
 * 请求体的 `confirmed: true` 由 `useChangeTaskType` 硬编码——「界面已经弹过确认框」
 * 是调用方的事实，而「请求必须带 confirmed」是 hook 的责任。
 * 漏传会让后端返回 428 `CONFIRMATION_REQUIRED`（Core 的
 * `CommandSupport.requireConfirmed` 统一实现）。
 *
 * ## 并发冲突不自动重试
 *
 * 版本不匹配时后端返回 409 `TASK_VERSION_CONFLICT`。O-16 之后响应里带回了
 * 最新版本号与状态（`conflictSnapshot`），但这里**仍不静默重试**：
 * 保留用户的选择、提示冲突、提供「刷新最新数据」。
 * 自动重试等于绕过乐观锁——后端允许带新版本号重发，不等于允许平台替用户
 * 决定「他那次操作还要不要执行」。
 */
export interface TaskTypeChangeDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** 当前任务详情（提供 `id` / `taskType` / `version` / `status`）。 */
  task: TaskDetail;
  /** 刷新任务详情（并发冲突时用；来自详情页的 `refresh`）。 */
  onRefresh?: () => void;
  /** 是否正在刷新详情。 */
  refreshing?: boolean;
}

export function TaskTypeChangeDialog({
  open,
  onOpenChange,
  task,
  onRefresh,
  refreshing = false,
}: TaskTypeChangeDialogProps) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="max-h-[85vh] overflow-y-auto sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>变更任务类型</DialogTitle>
          <DialogDescription>
            类型决定这条任务有哪些可执行动作，因此这是一次
            <strong>高危改动</strong>，需要二次确认。
          </DialogDescription>
        </DialogHeader>

        {/* 只在打开时挂载：关闭即卸载，下次打开时选择状态天然是干净的，
            不必用 useEffect 去 reset（那会引入一条 lint 抑制注释）。 */}
        {open ? (
          <TaskTypeChangeBody
            task={task}
            onRefresh={onRefresh}
            refreshing={refreshing}
            onClose={() => onOpenChange(false)}
          />
        ) : null}
      </DialogContent>
    </Dialog>
  );
}

function TaskTypeChangeBody({
  task,
  onRefresh,
  refreshing,
  onClose,
}: {
  task: TaskDetail;
  onRefresh?: () => void;
  refreshing: boolean;
  onClose: () => void;
}) {
  const [nextType, setNextType] = useState<string>(task.taskType);
  const [confirming, setConfirming] = useState(false);
  const changeType = useChangeTaskType(task.id, task.version);

  const unchanged = nextType === task.taskType;
  const conflict = isVersionConflict(changeType.error);

  const confirm = () => {
    changeType.mutate(nextType, {
      onSuccess: () => {
        onClose();
      },
    });
  };

  if (confirming) {
    return (
      <div className="space-y-4">
        <dl className="space-y-2 rounded-lg border p-3 text-sm">
          <div className="flex items-center gap-2">
            <dt className="w-20 shrink-0 text-muted-foreground">任务</dt>
            <dd>
              <span className="font-mono text-xs">{task.code}</span>
              <span className="ml-2">{task.title}</span>
            </dd>
          </div>
          <div className="flex items-center gap-2">
            <dt className="w-20 shrink-0 text-muted-foreground">当前类型</dt>
            <dd>
              <TaskTypeBadge taskType={task.taskType} />
            </dd>
          </div>
          <div className="flex items-center gap-2">
            <dt className="w-20 shrink-0 text-muted-foreground">新类型</dt>
            <dd>
              <TaskTypeBadge taskType={nextType} />
            </dd>
          </div>
        </dl>

        <Alert>
          <AlertTitle>这会影响可执行的动作</AlertTitle>
          <AlertDescription>
            {supportsVerification(nextType) && !supportsVerification(task.taskType)
              ? "改成缺陷后，会多出「确认修复」与「重新打开」两个动作（受四眼原则约束）。"
              : !supportsVerification(nextType) && supportsVerification(task.taskType)
                ? "改成非缺陷后，「确认修复」与「重新打开」将不再可用；若任务已是「已验证」，后端会直接拒绝。"
                : "两类的可达动作相同，因此这次改动只影响分类归属。"}
          </AlertDescription>
        </Alert>

        <MutationError error={changeType.error} conflict={conflict} />

        <DialogFooter>
          <Button
            variant="outline"
            disabled={changeType.isPending}
            onClick={() => setConfirming(false)}
          >
            返回修改
          </Button>
          <Button variant="destructive" disabled={changeType.isPending} onClick={confirm}>
            {changeType.isPending ? "变更中…" : "确认变更类型"}
          </Button>
        </DialogFooter>

        {conflict && onRefresh !== undefined ? (
          <Button variant="secondary" disabled={refreshing} onClick={onRefresh}>
            {refreshing ? "刷新中…" : "刷新最新数据（保留我的选择）"}
          </Button>
        ) : null}
      </div>
    );
  }

  return (
    <div className="space-y-4">
      <div className="space-y-2">
        <p className="text-sm font-medium">选择新的类型</p>
        <div className="space-y-1 rounded-lg border p-2">
          {TASK_TYPES.map((type) => (
            <label key={type} className="flex items-center gap-2 text-sm">
              <input
                type="radio"
                name="task-type-change"
                checked={nextType === type}
                onChange={() => setNextType(type)}
              />
              <TaskTypeBadge taskType={type} />
              <span className="text-xs text-muted-foreground">
                {supportsVerification(type) ? "有验证环节" : "无验证环节"}
              </span>
            </label>
          ))}
        </div>
        <p className="text-xs text-muted-foreground">
          只有缺陷（Bug）有「确认修复」与「重新打开」两个环节。
        </p>
      </div>

      <MutationError error={changeType.error} conflict={conflict} />

      <DialogFooter>
        <Button variant="outline" onClick={onClose}>
          取消
        </Button>
        <Button disabled={unchanged || changeType.isPending} onClick={() => setConfirming(true)}>
          下一步：确认变更
        </Button>
      </DialogFooter>

      {unchanged ? (
        <p className="text-xs text-muted-foreground">当前选择与现状相同，改选之后才能继续。</p>
      ) : null}
    </div>
  );
}

/** 统一的错误呈现（并发冲突单独说明，其余走错误码文案）。 */
function MutationError({ error, conflict }: { error: unknown; conflict: boolean }) {
  if (error === null || error === undefined) {
    return null;
  }

  return (
    <div className="space-y-1">
      <p className={conflict ? "text-sm" : "text-sm text-destructive"}>
        {conflict
          ? "这条任务已被他人修改，你的变更尚未生效。你的选择已保留——刷新最新数据后请再次确认。"
          : describeTaskError(error)}
      </p>
      {error instanceof ApiError ? (
        <p className="text-xs text-muted-foreground">
          错误码 {error.code}
          {error.traceId ? ` · 追踪号 ${error.traceId}` : ""}
        </p>
      ) : null}
    </div>
  );
}

import { useState } from "react";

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

import { useAssignTask } from "../hooks/use-task-mutations";
import { describeTaskError, isVersionConflict } from "../lib/task-format";
import type { TaskDetail } from "../types";

import { TaskAssigneeSelect } from "./TaskAssigneeSelect";

/**
 * 分配 / 变更 / 取消负责人（**独立端点，独立权限点**）。
 *
 * ## 为什么是一个独立对话框，而不是塞进「编辑任务」
 *
 * | 端点 | 权限点 | 是否高危 |
 * |---|---|---|
 * | `PATCH /tasks/{id}` | `task:update` | 否 |
 * | `POST /tasks/{id}/assignee` | **`task:assign`** | 否 |
 * | `POST /tasks/{id}/type` | `task:update` | **是**（需 `confirmed`） |
 *
 * 「改标题」与「换人」是两件事（`05-permission-matrix.md` 明确把两个权限点分开）。
 * 更实际的理由：把三件事塞进同一个表单，会让「保存」按钮用**同一个 `version`**
 * 写三个端点——第二次写入必然拿到过期的版本号（409）。因此它们各自独立提交。
 *
 * ## `assigneeEmployeeId = null` 是合法值
 *
 * 后端接受可空值，表示**取消负责人**。因此这里不提供「不修改」选项：
 * 打开对话框时预填当前负责人，保存即提交；清空后保存即取消负责人。
 * 这与 `TaskFormDialog`（更新接口没有 `clearXxx` 标志，因此无法清空）**不同**
 * ——差异来自接口能力，不是前端不一致。
 *
 * ## 表单状态放在内层组件
 *
 * 与 `TaskFormDialog` 同一处理：对话框复用同一个实例（`open` 切换），
 * 而 `useState` 的初值只在挂载时生效。因此**只在 `open` 时渲染表单主体**，
 * 每次打开都重新挂载，状态天然干净，不需要 `useEffect`。
 */
export interface TaskAssignDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  task: TaskDetail;
}

export function TaskAssignDialog({ open, onOpenChange, task }: TaskAssignDialogProps) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>分配负责人</DialogTitle>
          <DialogDescription>
            负责人必须是项目成员，否则后端会拒绝。清空选择表示取消负责人。
          </DialogDescription>
        </DialogHeader>

        {open ? <TaskAssignBody task={task} onClose={() => onOpenChange(false)} /> : null}
      </DialogContent>
    </Dialog>
  );
}

/** 表单主体（只在打开时挂载）。 */
function TaskAssignBody({ task, onClose }: { task: TaskDetail; onClose: () => void }) {
  const [assigneeEmployeeId, setAssigneeEmployeeId] = useState<number | null>(
    task.assigneeEmployeeId,
  );

  const assign = useAssignTask(task.id, task.version);
  const error = assign.error;
  const conflict = isVersionConflict(error);

  return (
    <div className="space-y-4">
      <div className="space-y-2">
        <TaskAssigneeSelect
          id="task-assign-dialog-select"
          projectId={task.projectId}
          value={assigneeEmployeeId}
          onChange={setAssigneeEmployeeId}
          inactiveAssigneeId={task.assigneeActive ? null : task.assigneeEmployeeId}
          emptyOptionLabel="取消负责人（不指派）"
        />
        {!task.assigneeActive && task.assigneeEmployeeId !== null ? (
          <p className="text-xs text-destructive">
            当前负责人已不在项目内。建议改派给在职成员——保留他只会让「谁来推进」变得含糊。
          </p>
        ) : null}
      </div>

      {error !== null && error !== undefined ? (
        <div className="space-y-2 rounded-lg border border-destructive/40 bg-destructive/5 p-3">
          <p className="text-sm text-destructive">{describeTaskError(error)}</p>

          {conflict ? (
            <p className="text-xs text-muted-foreground">
              你的选择<strong>仍在对话框里</strong>，没有丢失。平台在错误响应里
              <strong>不返回最新版本号</strong>，因此请关闭对话框、刷新页面后再改一次。
            </p>
          ) : null}

          {error instanceof ApiError ? (
            <p className="text-xs text-muted-foreground">
              错误码 {error.code}
              {error.traceId ? ` · 追踪号 ${error.traceId}` : ""}
            </p>
          ) : null}
        </div>
      ) : null}

      <DialogFooter>
        <Button type="button" variant="outline" onClick={onClose}>
          取消
        </Button>
        <Button
          type="button"
          disabled={assign.isPending || assigneeEmployeeId === task.assigneeEmployeeId}
          title={
            assigneeEmployeeId === task.assigneeEmployeeId ? "负责人没有变化，无需提交" : undefined
          }
          onClick={() => {
            assign.mutate(assigneeEmployeeId, { onSuccess: onClose });
          }}
        >
          {assign.isPending ? "保存中…" : "保存"}
        </Button>
      </DialogFooter>
    </div>
  );
}

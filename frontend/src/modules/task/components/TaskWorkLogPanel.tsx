import { Pencil, Plus, Trash2 } from "lucide-react";
import { useState } from "react";

import { Can } from "@/app/permissions/Can";
import { Button } from "@/components/ui/button";
import { ConfirmDialog } from "@/components/dialog/confirm-dialog";
import { DataState } from "@/components/data-state";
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

import {
  useAddTaskWorkLog,
  useDeleteTaskWorkLog,
  useTaskWorkLogs,
  useUpdateTaskWorkLog,
} from "../hooks/use-task-work-logs";
import {
  describeTaskError,
  displayEmployeeName,
  formatHours,
  formatLocalDate,
  isValidWorkLogHours,
  today,
} from "../lib/task-format";
import { TASK_PERMISSIONS } from "../permissions";
import { TASK_LIMITS, TASK_SUB_PAGE_SIZE, type TaskWorkLog } from "../types";

import { TaskTextarea } from "./TaskTextarea";

/**
 * 工时面板（列表 + `totalHours` + 登记 / 修改 / 删除）。
 *
 * ## `totalHours` 由后端算，前端**不自己求和**
 *
 * `TaskWorkLogListResponse.totalHours` 是**全量合计**（不是本页合计）。
 * 自己求和会在分页时算出一个「本页合计」，而用户会以为是「总计」
 * （`07-ui-pages.md` §8 对齐点 7）。因此这里直接展示后端给的值，
 * 并在它为空时显示 `—` 而不是 `0`（`null` 表示后端没算出来，与「真的是 0」不同）。
 *
 * ## 「登记人」是**必填的员工标识**，而前端可能拿不到
 *
 * `AddTaskWorkLogRequest` 要求 `employeeId`（记录是谁的工时），而会话里
 * 只有 IAM 用户标识。解析路径见 `../hooks/use-current-employee.ts`：
 * **项目上下文里可以解析**（从项目成员列表匹配 `userId`），因此详情页会把它传进来。
 * 拿不到时**登记表单禁用并说明原因**——渲染一个提交必然 400 的表单是最差的体验。
 *
 * ## 日期不能是未来
 *
 * 后端对未来的日期返回 400 `TASK_WORK_LOG_DATE_IN_FUTURE`。
 * 这里用 `max={today()}` 提前拦住（体验），后端仍是权威（契约）。
 *
 * ## 删除是**高危**动作
 *
 * 工时是 M13 报表的输入，删掉**不可追溯**，因此需要二次确认；
 * `confirmed: true` 由 `useDeleteTaskWorkLog` 带上（界面已经弹过确认框）。
 */
export interface TaskWorkLogPanelProps {
  taskId: number;
  /** 是否发请求（只在「工时」标签激活时为真）。 */
  enabled: boolean;
  /**
   * 当前用户的员工标识（登记工时的 `employeeId`）。
   *
   * 为 `null` 时登记表单禁用并说明原因——**不要**退化成让用户手输员工 id，
   * 那等于要求他知道数据库主键。
   */
  currentEmployeeId: number | null;
}

export function TaskWorkLogPanel({ taskId, enabled, currentEmployeeId }: TaskWorkLogPanelProps) {
  const [page, setPage] = useState(1);
  const [adding, setAdding] = useState(false);
  const [editing, setEditing] = useState<TaskWorkLog | null>(null);
  const [pendingDelete, setPendingDelete] = useState<TaskWorkLog | null>(null);

  const query = useTaskWorkLogs(taskId, { page, pageSize: TASK_SUB_PAGE_SIZE }, enabled);
  const remove = useDeleteTaskWorkLog(taskId);

  const records = query.data?.items ?? [];
  const total = query.data?.total ?? 0;
  const totalHours = query.data?.totalHours ?? null;
  const totalPages = Math.max(1, Math.ceil(total / TASK_SUB_PAGE_SIZE));

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center gap-3">
        <p className="text-sm">
          合计工时：
          <span className="ml-1 font-medium">
            {totalHours === null ? "—" : formatHours(totalHours)}
          </span>
          <span className="ml-1 text-xs text-muted-foreground">
            （后端按全部记录汇总，不是本页合计）
          </span>
        </p>

        <Can permission={TASK_PERMISSIONS.WORKLOG}>
          <Button
            size="sm"
            className="ml-auto"
            disabled={currentEmployeeId === null}
            title={
              currentEmployeeId === null
                ? "无法确定你的员工身份（项目成员里匹配不到你的账号），因此不能登记工时"
                : "登记一条工时明细"
            }
            onClick={() => setAdding(true)}
          >
            <Plus />
            登记工时
          </Button>
        </Can>
      </div>

      {currentEmployeeId === null ? (
        <p className="text-xs text-muted-foreground">
          「登记工时」需要知道你是哪个员工，而接口要求显式传员工标识。当前无法从项目成员里
          匹配到你的账号（可能你不是该项目成员，或账号尚未绑定员工），因此该按钮不可用。
          查看与修改已有记录不受影响。
        </p>
      ) : null}

      <DataState
        loading={query.isLoading}
        error={query.error}
        empty={records.length === 0}
        emptyText="还没有工时记录。工时是报表（M13）的输入，请按实际投入登记。"
        onRetry={() => void query.refetch()}
        skeletonRows={3}
      >
        <ul className="space-y-2">
          {records.map((log) => (
            <li
              key={log.id}
              className="flex flex-wrap items-center gap-3 rounded-lg border p-2 text-sm"
            >
              <span className="font-mono text-xs">{formatLocalDate(log.workDate)}</span>
              <span className="font-medium">{formatHours(log.hours)} 小时</span>
              <span className="text-xs text-muted-foreground">
                {displayEmployeeName(log.employeeId)}
              </span>
              {log.note === null || log.note === "" ? null : (
                <span className="truncate text-xs text-muted-foreground" title={log.note}>
                  {log.note}
                </span>
              )}

              <span className="ml-auto flex items-center gap-1">
                <Can permission={TASK_PERMISSIONS.WORKLOG}>
                  <Button
                    variant="ghost"
                    size="sm"
                    title="修改这条工时（乐观锁，需带版本号）"
                    onClick={() => setEditing(log)}
                  >
                    <Pencil />
                    修改
                  </Button>
                </Can>
                <Can permission={TASK_PERMISSIONS.WORKLOG}>
                  <Button
                    variant="ghost"
                    size="sm"
                    className="text-destructive"
                    title="删除这条工时（高危，需二次确认）"
                    onClick={() => setPendingDelete(log)}
                  >
                    <Trash2 />
                    删除
                  </Button>
                </Can>
              </span>
            </li>
          ))}
        </ul>
      </DataState>

      {totalPages > 1 ? (
        <div className="flex items-center justify-between">
          <span className="text-sm text-muted-foreground">
            共 {total} 条 · 第 {page} / {totalPages} 页
          </span>
          <div className="flex gap-2">
            <Button
              variant="outline"
              size="sm"
              disabled={page <= 1}
              onClick={() => setPage(page - 1)}
            >
              上一页
            </Button>
            <Button
              variant="outline"
              size="sm"
              disabled={page >= totalPages}
              onClick={() => setPage(page + 1)}
            >
              下一页
            </Button>
          </div>
        </div>
      ) : null}

      {remove.error !== null && remove.error !== undefined ? (
        <p className="text-sm text-destructive">{describeTaskError(remove.error)}</p>
      ) : null}

      <WorkLogFormDialog
        open={adding}
        onOpenChange={setAdding}
        taskId={taskId}
        employeeId={currentEmployeeId}
      />

      <WorkLogFormDialog
        open={editing !== null}
        onOpenChange={(open) => {
          if (!open) {
            setEditing(null);
          }
        }}
        taskId={taskId}
        employeeId={editing?.employeeId ?? null}
        workLog={editing}
      />

      <ConfirmDialog
        open={pendingDelete !== null}
        onOpenChange={(open) => {
          if (!open) {
            setPendingDelete(null);
          }
        }}
        title="删除工时记录"
        description="删除后不可追溯（工时是报表的输入）。这条记录会被永久移除，不会保留历史。"
        destructive
        confirmText="确认删除"
        submitting={remove.isPending}
        error={remove.error}
        onConfirm={() => {
          if (pendingDelete !== null) {
            remove.mutate(pendingDelete.id, { onSuccess: () => setPendingDelete(null) });
          }
        }}
      />
    </div>
  );
}

/**
 * 工时的登记 / 修改对话框（同一个组件，两种模式）。
 *
 * ## 登记时**不能**改员工
 *
 * `AddTaskWorkLogRequest.employeeId` 是必填的，但界面上不允许改：普通成员
 * 只能记自己的工时，记别人的工时会污染报表。这里始终用传入的 `employeeId`。
 * 修改时后端也不接受换人（`UpdateTaskWorkLogRequest` 没有 `employeeId`），
 * 因此修改模式只显示员工标识。
 */
interface WorkLogFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  taskId: number;
  employeeId: number | null;
  /** 修改模式传入待改的记录；登记模式传 `null` / 省略。 */
  workLog?: TaskWorkLog | null;
}

function WorkLogFormDialog({
  open,
  onOpenChange,
  taskId,
  employeeId,
  workLog = null,
}: WorkLogFormDialogProps) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>{workLog === null ? "登记工时" : "修改工时"}</DialogTitle>
          <DialogDescription>
            {workLog === null
              ? "日期不能是未来（后端会拒绝）。工时用于报表汇总，请按实际投入填写。"
              : "修改需要带上版本号（乐观锁）；若这条记录已被他人改动，会提示刷新后重试。"}
          </DialogDescription>
        </DialogHeader>

        {open ? (
          <WorkLogFormBody
            taskId={taskId}
            employeeId={employeeId}
            workLog={workLog}
            onClose={() => onOpenChange(false)}
          />
        ) : null}
      </DialogContent>
    </Dialog>
  );
}

function WorkLogFormBody({
  taskId,
  employeeId,
  workLog,
  onClose,
}: {
  taskId: number;
  employeeId: number | null;
  workLog: TaskWorkLog | null;
  onClose: () => void;
}) {
  const [workDate, setWorkDate] = useState(workLog?.workDate ?? today());
  const [hours, setHours] = useState(workLog === null ? "" : String(workLog.hours));
  const [note, setNote] = useState(workLog?.note ?? "");

  const add = useAddTaskWorkLog(taskId);
  const update = useUpdateTaskWorkLog(taskId);

  const parsedHours = Number(hours);
  const hoursValid = hours.trim() !== "" && isValidWorkLogHours(parsedHours);
  const canSubmit =
    workDate !== "" && hoursValid && employeeId !== null && !add.isPending && !update.isPending;

  const mutationError = add.error ?? update.error;
  const submitting = add.isPending || update.isPending;

  const submit = () => {
    if (!canSubmit || employeeId === null) {
      return;
    }
    const trimmedNote = note.trim();

    if (workLog === null) {
      add.mutate(
        {
          employeeId,
          workDate,
          hours: parsedHours,
          note: trimmedNote === "" ? undefined : trimmedNote,
        },
        { onSuccess: onClose },
      );
      return;
    }

    update.mutate(
      {
        workLogId: workLog.id,
        payload: {
          workDate,
          hours: parsedHours,
          note: trimmedNote === "" ? undefined : trimmedNote,
          version: workLog.version,
        },
      },
      { onSuccess: onClose },
    );
  };

  return (
    <div className="space-y-4">
      {workLog === null ? (
        <p className="text-sm">
          登记对象：<span className="font-medium">{displayEmployeeName(employeeId)}</span>
        </p>
      ) : (
        <p className="text-sm">
          记录：<span className="font-mono text-xs">{formatLocalDate(workLog.workDate)}</span>
          <span className="ml-2">{formatHours(workLog.hours)} 小时</span>
          <span className="ml-2 text-xs text-muted-foreground">
            {displayEmployeeName(workLog.employeeId)}（不可改人）
          </span>
        </p>
      )}

      <div className="grid gap-4 sm:grid-cols-2">
        <div className="space-y-2">
          <Label htmlFor="work-log-date">
            日期 <span className="text-destructive">*</span>
          </Label>
          <Input
            id="work-log-date"
            type="date"
            value={workDate}
            max={today()}
            onChange={(event) => setWorkDate(event.target.value)}
          />
          <p className="text-xs text-muted-foreground">不能晚于今天（后端会拒绝未来的日期）。</p>
        </div>

        <div className="space-y-2">
          <Label htmlFor="work-log-hours">
            工时（小时） <span className="text-destructive">*</span>
          </Label>
          <Input
            id="work-log-hours"
            inputMode="decimal"
            value={hours}
            aria-invalid={hours.trim() !== "" && !hoursValid}
            onChange={(event) => setHours(event.target.value)}
          />
          <p className="text-xs text-muted-foreground">
            必须大于 0 且不超过 {TASK_LIMITS.WORK_LOG_MAX_HOURS}（前端兜底值，实际以服务端为准）。
          </p>
        </div>
      </div>

      <div className="space-y-2">
        <Label htmlFor="work-log-note">说明</Label>
        <TaskTextarea
          id="work-log-note"
          value={note}
          className="min-h-16"
          placeholder="可选：做了什么（会出现在工时明细里）"
          onChange={(event) => setNote(event.target.value)}
        />
      </div>

      {mutationError !== null && mutationError !== undefined ? (
        <p className="text-sm text-destructive">{describeTaskError(mutationError)}</p>
      ) : null}

      <DialogFooter>
        <Button variant="outline" disabled={submitting} onClick={onClose}>
          取消
        </Button>
        <Button disabled={!canSubmit} onClick={submit}>
          {submitting ? "保存中…" : workLog === null ? "登记" : "保存修改"}
        </Button>
      </DialogFooter>

      {employeeId === null ? (
        <p className="text-xs text-muted-foreground">
          无法确定员工身份，因此不能提交——接口要求显式传员工标识。
        </p>
      ) : null}
    </div>
  );
}

import { useState } from "react";
import { Link } from "react-router-dom";

import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";

import { canDropTaskOnColumn, displayEmployeeName, hasBoardDropTargets } from "../lib/task-format";
import { taskDetailPath } from "../lib/task-paths";
import type { TaskBoardGroup } from "../lib/task-format";
import type { TaskBoardColumn, TaskSummary } from "../types";

import { TaskDueDateCell } from "./TaskDueDateCell";
import { TaskTypeBadge } from "./TaskTypeBadge";

export interface TaskBoardProps {
  groups: TaskBoardGroup[];
  /** 判定「今天」的基准时刻（测试用；透传给 `TaskDueDateCell`）。 */
  now?: Date;
  /** 是否允许拖拽改状态（归档或只读角色为 false）。 */
  draggable?: boolean;
  /** 正在提交流转的任务 ID（防止重复拖拽）。 */
  transitioningTaskId?: number | null;
  /** 成员姓名查找表（employeeId → 姓名）。 */
  memberNames?: ReadonlyMap<number, string>;
  /** 拖拽落入合法目标列时回调。 */
  onDropTask?: (task: TaskSummary, targetColumn: TaskBoardColumn) => void;
  /** 拖拽落入非法目标列时的提示回调。 */
  onInvalidDrop?: (task: TaskSummary, targetColumn: TaskBoardColumn) => void;
}

export function TaskBoard({
  groups,
  now,
  draggable = false,
  transitioningTaskId = null,
  memberNames,
  onDropTask,
  onInvalidDrop,
}: TaskBoardProps) {
  const [draggingTask, setDraggingTask] = useState<TaskSummary | null>(null);
  const [overColumn, setOverColumn] = useState<TaskBoardColumn | null>(null);

  return (
    <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-4">
      {groups.map((group) => {
        const isDragging = draggingTask !== null;
        const canAccept =
          draggingTask !== null && canDropTaskOnColumn(draggingTask.status, group.column);
        const isOver = overColumn === group.column;

        return (
          <section
            key={group.column}
            className={cn(
              "space-y-2 rounded-lg p-2 transition-colors",
              isDragging && canAccept && "bg-primary/5 ring-1 ring-primary/30",
              isOver && canAccept && "bg-primary/10 ring-2 ring-primary",
              isOver && !canAccept && isDragging && "bg-destructive/5 ring-1 ring-destructive/30",
            )}
            aria-label={group.label}
            onDragOver={(event) => {
              if (!draggable || draggingTask === null) {
                return;
              }
              event.preventDefault();
              event.dataTransfer.dropEffect = canAccept ? "move" : "none";
              if (overColumn !== group.column) {
                setOverColumn(group.column);
              }
            }}
            onDragLeave={(event) => {
              if (!event.currentTarget.contains(event.relatedTarget as Node | null)) {
                setOverColumn((prev) => (prev === group.column ? null : prev));
              }
            }}
            onDrop={(event) => {
              event.preventDefault();
              const dropped = draggingTask;
              setDraggingTask(null);
              setOverColumn(null);
              if (!draggable || dropped === null || dropped.status === group.column) {
                return;
              }
              if (canDropTaskOnColumn(dropped.status, group.column)) {
                onDropTask?.(dropped, group.column);
              } else {
                onInvalidDrop?.(dropped, group.column);
              }
            }}
          >
            <h3 className="flex items-center gap-2 text-sm font-medium">
              {group.label}
              <Badge variant="outline" className="border-border bg-muted text-muted-foreground">
                {group.tasks.length}
              </Badge>
            </h3>

            <ul className="space-y-2">
              {group.tasks.map((task) => {
                const canDragCard =
                  draggable &&
                  transitioningTaskId !== task.id &&
                  hasBoardDropTargets(task.status);
                return (
                  <li key={task.id}>
                    <TaskCard
                      task={task}
                      now={now}
                      draggable={canDragCard}
                      dragging={draggingTask?.id === task.id}
                      busy={transitioningTaskId === task.id}
                      memberNames={memberNames}
                      onDragStart={() => setDraggingTask(task)}
                      onDragEnd={() => {
                        setDraggingTask(null);
                        setOverColumn(null);
                      }}
                    />
                  </li>
                );
              })}

              {group.tasks.length === 0 ? (
                <li className="rounded-lg border border-dashed p-3 text-xs text-muted-foreground">
                  {isDragging && canAccept ? "释放以流转到此列" : "这一列没有任务"}
                </li>
              ) : null}
            </ul>
          </section>
        );
      })}
    </div>
  );
}

/** 看板卡片。支持拖拽流转，点击进入详情。 */
function TaskCard({
  task,
  now,
  draggable,
  dragging,
  busy,
  memberNames,
  onDragStart,
  onDragEnd,
}: {
  task: TaskSummary;
  now?: Date;
  draggable: boolean;
  dragging: boolean;
  busy: boolean;
  memberNames?: ReadonlyMap<number, string>;
  onDragStart: () => void;
  onDragEnd: () => void;
}) {
  const assigneeLabel =
    task.assigneeEmployeeId !== null && memberNames?.has(task.assigneeEmployeeId)
      ? memberNames.get(task.assigneeEmployeeId)!
      : displayEmployeeName(task.assigneeEmployeeId);

  return (
    <Link
      to={taskDetailPath(task.id)}
      draggable={draggable}
      onDragStart={(event) => {
        if (!draggable) {
          event.preventDefault();
          return;
        }
        event.dataTransfer.setData("text/plain", String(task.id));
        event.dataTransfer.effectAllowed = "move";
        onDragStart();
      }}
      onDragEnd={onDragEnd}
      className={cn(
        "block space-y-1 rounded-lg border bg-card p-2 text-sm transition-colors hover:bg-muted/50",
        draggable && "cursor-grab active:cursor-grabbing",
        dragging && "opacity-40",
        busy && "pointer-events-none opacity-60",
      )}
      title={
        draggable
          ? `拖动 ${task.code} 到相邻状态列可流转，点击打开详情`
          : `打开 ${task.code} 的详情`
      }
    >
      <div className="flex items-center justify-between gap-2">
        <span className="font-mono text-xs text-muted-foreground">{task.code}</span>
        {busy ? <span className="text-xs text-muted-foreground">流转中…</span> : null}
      </div>
      <p className="line-clamp-2">{task.title}</p>
      <div className="flex flex-wrap items-center gap-2">
        <TaskTypeBadge taskType={task.taskType} />
        <span className="text-xs text-muted-foreground">{assigneeLabel}</span>
        <TaskDueDateCell dueDate={task.dueDate} status={task.status} now={now} />
      </div>
    </Link>
  );
}

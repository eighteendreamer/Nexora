import { Link } from "react-router-dom";

import { Badge } from "@/components/ui/badge";

import { displayEmployeeName } from "../lib/task-format";
import { taskDetailPath } from "../lib/task-paths";
import type { TaskBoardGroup } from "../lib/task-format";
import type { TaskSummary } from "../types";

import { TaskDueDateCell } from "./TaskDueDateCell";
import { TaskTypeBadge } from "./TaskTypeBadge";

/**
 * 看板（**4 列 + 卡片**，不做拖拽）。
 *
 * ## 列的集合与顺序来自前端常量（决策 D19 / D84）
 *
 * `TASK_BOARD_COLUMNS = [TODO, IN_PROGRESS, REVIEW, DONE]`。**某一列没有任务也要渲染空列**
 * ——否则用户会以为「这个状态不存在」。
 *
 * `CANCELLED` / `REOPENED` / `VERIFIED` **不显示为列**（看板只看「活的任务」）。
 * 落在 4 列之外的任务由调用方用 `unplaced` 渲染一行「另有 N 条不在看板上」，
 * **不丢弃**——直接过滤会让用户以为任务丢了。
 *
 * ## ★ 为什么不做拖拽（决策 D83）
 *
 * 拖拽需要「拖到某列 = 调用对应的流转端点」，而 `TODO → DONE` 是**非法跳步**。
 * 拖拽会让用户**物理上能做出非法操作**，然后收到 409 —— 体验很差。
 * 正确做法是「点卡片 → 打开详情 → 用 `allowedActions` 驱动的按钮」。
 * 因此卡片上**没有动作按钮**（§7.2：第 ③ 层守卫只在详情页需要）。
 *
 * ## 卡片上显示什么
 *
 * 编码（等宽 + 跳详情）、标题、类型徽标、负责人、截止日期。
 * **不显示优先级**：看板的空间有限，而优先级在看板上不参与排序
 * （排序固定为 `updated_at DESC`），显示它会让卡片更挤却帮不上决策。
 */
export interface TaskBoardProps {
  groups: TaskBoardGroup[];
  /** 判定「今天」的基准时刻（测试用；透传给 `TaskDueDateCell`）。 */
  now?: Date;
}

export function TaskBoard({ groups, now }: TaskBoardProps) {
  return (
    <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-4">
      {groups.map((group) => (
        <section key={group.column} className="space-y-2" aria-label={group.label}>
          <h3 className="flex items-center gap-2 text-sm font-medium">
            {group.label}
            <Badge variant="outline" className="border-border bg-muted text-muted-foreground">
              {group.tasks.length}
            </Badge>
          </h3>

          <ul className="space-y-2">
            {group.tasks.map((task) => (
              <li key={task.id}>
                <TaskCard task={task} now={now} />
              </li>
            ))}

            {group.tasks.length === 0 ? (
              <li className="rounded-lg border border-dashed p-3 text-xs text-muted-foreground">
                这一列没有任务
              </li>
            ) : null}
          </ul>
        </section>
      ))}
    </div>
  );
}

/** 看板卡片。整张卡片是一个链接（点击进入详情，由 `allowedActions` 驱动动作）。 */
function TaskCard({ task, now }: { task: TaskSummary; now?: Date }) {
  return (
    <Link
      to={taskDetailPath(task.id)}
      className="block space-y-1 rounded-lg border p-2 text-sm transition-colors hover:bg-muted/50"
      title={`打开 ${task.code} 的详情（动作按钮在详情页，看板不做拖拽）`}
    >
      <span className="font-mono text-xs text-muted-foreground">{task.code}</span>
      <p className="line-clamp-2">{task.title}</p>
      <div className="flex flex-wrap items-center gap-2">
        <TaskTypeBadge taskType={task.taskType} />
        <span className="text-xs text-muted-foreground">
          {displayEmployeeName(task.assigneeEmployeeId)}
        </span>
        <TaskDueDateCell dueDate={task.dueDate} status={task.status} now={now} />
      </div>
    </Link>
  );
}

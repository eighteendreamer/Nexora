import { Badge } from "@/components/ui/badge";

import { taskTypeLabel } from "../lib/task-format";
import { supportsVerification, TASK_TYPE_BADGE_CLASSES, type TaskType } from "../types";

/**
 * 任务类型徽标（5 种，`BUG` 用红色系）。
 *
 * `07-ui-pages.md` §5.1 的第 2 项：`BUG` 必须与其余四类一眼区分开——
 * 「这是个缺陷」会改变可用动作（只有缺陷有 `verify` / `reopen`）
 * 与用户的处理优先级。其余四类用中性色。
 *
 * `title` 里写明**是否有验证环节**，而不是只重复类型名：类型名用户已经看到了，
 * 而「为什么这条任务没有『确认修复』按钮」才是需要解释的事
 * （`supportsVerification` 与后端 `TaskType.supportsVerification()` 同义）。
 *
 * 与状态徽标一样：不认识的取值原样展示，`title` 说明前端不认识它。
 */
export function TaskTypeBadge({ taskType }: { taskType: string }) {
  const known = taskType in TASK_TYPE_BADGE_CLASSES;
  const className = known
    ? TASK_TYPE_BADGE_CLASSES[taskType as TaskType]
    : "border-border bg-muted text-muted-foreground";

  const title = known
    ? supportsVerification(taskType)
      ? `${taskTypeLabel(taskType)}：有「确认修复」与「重新打开」两个额外环节（四眼原则适用）`
      : `${taskTypeLabel(taskType)}：没有验证环节（「确认修复」与「重新打开」只对缺陷可用）`
    : `未知类型：${taskType}`;

  return (
    <Badge variant="outline" className={className} title={title}>
      {taskTypeLabel(taskType)}
    </Badge>
  );
}

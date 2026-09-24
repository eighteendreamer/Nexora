import { Badge } from "@/components/ui/badge";

import { taskStatusDescription, taskStatusLabel } from "../lib/task-format";
import { TASK_STATUS_BADGE_CLASSES, type TaskStatus } from "../types";

/**
 * 任务状态徽标（7 个状态，**颜色映射的唯一实现**）。
 *
 * `07-ui-pages.md` §1.2 的硬要求：「状态在列表、详情、看板、树四处都要显示，
 * 颜色映射只有一处实现」。因此列表行、详情头部、看板卡片、树行全部用本组件，
 * 不允许任何地方自己写 `status === "DONE" ? ... : ...`。
 *
 * 与 M07 的 `RequirementStatusBadge` **形态相同、取值集合不同**：
 * 任务有 7 个状态（多了 `REVIEW` / `VERIFIED`，少了 `DRAFT` / `REJECTED`）。
 * 不复用 M07 的组件：那会让「任务的状态集合」由需求模块决定，
 * 而两者是**独立的闭集**（`05-permission-matrix.md` §6.1）。
 *
 * 不认识的取值**原样展示**（不丢弃、不显示成空白）：后端将来新增状态时，
 * 界面应该显示「有个我没见过的状态」，而不是让用户以为加载失败。
 * 但它的 `title` 会说明「前端不认识这个取值」。
 */
export function TaskStatusBadge({ status }: { status: string }) {
  const known = status in TASK_STATUS_BADGE_CLASSES;
  const className = known
    ? TASK_STATUS_BADGE_CLASSES[status as TaskStatus]
    : "border-border bg-muted text-muted-foreground";

  return (
    <Badge variant="outline" className={className} title={taskStatusDescription(status)}>
      {taskStatusLabel(status)}
    </Badge>
  );
}

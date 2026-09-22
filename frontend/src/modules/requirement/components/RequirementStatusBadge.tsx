import { Badge } from "@/components/ui/badge";

import { requirementStatusDescription, requirementStatusLabel } from "../lib/requirement-format";
import { REQUIREMENT_STATUS_BADGE_CLASSES, type RequirementStatus } from "../types";

/**
 * 需求状态徽标（8 个状态，**颜色映射的唯一实现**）。
 *
 * `07-ui-pages.md` §1.2 的硬要求：「8 个状态在列表、详情、树视图三处都要显示，
 * 颜色映射只有一处实现」。因此列表、详情头部、树行、模板卡片全部用本组件，
 * 不允许任何地方自己写 `status === "DONE" ? ... : ...`。
 *
 * 与 M06 的 `ProjectStatusBadge`（中性色圆点）**刻意不同**：M06 只有两个状态
 * （活跃 / 已归档），用中性色是为了让「有哪些项目」的扫描更高效；
 * 而 M07 的 8 个状态里，「已驳回」与「已完成」需要一眼区分开——
 * 用中性色会让它们看起来一样，而它们意味着完全不同的下一步动作。
 *
 * 不认识的取值**原样展示**（不丢弃、不显示成空白）：后端将来新增状态时，
 * 界面应该显示「有个我没见过的状态」，而不是让用户以为加载失败。
 * 但它的 `title` 会说明「前端不认识这个取值」。
 */
export function RequirementStatusBadge({ status }: { status: string }) {
  const known = status in REQUIREMENT_STATUS_BADGE_CLASSES;
  const className = known
    ? REQUIREMENT_STATUS_BADGE_CLASSES[status as RequirementStatus]
    : "border-border bg-muted text-muted-foreground";

  return (
    <Badge variant="outline" className={className} title={requirementStatusDescription(status)}>
      {requirementStatusLabel(status)}
    </Badge>
  );
}

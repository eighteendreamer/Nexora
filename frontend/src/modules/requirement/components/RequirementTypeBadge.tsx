import { Badge } from "@/components/ui/badge";

import { requirementTypeLabel } from "../lib/requirement-format";
import {
  REQUIREMENT_TYPE_BADGE_CLASSES,
  REQUIREMENT_TYPE_DEPTH,
  type RequirementType,
} from "../types";

/**
 * 需求类型徽标（史诗 / 需求 / 子需求）。
 *
 * `title` 里带上**期望的树深**（史诗在第 1 层、需求在第 2 层、子需求在第 3 层）：
 * 类型的语义就是「它应该在树的哪一层」，而这一点光看「史诗」两个字是猜不出来的。
 * 用户把「子需求」挂到根上时，后端不会拒绝（`depth` 由父级推导，不由类型推导），
 * 但树会变得难以理解——因此在用户能看到的地方提示它。
 *
 * 与状态徽标一样：不认识的取值原样展示。
 */
export function RequirementTypeBadge({ requirementType }: { requirementType: string }) {
  const known = requirementType in REQUIREMENT_TYPE_BADGE_CLASSES;
  const className = known
    ? REQUIREMENT_TYPE_BADGE_CLASSES[requirementType as RequirementType]
    : "border-border bg-muted text-muted-foreground";

  const title = known
    ? `${requirementTypeLabel(requirementType)}：通常位于第 ${
        REQUIREMENT_TYPE_DEPTH[requirementType as RequirementType] + 1
      } 层`
    : `未知类型：${requirementType}`;

  return (
    <Badge variant="outline" className={className} title={title}>
      {requirementTypeLabel(requirementType)}
    </Badge>
  );
}

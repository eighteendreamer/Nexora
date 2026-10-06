/**
 * 用例状态徽章。
 *
 * `07-ui-pages.md` 的硬要求：「状态在列表、详情、套件树三处都要显示，
 * 颜色映射只有一处实现」。因此列表行、详情头部、树行全部用本组件，
 * **不允许**任何地方自己写 `status === "ACTIVE" ? ... : ...`。
 *
 * ⚠️ **不认识的取值原样展示**（不丢弃、不显示成空白）：
 * 后端将来新增状态时，界面应该显示「有个我没见过的状态」，
 * 而不是让用户以为加载失败。`title` 会说明「前端不认识这个取值」。
 */
import { Badge } from "@/components/ui/badge";

import { statusClassName, statusLabel } from "../lib/testcase-status-flow";
import type { TestCaseStatus } from "../types";

/** 已知状态集合（用于判断取值是否认识）。 */
const KNOWN: ReadonlySet<string> = new Set<TestCaseStatus>([
  "DRAFT",
  "ACTIVE",
  "DEPRECATED",
  "ARCHIVED",
]);

/**
 * 状态徽章。
 *
 * @param props.status 状态字符串（后端返回的是 `string`，不保证在已知集合内）
 */
export function TestCaseStatusBadge({ status }: { status: string }) {
  const known = KNOWN.has(status);
  const className = known
    ? statusClassName(status as TestCaseStatus)
    : "border-border bg-muted text-muted-foreground";

  return (
    <Badge
      variant="outline"
      className={className}
      title={known ? status : `前端不认识的状态取值：${status}`}
    >
      {known ? statusLabel(status as TestCaseStatus) : status}
    </Badge>
  );
}

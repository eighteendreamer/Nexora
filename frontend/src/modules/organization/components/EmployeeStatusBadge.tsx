/**
 * 员工状态徽标。
 *
 * 状态色映射（07-ui-pages.md §4.4）：ACTIVE 成功、PENDING 信息、
 * DISABLED 警告、RESIGNED 中性灰。
 */
import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";

import type { EmployeeStatus } from "../types";

const STATUS_TEXT: Record<EmployeeStatus, string> = {
  PENDING: "待入职",
  ACTIVE: "在职",
  DISABLED: "已禁用",
  RESIGNED: "已离职",
};

const STATUS_VARIANT: Record<EmployeeStatus, "default" | "secondary" | "outline"> = {
  ACTIVE: "default",
  PENDING: "outline",
  DISABLED: "secondary",
  RESIGNED: "outline",
};

interface EmployeeStatusBadgeProps {
  status: EmployeeStatus;
  className?: string;
}

export function EmployeeStatusBadge({ status, className }: EmployeeStatusBadgeProps) {
  return (
    <Badge
      variant={STATUS_VARIANT[status]}
      className={cn(status === "RESIGNED" && "text-muted-foreground", className)}
    >
      {STATUS_TEXT[status]}
    </Badge>
  );
}

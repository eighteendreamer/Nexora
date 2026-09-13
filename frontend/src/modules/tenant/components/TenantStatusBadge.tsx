/**
 * 租户状态徽标。
 *
 * 配色遵循实施文档 §7：只使用状态色（成功/警告/错误/中性），
 * 不引入装饰性颜色。
 */
import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";

import type { TenantStatus } from "../types";

const STATUS_TEXT: Record<TenantStatus, string> = {
  ACTIVE: "正常",
  DISABLED: "已禁用",
  ARCHIVED: "已归档",
};

interface TenantStatusBadgeProps {
  status: TenantStatus;
  /** 是否已过期。过期与状态正交，需单独提示。 */
  expired?: boolean;
  className?: string;
}

export function TenantStatusBadge({ status, expired, className }: TenantStatusBadgeProps) {
  if (expired) {
    return (
      <Badge variant="destructive" className={className}>
        已过期
      </Badge>
    );
  }

  const variant = status === "ACTIVE" ? "default" : status === "DISABLED" ? "secondary" : "outline";

  return (
    <Badge
      variant={variant}
      className={cn(status === "ARCHIVED" && "text-muted-foreground", className)}
    >
      {STATUS_TEXT[status]}
    </Badge>
  );
}

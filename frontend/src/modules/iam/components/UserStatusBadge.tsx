/**
 * 用户状态徽标。
 *
 * LOCKED 用警示色（安全策略自动触发，可自动解除），DISABLED 用中性色
 * （管理动作，需人工恢复）——两者语义不同，不能合并展示。
 */
import { Badge } from "@/components/ui/badge";

import type { UserStatus } from "../types";

const STATUS_TEXT: Record<UserStatus, string> = {
  ACTIVE: "正常",
  DISABLED: "已禁用",
  LOCKED: "已锁定",
};

const STATUS_VARIANT: Record<UserStatus, "default" | "secondary" | "destructive"> = {
  ACTIVE: "default",
  DISABLED: "secondary",
  LOCKED: "destructive",
};

export function UserStatusBadge({ status }: { status: UserStatus }) {
  return <Badge variant={STATUS_VARIANT[status]}>{STATUS_TEXT[status]}</Badge>;
}

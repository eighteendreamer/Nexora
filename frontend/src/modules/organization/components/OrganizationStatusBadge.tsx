/**
 * 企业状态徽标。
 *
 * 配色遵循实施文档 §7：只使用状态色，不引入装饰性颜色。
 */
import { Badge } from "@/components/ui/badge";

import type { OrganizationStatus } from "../types";

const STATUS_TEXT: Record<OrganizationStatus, string> = {
  ACTIVE: "正常",
  DISABLED: "已停用",
};

export function OrganizationStatusBadge({ status }: { status: OrganizationStatus }) {
  return (
    <Badge variant={status === "ACTIVE" ? "default" : "secondary"}>{STATUS_TEXT[status]}</Badge>
  );
}

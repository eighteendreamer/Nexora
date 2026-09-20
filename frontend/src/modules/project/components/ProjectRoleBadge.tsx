import { Badge } from "@/components/ui/badge";

import { PROJECT_ROLE_LABELS, type ProjectRole } from "../types";

/**
 * 项目角色徽标（`OWNER` / `MEMBER` / `VIEWER`）。
 *
 * `role` 为 `null` 表示**当前用户不是该项目成员**——这不是错误状态，
 * 而是「数据范围让他看得见，但项目里没有他的身份」（如租户管理员的治理者视角）。
 * 显式显示「非成员」比留空更有用：留空会让人以为徽标加载失败。
 *
 * 不认识的角色值原样展示（后端将来可能加 `GUEST` 之类）。
 */
export function ProjectRoleBadge({ role }: { role: string | null }) {
  if (role === null || role === "") {
    return <Badge variant="outline">非成员</Badge>;
  }
  const label = PROJECT_ROLE_LABELS[role as ProjectRole] ?? role;
  return <Badge variant={role === "OWNER" ? "default" : "outline"}>{label}</Badge>;
}

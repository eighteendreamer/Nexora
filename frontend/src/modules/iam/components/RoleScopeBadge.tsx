/**
 * 角色作用域徽标（三级：平台 / 租户 / 企业）。
 */
import { Badge } from "@/components/ui/badge";

import type { RoleScope } from "../types";

const SCOPE_TEXT: Record<RoleScope, string> = {
  PLATFORM: "平台级",
  TENANT: "租户级",
  ORGANIZATION: "企业级",
};

const SCOPE_VARIANT: Record<RoleScope, "default" | "secondary" | "outline"> = {
  PLATFORM: "default",
  TENANT: "secondary",
  ORGANIZATION: "outline",
};

export function RoleScopeBadge({ scope }: { scope: RoleScope }) {
  return <Badge variant={SCOPE_VARIANT[scope]}>{SCOPE_TEXT[scope]}</Badge>;
}
